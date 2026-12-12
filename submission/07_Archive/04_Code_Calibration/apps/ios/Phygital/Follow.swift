import Foundation
import Observation
import CoreLocation
import UserNotifications
import UIKit

// Follow check (docs/FUSION.md §5b, decisions 2026-11-22): has an unknown tracker been with
// the user at several separate stops, for long enough, recently? The board hears trackers
// (SEEN lines, every 5 s) and nearby access points (PLACE); the phone adds where the user
// is (GPS, or the PLACE set indoors), remembers, and applies the rule. Port: Follow.kt.
//
// Two kinds, two thresholds (all within the window, gaps up to 60 s bridged):
//   "away": a tag that reports its owner is absent (AirTag, Find My item, SmartTag, Find Hub)
//           -> warning (banner, vibration, notification, Find it)
//   "tag":  trackers without that signal (Tile, Chipolo, Pebblebee, UNKNOWN state)
//           -> quiet note only, stricter numbers
// Tags NEAR their owner never arrive (the board leaves them out), so a friend's or a bus
// passenger's tag doesn't count. Devices in "Mine" (Known.swift) are skipped.
// Places are stops: the user stayed within a radius for a dwell time. Riding a bus adds
// time with a device but only the stops where the user got on and off.

// The record (iPhone 2026-12-04, port of Follow.kt 2026-12-01): the Normal check keeps a running
// record on the phone, in Application Support/follow/ (JSON lines, 60 days since 2026-12-06, never sent anywhere):
// stops, visits and each tracker's spans (FollowBook.swift). It continues where it left off when the
// app is reopened (stops keep their numbers, so yesterday's café is the same stop) and starts again
// by itself if it was running. The Log's summary reads it (`history`). The rule and its numbers are
// unchanged. Demo stays in memory only. Not ported: Android's cellular log, and running with the
// screen off (iOS keeps it running only while Iris is open).

private struct FollowStop { let id: Int; let at: Double; let loc: CLLocation?; let set: Set<String> }
struct FollowVisit { let stop: Int; let start: Double; let end: Double }

@Observable
final class FollowCheck: NSObject, CLLocationManagerDelegate {
    static let shared = FollowCheck()
    static let GAP_S = 60.0                       // sightings closer than this count as continuous
    static let KEEP_S = 60 * 86400.0              // the record keeps 60 days (Aaron, 2026-12-06: was 14; the Log's 30 days and All need more)

    var running = false
    var preset = FollowPreset.normal
    var tracks: [FollowTrack] = []                // in the window: warnings first, then most time with you
    var history: [FollowTrack] = []               // the whole record, most time first (the Log reads this)
    var stopCount = 0                             // stops in the rule's window
    var atStop: Int?                              // current stop id, nil while moving
    var lastFix: CLLocation?
    var locationDenied = false

    @ObservationIgnored private let lm = CLLocationManager()
    @ObservationIgnored private var anchor: CLLocation?          // where the current dwell started
    @ObservationIgnored private var anchorSet = Set<String>()    // PLACE set at that moment (indoors)
    @ObservationIgnored private var anchorAt = 0.0
    @ObservationIgnored private var stopsSeen: [FollowStop] = []
    @ObservationIgnored private var maxStopId = 0
    @ObservationIgnored private var visits: [FollowVisit] = []
    @ObservationIgnored private var visitStart = 0.0
    @ObservationIgnored private var place = Set<String>()        // latest PLACE set
    @ObservationIgnored private var pending: [(mac: String, kind: String, rssi: Int, name: String)] = []
    @ObservationIgnored private var warned = Set<String>()       // notified already this check
    @ObservationIgnored private var book = FollowBook(gapS: FollowCheck.GAP_S)
    @ObservationIgnored private var lastSave = 0.0
    @ObservationIgnored private let dir: URL = {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("follow", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }()
    private var persist: Bool { preset == .normal }

    override init() {
        super.init()
        lm.delegate = self
        lm.desiredAccuracy = kCLLocationAccuracyBest
        loadRecord()                               // the Log shows the record even before a check starts
    }

    /// A Normal check that was running when the app was last closed starts again (Controller init).
    func resumeIfNeeded() { if !running && UserDefaults.standard.bool(forKey: "followRunning") { start(.normal) } }

    func start(_ p: FollowPreset) {
        if running { stop() }
        preset = p; running = true
        tracks = []; atStop = nil; anchor = nil; anchorSet = []; warned = []; lastFix = nil; visitStart = 0
        if persist { loadRecord() } else { book = FollowBook(gapS: Self.GAP_S); stopsSeen = []; maxStopId = 0; visits = [] }
        UserDefaults.standard.set(persist, forKey: "followRunning")
        stopCount = 0
        lm.requestWhenInUseAuthorization()
        lm.startUpdatingLocation()
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }

    func stop() {
        guard running else { return }
        let now = Date().timeIntervalSince1970
        closeVisit(now)
        save(now)
        running = false
        UserDefaults.standard.set(false, forKey: "followRunning")
        lm.stopUpdatingLocation()
        // a Demo lived in memory only: put the saved record back
        if !persist { preset = .normal; loadRecord() }
    }

    func locationManager(_ m: CLLocationManager, didUpdateLocations locs: [CLLocation]) { lastFix = locs.last }
    func locationManagerDidChangeAuthorization(_ m: CLLocationManager) {
        locationDenied = m.authorizationStatus == .denied || m.authorizationStatus == .restricted
    }

    // ---- lines from the board (State.swift) ----
    func onSeen(mac: String, kind: String, rssi: Int, name: String) { if running { pending.append((mac, kind, rssi, name)) } }
    func onPlace(_ bssids: [String]) { place = Set(bssids) }

    /// Once per board report (STATUS, every second): update the stop, log sightings, apply the rule.
    func onBatch() {
        guard running else { pending.removeAll(); return }
        let now = Date().timeIntervalSince1970
        updateStop(now)
        for s in pending where !KnownDevices.shared.list.contains(where: { $0.key == KnownDevices.key(s.mac, "B") }) {
            if let closed = book.hit(mac: s.mac, kind: s.kind, name: s.name, rssi: s.rssi, t: now, stop: atStop) {
                appendSpan(s.mac, s.kind, s.name, s.rssi, closed)
            }
        }
        pending.removeAll()
        evaluate(now)
        if now - lastSave >= 30 { save(now) }      // a crash or a swipe-away loses 30 s at most
    }

    // A stop starts once the user has stayed within stopRadiusM for stopDwellS: by GPS when the
    // fix is good (accuracy <= 50 m, under 30 s old), else by the board's PLACE set (Jaccard >= 0.3).
    private func updateStop(_ now: Double) {
        let fix = lastFix.flatMap { $0.horizontalAccuracy >= 0 && $0.horizontalAccuracy <= 50 && now - $0.timestamp.timeIntervalSince1970 < 30 ? $0 : nil }
        let stayed: Bool
        if let fix, let a = anchor { stayed = fix.distance(from: a) <= preset.stopRadiusM }
        else if fix == nil, !place.isEmpty, !anchorSet.isEmpty { stayed = jaccard(place, anchorSet) >= 0.3 }
        else { stayed = false }
        if !stayed {                                    // moved (or first sample): new dwell candidate
            closeVisit(now)
            anchor = fix; anchorSet = place; anchorAt = now; atStop = nil
            return
        }
        guard atStop == nil, now - anchorAt >= preset.stopDwellS else { return }
        // a new stop, or back at one we already made (in the record: on any earlier day too)
        let again = stopsSeen.first { s in
            if let a = anchor, let l = s.loc { return a.distance(from: l) <= preset.stopRadiusM }
            return !s.set.isEmpty && jaccard(anchorSet, s.set) >= 0.3
        }
        if let again { atStop = again.id } else {
            maxStopId += 1
            let s = FollowStop(id: maxStopId, at: now, loc: anchor, set: anchorSet)
            stopsSeen.append(s); atStop = s.id
            if persist {
                var o: [String: Any] = ["id": s.id, "at": now, "set": Array(s.set)]
                if let l = s.loc { o["lat"] = l.coordinate.latitude; o["lon"] = l.coordinate.longitude }
                append("stops.jsonl", o)
            }
        }
        visitStart = anchorAt                         // the visit began when the user stopped moving
    }

    private func closeVisit(_ now: Double) {
        guard let id = atStop, visitStart > 0 else { return }
        let v = FollowVisit(stop: id, start: visitStart, end: now)
        visits.append(v); visitStart = 0
        if persist { append("visits.jsonl", ["stop": v.stop, "s": v.start, "e": v.end]) }
    }

    private func evaluate(_ now: Double) {
        let from = now - preset.windowS
        let all = book.evaluate(now: now, preset, day: Self.dayOf)
        let list = all.filter { $0.lastSeen >= from }
            .sorted { $0.level != $1.level ? $0.level > $1.level : $0.timeWithS > $1.timeWithS }
        for t in list where t.level == .warning && !warned.contains(t.mac) { warned.insert(t.mac); warn(t) }
        tracks = list
        history = all.sorted { $0.totalS > $1.totalS }
        // the stops the rule sees: visited inside the window, or the one the user is at now
        stopCount = Set(visits.filter { $0.end >= from }.map(\.stop) + (atStop.map { [$0] } ?? [])).count
    }

    // ---- the record on disk (JSON lines; Normal only) ----

    static func dayOf(_ t: Double) -> Int {
        let c = Calendar.current.dateComponents([.year, .day], from: Date(timeIntervalSince1970: t))
        let doy = Calendar.current.ordinality(of: .day, in: .year, for: Date(timeIntervalSince1970: t)) ?? (c.day ?? 0)
        return (c.year ?? 0) * 1000 + doy
    }

    private func url(_ f: String) -> URL { dir.appendingPathComponent(f) }

    private func append(_ file: String, _ o: [String: Any]) {
        guard let d = try? JSONSerialization.data(withJSONObject: o) else { return }
        let u = url(file)
        if let h = try? FileHandle(forWritingTo: u) { h.seekToEndOfFile(); h.write(d + Data([10])); try? h.close() }
        else { try? (d + Data([10])).write(to: u) }
    }

    private func appendSpan(_ mac: String, _ kind: String, _ name: String, _ rssi: Int, _ s: FollowSpan) {
        if persist { append("spans.jsonl", spanJson(mac, kind, name, rssi, s)) }
    }

    private func spanJson(_ mac: String, _ kind: String, _ name: String, _ rssi: Int, _ s: FollowSpan) -> [String: Any] {
        var o: [String: Any] = ["mac": mac, "kind": kind, "name": name, "rssi": rssi, "s": s.start, "e": s.end]
        if let st = s.stop { o["stop"] = st }
        return o
    }

    /// Saves the open spans and the current visit (rewritten each time; closed ones are appended as they close).
    private func save(_ now: Double) {
        lastSave = now
        guard persist else { return }
        let spans = book.openSpans().compactMap { mac, s in book.entries[mac].map { spanJson(mac, $0.kind, $0.name, $0.rssi, s) } }
        var o: [String: Any] = ["spans": spans]
        if let id = atStop, visitStart > 0 { o["visit"] = ["stop": id, "s": visitStart, "e": now] }
        if let d = try? JSONSerialization.data(withJSONObject: o) { try? d.write(to: url("open.json"), options: .atomic) }
        history = book.evaluate(now: now, preset, day: Self.dayOf).sorted { $0.totalS > $1.totalS }
    }

    private func lines(_ file: String) -> [[String: Any]] {
        guard let txt = try? String(contentsOf: url(file), encoding: .utf8) else { return [] }
        return txt.split(separator: "\n").compactMap { try? JSONSerialization.jsonObject(with: Data($0.utf8)) as? [String: Any] }
    }

    private func spanOf(_ o: [String: Any]) -> FollowSpan? {
        guard let s = o["s"] as? Double, let e = o["e"] as? Double else { return nil }
        return FollowSpan(start: s, end: e, stop: o["stop"] as? Int)
    }

    private func loadSpan(_ o: [String: Any]) {
        guard let mac = o["mac"] as? String, let kind = o["kind"] as? String, let s = spanOf(o) else { return }
        book.load(mac: mac, kind: kind, name: o["name"] as? String ?? "", rssi: o["rssi"] as? Int ?? -100, s)
    }

    /// Reads the record and drops anything older than KEEP_S (60 days) (files are rewritten when they shrink).
    private func loadRecord() {
        let now = Date().timeIntervalSince1970, from = now - Self.KEEP_S
        book = FollowBook(gapS: Self.GAP_S); stopsSeen = []; visits = []; maxStopId = 0
        for o in lines("stops.jsonl") {
            guard let id = o["id"] as? Int, let at = o["at"] as? Double else { continue }
            let loc = (o["lat"] as? Double).flatMap { la in (o["lon"] as? Double).map { CLLocation(latitude: la, longitude: $0) } }
            maxStopId = max(maxStopId, id)
            stopsSeen.append(FollowStop(id: id, at: at, loc: loc, set: Set(o["set"] as? [String] ?? [])))
        }
        for o in lines("visits.jsonl") {
            if let st = o["stop"] as? Int, let s = o["s"] as? Double, let e = o["e"] as? Double { visits.append(FollowVisit(stop: st, start: s, end: e)) }
        }
        lines("spans.jsonl").forEach(loadSpan)
        if let d = try? Data(contentsOf: url("open.json")), var o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
            (o["spans"] as? [[String: Any]] ?? []).forEach(loadSpan)
            // the visit that was open when the app closed is over: file it once, and drop it from
            // open.json so the next load (start() loads again) doesn't count it twice
            if let v = o["visit"] as? [String: Any], let st = v["stop"] as? Int, let s = v["s"] as? Double, let e = v["e"] as? Double {
                visits.append(FollowVisit(stop: st, start: s, end: e))
                append("visits.jsonl", ["stop": st, "s": s, "e": e])
                o["visit"] = nil
                if let d2 = try? JSONSerialization.data(withJSONObject: o) { try? d2.write(to: url("open.json"), options: .atomic) }
            }
        }
        // KEEP_S: prune in memory, then rewrite the files that held older rows
        book.prune(from)
        visits.removeAll { $0.end < from }
        if lines("spans.jsonl").contains(where: { ($0["e"] as? Double ?? now) < from }) {
            var rows: [[String: Any]] = []
            for (mac, e) in book.entries { for s in e.spans.dropLast() { rows.append(spanJson(mac, e.kind, e.name, e.rssi, s)) } }
            rewrite("spans.jsonl", rows)                // the last span of each lives in open.json
        }
        if lines("visits.jsonl").contains(where: { ($0["e"] as? Double ?? now) < from }) {
            rewrite("visits.jsonl", visits.map { ["stop": $0.stop, "s": $0.start, "e": $0.end] })
        }
        history = book.evaluate(now: now, preset, day: Self.dayOf).sorted { $0.totalS > $1.totalS }
    }

    private func rewrite(_ file: String, _ rows: [[String: Any]]) {
        let d = rows.compactMap { try? JSONSerialization.data(withJSONObject: $0) }.reduce(Data()) { $0 + $1 + Data([10]) }
        try? d.write(to: url(file), options: .atomic)
    }

    /// Deletes the whole record.
    func clearRecord() {
        if running && persist { stop() }
        for f in (try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? [] { try? FileManager.default.removeItem(at: f) }
        book = FollowBook(gapS: Self.GAP_S); stopsSeen = []; visits = []; maxStopId = 0
        tracks = []; history = []; stopCount = 0
    }

    // Worded as a lead, not a verdict (CLAUDE.md rules).
    private func warn(_ t: FollowTrack) {
        UINotificationFeedbackGenerator().notificationOccurred(.warning)
        let c = UNMutableNotificationContent()
        if Discreet.shared.enabled {
            // discreet mode: the lock screen shows a weather alert, not "a tracker is following you"
            // worded as the disguise picked in Display (2026-12-06: Notes, Calculator or Weather)
            (c.title, c.body) = Discreet.shared.disguise.alert
        } else {
            c.title = "An unknown tracker may be following you"
            c.body = "\(t.name) has been with you at \(t.stops) places over \(Int(t.timeWithS / 60)) min. Open Iris to find it."
        }
        c.sound = .default
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "follow-\(t.mac)", content: c, trigger: nil))
    }

    private func jaccard(_ a: Set<String>, _ b: Set<String>) -> Double {
        let u = a.union(b).count; return u == 0 ? 0 : Double(a.intersection(b).count) / Double(u)
    }
}

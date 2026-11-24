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

struct FollowPreset: Equatable {
    let name: String
    let stopDwellS: Double, stopRadiusM: Double, windowS: Double
    let awayTimeS: Double, awayStops: Int        // warning
    let tagTimeS: Double, tagStops: Int          // note
    static let normal = FollowPreset(name: "Normal", stopDwellS: 180, stopRadiusM: 100, windowS: 3 * 3600,
                                     awayTimeS: 30 * 60, awayStops: 3, tagTimeS: 60 * 60, tagStops: 4)
    static let demo = FollowPreset(name: "Demo", stopDwellS: 20, stopRadiusM: 15, windowS: 600,
                                   awayTimeS: 120, awayStops: 3, tagTimeS: 120, tagStops: 3)
}

enum FollowLevel: Int, Comparable { case none, note, warning
    static func < (a: Self, b: Self) -> Bool { a.rawValue < b.rawValue } }

struct FollowTrack: Identifiable {
    let mac: String; let kind: String; var name: String
    var hits: [(t: Double, stop: Int?)] = []     // one per SEEN batch it was in
    var rssi = -100
    var id: String { mac }
    // filled by FollowCheck.evaluate()
    var timeWithS: Double = 0; var stops = 0; var level = FollowLevel.none
    var lastSeen: Double { hits.last?.t ?? 0 }
}

@Observable
final class FollowCheck: NSObject, CLLocationManagerDelegate {
    static let shared = FollowCheck()
    static let GAP_S = 60.0                       // sightings closer than this count as continuous

    var running = false
    var preset = FollowPreset.normal
    var tracks: [FollowTrack] = []                // sorted: warnings, then most time with you
    var stopCount = 0                             // stops made during this check
    var atStop: Int?                              // current stop id, nil while moving
    var lastFix: CLLocation?
    var locationDenied = false

    @ObservationIgnored private let lm = CLLocationManager()
    @ObservationIgnored private var anchor: CLLocation?          // where the current dwell started
    @ObservationIgnored private var anchorSet = Set<String>()    // PLACE set at that moment (indoors)
    @ObservationIgnored private var anchorAt = 0.0
    @ObservationIgnored private var stopsSeen: [(loc: CLLocation?, set: Set<String>, id: Int)] = []
    @ObservationIgnored private var place = Set<String>()        // latest PLACE set
    @ObservationIgnored private var pending: [(mac: String, kind: String, rssi: Int, name: String)] = []
    @ObservationIgnored private var warned = Set<String>()       // notified already this check

    override init() {
        super.init()
        lm.delegate = self
        lm.desiredAccuracy = kCLLocationAccuracyBest
    }

    func start(_ p: FollowPreset) {
        preset = p; running = true
        tracks = []; stopCount = 0; atStop = nil; anchor = nil; anchorSet = []; stopsSeen = []; warned = []
        lm.requestWhenInUseAuthorization()
        lm.startUpdatingLocation()
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }

    func stop() { running = false; lm.stopUpdatingLocation() }

    func locationManager(_ m: CLLocationManager, didUpdateLocations locs: [CLLocation]) { lastFix = locs.last }
    func locationManagerDidChangeAuthorization(_ m: CLLocationManager) {
        locationDenied = m.authorizationStatus == .denied || m.authorizationStatus == .restricted
    }

    // ---- lines from the board (State.swift) ----
    func onSeen(mac: String, kind: String, rssi: Int, name: String) { if running { pending.append((mac, kind, rssi, name)) } }
    func onPlace(_ bssids: [String]) { place = Set(bssids) }

    /// Once per board report (STATUS after a batch): update the stop, log sightings, apply the rule.
    func onBatch() {
        guard running else { pending.removeAll(); return }
        let now = Date().timeIntervalSince1970
        updateStop(now)
        for s in pending where !KnownDevices.shared.list.contains(where: { $0.key == KnownDevices.key(s.mac, "B") }) {
            if let i = tracks.firstIndex(where: { $0.mac == s.mac }) {
                tracks[i].hits.append((now, atStop)); tracks[i].rssi = s.rssi; tracks[i].name = s.name
            } else {
                var t = FollowTrack(mac: s.mac, kind: s.kind, name: s.name); t.hits = [(now, atStop)]; t.rssi = s.rssi
                tracks.append(t)
            }
        }
        pending.removeAll()
        evaluate(now)
    }

    // A stop starts once the user has stayed within stopRadiusM for stopDwellS: by GPS when the
    // fix is good (accuracy <= 50 m), else by the board's PLACE set (Jaccard >= 0.3 = same place).
    private func updateStop(_ now: Double) {
        let fix = lastFix.flatMap { $0.horizontalAccuracy >= 0 && $0.horizontalAccuracy <= 50 && now - $0.timestamp.timeIntervalSince1970 < 30 ? $0 : nil }
        let stayed: Bool
        if let fix, let a = anchor { stayed = fix.distance(from: a) <= preset.stopRadiusM }
        else if fix == nil, !place.isEmpty, !anchorSet.isEmpty { stayed = jaccard(place, anchorSet) >= 0.3 }
        else { stayed = false }
        if !stayed {                                    // moved (or first sample): new dwell candidate
            anchor = fix; anchorSet = place; anchorAt = now; atStop = nil
            return
        }
        guard atStop == nil, now - anchorAt >= preset.stopDwellS else { return }
        // a new stop, or back at one we already made
        let again = stopsSeen.first { s in
            if let a = anchor, let l = s.loc { return a.distance(from: l) <= preset.stopRadiusM }
            return !s.set.isEmpty && jaccard(anchorSet, s.set) >= 0.3
        }
        if let again { atStop = again.id } else {
            stopCount += 1; atStop = stopCount
            stopsSeen.append((anchor, anchorSet, stopCount))
        }
    }

    private func evaluate(_ now: Double) {
        let from = now - preset.windowS
        for i in tracks.indices {
            tracks[i].hits.removeAll { $0.t < from }
            let h = tracks[i].hits
            var time = 0.0
            for (a, b) in zip(h, h.dropFirst()) where b.t - a.t <= Self.GAP_S { time += b.t - a.t }
            tracks[i].timeWithS = time
            tracks[i].stops = Set(h.compactMap(\.stop)).count
            let away = tracks[i].kind == "away"
            let (needT, needS) = away ? (preset.awayTimeS, preset.awayStops) : (preset.tagTimeS, preset.tagStops)
            tracks[i].level = time >= needT && tracks[i].stops >= needS ? (away ? .warning : .note) : .none
            if tracks[i].level == .warning && !warned.contains(tracks[i].mac) { warned.insert(tracks[i].mac); warn(tracks[i]) }
        }
        tracks.removeAll { $0.hits.isEmpty }
        tracks.sort { $0.level != $1.level ? $0.level > $1.level : $0.timeWithS > $1.timeWithS }
    }

    // Worded as a lead, not a verdict (CLAUDE.md rules).
    private func warn(_ t: FollowTrack) {
        UINotificationFeedbackGenerator().notificationOccurred(.warning)
        let c = UNMutableNotificationContent()
        if Discreet.shared.enabled {
            // discreet mode: the lock screen shows a weather alert, not "a tracker is following you"
            c.title = "Weather alert"
            c.body = "Conditions are changing near you. Open the app for details."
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

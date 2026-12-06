import Foundation
import Observation
import UserNotifications

// A sweep (Draft 3, 2026-12-01; docs/design/draft3-2026-12-02/IMPLEMENTATION.md): the user taps the
// flower's Start, the companion listens for SWEEP_S seconds, the flower fills, then shows the result
// and the devices found in this room. Before Draft 3 the app showed whatever the board heard,
// continuously; "Always on" in Sweep settings keeps that behaviour (a rolling sweep that never ends).
// What counts as a lead is unchanged: the board's weights, the user's own devices (Known.swift) left
// out. Port of app/…/Sweep.kt.

@Observable
final class Prefs {
    static let shared = Prefs()
    @ObservationIgnored private let d = UserDefaults.standard
    @ObservationIgnored var send: (String) -> Void = { _ in }

    // Sweep settings
    var alwaysOn: Bool { didSet { save("alwaysOn", alwaysOn) } }            // Sweep mode: On demand (false) / Always on
    var thermal: Bool { didSet { save("thermal", thermal) } }              // run the heat detector on the companion's frames
    var haptics: Bool { didSet { save("haptics", haptics); send("HAPTIC,\(haptics ? 1 : 0)") } }   // the companion's motors
    var quiet: Bool { didSet { save("quiet", quiet); send("SOUND,\(quiet ? 0 : 1)") } }            // Quiet mode: no companion sound, silent notifications
    // Notifications
    var notify: Bool { didSet { save("notify", notify) } }
    var notifySweep: Bool { didSet { save("notifySweep", notifySweep) } }          // sweep finished
    var notifySeenAgain: Bool { didSet { save("notifySeenAgain", notifySeenAgain) } }  // a device marked as a threat shows up again

    private init() {
        func get(_ k: String, _ def: Bool) -> Bool { UserDefaults.standard.object(forKey: "pref_" + k) == nil ? def : UserDefaults.standard.bool(forKey: "pref_" + k) }
        alwaysOn = get("alwaysOn", false); thermal = get("thermal", true)
        haptics = get("haptics", true); quiet = get("quiet", false)
        notify = get("notify", true); notifySweep = get("notifySweep", true); notifySeenAgain = get("notifySeenAgain", true)
    }

    private func save(_ k: String, _ v: Bool) { d.set(v, forKey: "pref_" + k) }

    /// The companion's own settings, sent when it connects (it forgets nothing it saved, but a
    /// different phone may have changed them).
    func applyToBoard() { send("HAPTIC,\(haptics ? 1 : 0)"); if quiet { send("SOUND,0") } }
}

@Observable
final class SweepRun {
    static let shared = SweepRun()
    static let SWEEP_S = 90                         // UNCALIBRATED: Block A heard idle cameras only in their first minute

    enum Phase { case idle, scanning, done }
    struct Toast: Equatable { let text: String; let threat: Bool; let entry: Entry? }
    struct Last { let at: Int64; let found: [Cand] }

    var phase = Phase.idle
    var progress: Double = 0
    var found: [Cand] = []                          // this sweep: leads, highest weight first
    var doneAt: Int64 = 0
    var last: Last?                                 // the previous finished sweep ("Your last sweep")
    var toast: Toast?
    // Sweep hand-over (2026-12-05, Phygital.ino sweepUntil; same as Sweep.kt): the board's tracker
    // scan crashes its Bluetooth controller while a phone is linked, so for an on-demand sweep the
    // app sends SWEEP,<s>, the board drops the link, scans alone and comes back. `handoff` is true
    // from the request until the board is back (or gave up): the app keeps showing "connected"
    // (PhygitalApp.onState) and the user only sees the sweep running.
    var handoff = false
    var lost = false                                 // the board didn't come back after a sweep
    static let BACK_S = 30                           // how long after the sweep to wait for it
    @ObservationIgnored private var timer: Timer?    // progress runs on its own: no STATUS lines while dropped
    @ObservationIgnored private var boardDoneAt: Int64 = 0
    @ObservationIgnored private var startedAt: Int64 = 0
    @ObservationIgnored private var dismissed = Set<String>()
    @ObservationIgnored private var seen: [String: Int64] = [:]   // always on: when each lead was last heard
    @ObservationIgnored private var warned = Set<String>()

    private init() {
        // the last sweep survives a restart, so Sweep can show "Your last sweep"
        if let t = UserDefaults.standard.string(forKey: "lastSweep"), let o = try? JSONSerialization.jsonObject(with: Data(t.utf8)) as? [String: Any],
           let at = (o["at"] as? NSNumber)?.int64Value, let a = o["found"] as? [[String: Any]] {
            last = Last(at: at, found: a.compactMap { j in
                guard let mac = j["mac"] as? String, let r = (j["radio"] as? String)?.first else { return nil }
                return Cand(mac: mac, radio: r, rssi: (j["rssi"] as? Int) ?? -100, weight: (j["weight"] as? Int) ?? 0, age: 0, name: (j["name"] as? String) ?? "")
            })
        }
    }

    func start() {
        startedAt = nowMs()
        found = []; dismissed.removeAll(); seen.removeAll(); progress = 0
        phase = .scanning
        EvidenceLog.shared.startSweep()            // the Log's sessions are sweeps now (was: every connection)
        lost = false; boardDoneAt = 0
        if !Prefs.shared.alwaysOn {
            handoff = true
            Prefs.shared.send("SWEEP,\(Self.SWEEP_S)")   // over the bridge the board scans without dropping anything
            timer?.invalidate()
            timer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in self?.advance() }
        }
    }

    /// The link came back (PhygitalApp.onState): the hand-over is over; the next DEV batch ends the sweep.
    func onLinkBack() { handoff = false }

    /// The link gave up for real (3 failed tries): end the hand-over and say so.
    func onLinkLost() { if handoff { handoff = false; lost = true; finish() } }

    /// SWEEP,DONE from the board (State.swift): it has finished scanning and is talking to us again.
    func onBoardDone() { if phase == .scanning { boardDoneAt = nowMs(); handoff = false } }

    /// The link dropped or the user left: a sweep in progress ends with what it heard.
    func stop() { if phase == .scanning && !handoff { finish() } }

    /// Every DEV batch (5 s) from State.swift.
    func onBatch(_ cands: [Cand]) {
        guard phase == .scanning else { return }
        let now = nowMs()
        let leads = cands.filter { $0.weight >= EvidenceLog.SUSPECT && !KnownDevices.shared.isKnown($0) && !dismissed.contains($0.mac + String($0.radio)) }
        var keys: [String] = [], byKey: [String: Cand] = [:]
        func put(_ c: Cand) { let k = c.mac + String(c.radio); if byKey[k] == nil { keys.append(k) }; byKey[k] = c }
        found.forEach(put)
        for c in leads { put(c); seen[c.mac + String(c.radio)] = now; seenAgain(c) }
        // always on: a rolling list of what was heard in the last 2 minutes
        if Prefs.shared.alwaysOn { keys.removeAll { (seen[$0] ?? 0) < now - 120_000 } }
        found = keys.compactMap { byKey[$0] }.sorted { $0.weight != $1.weight ? $0.weight > $1.weight : $0.rssi > $1.rssi }
        // the first batch after the board is back carries what it heard alone (trackers stay listed
        // 60 s on the board, TAG_TIMEOUT), so the sweep can end with it
        if !handoff && !Prefs.shared.alwaysOn && now - startedAt >= Int64(Self.SWEEP_S) * 1000 { finish() }
    }

    /// Every STATUS line (1 s).
    func tick() {
        guard phase == .scanning else { return }
        if Prefs.shared.alwaysOn { progress = 1; return }
        advance()
    }

    private func advance() {
        guard phase == .scanning, !Prefs.shared.alwaysOn else { return }
        let p = Double(nowMs() - startedAt) / Double(Self.SWEEP_S * 1000)
        progress = min(1, max(0, p))
        guard p >= 1 else { return }
        // done listening: wait for the board to come back with its results (onBatch ends it); a room
        // with no leads sends no DEV batch, so SWEEP,DONE plus one report window ends it then
        if !handoff && boardDoneAt > 0 && nowMs() - boardDoneAt >= 6000 { finish() }
        else if p * Double(Self.SWEEP_S) >= Double(Self.SWEEP_S + Self.BACK_S) { if handoff { onLinkLost() } else { finish() } }
    }

    private func finish() {
        guard phase == .scanning else { return }
        timer?.invalidate(); timer = nil
        phase = .done; doneAt = nowMs(); progress = 1
        let l = Last(at: doneAt, found: found)
        last = l
        let a: [[String: Any]] = l.found.map { ["mac": $0.mac, "radio": String($0.radio), "rssi": $0.rssi, "weight": $0.weight, "name": $0.name] }
        if let d = try? JSONSerialization.data(withJSONObject: ["at": l.at, "found": a] as [String: Any]) {
            UserDefaults.standard.set(String(decoding: d, as: UTF8.self), forKey: "lastSweep")
        }
        if Prefs.shared.notifySweep {
            notify("Sweep finished", l.found.isEmpty ? "Nothing to look at in this room."
                   : "\(l.found.count) device\(l.found.count == 1 ? "" : "s") to look at. Open Iris to see them.")
        }
    }

    /// Swipe to dismiss: off this sweep's list, and on the Log as dismissed by the user.
    func dismiss(_ c: Cand) {
        dismissed.insert(c.mac + String(c.radio))
        found.removeAll { $0.mac == c.mac && $0.radio == c.radio }
        let e = EvidenceLog.shared.markFound(mac: c.mac, radio: c.radio, name: c.name, weight: c.weight, rssi: c.rssi,
                                             room: AppState.shared.room, how: "dismissed")
        toast = Toast(text: "Dismissed signal · saved to your Log", threat: false, entry: e)
    }

    /// "Mark as threat" from Locate.
    func markThreat(_ c: Cand, rssi: Int) {
        let e = EvidenceLog.shared.markFound(mac: c.mac, radio: c.radio, name: c.name, weight: c.weight, rssi: rssi,
                                             room: AppState.shared.room, how: "threat")
        toast = Toast(text: "Located threat · saved to your Log", threat: true, entry: e)
    }

    /// A device the user marked as a threat earlier is heard again (Notifications: Device seen again).
    private func seenAgain(_ c: Cand) {
        guard Prefs.shared.notifySeenAgain, warned.insert(c.mac).inserted else { return }
        if !EvidenceLog.shared.entries.contains(where: { $0.mac.caseInsensitiveCompare(c.mac) == .orderedSame && $0.found == "threat" }) {
            warned.remove(c.mac); return
        }
        notify("A device you flagged is near you", "\(c.name) · \(signalWord(c.rssi)). Open Iris to find it.")
    }

    /// Worded as a lead; in discreet mode it reads like the decoy's weather. Quiet mode: no sound
    /// (iOS lets an app drop the sound but not ask for vibration alone; the phone's own silent
    /// switch decides that).
    func notify(_ title: String, _ body: String) {
        guard Prefs.shared.notify else { return }
        let discreet = Discreet.shared.enabled
        let c = UNMutableNotificationContent()
        let (qt, qb) = Discreet.shared.disguise.quiet      // worded as the disguise (2026-12-06)
        c.title = discreet ? qt : title
        c.body = discreet ? qb : body
        c.sound = Prefs.shared.quiet ? nil : .default
        let id = "sweep-\(abs((title + body).hashValue))"
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: id, content: c, trigger: nil))
    }
}

/// Sweep's notifications also show while Iris is open (a sweep usually ends with the app in front;
/// iOS hides an app's own notifications then unless it asks). Only "sweep-" ones: the follow check's
/// stay as they were.
final class SweepNotifier: NSObject, UNUserNotificationCenterDelegate {
    static let shared = SweepNotifier()
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent n: UNNotification,
                                withCompletionHandler done: @escaping (UNNotificationPresentationOptions) -> Void) {
        done(n.request.identifier.hasPrefix("sweep-") ? [.banner, .list, .sound] : [])
    }
}

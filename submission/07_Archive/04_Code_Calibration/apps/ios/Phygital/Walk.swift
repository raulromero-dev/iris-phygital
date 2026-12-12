import Foundation
import Observation

// Room-map walk (docs/MAP.md). Port of app/…/Walk.kt: same constants, same rules,
// same words. The user stands at a spot, turns once, and the app keeps the strongest
// reading of the turn per device; spots are shaded on a sketch of the room. The phone
// helps in two ways:
//  - steps (accelerometer) and walking direction (device motion) move a "you" dot
//    between spots, so the user doesn't have to tap every spot. Step counting drifts
//    (~10% of the distance walked), so the dot carries an error circle and a tap on
//    the sketch always wins;
//  - device motion measures each turn (haptic tick every 90°, done at 360°) and the
//    heading of the strongest reading gives a bearing arrow at that spot.
// Pure logic and state live here; sensors in Motion.swift, UI in MapScreen.swift.
// Nothing here changes what counts as a suspect: it only places and words leads.
// Everything runs on the main thread (CoreMotion and the link both deliver there).

// ---- display values (docs/MAP.md). Approved by Aaron as starting values: ----
let SAME_DB = 6          // strongest − weakest spot below this: "about the same" (2026-11-15)
let EDGE_M: Float = 0.8  // strongest spot this close to a wall: "by the wall" (2026-11-15)
let FAR_M: Double = 2.5  // estimated distance at the strongest spot above this: "weak there too" (2026-11-15)
let REACH_M: Float = 1.5 // shade only this close to a measured spot
// ---- walk constants: PROPOSALS (2026-11-16), UNCALIBRATED, display/guidance only ----
let TURN_DEG: Float = 360         // a turn is complete after this much rotation
let TURN_MIN_MS: Int64 = 6000     // ...and at least this long: LOC is smoothed over ~1 s (config.h LOC_TAU)
let TURN_TIMED_MS: Int64 = 8000   // phones without a rotation sensor: a timed turn
let TURN_MAX_MS: Int64 = 25000    // give up and keep what we have
let TOO_FAST_DEG_S: Float = 70    // faster than this, the 1 s smoothing can't keep up: "slower"
let ARROW_MIN_DB = 5              // show a bearing arrow only if the turn changed the reading this much
let ARROW_MIN_TURN: Float = 300   // ...and the turn went nearly all the way round
let LOC_LAG_MS: Int64 = 1000      // LOC lags the true direction by about its time constant (τ = 1 s)
let ERR_FIX_M: Float = 0.3        // error circle right after a tap
let ERR_PER_M: Float = 0.15       // error added per metre walked by step counting (proposal; measure)
// ---- guided walk (2026-11-20): start in the middle, turn, follow the arrow ~1.5 m at a
// time while it gets warmer, hand off to Find once it is strong. Display/guidance only. ----
let CLOSE_DBM = -50               // best spot at or above this: probably within ~1 m. Approved by Aaron 2026-11-20 as a starting value
let RISE_DB = 3                   // a spot is "weaker" only if it is this far below the best so far
let GUIDE_STEP_M: Float = 1.5     // how far to walk between turns
let AHEAD_DEG: Float = 20         // within this of the arrow: "straight ahead"

private let P0: [Character: Int] = ["W": -45, "B": -55]   // FUSION.md §4.1, dBm at 1 m

struct Reading { let t: Int64; let fused: Int; let yaw: Float }
struct YawSample { let t: Int64; let yaw: Float }

struct WalkSpot {
    let n: Int
    let x: Float, y: Float                 // metres: x to the right, y down; y = 0 is the far wall
    let estX: Float?, estY: Float?         // where step counting put us before any tap (nil = placed by tap)
    let target: String                     // locator target while measuring: its readings are fine
    let readings: [Reading]                // LOC fused for the target, with the phone heading at arrival
    let coarse: [String: [Int]]            // DEV values heard during the turn, per address
    let track: [YawSample]                 // phone heading during the turn
    let turned: Float                      // degrees turned (0 without a rotation sensor)
    let t0: Int64, t1: Int64

    func value(_ mac: String) -> SpotValue? {
        if target.caseInsensitiveCompare(mac) == .orderedSame, let m = readings.map(\.fused).max() { return SpotValue(v: m, fine: true) }
        let c = coarse.first { $0.key.caseInsensitiveCompare(mac) == .orderedSame }?.value
        return c?.max().map { SpotValue(v: $0, fine: false) }
    }

    /// Change of the reading over the turn, from 1-second means (noise holding still was ~3 dB in the studio).
    func contrast() -> Int? {
        if readings.count < 6 { return nil }
        let bins = Dictionary(grouping: readings) { ($0.t - t0) / 1000 }.values
            .map { b in Double(b.map(\.fused).reduce(0, +)) / Double(b.count) }
        guard bins.count >= 3, let hi = bins.max(), let lo = bins.min() else { return nil }
        return Int(hi - lo)
    }

    /// Direction of the strongest reading, degrees clockwise from "facing the far wall".
    func bearing(_ yaw0: Float) -> Float? {
        if turned < ARROW_MIN_TURN || (contrast() ?? 0) < ARROW_MIN_DB { return nil }
        guard let best = readings.max(by: { $0.fused < $1.fused }) else { return nil }
        // the smoothed reading peaks about LOC_LAG_MS after the board faced the source
        guard let then = track.min(by: { abs($0.t - (best.t - LOC_LAG_MS)) < abs($1.t - (best.t - LOC_LAG_MS)) }) else { return nil }
        return norm180(then.yaw - yaw0)
    }
}

struct SpotValue { let v: Int; let fine: Bool }
struct Pos { let x: Float; let y: Float; let err: Float; var estX: Float? = nil; var estY: Float? = nil }
struct Capture { let target: String; let t0: Int64; var turned: Float; var tooFast: Bool; var readings: Int }

struct Verdict {
    let head: String, body: String
    var hot = false, rough = false
    var best: WalkSpot? = nil, max: Int? = nil, spread: Int? = nil
    var points: [(WalkSpot, SpotValue)] = []     // what the shading uses
}

/// What to do next in the guided walk. `at` is the spot whose arrow to follow (nil: no arrow), `close` hands off to Find.
struct Guide { let head: String, body: String; var at: WalkSpot? = nil; var bearing: Float? = nil; var close = false }

func norm180(_ d: Float) -> Float { var x = (d + 540).truncatingRemainder(dividingBy: 360); if x < 0 { x += 360 }; return x - 180 }

@Observable
final class Walk {
    static let shared = Walk()

    var roomW: Float = 4.5
    var roomH: Float = 3.5
    var stepLen: Float = 0.7               // metres per step (proposal; walk a known wall to check)
    var started = false
    var you: Pos?
    var heading: Float?                    // degrees relative to "facing the far wall"
    var spots: [WalkSpot] = []
    var capture: Capture?
    var hasRotation = false
    var steps = 0
    var yaw0: Float = 0
    // LiDAR prototype (iOS only, 2026-11-22, RoomScan.swift): with a RoomPlan floor plan, ARKit
    // gives where the phone is and which way it faces, in the plan's own frame (metres; "up" is
    // the plan's top). Step counting and taps stand down; nothing about what counts as a lead changes.
    var plan: FloorPlan?
    var arMode: Bool { plan != nil }
    @ObservationIgnored var onQuarter: (() -> Void)?     // haptic tick every 90° of a turn (Controller)

    @ObservationIgnored private var yaw: Float = 0
    @ObservationIgnored private var yawOk = false
    @ObservationIgnored private var walked: Float = 0    // metres since the last tap
    @ObservationIgnored private var capYaw0: Float = 0
    @ObservationIgnored private var capMaxDev: Float = 0
    @ObservationIgnored private var quarters = 0
    @ObservationIgnored private var track: [YawSample] = []
    @ObservationIgnored private var readings: [Reading] = []
    @ObservationIgnored private var coarse: [String: [Int]] = [:]

    // ---------------------------------------------------------------- sensors
    func onYaw(_ y: Float, _ t: Int64) {
        yaw = y; yawOk = true
        if started || arMode {          // with the floor plan the heading is meaningful before the start
            let h = norm180(y - yaw0)
            if heading == nil || abs(norm180(h - heading!)) > 2 { heading = h }   // throttle redraws
        }
        guard var cap = capture else { return }
        track.append(YawSample(t: t, yaw: y))
        capMaxDev = max(capMaxDev, abs(y - capYaw0))   // unwrapped yaw: back-and-forth doesn't add up
        let recent = track.filter { t - $0.t <= 1000 }
        let tooFast = recent.count >= 2 && abs(recent.last!.yaw - recent.first!.yaw) /
            max(0.2, Float(recent.last!.t - recent.first!.t) / 1000) > TOO_FAST_DEG_S
        let q = Int(capMaxDev / 90)
        if q > quarters && q <= 4 { quarters = q; onQuarter?() }
        if abs(capMaxDev - cap.turned) >= 5 || tooFast != cap.tooFast {
            cap.turned = capMaxDev; cap.tooFast = tooFast; capture = cap
        }
    }

    func onStep() {
        steps += 1
        if arMode { return }                                      // ARKit places "you"
        if !started || capture != nil || !yawOk { return }    // turning in place isn't walking
        guard let p = you else { return }
        let h = Double(norm180(yaw - yaw0)) * .pi / 180
        let nx = min(roomW, max(0, p.x + stepLen * Float(sin(h))))
        let ny = min(roomH, max(0, p.y - stepLen * Float(cos(h))))
        walked += stepLen
        you = Pos(x: nx, y: ny, err: ERR_FIX_M + ERR_PER_M * walked, estX: nx, estY: ny)
    }

    // ---------------------------------------------------------------- board lines
    func onLoc(_ t: Int64, _ loc: Loc) {
        guard let cap = capture, let f = loc.fused, loc.mac.caseInsensitiveCompare(cap.target) == .orderedSame else { return }
        readings.append(Reading(t: t, fused: f, yaw: yaw))
        if readings.count % 4 == 0 { capture?.readings = readings.count }
    }

    func onDevBatch(_ cands: [Cand]) {
        if capture == nil { return }
        for c in cands { coarse[c.mac.uppercased(), default: []].append(c.rssi) }
    }

    // ---------------------------------------------------------------- user actions
    /// A tap on the sketch: "I'm here". Before the start it sets the starting point.
    func tapAt(_ x: Float, _ y: Float) {
        if capture != nil || arMode { return }                   // ARKit places "you"
        walked = 0
        you = Pos(x: min(roomW, max(0, x)), y: min(roomH, max(0, y)), err: ERR_FIX_M)
    }

    /// Facing the far wall (top of the sketch) now: that direction becomes "up".
    /// Without a tap the walk starts in the middle of the room.
    func start() {
        if arMode {
            // the plan's top is "up" already; ARKit's heading is measured from it
            yaw0 = 0; started = true; return
        }
        if you == nil { walked = 0; you = Pos(x: roomW / 2, y: roomH / 2, err: ERR_FIX_M) }
        yaw0 = yaw; started = true; heading = 0
    }

    /// A finished LiDAR scan: the map becomes the scanned room; spots measured on the old sketch don't fit it.
    func useAR(_ p: FloorPlan) {
        plan = p; roomW = p.w; roomH = p.h
        capture = nil; spots = []; started = false; you = nil; heading = nil; walked = 0; steps = 0
        hasRotation = true
    }

    /// Back to the sketch + step counting.
    func dropAR() {
        plan = nil; roomW = 4.5; roomH = 3.5
        capture = nil; spots = []; started = false; you = nil; heading = nil; walked = 0; steps = 0
    }

    /// ARKit position, map metres. Only moves the dot when it moved 5 cm (fewer redraws).
    func onPose(_ x: Float, _ y: Float) {
        guard arMode else { return }
        if let p = you, hypotf(p.x - x, p.y - y) < 0.05 { return }
        you = Pos(x: x, y: y, err: 0.1)
    }

    func beginCapture(_ target: String, _ now: Int64) {
        if target.trimmingCharacters(in: .whitespaces).isEmpty || target == "-" || capture != nil { return }
        track.removeAll(); readings.removeAll(); coarse.removeAll()
        capYaw0 = yaw; capMaxDev = 0; quarters = 0
        if yawOk { track.append(YawSample(t: now, yaw: yaw)) }
        capture = Capture(target: target, t0: now, turned: 0, tooFast: false, readings: 0)
    }

    /// Called ~10×/s by the screen; ends the turn when it's complete. Returns true when a spot was added.
    @discardableResult
    func tick(_ now: Int64) -> Bool {
        guard let cap = capture else { return false }
        let el = now - cap.t0
        let done = hasRotation ? (cap.turned >= TURN_DEG && el >= TURN_MIN_MS) || el >= TURN_MAX_MS : el >= TURN_TIMED_MS
        if !done { return false }
        finish(now)
        return true
    }

    /// Stop early and keep what was measured (e.g. the user stopped turning).
    func finish(_ now: Int64) {
        guard let cap = capture else { return }
        let p = you ?? Pos(x: roomW / 2, y: roomH / 2, err: 9)
        spots.append(WalkSpot(n: spots.count + 1, x: p.x, y: p.y, estX: p.estX, estY: p.estY, target: cap.target,
                              readings: readings, coarse: coarse, track: track, turned: capMaxDev, t0: cap.t0, t1: now))
        capture = nil
    }

    func cancel() { capture = nil }
    func undo() { if capture == nil && !spots.isEmpty { spots.removeLast() } }
    func clear() {
        capture = nil; spots = []; started = false
        you = nil; heading = nil; walked = 0; steps = 0
    }

    // ---------------------------------------------------------------- analysis (same rules as the web mock)
    private func wallOf(_ x: Float, _ y: Float) -> (String, Float) {
        [("far wall", y), ("near wall", roomH - y), ("left wall", x), ("right wall", roomW - x)].min { $0.1 < $1.1 }!
    }

    func analyse(_ list: [WalkSpot], _ mac: String, _ radio: Character) -> Verdict {
        let heard = list.compactMap { s in s.value(mac).map { (s, $0) } }
        if list.count < 3 {
            let k = 3 - list.count
            return Verdict(head: "keep going", body: "Mark \(k) more spot\(k == 1 ? "" : "s"), far apart.", rough: true, points: heard)
        }
        if heard.isEmpty { return Verdict(head: "not heard here", body: "Not heard at any spot yet.") }
        // Only fine (LOC) readings name a place: coarse DEV values scatter too much (MAP.md).
        let fine = heard.filter { $0.1.fine }
        if fine.count < 3 {
            let k = 3 - fine.count
            return Verdict(head: "rough so far",
                           body: "Only rough readings for this one. Iris is following it now: measure \(k) more spot\(k == 1 ? "" : "s").",
                           rough: true, max: heard.map(\.1.v).max(), points: heard)
        }
        let mx = fine.map(\.1.v).max()!
        let mn = fine.map(\.1.v).min()!
        let best = fine.first { $0.1.v == mx }!.0
        let spread = mx - mn
        if spread < SAME_DB {
            return Verdict(head: "about the same",
                           body: "About the same everywhere you stood. Try a side of the room you haven't been to.",
                           max: mx, spread: spread, points: fine)
        }
        let est = pow(10.0, Double(P0[radio == "B" ? "B" : "W"]! - mx) / 25.0)
        let (wall, d) = wallOf(best.x, best.y)
        if d < EDGE_M && est > FAR_M {
            return Verdict(head: "maybe not in this room",
                           body: "Strongest by the \(wall), but weak there too. It may be on the other side of that wall.",
                           best: best, max: mx, spread: spread, points: fine)
        }
        var place = d < 1.0 ? "spot \(best.n), by the \(wall)" : "spot \(best.n)"
        // with a scanned plan, name the nearest piece of furniture (wording only)
        if let near = plan?.objects.min(by: { hypotf($0.cx - best.x, $0.cy - best.y) < hypotf($1.cx - best.x, $1.cy - best.y) }),
           hypotf(near.cx - best.x, near.cy - best.y) < 1.2 {
            place += ", near the \(near.label)"
        }
        var body = "Strongest at \(place)."
        if best.bearing(yaw0) != nil { body += " The arrow shows which way it was strongest there." }
        if radio == "B" { body += " Trackers are small: check bags, pockets, and under and behind furniture there." }
        body += " A place to look, not proof. Use Find for the last metre."
        return Verdict(head: "look near spot \(best.n)", body: body, hot: true, best: best, max: mx, spread: spread, points: fine)
    }

    // ---------------------------------------------------------------- guided walk
    /// Next step: follow the arrow while it gets warmer, go back if it got weaker, Find once it's strong.
    /// Uses only the fine (LOC) readings of the selected target, like `analyse`.
    func guide(_ list: [WalkSpot], _ mac: String) -> Guide {
        let mine = list.filter { $0.target.caseInsensitiveCompare(mac) == .orderedSame && !$0.readings.isEmpty }
        if mine.isEmpty { return Guide(head: "Measure here first", body: "From near the middle, one turn shows which way it's stronger.") }
        func top(_ s: WalkSpot) -> Int { s.readings.map(\.fused).max()! }
        let best = mine.max { top($0) < top($1) }!
        let bestV = top(best)
        if bestV >= CLOSE_DBM {
            return Guide(head: "Close to spot \(best.n)", body: "Strong there: probably within about a metre. Use Find for the last metre.",
                         at: best, close: true)
        }
        let last = mine.last!
        // the latest spot is as good as the best (within noise): carry on from here; else go back
        let here = last.n == best.n || top(last) > bestV - RISE_DB
        let at = here ? last : best
        let b = at.bearing(yaw0)
        let step = f1(GUIDE_STEP_M)
        switch (here, b) {
        case (false, .some(let b)):
            return Guide(head: "Weaker here: go back to spot \(best.n)", body: "Then walk about \(step) m along its arrow and measure again.", at: at, bearing: b)
        case (false, .none):
            return Guide(head: "Weaker here: go back to spot \(best.n)", body: "Then try about \(step) m in a direction you haven't tried.", at: at)
        case (true, .some(let b)):
            return Guide(head: "Follow the arrow", body: "Walk about \(step) m that way, then measure again.", at: at, bearing: b)
        case (true, .none):
            return Guide(head: "No clear direction here", body: "Try about \(step) m toward a side you haven't tried, then measure. Turn slowly.", at: at)
        }
    }

    // ---------------------------------------------------------------- log for the laptop
    // Saved on the phone only (Documents/walks, visible in the Files app). It holds other
    // people's addresses (coarse DEV values), so don't commit raw files. Same JSON as Android.
    func toJson() -> String {
        var arr: [[String: Any]] = []
        for s in spots {
            var j: [String: Any] = ["n": s.n, "x": Double(s.x), "y": Double(s.y), "target": s.target,
                                    "turned": Double(s.turned), "t0": s.t0, "t1": s.t1]
            if let v = s.estX { j["est_x"] = Double(v) }
            if let v = s.estY { j["est_y"] = Double(v) }
            if let c = s.contrast() { j["contrast_db"] = c }
            if let b = s.bearing(yaw0) { j["bearing"] = Double(b) }
            j["readings"] = s.readings.map { [$0.t - s.t0, $0.fused, Double($0.yaw)] as [Any] }
            j["track"] = s.track.map { [$0.t - s.t0, Double($0.yaw)] as [Any] }
            j["coarse"] = s.coarse
            arr.append(j)
        }
        let o: [String: Any] = ["room_m": [Double(roomW), Double(roomH)], "step_m": Double(stepLen), "steps": steps,
                                "yaw0": Double(yaw0), "rotation_sensor": hasRotation, "spots": arr,
                                "ar": arMode, "plan": plan?.json ?? NSNull()]
        guard let d = try? JSONSerialization.data(withJSONObject: o, options: [.prettyPrinted, .sortedKeys]) else { return "{}" }
        return String(decoding: d, as: UTF8.self)
    }
}

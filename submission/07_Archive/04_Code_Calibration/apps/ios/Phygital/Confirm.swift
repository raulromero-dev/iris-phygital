import Foundation
import Observation
import AVFoundation

// "Confirm this camera" (2026-11-22). A camera that sees a scene change sends more data (its
// encoder spends bits on the change). The phone's torch blinks a slow rhythm toward where the
// user thinks the camera is; the board, parked on that device's channel (CONFIRM,<mac>), reports
// its traffic every second (WATCH lines); if the traffic rises and falls with the light, the
// device is looking at the scene. Receipts (ACK/BlockAck to it) count too, so a Wi-Fi 6 camera
// whose video the board can't decode still shows (CHANGELOG 2026-11-14). Port: Confirm.kt.
//
// Pattern: 6 s light off (baseline), then 6 cycles of 3 s on / 3 s off. The board samples once a
// second, so the rhythm is slow on purpose (1/6 Hz, well under its Nyquist limit).
// Verdict, per metric (bytes, frames, receipts) and lag (0-2 s: encoders and uploads lag the
// light): Pearson r between activity and light, and mean activity on / off.
//   reacts:  r >= R_MIN and on/off >= RATIO_MIN for the best metric  (UNCALIBRATED, bench guess)
//   quiet:   too little traffic to tell (camera idle, asleep, or not on that channel)
//   no reaction otherwise: NOT proof it isn't a camera (it may face elsewhere, or record to a card)

@Observable
final class ConfirmRun {
    static let shared = ConfirmRun()
    static let R_MIN = 0.5, RATIO_MIN = 1.3          // UNCALIBRATED
    static let BASE_S = 6, HALF_S = 3, CYCLES = 6

    enum Phase: Equatable { case idle, starting, running, done, failed(String) }
    enum Verdict { case reacts, noReaction, quiet }

    var phase = Phase.idle
    var mac = ""
    var name = ""
    var elapsed = 0                       // seconds into the pattern
    var lightOn = false
    var samples: [(t: Int, on: Bool, bytes: Int, frames: Int, receipts: Int)] = []
    var verdict: Verdict?
    var bestR = 0.0
    var bestRatio = 0.0
    var bestMetric = ""

    @ObservationIgnored private var timer: Timer?
    @ObservationIgnored private var startAt = Date()
    var totalS: Int { Self.BASE_S + 2 * Self.HALF_S * Self.CYCLES }

    func start(mac: String, name: String) {
        self.mac = mac; self.name = name
        samples = []; verdict = nil; elapsed = 0; phase = .starting
        Controller.shared.send("CONFIRM,\(mac)")
    }

    func cancel() { finish(analyse: false); phase = .idle }

    // ---- lines from the board (State.swift) ----
    func onConfirm(_ f: [String]) {
        guard phase == .starting || phase == .running else { return }
        switch f.count > 1 ? f[1] : "" {
        case "ON":
            phase = .running; startAt = Date(); setTorch(false)
            timer?.invalidate()
            timer = Timer.scheduledTimer(withTimeInterval: 0.25, repeats: true) { [weak self] _ in self?.tick() }
        case "NOCH": phase = .failed("The companion hasn't heard this device lately. Sweep near it first, then try again.")
        case "REFUSED": phase = .failed("Pair the companion (it's in dev mode) to use Confirm.")
        case "OFF": if phase == .running { finish(analyse: true) }
        default: break
        }
    }

    func onWatch(_ f: [String]) {
        guard phase == .running, elapsed >= 1 else { return }
        let n = f.dropFirst().map { Int($0) ?? 0 }
        guard n.count >= 12 else { return }
        // WATCH: beacon mgmt toDS fromDS noDS big ht agg ampdu_sub null qos bytes [ba_rx ack_rx ctl_tx]
        let frames = n[2] + n[3] + n[4], bytes = n[11]
        let receipts = n.count >= 14 ? n[12] + n[13] : 0
        // the line covers the last ~1 s: label it with the light state half a second ago
        let t = Int(Date().timeIntervalSince(startAt) - 0.5)
        samples.append((t, lightAt(t), bytes, frames, receipts))
    }

    // ---- the pattern ----
    private func lightAt(_ t: Int) -> Bool { t >= Self.BASE_S && ((t - Self.BASE_S) / Self.HALF_S) % 2 == 0 }

    private func tick() {
        let t = Date().timeIntervalSince(startAt)
        elapsed = Int(t)
        let on = elapsed < totalS && lightAt(elapsed)
        if on != lightOn { setTorch(on) }
        if elapsed % 8 == 0 { Controller.shared.send("CONFIRM,\(mac)") }    // keep the board parked (it releases after 20 s)
        if t >= Double(totalS) + 1.5 { finish(analyse: true) }
    }

    private func finish(analyse: Bool) {
        timer?.invalidate(); timer = nil
        setTorch(false)
        Controller.shared.send("CONFIRM,OFF")
        guard analyse, phase == .running else { return }
        analyseSamples(); phase = .done
    }

    private func analyseSamples() {
        let s = samples.filter { $0.t >= Self.BASE_S - 1 }
        bestR = 0; bestRatio = 0; bestMetric = ""
        let metrics: [(String, (Int) -> Double)] = [
            ("bytes", { Double(s[$0].bytes) }), ("frames", { Double(s[$0].frames) }), ("receipts", { Double(s[$0].receipts) })]
        var total = 0.0
        for (name, value) in metrics {
            let x = (0..<s.count).map(value)
            total += x.reduce(0, +)
            for lag in 0...2 where s.count > lag + 6 {
                // activity at second i compared with the light lag seconds earlier
                let xs = Array(x[lag...]), ys = (0..<(s.count - lag)).map { s[$0].on ? 1.0 : 0.0 }
                let r = pearson(xs, ys)
                let on = zip(xs, ys).filter { $0.1 == 1 }.map(\.0), off = zip(xs, ys).filter { $0.1 == 0 }.map(\.0)
                let mOn = on.isEmpty ? 0 : on.reduce(0, +) / Double(on.count)
                let mOff = off.isEmpty ? 0 : off.reduce(0, +) / Double(off.count)
                let ratio = mOff > 0 ? mOn / mOff : (mOn > 0 ? 9.9 : 0)
                if r > bestR { bestR = r; bestRatio = ratio; bestMetric = name }
            }
        }
        // under ~2 frames or receipts a second on average there is nothing to correlate
        let perS = total / Double(max(1, s.count))
        if perS < 2 { verdict = .quiet }
        else if bestR >= Self.R_MIN && bestRatio >= Self.RATIO_MIN { verdict = .reacts }
        else { verdict = .noReaction }
    }

    private func pearson(_ x: [Double], _ y: [Double]) -> Double {
        let n = Double(min(x.count, y.count)); guard n > 2 else { return 0 }
        let mx = x.reduce(0, +) / n, my = y.reduce(0, +) / n
        var sxy = 0.0, sxx = 0.0, syy = 0.0
        for (a, b) in zip(x, y) { sxy += (a - mx) * (b - my); sxx += (a - mx) * (a - mx); syy += (b - my) * (b - my) }
        return sxx > 0 && syy > 0 ? sxy / (sxx * syy).squareRoot() : 0
    }

    private func setTorch(_ on: Bool) {
        lightOn = on
        guard let d = AVCaptureDevice.default(for: .video), d.hasTorch else { return }   // no torch in the simulator
        try? d.lockForConfiguration()
        d.torchMode = on ? .on : .off
        d.unlockForConfiguration()
    }
}

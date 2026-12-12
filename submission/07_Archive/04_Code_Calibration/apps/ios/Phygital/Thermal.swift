import Foundation
#if canImport(onnxruntime_objc)
import onnxruntime_objc
#endif

// The HEAT detector of thermal/thermal_host.py, on the phone. Port of app/…/Thermal.kt.
// One detector to the rest of the app; inside it three methods look at the same smoothed
// frame and vote:
//   R  rule (ported line for line)
//   A  ADGFNet-Lite, MIT, adgf.onnx (copied from the Android assets at build time)
//   S  SPIRE, no license: Debug builds only, spire.onnx if present locally
// heat = 1 (lead) when one method holds a persisted spot, 2 (strong) when two or more agree.
// Same thresholds, same 1 s smoothing and time-based persistence (two thirds of the frames in 1.5 s).
// Runs on its own serial queue (Controller), never the main thread.

let W = 32
let H = 24

struct Spot { let x: Float; let y: Float; let score: Float; let delta: Float }

@inline(__always) private func idx(_ x: Int, _ y: Int) -> Int { y * W + x }
@inline(__always) private func ri(_ v: Float) -> Int { Int(v.rounded()) }   // values are ≥ 0: same as Kotlin roundToInt

// ---- helpers (thermal_host.py: blobs, ring_delta, chess_artifact, on_border, isolated)
func blobs(_ mask: [Bool]) -> [[Int]] {
    var seen = [Bool](repeating: false, count: W * H)
    var out: [[Int]] = []
    for start in 0..<(W * H) {
        if !mask[start] || seen[start] { continue }
        var stack = [start]; var pix: [Int] = []
        seen[start] = true
        while let p = stack.popLast() {
            pix.append(p)
            let y = p / W, x = p % W
            for dy in -1...1 { for dx in -1...1 {
                let yy = y + dy, xx = x + dx
                if yy >= 0 && yy < H && xx >= 0 && xx < W {
                    let q = idx(xx, yy)
                    if mask[q] && !seen[q] { seen[q] = true; stack.append(q) }
                }
            } }
        }
        out.append(pix)
    }
    return out
}

private func median(_ v: [Float]) -> Float {
    let a = v.sorted(); let n = a.count
    return n % 2 == 1 ? a[n / 2] : (a[n / 2 - 1] + a[n / 2]) / 2
}

func ringDelta(_ t: [Float], _ x: Float, _ y: Float) -> Float {
    let xi = ri(x), yi = ri(y)
    var core = -Float.infinity
    var ring: [Float] = []
    for yy in 0..<H { for xx in 0..<W {
        let d = max(abs(xx - xi), abs(yy - yi))
        if d <= 1 { core = max(core, t[idx(xx, yy)]) } else if d >= 3 && d <= 4 { ring.append(t[idx(xx, yy)]) }
    } }
    return ring.isEmpty ? 0 : core - median(ring)
}

func chessArtifact(_ t: [Float], _ x: Float, _ y: Float, maxSplit: Float = 1.5) -> Bool {
    let xi = ri(x), yi = ri(y)
    var a: Float = 0, na = 0, b: Float = 0, nb = 0
    for yy in max(0, yi - 2)..<min(H, yi + 3) { for xx in max(0, xi - 2)..<min(W, xi + 3) {
        if (yy + xx) % 2 == 1 { a += t[idx(xx, yy)]; na += 1 } else { b += t[idx(xx, yy)]; nb += 1 }
    } }
    return abs(a / Float(na) - b / Float(nb)) > maxSplit
}

func onBorder(_ x: Float, _ y: Float) -> Bool {
    let xi = ri(x), yi = ri(y)
    return xi == 0 || xi == W - 1 || yi == 0 || yi == H - 1
}

func isolated(_ t: [Float], _ x: Float, _ y: Float, minDelta: Float) -> Bool {
    let xi = ri(x), yi = ri(y)
    var best = -Float.infinity; var any = false
    for dy in [-3, 0, 3] { for dx in [-3, 0, 3] {
        if dy == 0 && dx == 0 { continue }
        let cy = yi + dy, cx = xi + dx
        if cy < 0 || cy >= H || cx < 0 || cx >= W { continue }
        var s: Float = 0; var n = 0
        for yy in max(0, cy - 1)..<min(H, cy + 2) { for xx in max(0, cx - 1)..<min(W, cx + 2) { s += t[idx(xx, yy)]; n += 1 } }
        best = max(best, s / Float(n)); any = true
    } }
    return any && t[idx(xi, yi)] - best >= minDelta
}

// 0..1 like an 8-bit infrared image: 1st percentile .. max (numpy linear percentile)
func toUnit(_ t: [Float]) -> [Float] {
    let a = t.sorted()
    let pos = 0.01 * Float(a.count - 1); let i = Int(pos); let fr = pos - Float(i)
    let lo = a[i] + (a[min(i + 1, a.count - 1)] - a[i]) * fr
    let hi = a[a.count - 1]
    let span = max(hi - lo, 0.5)
    return t.map { min(1, max(0, ($0 - lo) / span)) }
}

// ---- R: the rule
struct RuleDetector {
    var minDelta: Float = 2
    var maxSize = 12

    func detect(_ t: [Float]) -> [Spot] {
        // local background: median of the 7x7 window (edge-padded) around each pixel
        var win = [Float](repeating: 0, count: 49)
        var mask = [Bool](repeating: false, count: W * H)
        for y in 0..<H { for x in 0..<W {
            var n = 0
            for dy in -3...3 { for dx in -3...3 {
                win[n] = t[idx(min(W - 1, max(0, x + dx)), min(H - 1, max(0, y + dy)))]; n += 1
            } }
            mask[idx(x, y)] = t[idx(x, y)] - median(win) >= minDelta
        } }
        var spots: [Spot] = []
        for pix in blobs(mask) {
            if pix.count > maxSize { continue }
            let p = pix.max { t[$0] < t[$1] }!          // first maximum, like Kotlin maxBy
            let x = Float(p % W), y = Float(p / W)
            let d = ringDelta(t, x, y)
            if d >= minDelta && !onBorder(x, y) && isolated(t, x, y, minDelta: minDelta) { spots.append(Spot(x: x, y: y, score: d, delta: d)) }
        }
        return spots
    }
}

// ---- A and S: the exported models
final class OnnxDetector {
    #if canImport(onnxruntime_objc)
    private let env: ORTEnv
    private let session: ORTSession
    private let outputs: [String]

    init?(resource: String) {
        guard let path = Bundle.main.path(forResource: resource, ofType: "onnx") else { return nil }
        do {
            env = try ORTEnv(loggingLevel: .warning)
            session = try ORTSession(env: env, modelPath: path, sessionOptions: nil)
            outputs = try session.outputNames()
        } catch { return nil }
    }

    /// The outputs as flat float arrays, in the graph's output order.
    func run(_ unit: [Float]) -> [[Float]] {
        do {
            var u = unit
            let data = NSMutableData(bytes: &u, length: u.count * MemoryLayout<Float>.size)
            let input = try ORTValue(tensorData: data, elementType: .float, shape: [1, 1, NSNumber(value: H), NSNumber(value: W)])
            let r = try session.run(withInputs: ["unit": input], outputNames: Set(outputs), runOptions: nil)
            return try outputs.map { name in
                guard let v = r[name] else { return [] }
                let d = try v.tensorData() as Data
                return d.withUnsafeBytes { Array($0.bindMemory(to: Float.self)) }
            }
        } catch { return [] }
    }
    #else
    init?(resource: String) { return nil }      // built without the ONNX package: R rule only
    func run(_ unit: [Float]) -> [[Float]] { [] }
    #endif
}

func adgfSpots(_ t: [Float], _ prob: [Float], thresh: Float = 0.5) -> [Spot] {
    guard prob.count >= W * H else { return [] }
    let mask = (0..<(W * H)).map { prob[$0] >= thresh }
    return blobs(mask).map { pix in
        let p = pix.max { prob[$0] < prob[$1] }!
        let x = Float(p % W), y = Float(p / W)
        return Spot(x: x, y: y, score: prob[p], delta: ringDelta(t, x, y))
    }
}

func spireSpots(_ t: [Float], _ hm: [Float], _ pooled: [Float], thresh: Float = 0.35, maxTargets: Int = 8) -> [Spot] {
    let hw = W * 4, hh = H * 4            // heatmap is 1/4 of the 16x upsampled input
    guard hm.count >= hw * hh, pooled.count >= hw * hh else { return [] }
    let peaks = (0..<(hw * hh)).filter { hm[$0] == pooled[$0] && hm[$0] >= thresh }
        .sorted { hm[$0] > hm[$1] }.prefix(maxTargets)
    let k: Float = 0.25
    return peaks.map { p in
        let x = min(Float(W) - 1, (Float(p % hw) + 0.5) * k - 0.5)
        let y = min(Float(H) - 1, (Float(p / hw) + 0.5) * k - 0.5)
        return Spot(x: x, y: y, score: hm[p], delta: ringDelta(t, x, y))
    }
}

// Rolling mean of the frames of the last `seconds` (4 frames at the sensor's 4 fps): halves the
// pixel noise the 8 Hz rate adds and blurs moving things away; a camera does not move.
final class Smoother {
    private let seconds: Double
    private var hist: [(Int64, [Float])] = []
    init(seconds: Double = 1) { self.seconds = seconds }
    func push(_ atMs: Int64, _ t: [Float]) -> [Float] {
        hist.append((atMs, t))
        while let f = hist.first, Double(atMs - f.0) > seconds * 1000 { hist.removeFirst() }
        if hist.count < 2 { return t }
        var out = [Float](repeating: 0, count: t.count)
        for (_, f) in hist { for i in out.indices { out[i] += f[i] } }
        let n = Float(hist.count)
        for i in out.indices { out[i] /= n }
        return out
    }
}

// A spot counts once it is seen within `radius` px in two thirds of the frames of the last
// `window` seconds, at least two: 4 of 6 at 4 fps, 2 of 3 at 2 fps (thermal_host.py Persistence).
// The share is a Double, as in Python: in Float, 6 × 2/3 = 4.0000005 and the ceiling becomes 5.
final class Persistence {
    private let window: Double, share: Double, radius: Float
    private var hist: [(Int64, [Spot])] = []
    init(window: Double = 1.5, share: Double = 2.0 / 3, radius: Float = 1.5) { self.window = window; self.share = share; self.radius = radius }
    func filter(_ atMs: Int64, _ spots: [Spot]) -> [Spot] {
        hist.append((atMs, spots))
        while let f = hist.first, Double(atMs - f.0) > window * 1000 { hist.removeFirst() }
        let need = max(2, Int((Double(hist.count) * share).rounded(.up)))
        return spots.filter { s in
            hist.filter { (_, fr) in fr.contains { o in hypotf(s.x - o.x, s.y - o.y) <= radius } }.count >= need
        }
    }
}

// The heat detector: smooth, run the methods, persist, vote; builds the DET line for the board.
final class HeatDetector {
    private let rule = RuleDetector()
    private let adgf = OnnxDetector(resource: "adgf")
    #if DEBUG
    private let spire = OnnxDetector(resource: "spire")
    #else
    private let spire: OnnxDetector? = nil
    #endif
    private let pr = Persistence(), pa = Persistence(), ps = Persistence()
    private let smooth = Smoother()
    var hasAdgf: Bool { adgf != nil }
    var hasSpire: Bool { spire != nil }

    func process(_ atMs: Int64, _ raw: [Float], runSpire: Bool) -> Det {
        let t = smooth.push(atMs, raw)
        func clean(_ spots: [Spot]) -> [Spot] { spots.filter { !chessArtifact(t, $0.x, $0.y) } }
        let unit = toUnit(t)
        let r = pr.filter(atMs, clean(rule.detect(t)))
        var a: [Spot] = []
        if let m = adgf, let prob = m.run(unit).first { a = pa.filter(atMs, clean(adgfSpots(t, prob))) }
        var s: [Spot]? = nil
        if runSpire, let m = spire {
            let o = m.run(unit)
            s = o.count >= 2 ? ps.filter(atMs, clean(spireSpots(t, o[0], o[1]))) : []
        }
        let best = r.first ?? a.first ?? s?.first
        let votes = [!r.isEmpty, !a.isEmpty, s.map { !$0.isEmpty } ?? false].filter { $0 }.count
        return Det(r: !r.isEmpty, a: !a.isEmpty, s: s.map { !$0.isEmpty }, x: best.map { ri($0.x) } ?? -1,
                   y: best.map { ri($0.y) } ?? -1, dc: best?.delta ?? 0, at: nowMs(), heat: min(votes, 2))
    }
}

// DET,r,a,s,x,y,dC,heat: the three internals stay for the board's debug line; heat is the verdict it acts on.
extension Det {
    var line: String {
        "DET,\(r ? 1 : 0),\(a ? 1 : 0),\(s == true ? 1 : 0),\(x),\(y),\(String(format: "%.1f", dc)),\(heat)"
    }
}

package app.phygital

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The HEAT detector of thermal/thermal_host.py, on the phone. One detector to the rest of the
// app; inside it three methods look at the same smoothed frame and vote:
//   R  rule (ported line for line)
//   A  ADGFNet-Lite, MIT, from assets/adgf.onnx
//   S  SPIRE, no license: debug builds only, from assets/spire.onnx if present
// heat = 1 (lead) when one method holds a persisted spot, 2 (strong) when two or more agree.
// Same thresholds, same 1 s smoothing and time-based persistence (two thirds of the frames in 1.5 s).

const val W = 32
const val H = 24

data class Spot(val x: Float, val y: Float, val score: Float, val delta: Float)

private fun idx(x: Int, y: Int) = y * W + x

// ---- helpers (thermal_host.py: blobs, ring_delta, chess_artifact, on_border, isolated)
fun blobs(mask: BooleanArray): List<IntArray> {
    val seen = BooleanArray(W * H)
    val out = ArrayList<IntArray>()
    for (start in 0 until W * H) {
        if (!mask[start] || seen[start]) continue
        val stack = ArrayDeque<Int>(); val pix = ArrayList<Int>()
        stack.add(start); seen[start] = true
        while (stack.isNotEmpty()) {
            val p = stack.removeLast(); pix.add(p)
            val y = p / W; val x = p % W
            for (dy in -1..1) for (dx in -1..1) {
                val yy = y + dy; val xx = x + dx
                if (yy in 0 until H && xx in 0 until W) {
                    val q = idx(xx, yy)
                    if (mask[q] && !seen[q]) { seen[q] = true; stack.add(q) }
                }
            }
        }
        out.add(pix.toIntArray())
    }
    return out
}

private fun median(v: FloatArray, n: Int): Float {
    val a = v.copyOf(n); a.sort()
    return if (n % 2 == 1) a[n / 2] else (a[n / 2 - 1] + a[n / 2]) / 2
}

fun ringDelta(t: FloatArray, x: Float, y: Float): Float {
    val xi = x.roundToInt(); val yi = y.roundToInt()
    var core = Float.NEGATIVE_INFINITY
    val ring = FloatArray(W * H); var n = 0
    for (yy in 0 until H) for (xx in 0 until W) {
        val d = max(abs(xx - xi), abs(yy - yi))
        if (d <= 1) core = max(core, t[idx(xx, yy)])
        else if (d in 3..4) ring[n++] = t[idx(xx, yy)]
    }
    return if (n > 0) core - median(ring, n) else 0f
}

fun chessArtifact(t: FloatArray, x: Float, y: Float, maxSplit: Float = 1.5f): Boolean {
    val xi = x.roundToInt(); val yi = y.roundToInt()
    var a = 0f; var na = 0; var b = 0f; var nb = 0
    for (yy in max(0, yi - 2) until min(H, yi + 3)) for (xx in max(0, xi - 2) until min(W, xi + 3)) {
        if ((yy + xx) % 2 == 1) { a += t[idx(xx, yy)]; na++ } else { b += t[idx(xx, yy)]; nb++ }
    }
    return abs(a / na - b / nb) > maxSplit
}

fun onBorder(x: Float, y: Float): Boolean {
    val xi = x.roundToInt(); val yi = y.roundToInt()
    return xi == 0 || xi == W - 1 || yi == 0 || yi == H - 1
}

fun isolated(t: FloatArray, x: Float, y: Float, minDelta: Float): Boolean {
    val xi = x.roundToInt(); val yi = y.roundToInt()
    var best = Float.NEGATIVE_INFINITY; var any = false
    for (dy in intArrayOf(-3, 0, 3)) for (dx in intArrayOf(-3, 0, 3)) {
        if (dy == 0 && dx == 0) continue
        val cy = yi + dy; val cx = xi + dx
        if (cy !in 0 until H || cx !in 0 until W) continue
        var s = 0f; var n = 0
        for (yy in max(0, cy - 1) until min(H, cy + 2)) for (xx in max(0, cx - 1) until min(W, cx + 2)) { s += t[idx(xx, yy)]; n++ }
        best = max(best, s / n); any = true
    }
    return any && t[idx(xi, yi)] - best >= minDelta
}

// 0..1 like an 8-bit infrared image: 1st percentile .. max (numpy linear percentile)
fun toUnit(t: FloatArray): FloatArray {
    val a = t.copyOf(); a.sort()
    val pos = 0.01f * (a.size - 1); val i = pos.toInt(); val fr = pos - i
    val lo = a[i] + (a[min(i + 1, a.size - 1)] - a[i]) * fr
    val hi = a[a.size - 1]
    val span = max(hi - lo, 0.5f)
    return FloatArray(t.size) { ((t[it] - lo) / span).coerceIn(0f, 1f) }
}

// ---- R: the rule
class RuleDetector(private val minDelta: Float = 2f, private val maxSize: Int = 12) {
    fun detect(t: FloatArray): List<Spot> {
        // local background: median of the 7x7 window (edge-padded) around each pixel
        val win = FloatArray(49)
        val mask = BooleanArray(W * H)
        for (y in 0 until H) for (x in 0 until W) {
            var n = 0
            for (dy in -3..3) for (dx in -3..3) win[n++] = t[idx((x + dx).coerceIn(0, W - 1), (y + dy).coerceIn(0, H - 1))]
            mask[idx(x, y)] = t[idx(x, y)] - median(win, 49) >= minDelta
        }
        val spots = ArrayList<Spot>()
        for (pix in blobs(mask)) {
            if (pix.size > maxSize) continue
            val p = pix.maxBy { t[it] }
            val x = (p % W).toFloat(); val y = (p / W).toFloat()
            val d = ringDelta(t, x, y)
            if (d >= minDelta && !onBorder(x, y) && isolated(t, x, y, minDelta)) spots.add(Spot(x, y, d, d))
        }
        return spots
    }
}

// ---- A and S: the exported models
class OnnxDetector(ctx: Context, asset: String) {
    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = env.createSession(ctx.assets.open(asset).readBytes())

    // returns the outputs as flat float arrays, in the graph's output order
    fun run(unit: FloatArray): List<FloatArray> {
        val input = OnnxTensor.createTensor(env, FloatBuffer.wrap(unit), longArrayOf(1, 1, H.toLong(), W.toLong()))
        input.use { session.run(mapOf("unit" to it)).use { r -> return (0 until r.size()).map { i -> flatten(r[i].value) } } }
    }

    private fun flatten(v: Any): FloatArray {
        val out = ArrayList<Float>()
        fun walk(o: Any) { when (o) { is FloatArray -> o.forEach { out.add(it) }; is Array<*> -> o.forEach { walk(it!!) } } }
        walk(v)
        return out.toFloatArray()
    }
}

fun adgfSpots(t: FloatArray, prob: FloatArray, thresh: Float = 0.5f): List<Spot> {
    val mask = BooleanArray(W * H) { prob[it] >= thresh }
    return blobs(mask).map { pix ->
        val p = pix.maxBy { prob[it] }
        val x = (p % W).toFloat(); val y = (p / W).toFloat()
        Spot(x, y, prob[p], ringDelta(t, x, y))
    }
}

fun spireSpots(t: FloatArray, hm: FloatArray, pooled: FloatArray, thresh: Float = 0.35f, maxTargets: Int = 8): List<Spot> {
    val hw = W * 4; val hh = H * 4            // heatmap is 1/4 of the 16x upsampled input
    val peaks = (0 until hw * hh).filter { hm[it] == pooled[it] && hm[it] >= thresh }
        .sortedByDescending { hm[it] }.take(maxTargets)
    val k = 0.25f
    return peaks.map { p ->
        val x = min(W - 1f, ((p % hw) + 0.5f) * k - 0.5f)
        val y = min(H - 1f, ((p / hw) + 0.5f) * k - 0.5f)
        Spot(x, y, hm[p], ringDelta(t, x, y))
    }
}

// Rolling mean of the frames of the last `seconds` (4 frames at the sensor's 4 fps): halves the
// pixel noise the 8 Hz rate adds and blurs moving things away; a camera does not move.
class Smoother(private val seconds: Float = 1f) {
    private val hist = ArrayDeque<Pair<Long, FloatArray>>()
    fun push(atMs: Long, t: FloatArray): FloatArray {
        hist.addLast(atMs to t)
        while (hist.isNotEmpty() && atMs - hist.first().first > seconds * 1000) hist.removeFirst()
        if (hist.size < 2) return t
        val out = FloatArray(t.size)
        for ((_, f) in hist) for (i in out.indices) out[i] += f[i]
        for (i in out.indices) out[i] /= hist.size
        return out
    }
}

// A spot counts once it is seen within `radius` px in two thirds of the frames of the last
// `window` seconds, at least two: 4 of 6 at 4 fps, 2 of 3 at 2 fps (thermal_host.py Persistence).
class Persistence(private val window: Float = 1.5f, private val share: Float = 2f / 3, private val radius: Float = 1.5f) {
    private val hist = ArrayDeque<Pair<Long, List<Spot>>>()
    fun filter(atMs: Long, spots: List<Spot>): List<Spot> {
        hist.addLast(atMs to spots)
        while (hist.isNotEmpty() && atMs - hist.first().first > window * 1000) hist.removeFirst()
        val need = max(2, kotlin.math.ceil(hist.size * share).toInt())
        return spots.filter { s -> hist.count { (_, fr) -> fr.any { o -> hypot(s.x - o.x, s.y - o.y) <= radius } } >= need }
    }
}

// The heat detector: smooth, run the methods, persist, vote; builds the DET line for the board.
class HeatDetector(ctx: Context) {
    private val rule = RuleDetector()
    private val adgf: OnnxDetector? = runCatching { OnnxDetector(ctx, "adgf.onnx") }.getOrNull()
    private val spire: OnnxDetector? = runCatching { OnnxDetector(ctx, "spire.onnx") }.getOrNull()
    private val pr = Persistence(); private val pa = Persistence(); private val ps = Persistence()
    private val smooth = Smoother()
    val hasSpire get() = spire != null

    fun process(atMs: Long, raw: FloatArray, runSpire: Boolean): Det {
        val t = smooth.push(atMs, raw)
        fun clean(spots: List<Spot>) = spots.filter { !chessArtifact(t, it.x, it.y) }
        val unit = toUnit(t)
        val r = pr.filter(atMs, clean(rule.detect(t)))
        val a = adgf?.let { pa.filter(atMs, clean(adgfSpots(t, it.run(unit)[0]))) } ?: emptyList()
        val s = if (runSpire) spire?.let { d -> val o = d.run(unit); ps.filter(atMs, clean(spireSpots(t, o[0], o[1]))) } else null
        val best = r.firstOrNull() ?: a.firstOrNull() ?: s?.firstOrNull()
        val votes = listOf(r.isNotEmpty(), a.isNotEmpty(), s?.isNotEmpty() == true).count { it }
        return Det(r.isNotEmpty(), a.isNotEmpty(), s?.isNotEmpty(), best?.x?.roundToInt() ?: -1,
            best?.y?.roundToInt() ?: -1, best?.delta ?: 0f, System.currentTimeMillis(), votes.coerceAtMost(2))
    }
}

// DET,r,a,s,x,y,dC,heat: the three internals stay for the board's debug line; heat is the verdict it acts on.
fun Det.line() = "DET,${if (r) 1 else 0},${if (a) 1 else 0},${if (s == true) 1 else 0},$x,$y,${"%.1f".format(dc)},$heat"

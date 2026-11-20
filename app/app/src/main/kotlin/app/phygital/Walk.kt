package app.phygital

import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

// Room-map walk (docs/MAP.md). The user stands at a spot, turns once, and the app
// keeps the strongest reading of the turn per device; spots are shaded on a
// sketch of the room. The phone helps in two ways:
//  - steps (accelerometer) and walking direction (rotation sensor) move a "you"
//    dot between spots, so the user doesn't have to tap every spot. Step counting
//    drifts (~10% of the distance walked), so the dot carries an error circle and
//    a tap on the sketch always wins;
//  - the rotation sensor measures each turn (vibrate every 90°, done at 360°) and
//    the heading of the strongest reading gives a bearing arrow at that spot.
// Pure logic and state live here; sensors in Motion.kt, UI in MapScreen.kt.
// Nothing here changes what counts as a suspect: it only places and words leads.

// ---- display values (docs/MAP.md). Approved by Aaron as starting values: ----
const val SAME_DB = 6          // strongest − weakest spot below this: "about the same" (2026-11-15)
const val EDGE_M = 0.8f        // strongest spot this close to a wall: "by the wall" (2026-11-15)
const val FAR_M = 2.5f         // estimated distance at the strongest spot above this: "weak there too" (2026-11-15)
const val REACH_M = 1.5f       // shade only this close to a measured spot
// ---- walk constants: PROPOSALS (2026-11-16), UNCALIBRATED, display/guidance only ----
const val TURN_DEG = 360f      // a turn is complete after this much rotation
const val TURN_MIN_MS = 6000L  // ...and at least this long: LOC is smoothed over ~1 s (config.h LOC_TAU)
const val TURN_TIMED_MS = 8000L    // phones without a rotation sensor: a timed turn
const val TURN_MAX_MS = 25000L     // give up and keep what we have
const val TOO_FAST_DEG_S = 70f     // faster than this, the 1 s smoothing can't keep up: "slower"
const val ARROW_MIN_DB = 5     // show a bearing arrow only if the turn changed the reading this much (studio: 4–9 dB near, 3 dB still)
const val ARROW_MIN_TURN = 300f    // ...and the turn went nearly all the way round
const val LOC_LAG_MS = 1000L   // LOC lags the true direction by about its time constant (τ = 1 s)
const val ERR_FIX_M = 0.3f     // error circle right after a tap
const val ERR_PER_M = 0.15f    // error added per metre walked by step counting (proposal; measure)
// ---- guided walk (2026-11-20). Why: the first saved walk started in a corner and
// went along one wall; the best spot read −45 dBm but the camera was still ~2.8 m
// away, and the FXP70 distance curve (MAP.md) changes only ~9 dB from 1 m to 5.5 m.
// So: start in the middle, turn, follow the arrow ~1.5 m at a time while it gets
// warmer, and hand off to Find once it is strong. Display/guidance only. ----
const val CLOSE_DBM = -50      // best spot at or above this: probably within ~1 m (FXP70 on the shell read −52 at 1 m). Approved by Aaron 2026-11-20 as a starting value
const val RISE_DB = 3          // a spot is "weaker" only if it is this far below the best so far (one-spot noise was 1–3 dB)
const val GUIDE_STEP_M = 1.5f  // how far to walk between turns
const val AHEAD_DEG = 20f      // within this of the arrow: "straight ahead"

private val P0 = mapOf('W' to -45, 'B' to -55)   // FUSION.md §4.1, dBm at 1 m (studio run suggests −39 with the bench antenna)

data class Reading(val t: Long, val fused: Int, val yaw: Float)
data class YawSample(val t: Long, val yaw: Float)

data class WalkSpot(
    val n: Int,
    val x: Float, val y: Float,            // metres: x to the right, y down; y = 0 is the far wall
    val estX: Float?, val estY: Float?,    // where step counting put us before any tap (null = placed by tap)
    val target: String,                    // locator target while measuring: its readings are fine
    val readings: List<Reading>,           // LOC fused for the target, with the phone heading at arrival
    val coarse: Map<String, List<Int>>,    // DEV values heard during the turn, per address
    val track: List<YawSample>,            // phone heading during the turn
    val turned: Float,                     // degrees turned (0 without a rotation sensor)
    val t0: Long, val t1: Long,
) {
    fun value(mac: String): SpotValue? {
        if (target.equals(mac, true) && readings.isNotEmpty()) return SpotValue(readings.maxOf { it.fused }, true)
        val c = coarse.entries.firstOrNull { it.key.equals(mac, true) }?.value
        return c?.maxOrNull()?.let { SpotValue(it, false) }
    }

    /** Change of the reading over the turn, from 1-second means (noise holding still was ~3 dB in the studio). */
    fun contrast(): Int? {
        if (readings.size < 6) return null
        val bins = readings.groupBy { (it.t - t0) / 1000 }.values.map { b -> b.map { it.fused }.average() }
        return if (bins.size < 3) null else (bins.max() - bins.min()).toInt()
    }

    /** Direction of the strongest reading, degrees clockwise from "facing the far wall". */
    fun bearing(yaw0: Float): Float? {
        if (turned < ARROW_MIN_TURN || (contrast() ?: 0) < ARROW_MIN_DB) return null
        val best = readings.maxByOrNull { it.fused } ?: return null
        // the smoothed reading peaks about LOC_LAG_MS after the board faced the source
        val then = track.minByOrNull { abs(it.t - (best.t - LOC_LAG_MS)) } ?: return null
        return norm180(then.yaw - yaw0)
    }
}

data class SpotValue(val v: Int, val fine: Boolean)
data class Pos(val x: Float, val y: Float, val err: Float, val estX: Float? = null, val estY: Float? = null)
data class Capture(val target: String, val t0: Long, val turned: Float, val tooFast: Boolean, val readings: Int)

data class Verdict(
    val head: String, val body: String,
    val hot: Boolean = false, val rough: Boolean = false,
    val best: WalkSpot? = null, val max: Int? = null, val spread: Int? = null,
    val points: List<Pair<WalkSpot, SpotValue>> = emptyList(),   // what the shading uses
)

/** What to do next in the guided walk. [at] is the spot whose arrow to follow (null: no arrow), [close] hands off to Find. */
data class Guide(val head: String, val body: String, val at: WalkSpot? = null, val bearing: Float? = null, val close: Boolean = false)

fun norm180(d: Float): Float { var x = (d + 540f) % 360f; if (x < 0) x += 360f; return x - 180f }

object Walk {
    val roomW = MutableStateFlow(4.5f)
    val roomH = MutableStateFlow(3.5f)
    val stepLen = MutableStateFlow(0.7f)                 // metres per step (proposal; walk a known wall to check)
    val started = MutableStateFlow(false)
    val you = MutableStateFlow<Pos?>(null)
    val heading = MutableStateFlow<Float?>(null)        // degrees relative to "facing the far wall"
    val spots = MutableStateFlow<List<WalkSpot>>(emptyList())
    val capture = MutableStateFlow<Capture?>(null)
    val hasRotation = MutableStateFlow(false)
    val steps = MutableStateFlow(0)
    @Volatile var yaw0 = 0f
    var onQuarter: (() -> Unit)? = null                  // haptic tick every 90° of a turn (MainActivity)

    private val lock = Any()
    @Volatile private var yaw = 0f
    @Volatile private var yawOk = false
    private var walked = 0f                               // metres since the last tap
    private var capYaw0 = 0f
    private var capMaxDev = 0f
    private var quarters = 0
    private val track = ArrayList<YawSample>()
    private val readings = ArrayList<Reading>()
    private val coarse = HashMap<String, MutableList<Int>>()

    // ---------------------------------------------------------------- sensors
    fun onYaw(y: Float, t: Long) {
        yaw = y; yawOk = true
        if (started.value) {
            val h = norm180(y - yaw0)
            val old = heading.value
            if (old == null || abs(norm180(h - old)) > 2f) heading.value = h   // throttle recomposition
        }
        val cap = capture.value ?: return
        val (turned, fast, quarterNow) = synchronized(lock) {
            track += YawSample(t, y)
            capMaxDev = maxOf(capMaxDev, abs(y - capYaw0))   // unwrapped yaw: back-and-forth doesn't add up
            val recent = track.filter { t - it.t <= 1000 }
            val tooFast = recent.size >= 2 && abs(recent.last().yaw - recent.first().yaw) /
                maxOf(0.2f, (recent.last().t - recent.first().t) / 1000f) > TOO_FAST_DEG_S
            val q = (capMaxDev / 90f).toInt()
            val tick = q > quarters && q <= 4
            if (tick) quarters = q
            Triple(capMaxDev, tooFast, tick)
        }
        if (quarterNow) onQuarter?.invoke()
        if (abs(turned - cap.turned) >= 5f || fast != cap.tooFast) capture.value = cap.copy(turned = turned, tooFast = fast)
    }

    fun onStep() {
        steps.value += 1
        if (!started.value || capture.value != null || !yawOk) return   // turning in place isn't walking
        val p = you.value ?: return
        val h = Math.toRadians(norm180(yaw - yaw0).toDouble())
        val len = stepLen.value
        val nx = (p.x + len * sin(h)).toFloat().coerceIn(0f, roomW.value)
        val ny = (p.y - len * cos(h)).toFloat().coerceIn(0f, roomH.value)
        walked += len
        you.value = Pos(nx, ny, ERR_FIX_M + ERR_PER_M * walked, nx, ny)
    }

    // ---------------------------------------------------------------- board lines (link thread)
    fun onLoc(t: Long, loc: Loc) {
        val cap = capture.value ?: return
        val f = loc.fused ?: return
        if (!loc.mac.equals(cap.target, true)) return
        val n = synchronized(lock) { readings += Reading(t, f, yaw); readings.size }
        if (n % 4 == 0) capture.value = capture.value?.copy(readings = n)
    }

    fun onDevBatch(cands: List<Cand>) {
        if (capture.value == null) return
        synchronized(lock) { for (c in cands) coarse.getOrPut(c.mac.uppercase()) { ArrayList() } += c.rssi }
    }

    // ---------------------------------------------------------------- user actions
    /** A tap on the sketch: "I'm here". Before the start it sets the starting point. */
    fun tapAt(x: Float, y: Float) {
        if (capture.value != null) return
        walked = 0f
        you.value = Pos(x.coerceIn(0f, roomW.value), y.coerceIn(0f, roomH.value), ERR_FIX_M)
    }

    /** Facing the far wall (top of the sketch) now: that direction becomes "up".
     *  Without a tap the walk starts in the middle of the room (guided walk: a turn there says which half). */
    fun start() {
        if (you.value == null) { walked = 0f; you.value = Pos(roomW.value / 2, roomH.value / 2, ERR_FIX_M) }
        yaw0 = yaw; started.value = true; heading.value = 0f
    }

    fun beginCapture(target: String, now: Long) {
        if (target.isBlank() || target == "-" || capture.value != null) return
        synchronized(lock) {
            track.clear(); readings.clear(); coarse.clear()
            capYaw0 = yaw; capMaxDev = 0f; quarters = 0
            if (yawOk) track += YawSample(now, yaw)
        }
        capture.value = Capture(target, now, 0f, false, 0)
    }

    /** Called ~10×/s by the screen; ends the turn when it's complete. Returns true when a spot was added. */
    fun tick(now: Long): Boolean {
        val cap = capture.value ?: return false
        val el = now - cap.t0
        val done = if (hasRotation.value) (cap.turned >= TURN_DEG && el >= TURN_MIN_MS) || el >= TURN_MAX_MS
                   else el >= TURN_TIMED_MS
        if (!done) return false
        finish(now)
        return true
    }

    /** Stop early and keep what was measured (e.g. the user stopped turning). */
    fun finish(now: Long) {
        val cap = capture.value ?: return
        val p = you.value ?: Pos(roomW.value / 2, roomH.value / 2, 9f)
        val spot = synchronized(lock) {
            WalkSpot(spots.value.size + 1, p.x, p.y, p.estX, p.estY, cap.target, readings.toList(),
                coarse.mapValues { it.value.toList() }, track.toList(), capMaxDev, cap.t0, now)
        }
        spots.value = spots.value + spot
        capture.value = null
    }

    fun cancel() { capture.value = null }
    fun undo() { if (capture.value == null) spots.value = spots.value.dropLast(1) }
    fun clear() {
        capture.value = null; spots.value = emptyList(); started.value = false
        you.value = null; heading.value = null; walked = 0f; steps.value = 0
    }

    // ---------------------------------------------------------------- analysis (same rules as the web mock)
    private fun wallOf(x: Float, y: Float): Pair<String, Float> = listOf(
        "far wall" to y, "near wall" to roomH.value - y, "left wall" to x, "right wall" to roomW.value - x,
    ).minBy { it.second }

    fun analyse(list: List<WalkSpot>, mac: String, radio: Char): Verdict {
        val heard = list.mapNotNull { s -> s.value(mac)?.let { s to it } }
        if (list.size < 3) {
            val k = 3 - list.size
            return Verdict("keep going", "Mark $k more spot${if (k == 1) "" else "s"}, far apart.", rough = true, points = heard)
        }
        if (heard.isEmpty()) return Verdict("not heard here", "Not heard at any spot yet.")
        // Only fine (LOC) readings name a place: coarse DEV values scatter too much (MAP.md).
        val fine = heard.filter { it.second.fine }
        if (fine.size < 3) {
            val k = 3 - fine.size
            return Verdict("rough so far",
                "Only rough readings for this one. Phygital is following it now: measure $k more spot${if (k == 1) "" else "s"}.",
                rough = true, max = heard.maxOf { it.second.v }, points = heard)
        }
        val max = fine.maxOf { it.second.v }
        val min = fine.minOf { it.second.v }
        val best = fine.first { it.second.v == max }.first
        val spread = max - min
        if (spread < SAME_DB) return Verdict("about the same",
            "About the same everywhere you stood. Try a side of the room you haven't been to.", max = max, spread = spread, points = fine)
        val est = 10.0.pow((P0.getValue(if (radio == 'B') 'B' else 'W') - max) / 25.0)
        val (wall, d) = wallOf(best.x, best.y)
        if (d < EDGE_M && est > FAR_M) return Verdict("maybe not in this room",
            "Strongest by the $wall, but weak there too. It may be on the other side of that wall.",
            best = best, max = max, spread = spread, points = fine)
        val place = if (d < 1.0f) "spot ${best.n}, by the $wall" else "spot ${best.n}"
        var body = "Strongest at $place."
        if (best.bearing(yaw0) != null) body += " The arrow shows which way it was strongest there."
        if (radio == 'B') body += " Trackers are small: check bags, pockets, and under and behind furniture there."
        body += " A place to look, not proof. Use Find for the last metre."
        return Verdict("look near spot ${best.n}", body, hot = true, best = best, max = max, spread = spread, points = fine)
    }

    // ---------------------------------------------------------------- guided walk
    /** Next step: follow the arrow while it gets warmer, go back if it got weaker, Find once it's strong.
     *  Uses only the fine (LOC) readings of the selected target, like [analyse]. */
    fun guide(list: List<WalkSpot>, mac: String): Guide {
        val mine = list.filter { it.target.equals(mac, true) && it.readings.isNotEmpty() }
        if (mine.isEmpty()) return Guide("Measure here first",
            "From near the middle, one turn shows which way it's stronger.")
        fun top(s: WalkSpot) = s.readings.maxOf { it.fused }
        val best = mine.maxBy { top(it) }
        val bestV = top(best)
        if (bestV >= CLOSE_DBM) return Guide("Close to spot ${best.n}",
            "Strong there: probably within about a metre. Use Find for the last metre.", at = best, close = true)
        val last = mine.last()
        // the latest spot is as good as the best (within noise): carry on from here; else go back
        val here = last.n == best.n || top(last) > bestV - RISE_DB
        val at = if (here) last else best
        val b = at.bearing(yaw0)
        val step = "%.1f".format(GUIDE_STEP_M)
        return when {
            !here && b != null -> Guide("Weaker here: go back to spot ${best.n}",
                "Then walk about $step m along its arrow and measure again.", at, b)
            !here -> Guide("Weaker here: go back to spot ${best.n}",
                "Then try about $step m in a direction you haven't tried.", at)
            b != null -> Guide("Follow the arrow", "Walk about $step m that way, then measure again.", at, b)
            else -> Guide("No clear direction here",
                "Try about $step m toward a side you haven't tried, then measure. Turn slowly.", at)
        }
    }

    // ---------------------------------------------------------------- log for the laptop
    // Saved on the phone only (Android/data/app.phygital/files/walks/). It holds
    // other people's addresses (coarse DEV values), so don't commit raw files.
    fun toJson(): String {
        val o = JSONObject()
        o.put("room_m", JSONArray(listOf(roomW.value, roomH.value)))
        o.put("step_m", stepLen.value.toDouble()); o.put("steps", steps.value)
        o.put("yaw0", yaw0.toDouble()); o.put("rotation_sensor", hasRotation.value)
        val arr = JSONArray()
        for (s in spots.value) {
            val j = JSONObject()
            j.put("n", s.n); j.put("x", s.x.toDouble()); j.put("y", s.y.toDouble())
            s.estX?.let { j.put("est_x", it.toDouble()) }; s.estY?.let { j.put("est_y", it.toDouble()) }
            j.put("target", s.target); j.put("turned", s.turned.toDouble()); j.put("t0", s.t0); j.put("t1", s.t1)
            s.contrast()?.let { j.put("contrast_db", it) }
            s.bearing(yaw0)?.let { j.put("bearing", it.toDouble()) }
            j.put("readings", JSONArray(s.readings.map { JSONArray(listOf(it.t - s.t0, it.fused, it.yaw.toDouble())) }))
            j.put("track", JSONArray(s.track.map { JSONArray(listOf(it.t - s.t0, it.yaw.toDouble())) }))
            val c = JSONObject(); s.coarse.forEach { (k, v) -> c.put(k, JSONArray(v)) }; j.put("coarse", c)
            arr.put(j)
        }
        o.put("spots", arr)
        return o.toString(1)
    }
}

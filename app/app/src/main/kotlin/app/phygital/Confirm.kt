package app.phygital

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.sqrt

// "Confirm this camera" (2026-11-22). Port of ios/…/Confirm.swift (see there for the reasoning).
// A camera that sees a scene change sends more data; the torch blinks a slow rhythm toward where
// the user thinks the camera is, the board (CONFIRM,<mac>) reports that device's traffic every
// second (WATCH), and the app checks whether the traffic follows the light. Receipts count too,
// so a Wi-Fi 6 camera whose video the board can't decode still shows.
// Pattern: 6 s off (baseline), then 6 cycles of 3 s on / 3 s off (1/6 Hz: the board samples at 1 Hz).
// Verdict: best Pearson r over metrics (bytes, frames, receipts) and lags 0-2 s, with on/off ratio.
data class ConfirmSample(val t: Int, val on: Boolean, val bytes: Int, val frames: Int, val receipts: Int)

object ConfirmRun {
    const val R_MIN = 0.5; const val RATIO_MIN = 1.3          // UNCALIBRATED (bench guess)
    const val BASE_S = 6; const val HALF_S = 3; const val CYCLES = 6
    val TOTAL_S = BASE_S + 2 * HALF_S * CYCLES

    enum class Phase { IDLE, STARTING, RUNNING, DONE, FAILED }
    enum class Verdict { REACTS, NO_REACTION, QUIET }

    val phase = MutableStateFlow(Phase.IDLE)
    val elapsed = MutableStateFlow(0)
    val lightOn = MutableStateFlow(false)
    val samples = MutableStateFlow<List<ConfirmSample>>(emptyList())
    val verdict = MutableStateFlow<Verdict?>(null)
    val failure = MutableStateFlow("")
    var mac = ""; var name = ""
    var bestR = 0.0; var bestRatio = 0.0; var bestMetric = ""

    var send: (String) -> Unit = {}                          // set by MainActivity (the link)
    private var torch: Pair<CameraManager, String>? = null
    private val main = Handler(Looper.getMainLooper())
    private var startAt = 0L

    fun init(ctx: Context) {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = runCatching { cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } }.getOrNull()
        torch = id?.let { cm to it }
    }

    fun start(m: String, n: String) {
        mac = m; name = n; samples.value = emptyList(); verdict.value = null; elapsed.value = 0
        phase.value = Phase.STARTING; send("CONFIRM,$mac")
    }

    fun cancel() { finish(false); phase.value = Phase.IDLE }

    // ---- lines from the board (State.kt) ----
    fun onConfirm(f: List<String>) {
        if (phase.value != Phase.STARTING && phase.value != Phase.RUNNING) return
        when (f.getOrNull(1)) {
            "ON" -> { phase.value = Phase.RUNNING; startAt = System.currentTimeMillis(); setTorch(false); main.removeCallbacks(tick); main.post(tick) }
            "NOCH" -> fail("The companion hasn't heard this device lately. Sweep near it first, then try again.")
            "REFUSED" -> fail("Pair the companion (it's in dev mode) to use Confirm.")
            "OFF" -> if (phase.value == Phase.RUNNING) finish(true)
        }
    }

    fun onWatch(f: List<String>) {
        if (phase.value != Phase.RUNNING || elapsed.value < 1) return
        val n = f.drop(1).map { it.toIntOrNull() ?: 0 }
        if (n.size < 12) return
        // WATCH: beacon mgmt toDS fromDS noDS big ht agg ampdu_sub null qos bytes [ba_rx ack_rx ctl_tx]
        val t = ((System.currentTimeMillis() - startAt) / 1000.0 - 0.5).toInt()   // the line covers the last ~1 s
        samples.value = samples.value + ConfirmSample(t, lightAt(t), n[11], n[2] + n[3] + n[4], if (n.size >= 14) n[12] + n[13] else 0)
    }

    private fun lightAt(t: Int) = t >= BASE_S && ((t - BASE_S) / HALF_S) % 2 == 0
    private fun fail(why: String) { failure.value = why; phase.value = Phase.FAILED }

    private val tick = object : Runnable {
        override fun run() {
            val t = (System.currentTimeMillis() - startAt) / 1000.0
            val e = t.toInt()
            if (e != elapsed.value && e % 8 == 0) send("CONFIRM,$mac")      // keep the board parked (it releases after 20 s)
            elapsed.value = e
            val on = e < TOTAL_S && lightAt(e)
            if (on != lightOn.value) setTorch(on)
            if (t >= TOTAL_S + 1.5) finish(true) else main.postDelayed(this, 250)
        }
    }

    private fun finish(analyse: Boolean) {
        main.removeCallbacks(tick); setTorch(false); send("CONFIRM,OFF")
        if (!analyse || phase.value != Phase.RUNNING) return
        analyse(); phase.value = Phase.DONE
    }

    private fun analyse() {
        val s = samples.value.filter { it.t >= BASE_S - 1 }
        bestR = 0.0; bestRatio = 0.0; bestMetric = ""
        val metrics = listOf<Pair<String, (ConfirmSample) -> Double>>("bytes" to { it.bytes.toDouble() },
            "frames" to { it.frames.toDouble() }, "receipts" to { it.receipts.toDouble() })
        var total = 0.0
        for ((nm, v) in metrics) {
            val x = s.map(v); total += x.sum()
            for (lag in 0..2) {
                if (s.size <= lag + 6) continue
                val xs = x.drop(lag); val ys = s.take(s.size - lag).map { if (it.on) 1.0 else 0.0 }
                val r = pearson(xs, ys)
                val on = xs.zip(ys).filter { it.second == 1.0 }.map { it.first }
                val off = xs.zip(ys).filter { it.second == 0.0 }.map { it.first }
                val mOn = if (on.isEmpty()) 0.0 else on.average(); val mOff = if (off.isEmpty()) 0.0 else off.average()
                val ratio = if (mOff > 0) mOn / mOff else if (mOn > 0) 9.9 else 0.0
                if (r > bestR) { bestR = r; bestRatio = ratio; bestMetric = nm }
            }
        }
        val perS = total / maxOf(1, s.size)                  // under ~2/s there is nothing to correlate
        verdict.value = when {
            perS < 2 -> Verdict.QUIET
            bestR >= R_MIN && bestRatio >= RATIO_MIN -> Verdict.REACTS
            else -> Verdict.NO_REACTION
        }
    }

    private fun pearson(x: List<Double>, y: List<Double>): Double {
        val n = minOf(x.size, y.size); if (n < 3) return 0.0
        val mx = x.take(n).average(); val my = y.take(n).average()
        var sxy = 0.0; var sxx = 0.0; var syy = 0.0
        for (i in 0 until n) { sxy += (x[i] - mx) * (y[i] - my); sxx += (x[i] - mx) * (x[i] - mx); syy += (y[i] - my) * (y[i] - my) }
        return if (sxx > 0 && syy > 0) sxy / sqrt(sxx * syy) else 0.0
    }

    private fun setTorch(on: Boolean) {
        lightOn.value = on
        torch?.let { (cm, id) -> runCatching { cm.setTorchMode(id, on) } }
    }
}

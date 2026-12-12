package app.phygital

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File

// The device's thermal view (2026-12-01): first built full screen after Draft 3's 02.6-manual-check-thermal,
// then put back in the earlier card layout at Raul's request. A warm spot is a lead, a place to look, never proof. IR glint (02.6-manual-check-ir*) was built
// the same day and removed at Raul's request (2026-12-01). Port: Tools.swift.

// ---------------------------------------------------------------- shared chrome



// ---------------------------------------------------------------- thermal
/** Dark green → moss → wine → rose → white: the board's heat ramp (tft_ui.h), with the cold end a
 *  visible dark green rather than black (Raul, 2026-12-01: "dark spots ... dark green, not black"). */
private fun thermalColor(t: Float): Int {
    val stops = listOf(0f to 0xFF12301F.toInt(), 0.35f to 0xFF3C5548.toInt(), 0.62f to 0xFF8F2A48.toInt(), 0.84f to 0xFFE4557D.toInt(), 1f to 0xFFFFE6EE.toInt())
    val x = t.coerceIn(0f, 1f)
    for (i in 1 until stops.size) if (x <= stops[i].first) {
        val (a, ca) = stops[i - 1]; val (b, cb) = stops[i]; val f = (x - a) / (b - a)
        fun ch(c: Int, s: Int) = (c shr s) and 0xFF
        fun mix(s: Int) = (ch(ca, s) + (ch(cb, s) - ch(ca, s)) * f).toInt()
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }
    return stops.last().second
}

/** The companion's 32×24 heat frame as a small bitmap; drawn smoothed, as the frame shows it. */
private fun thermalBitmap(f: FloatArray): Bitmap {
    val lo = f.min(); val hi = f.max(); val span = maxOf(hi - lo, 6f)     // 6 °C at least, as on the board: a flat room stays in the greens
    val px = IntArray(W * H) { thermalColor((f[it] - lo) / span) }
    return Bitmap.createBitmap(px, W, H, Bitmap.Config.ARGB_8888)
}

/** The thermal view (2026-12-01, Raul: back to the earlier card layout, not immersive): a normal page with
 *  the tab bar, the companion's whole frame in a card (smoothed, in the board's green ramp), the detector's
 *  spot circled, the verdict and the temperature range under it, Save spot. R/A/S only in debug. */
@Composable
fun HeatScreen(onBack: () -> Unit, onPair: () -> Unit = {}, onCompanion: () -> Unit = {}) {
    val frame by AppState.frame.collectAsStateWithLifecycle()
    val det by AppState.det.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val debug by AppState.debug.collectAsStateWithLifecycle()
    val fps by AppState.fps.collectAsStateWithLifecycle()
    var saved by remember { mutableStateOf(false) }
    val level = det?.heat ?: 0
    val f = frame
    Page(level >= 1) {
        Header("Companion · thermal", "Thermal", onBack = onBack) { DevicePill(onPair, onCompanion) }
        GlassCard(pad = 16) {
            CardHead("Heat", when (level) { 2 -> "Warm spot · strong"; 1 -> "Warm spot"; else -> if (f == null) "" else "Nothing warm" },
                if (level >= 1) AccentText else TextMid)
            Spacer(Modifier.height(12.dp))
            if (f == null) Text(if (st?.thermal == false) "The device has no thermal camera." else "Waiting for the device's heat camera…",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 24.dp))
            else {
                val bmp = remember(f) { thermalBitmap(f).asImageBitmap() }
                // the whole 4:3 frame, as the detectors see it
                Canvas(Modifier.fillMaxWidth().aspectRatio(W / H.toFloat()).clip(RoundedCornerShape(16.dp))) {
                    val scale = size.width / W
                    drawImage(bmp, IntOffset.Zero, IntSize(W, H), IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.High)
                    val d = det
                    if (d != null && d.x >= 0 && System.currentTimeMillis() - d.at < 3000)
                        drawCircle(Color.White, scale * 2.2f, Offset((d.x + 0.5f) * scale, (d.y + 0.5f) * scale), style = Stroke(5f))
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (det?.x != null && det!!.x >= 0) Text("+${"%.1f".format(det!!.dc)} °C", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.weight(1f))
                    Text("${"%.1f".format(f.min())}° – ${"%.1f".format(f.max())}°", style = MaterialTheme.typography.labelMedium)
                }
                if (debug) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Flag("R", det?.r); Flag("A", det?.a); Flag("S", det?.s)
                    Text("${"%.1f".format(fps)} fps", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        ActionButton(if (saved) "Saved to your Log" else "Save spot", {
            val fr = frame ?: return@ActionButton
            val name = "thermal-${System.currentTimeMillis()}.jpg"
            val file = Log.photoFile(name) ?: return@ActionButton
            runCatching { file.outputStream().use { Bitmap.createScaledBitmap(thermalBitmap(fr), 640, 480, true).compress(Bitmap.CompressFormat.JPEG, 90, it) } }
            Log.addFinding("heat", if (level >= 1) "Warm spot · +${"%.1f".format(det?.dc ?: 0f)} °C" else "Thermal snapshot", name, AppState.room.value)
            saved = true
        }, Modifier.fillMaxWidth(), Btn.LIGHT, Ic.CAMERA, enabled = frame != null)
        Text("A warm spot is a place to look, not proof. Small warm spots in odd places can be electronics.",
            style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

/** A photo goes to the Locate target's latest Log entry when there is one, else to its own entry. */
fun attachPhoto(name: String, findingName: String) {
    val mac = AppState.status.value?.mac?.takeIf { it.isNotBlank() && it != "-" }
    val e = mac?.let { Log.latestFor(it) }
    if (e != null) Log.update(e) { it.copy(photos = it.photos + name) }
    else Log.addFinding("photo", findingName, name, AppState.room.value)
}

/** The photo files of an entry, for display and export. */
fun photoFiles(e: Entry): List<File> = e.photos.mapNotNull { Log.photoFile(it)?.takeIf { f -> f.exists() } }

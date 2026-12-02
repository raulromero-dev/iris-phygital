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

// The device's thermal view (Draft 3 02.6-manual-check-thermal*, 2026-12-01). Full screen, dark, no tab
// bar. A warm spot is a lead, a place to look, never proof. IR glint (02.6-manual-check-ir*) was built
// the same day and removed at Raul's request (2026-12-01). Port: Tools.swift.

// ---------------------------------------------------------------- shared chrome
@Composable
private fun ToolTop(title: String, onBack: () -> Unit, right: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
            Ico(Ic.BACK_CHEV, TextHi, 22.dp, stroke = 2.2f)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(999.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Dot(Accent, 9); Spacer(Modifier.width(10.dp)); Text(title, color = TextHi, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) { right() }
    }
}

@Composable
private fun Crosshair(modifier: Modifier) {
    Canvas(modifier.size(64.dp)) {
        val c = center; val l = size.width / 2
        drawCircle(Color.White, 3.5f, c)
        for ((dx, dy) in listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f))
            drawLine(Color.White, Offset(c.x + dx * l * 0.35f, c.y + dy * l * 0.35f), Offset(c.x + dx * l, c.y + dy * l), 3f)
    }
}

@Composable
private fun ToolPanel(ic: Ic, title: String, body: String, primary: String, onPrimary: () -> Unit, onOff: () -> Unit, primaryEnabled: Boolean = true) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).background(Color(0xE61B1D1A), CardShape).padding(18.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp).background(Accent, CircleShape), contentAlignment = Alignment.Center) { Ico(ic, TextHi, 24.dp) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontSize = 20.sp)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = TextMid)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionButton("Turn off", onOff, Modifier.weight(1f), Btn.GHOST)
            ActionButton(primary, onPrimary, Modifier.weight(1f), Btn.LIGHT, Ic.CAMERA, enabled = primaryEnabled)
        }
    }
}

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

@Composable
fun HeatScreen(onBack: () -> Unit) {
    val frame by AppState.frame.collectAsStateWithLifecycle()
    val det by AppState.det.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val debug by AppState.debug.collectAsStateWithLifecycle()
    val fps by AppState.fps.collectAsStateWithLifecycle()
    var saved by remember { mutableStateOf<String?>(null) }
    val level = det?.heat ?: 0
    val f = frame
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0D0C))) {
        if (f != null) {
            val bmp = remember(f) { thermalBitmap(f).asImageBitmap() }
            // Immersive, as in the frame: the 4:3 heat frame fills the screen's height, so the sides are cropped.
            // Display only: the detectors always see the whole frame (Thermal.kt). So that a spot in a cropped
            // side is not hidden, the view glides sideways to keep the detector's spot on screen (Raul, 2026-12-01).
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val vw = constraints.maxWidth.toFloat(); val vh = constraints.maxHeight.toFloat()
                val scale = maxOf(vw / W, vh / H)
                val dw = W * scale; val dh = H * scale
                val d = det
                val spot = d != null && d.x >= 0 && System.currentTimeMillis() - d.at < 3000
                val target = if (spot) (vw / 2 - (d!!.x + 0.5f) * scale).coerceIn(vw - dw, 0f) else (vw - dw) / 2
                val ox by androidx.compose.animation.core.animateFloatAsState(target, androidx.compose.animation.core.tween(400), label = "pan")
                val oy = (vh - dh) / 2
                Canvas(Modifier.fillMaxSize()) {
                    drawImage(bmp, IntOffset.Zero, IntSize(W, H), IntOffset(ox.toInt(), oy.toInt()), IntSize(dw.toInt(), dh.toInt()), filterQuality = FilterQuality.High)
                    if (spot) drawCircle(Accent, scale * 2.2f, Offset(ox + (d!!.x + 0.5f) * scale, oy + (d.y + 0.5f) * scale), style = Stroke(6f))
                }
            }
        } else Text(if (st?.thermal == false) "The device has no thermal camera." else "Waiting for the device's heat camera…",
            color = TextMid, fontSize = 17.sp, modifier = Modifier.align(Alignment.Center))
        Crosshair(Modifier.align(Alignment.Center))
        Column(Modifier.align(Alignment.TopCenter)) {
            ToolTop("Thermal · live", onBack) { Ico(Ic.THERMO, TextHi, 24.dp) }
            // the detectors' internals, debug only (Raul, 2026-12-01): everyone else sees just the circle
            if (debug) Row(Modifier.padding(horizontal = 20.dp).background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(999.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Flag("R", det?.r); Flag("A", det?.a); Flag("S", det?.s)
                Text(if (frame == null) "no frames" else "${"%.1f".format(fps)} frames/s", style = MaterialTheme.typography.labelMedium, color = TextMid)
            }
        }
        Box(Modifier.align(Alignment.BottomCenter)) {
            ToolPanel(Ic.THERMO, if (level >= 1) "Warm spot · +${"%.1f".format(det?.dc ?: 0f)} °C" else "Sweep guidance",
                saved ?: if (level >= 1) "A place to look, not proof. Check what's there before you touch it."
                         else "Sweep slowly. Small warm spots in odd places can be electronics.",
                "Save spot", onPrimary = {
                    val fr = frame ?: return@ToolPanel
                    val name = "thermal-${System.currentTimeMillis()}.jpg"
                    val file = Log.photoFile(name) ?: return@ToolPanel
                    runCatching { file.outputStream().use { Bitmap.createScaledBitmap(thermalBitmap(fr), 640, 480, true).compress(Bitmap.CompressFormat.JPEG, 90, it) } }
                    Log.addFinding("heat", if (level >= 1) "Warm spot · +${"%.1f".format(det?.dc ?: 0f)} °C" else "Thermal snapshot", name, AppState.room.value)
                    saved = "Saved to your Log."
                }, onOff = onBack, primaryEnabled = frame != null)
        }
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

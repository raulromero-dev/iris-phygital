package app.phygital

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.util.concurrent.Executors

// The phone and device tools of Draft 3 (2026-12-01): Thermal (02.6-manual-check-thermal*) and IR glint
// (02.6-manual-check-ir*). Full screen, dark, no tab bar. Both are leads: a warm spot or a bright
// pinpoint is a place to look, never proof. Port: Tools.swift.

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
/** Dark → wine → rose → white, as the frame draws warmth. */
private fun thermalColor(t: Float): Int {
    val stops = listOf(0f to 0xFF0B0D0C.toInt(), 0.45f to 0xFF3A1020.toInt(), 0.72f to 0xFFB8355C.toInt(), 0.9f to 0xFFF29AB5.toInt(), 1f to 0xFFFFFFFF.toInt())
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
    val lo = f.min(); val hi = f.max(); val span = maxOf(hi - lo, 4f)     // 4 °C at least: a flat room stays dark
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
            Canvas(Modifier.fillMaxSize()) {
                // fill the screen, centred, keeping the 4:3 frame
                val scale = maxOf(size.width / W, size.height / H)
                val dw = W * scale; val dh = H * scale
                drawImage(bmp, IntOffset.Zero, IntSize(W, H), IntOffset(((size.width - dw) / 2).toInt(), ((size.height - dh) / 2).toInt()),
                    IntSize(dw.toInt(), dh.toInt()), filterQuality = FilterQuality.High)
                val d = det
                if (d != null && d.x >= 0 && System.currentTimeMillis() - d.at < 3000) {
                    val p = Offset((size.width - dw) / 2 + (d.x + 0.5f) * scale, (size.height - dh) / 2 + (d.y + 0.5f) * scale)
                    drawCircle(Accent, scale * 2.2f, p, style = Stroke(6f))
                }
            }
        } else Text(if (st?.thermal == false) "The device has no thermal camera." else "Waiting for the device's heat camera…",
            color = TextMid, fontSize = 17.sp, modifier = Modifier.align(Alignment.Center))
        Crosshair(Modifier.align(Alignment.Center))
        Column(Modifier.align(Alignment.TopCenter)) {
            ToolTop("Thermal · live", onBack) { Ico(Ic.THERMO, TextHi, 24.dp) }
            if (debug) Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Flag("R", det?.r); Flag("A", det?.a); Flag("S", det?.s)
                Text("${"%.1f".format(fps)} fps", style = MaterialTheme.typography.labelMedium)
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

// ---------------------------------------------------------------- IR glint
/** Bright pinpoints that stay put while the phone moves slowly: a camera lens reflects the flash
 *  straight back, and a camera's IR LEDs show on the front camera (most have no IR filter). Works on
 *  the Y (brightness) plane only. Thresholds UNCALIBRATED: shiny screws and water drops glint too,
 *  which is why it says "Possible lens". */
class GlintDetector {
    data class Track(var x: Float, var y: Float, var hits: Int, var last: Int)
    private val tracks = ArrayList<Track>()
    private var frame = 0

    /** Returns glints as (x, y) in 0..1 of the upright image. */
    fun process(y: ByteArray, w: Int, h: Int, stride: Int, rotation: Int): List<Pair<Float, Float>> {
        frame++
        val cell = 4; val gw = w / cell; val gh = h / cell
        val peak = IntArray(gw * gh)
        var sum = 0L
        for (gy in 0 until gh) for (gx in 0 until gw) {
            var m = 0
            for (dy in 0 until cell) { val row = (gy * cell + dy) * stride + gx * cell; for (dx in 0 until cell) { val v = y[row + dx].toInt() and 0xFF; if (v > m) m = v } }
            peak[gy * gw + gx] = m; sum += m
        }
        val mean = sum / (gw * gh).toFloat()
        val hits = ArrayList<Pair<Int, Int>>()
        for (gy in 3 until gh - 3) for (gx in 3 until gw - 3) {
            val v = peak[gy * gw + gx]
            if (v < 235) continue
            var ring = 0; var n = 0; var bright = 0
            for (dy in -3..3) for (dx in -3..3) {
                val p = peak[(gy + dy) * gw + gx + dx]
                if (p >= 220) bright++
                if (kotlin.math.abs(dx) == 3 || kotlin.math.abs(dy) == 3) { ring += p; n++ }
            }
            // small (a few cells), much brighter than its surroundings, and a local maximum
            if (bright <= 4 && v - ring / n >= 90 && v >= mean + 80) {
                var isMax = true
                for (dy in -1..1) for (dx in -1..1) if (peak[(gy + dy) * gw + gx + dx] > v) isMax = false
                if (isMax) hits += gx to gy
            }
        }
        for ((gx, gy) in hits.take(12)) {
            val t = tracks.firstOrNull { kotlin.math.abs(it.x - gx) <= 3 && kotlin.math.abs(it.y - gy) <= 3 }
            if (t != null) { t.x = (t.x + gx) / 2; t.y = (t.y + gy) / 2; t.hits++; t.last = frame } else tracks += Track(gx.toFloat(), gy.toFloat(), 1, frame)
        }
        tracks.removeAll { frame - it.last > 6 }
        return tracks.filter { it.hits >= 4 && frame - it.last <= 2 }.sortedByDescending { it.hits }.take(3).map { t ->
            val nx = (t.x + 0.5f) / gw; val ny = (t.y + 0.5f) / gh
            when (rotation) { 90 -> (1 - ny) to nx; 180 -> (1 - nx) to (1 - ny); 270 -> ny to (1 - nx); else -> nx to ny }
        }
    }
}

@Composable
fun GlintScreen(onBack: () -> Unit, askCamera: (() -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var front by remember { mutableStateOf(false) }          // "IR LEDs · front cam"
    var glints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var aspect by remember { mutableStateOf(3f / 4f) }       // upright image width / height
    var saved by remember { mutableStateOf<String?>(null) }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    val exec = remember { Executors.newSingleThreadExecutor() }
    val view = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    if (granted) DisposableEffect(front) {
        val future = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        val detector = GlintDetector()
        future.addListener({
            val p = future.get(); provider = p
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
            val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(exec) { img ->
                val plane = img.planes[0]; val buf = plane.buffer
                val bytes = ByteArray(buf.remaining()); buf.get(bytes)
                val rot = img.imageInfo.rotationDegrees
                val g = detector.process(bytes, img.width, img.height, plane.rowStride, rot)
                aspect = if (rot % 180 == 0) img.width / img.height.toFloat() else img.height / img.width.toFloat()
                glints = if (front) g.map { (x, y) -> (1 - x) to y } else g      // the front preview is mirrored
                img.close()
            }
            runCatching {
                p.unbindAll()
                val cam = p.bindToLifecycle(owner, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis, capture)
                if (!front && cam.cameraInfo.hasFlashUnit()) cam.cameraControl.enableTorch(true)    // the flash that the lens reflects
            }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { runCatching { provider?.unbindAll() } }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            AndroidView({ view }, Modifier.fillMaxSize())
            // glints, mapped from the image into the FILL_CENTER preview
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val vw = constraints.maxWidth.toFloat(); val vh = constraints.maxHeight.toFloat()
                val scale = maxOf(vw / aspect, vh)                  // image height in px after the fill
                val iw = aspect * scale; val ih = scale
                val ox = (vw - iw) / 2; val oy = (vh - ih) / 2
                val density = LocalDensity.current
                glints.forEach { (x, y) ->
                    val px = ox + x * iw; val py = oy + y * ih
                    with(density) {
                        Box(Modifier.offset((px.toDp() - 40.dp), (py.toDp() - 40.dp)).size(80.dp)) {
                            Canvas(Modifier.fillMaxSize()) { drawCircle(Accent, size.minDimension / 2 - 4, center, style = Stroke(7f)) }
                        }
                        Text("Possible lens", color = TextHi, fontSize = 16.sp, modifier = Modifier.offset(px.toDp() - 60.dp, py.toDp() - 84.dp)
                            .background(Accent, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
            }
        } else Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("IR glint uses your camera and its flash to look for lens reflections. Nothing is recorded unless you save it.",
                color = TextMid, fontSize = 17.sp)
            Spacer(Modifier.height(16.dp))
            ActionButton("Allow camera", { askCamera { granted = ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED } })
        }
        Crosshair(Modifier.align(Alignment.Center))
        Column(Modifier.align(Alignment.TopCenter)) {
            ToolTop("IR glint · on", onBack) {
                Box(Modifier.size(52.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape).clickable { front = !front }, contentAlignment = Alignment.Center) {
                    Ico(Ic.FLIP, TextHi, 24.dp)
                }
            }
            Row(Modifier.align(Alignment.CenterHorizontally).background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(999.dp)).padding(5.dp)) {
                listOf("Lens glint · flash" to false, "IR LEDs · front cam" to true).forEach { (label, f) ->
                    Text(label, color = if (front == f) CocoBlack else TextHi, fontSize = 16.sp,
                        modifier = Modifier.background(if (front == f) LightPill else Color.Transparent, RoundedCornerShape(999.dp))
                            .clickable { front = f }.padding(horizontal = 16.dp, vertical = 9.dp))
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter)) {
            val n = glints.size
            ToolPanel(Ic.GLINT, if (n == 0) "Looking for lenses" else "$n possible lens${if (n == 1) "" else "es"}",
                saved ?: if (front) "Lights off. IR lights show as purple dots on the front camera." else "Keep the room dark. Sweep slowly at eye level.",
                "Save glint", onPrimary = {
                    val name = "glint-${System.currentTimeMillis()}.jpg"
                    val file = Log.photoFile(name) ?: return@ToolPanel
                    capture.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), ContextCompat.getMainExecutor(ctx),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(r: ImageCapture.OutputFileResults) { attachPhoto(name, if (n > 0) "Possible lens (IR glint)" else "IR glint photo"); saved = "Saved to your Log." }
                            override fun onError(e: ImageCaptureException) { saved = "Couldn't save the photo." }
                        })
                }, onOff = onBack, primaryEnabled = granted)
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

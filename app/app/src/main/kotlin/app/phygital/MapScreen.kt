package app.phygital

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Room map (docs/MAP.md): sketch the room, walk, measure a few spots by turning
// once at each, read where the signal was strongest. Words stay calm: a lead,
// not a verdict. Logic in Walk.kt, phone sensors in Motion.kt.

private const val MARGIN = 28f   // px around the room in the sketch

/** Sketch geometry: metres → pixels. */
private class Geo(size: Size, val w: Float, val h: Float) {
    val k = min((size.width - 2 * MARGIN) / w, (size.height - 2 * MARGIN) / h)
    val ox = (size.width - w * k) / 2
    val oy = (size.height - h * k) / 2
    fun px(x: Float, y: Float) = Offset(ox + x * k, oy + y * k)
    fun m(o: Offset) = Pair((o.x - ox) / k, (o.y - oy) / k)
}

@Composable
fun MapScreen(onTarget: (String) -> Unit, onFind: () -> Unit, onSave: () -> String?,
              motionStart: () -> Unit, motionStop: () -> Unit) {
    val w by Walk.roomW.collectAsStateWithLifecycle()
    val h by Walk.roomH.collectAsStateWithLifecycle()
    val step by Walk.stepLen.collectAsStateWithLifecycle()
    val started by Walk.started.collectAsStateWithLifecycle()
    val you by Walk.you.collectAsStateWithLifecycle()
    val heading by Walk.heading.collectAsStateWithLifecycle()
    val spots by Walk.spots.collectAsStateWithLifecycle()
    val cap by Walk.capture.collectAsStateWithLifecycle()
    val rotation by Walk.hasRotation.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val all by AppState.cands.collectAsStateWithLifecycle()
    val debug by AppState.debug.collectAsStateWithLifecycle()
    val link by AppState.link.collectAsStateWithLifecycle()

    // sensors only while this screen is open
    DisposableEffect(Unit) { motionStart(); onDispose { motionStop() } }
    LaunchedEffect(Unit) { while (true) { Walk.tick(System.currentTimeMillis()); delay(100) } }

    // leads shown like the "around" tab: below weight 30 only in debug
    val cands = if (debug) all else all.filter { it.weight >= 30 }
    val target = st?.mac?.takeIf { it.isNotBlank() && it != "-" }
    val sel = cands.firstOrNull { it.mac.equals(target, true) }
    val verdict = if (target != null) Walk.analyse(spots, target, sel?.radio ?: 'W') else null
    val measure = rememberTextMeasurer()
    // the tap handler is installed once (pointerInput(Unit)); this keeps it reading the current room size
    val tap by rememberUpdatedState(newValue = { o: Offset, size: Size ->
        val (x, y) = Geo(size, w, h).m(o)
        if (x in -0.2f..(w + 0.2f) && y in -0.2f..(h + 0.2f)) Walk.tapAt(x, y)
    })

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("room map", style = MaterialTheme.typography.titleLarge)
        if (link != LinkState.CONNECTED) Text("pair the board first (home)", style = MaterialTheme.typography.labelSmall)

        // which lead to map: choosing one makes it the locator target (fine readings)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (cands.isEmpty()) Text("no leads yet", style = MaterialTheme.typography.labelSmall)
            cands.forEach { c ->
                val on = c.mac.equals(target, true)
                Box(Modifier.border(if (on) 2.dp else 1.dp, if (on) Ink else Line, RoundedCornerShape(12.dp))
                    .clickable(enabled = cap == null) { onTarget(c.mac) }.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text("${if (c.radio == 'W') "wifi" else "bt"} · ${c.name}", style = MaterialTheme.typography.bodyMedium,
                        color = if (on) Ink else Faint)
                }
            }
        }

        // room size and step length: rough is fine, the map is relative
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Stepper("${"%.1f".format(w)} m wide", { Walk.roomW.value = max(2f, w - 0.5f) }, { Walk.roomW.value = min(15f, w + 0.5f) })
            Stepper("${"%.1f".format(h)} m deep", { Walk.roomH.value = max(2f, h - 0.5f) }, { Walk.roomH.value = min(15f, h + 0.5f) })
        }
        Stepper("step ${"%.2f".format(step)} m", { Walk.stepLen.value = max(0.4f, step - 0.05f) }, { Walk.stepLen.value = min(1.0f, step + 0.05f) })

        Canvas(Modifier.fillMaxWidth().aspectRatio((w + 0.6f) / (h + 0.6f))
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .pointerInput(Unit) { detectTapGestures { o -> tap(o, Size(size.width.toFloat(), size.height.toFloat())) } }) {
            val g = Geo(size, w, h)
            drawMap(g, spots, verdict, target)
            // you: dot, error circle, heading tick
            you?.let { p ->
                val c = g.px(p.x, p.y)
                drawCircle(Faint, p.err * g.k, c, style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
                drawCircle(if (cap != null) Alert else Ink, 9f, c)
                heading?.let { hd ->
                    val a = Math.toRadians(hd.toDouble())
                    drawLine(Ink, c, c + Offset((28 * sin(a)).toFloat(), (-28 * cos(a)).toFloat()), 4f)
                }
            }
            spots.forEach { s ->
                drawText(measure, "${s.n}", g.px(s.x, s.y) + Offset(-26f, -34f), TextStyle(fontSize = 11.sp, color = Faint))
            }
        }

        // what to do now
        val c = cap
        when {
            c != null -> {
                val pct = if (rotation) (c.turned / TURN_DEG).coerceIn(0f, 1f) else 0f
                Text(if (rotation) "turn slowly, all the way round: ${c.turned.toInt()}° of 360°"
                     else "turn slowly once (8 s)", style = MaterialTheme.typography.titleMedium)
                if (rotation) Bar(pct, if (c.tooFast) Alert else Ink)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (c.tooFast) "slower" else "${c.readings} readings", style = MaterialTheme.typography.labelSmall,
                        color = if (c.tooFast) Alert else Faint)
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { Walk.finish(System.currentTimeMillis()) }) { Text("stop here") }
                    OutlinedButton(onClick = { Walk.cancel() }) { Text("cancel") }
                }
            }
            !started -> {
                Text(if (you == null) "Tap where you are on the sketch." else "Face the far wall (top of the sketch), then start.",
                    style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { Walk.start() }, enabled = you != null && rotation) { Text("start") }
                    if (!rotation) Text("no rotation sensor: tap each spot instead", style = MaterialTheme.typography.labelSmall)
                }
                // without a rotation sensor the walk still works: tap, then measure
                if (!rotation && you != null) OutlinedButton(onClick = { Walk.started.value = true }) { Text("tap-only walk") }
            }
            else -> {
                Text("Hold the phone and the board together, the board's antenna above the phone. " +
                    "Walk to a spot: the dot follows your steps. Tap the sketch if it's wrong.",
                    style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { target?.let { Walk.beginCapture(it, System.currentTimeMillis()) } },
                        enabled = target != null && you != null) { Text("measure here") }
                    OutlinedButton(onClick = { Walk.undo() }, enabled = spots.isNotEmpty()) { Text("undo") }
                    OutlinedButton(onClick = { Walk.clear() }) { Text("clear") }
                }
            }
        }

        // the answer, for the selected lead
        if (verdict != null && started) Card {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(verdict.head, style = MaterialTheme.typography.titleLarge, color = if (verdict.hot) Alert else Ink)
                Text(verdict.body, style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val fine = spots.count { it.value(target!!)?.fine == true }
                    Text("${spots.size} spots" + (verdict.spread?.let { " · spread $it dB" } ?: "") + " · $fine fine",
                        style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = onFind, enabled = verdict.best != null) { Text("find") }
                }
                Text("A lead, not a verdict. Signal strength shows a region, never an exact spot.",
                    style = MaterialTheme.typography.labelSmall)
            }
        }
        if (spots.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { onSave() }) { Text("save walk") }
            Spacer(Modifier.padding(4.dp))
            Text("for the laptop: stays on the phone", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun Stepper(label: String, minus: () -> Unit, plus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("–", Modifier.border(1.dp, Line, RoundedCornerShape(8.dp)).clickable { minus() }.padding(horizontal = 10.dp, vertical = 2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
        Text("+", Modifier.border(1.dp, Line, RoundedCornerShape(8.dp)).clickable { plus() }.padding(horizontal = 10.dp, vertical = 2.dp))
    }
}

/** Room, shading, spots, bearing arrows. */
private fun DrawScope.drawMap(g: Geo, spots: List<WalkSpot>, v: Verdict?, mac: String?) {
    // shading: inverse-distance weighting of the spot readings, only near measured spots
    if (v != null && v.points.isNotEmpty() && v.max != null) {
        val cell = 0.15f
        var gx = cell / 2
        while (gx < g.w) {
            var gy = cell / 2
            while (gy < g.h) {
                var num = 0.0; var den = 0.0; var near = false
                for ((s, sv) in v.points) {
                    val d = hypot(gx - s.x, gy - s.y)
                    if (d < REACH_M) near = true
                    val wt = 1.0 / max(d, 0.1f).toDouble().let { it * it }
                    num += wt * sv.v; den += wt
                }
                if (near) {
                    val rel = (num / den - v.max).toFloat()
                    val a = max(0f, 1 + rel / 12f)
                    val col = when {
                        v.rough || (v.spread ?: 0) < SAME_DB -> Color(0f, 0f, 0f, 0.05f)
                        v.hot -> Alert.copy(alpha = 0.08f + 0.6f * a)
                        else -> Ink.copy(alpha = 0.03f + 0.22f * a)    // "maybe not in this room": no alarm colour
                    }
                    drawRect(col, g.px(gx - cell / 2, gy - cell / 2), Size(cell * g.k + 1, cell * g.k + 1))
                }
                gy += cell
            }
            gx += cell
        }
    }
    drawRect(Ink, g.px(0f, 0f), Size(g.w * g.k, g.h * g.k), style = Stroke(4f))
    for (s in spots) {
        val c = g.px(s.x, s.y)
        val sv = mac?.let { s.value(it) }
        val isBest = v?.best?.n == s.n
        if (isBest) drawCircle(if (v?.hot == true) Alert else Ink, 22f, c, style = Stroke(3f))
        when {
            sv == null -> drawCircle(Soft, 10f, c, style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))))
            sv.fine -> drawCircle(if (isBest && v?.hot == true) Alert else Ink, 10f, c)
            else -> drawCircle(Ink, 10f, c, style = Stroke(2.5f))     // hollow: coarse DEV value
        }
        // bearing arrow: which way the strongest reading came from (fine readings only)
        if (mac != null && s.target.equals(mac, true)) s.bearing(Walk.yaw0)?.let { b ->
            val a = Math.toRadians(b.toDouble())
            val dir = Offset(sin(a).toFloat(), -cos(a).toFloat())
            val tip = c + dir * (0.7f * g.k)
            drawLine(Alert, c + dir * 14f, tip, 3f)
            val back = Offset(-dir.y, dir.x)
            drawLine(Alert, tip, tip - dir * 12f + back * 7f, 3f)
            drawLine(Alert, tip, tip - dir * 12f - back * 7f, 3f)
        }
    }
}

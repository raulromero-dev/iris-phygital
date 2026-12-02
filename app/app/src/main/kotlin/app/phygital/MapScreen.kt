package app.phygital

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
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

// Room map (docs/MAP.md, Aaron): sketch the room, walk, measure a few spots by turning
// once at each, read where the signal was strongest. Since Draft 3 (2026-12-01) it is the
// ROOM MAP card inside Locate (Locate.kt), as the iPhone has had it since look v2; the walk's
// steps are Locate's Sweep guide. Logic in Walk.kt, phone sensors in Motion.kt; nothing here
// changes what counts as a suspect.

private const val MARGIN = 28f   // px around the room in the sketch

/** Sketch geometry: metres → pixels. */
private class Geo(size: Size, val w: Float, val h: Float) {
    val k = min((size.width - 2 * MARGIN) / w, (size.height - 2 * MARGIN) / h)
    val ox = (size.width - w * k) / 2
    val oy = (size.height - h * k) / 2
    fun px(x: Float, y: Float) = Offset(ox + x * k, oy + y * k)
    fun m(o: Offset) = Pair((o.x - ox) / k, (o.y - oy) / k)
}

/** The room sketch inside Locate's ROOM MAP card (Draft 3, 2026-12-01; was its own screen): the
 *  walk's spots and shading for `mac`, "you" with your facing cone; tap where you are. The room's
 *  size and the step length sit under it (rough is fine: the map is relative). */
@Composable
fun RoomMap(mac: String?) {
    val w by Walk.roomW.collectAsStateWithLifecycle()
    val h by Walk.roomH.collectAsStateWithLifecycle()
    val step by Walk.stepLen.collectAsStateWithLifecycle()
    val you by Walk.you.collectAsStateWithLifecycle()
    val heading by Walk.heading.collectAsStateWithLifecycle()
    val spots by Walk.spots.collectAsStateWithLifecycle()
    val cap by Walk.capture.collectAsStateWithLifecycle()
    val all by AppState.cands.collectAsStateWithLifecycle()
    val sel = all.firstOrNull { it.mac.equals(mac, true) }
    val verdict = if (mac != null) Walk.analyse(spots, mac, sel?.radio ?: 'W') else null
    val measure = rememberTextMeasurer()
    // the tap handler is installed once (pointerInput(Unit)); this keeps it reading the current room size
    val tap by rememberUpdatedState(newValue = { o: Offset, size: Size ->
        val (x, y) = Geo(size, w, h).m(o)
        if (x in -0.2f..(w + 0.2f) && y in -0.2f..(h + 0.2f)) Walk.tapAt(x, y)
    })
    Canvas(Modifier.fillMaxWidth().aspectRatio((w + 0.6f) / (h + 0.6f))
        .background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(18.dp))
        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
        .pointerInput(Unit) { detectTapGestures { o -> tap(o, Size(size.width.toFloat(), size.height.toFloat())) } }) {
        val g = Geo(size, w, h)
        drawMap(g, spots, verdict, mac)
        // you: facing cone, error circle, dot (the frame's white dot with a dark ring)
        you?.let { p ->
            val ctr = g.px(p.x, p.y)
            heading?.let { hd ->
                val a = Math.toRadians(hd.toDouble())
                val dir = Offset(sin(a).toFloat(), -cos(a).toFloat())
                val side = Offset(-dir.y, dir.x)
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(ctr.x, ctr.y)
                    val tip = ctr + dir * (1.4f * g.k)
                    lineTo(tip.x + side.x * 0.6f * g.k, tip.y + side.y * 0.6f * g.k)
                    lineTo(tip.x - side.x * 0.6f * g.k, tip.y - side.y * 0.6f * g.k)
                    close()
                }
                drawPath(path, Color.White.copy(alpha = 0.22f))
            }
            drawCircle(Color.White.copy(alpha = 0.5f), p.err * g.k, ctr, style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
            drawCircle(Color.White.copy(alpha = 0.25f), 30f, ctr)
            drawCircle(if (cap != null) Accent else Paper, 17f, ctr); drawCircle(CocoBlack, 11f, ctr)
        }
        spots.forEach { s ->
            drawText(measure, "${s.n}", g.px(s.x, s.y) + Offset(-26f, -34f), TextStyle(fontSize = 11.sp, color = TextMid))
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stepper("${"%.1f".format(w)} m wide", { Walk.roomW.value = max(2f, w - 0.5f) }, { Walk.roomW.value = min(15f, w + 0.5f) }, Modifier.weight(1f))
        Stepper("${"%.1f".format(h)} m deep", { Walk.roomH.value = max(2f, h - 0.5f) }, { Walk.roomH.value = min(15f, h + 0.5f) }, Modifier.weight(1f))
        Stepper("${"%.2f".format(step)} m step", { Walk.stepLen.value = max(0.4f, step - 0.05f) }, { Walk.stepLen.value = min(1.0f, step + 0.05f) }, Modifier.weight(1.1f))
    }
}

@Composable
private fun Progress(pct: Float, color: Color) {
    Box(Modifier.fillMaxWidth().height(6.dp).background(Line, Pill)) {
        Box(Modifier.fillMaxWidth(pct.coerceIn(0.02f, 1f)).height(6.dp).background(color, Pill))
    }
}

@Composable
private fun Stepper(label: String, minus: () -> Unit, plus: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.background(Glass, Pill).border(1.dp, GlassEdge, Pill).padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).background(Tile, CircleShape).clickable { minus() }, contentAlignment = Alignment.Center) { Text("–", color = Navy, fontWeight = FontWeight.Bold) }
        Text(label, style = MaterialTheme.typography.labelMedium, color = Navy, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Box(Modifier.size(26.dp).background(Tile, CircleShape).clickable { plus() }, contentAlignment = Alignment.Center) { Text("+", color = Navy, fontWeight = FontWeight.Bold) }
    }
}

/** Grid, room outline with corner marks, shading, spots, bearing arrows (the Figma ROOM MAP card). */
private fun DrawScope.drawMap(g: Geo, spots: List<WalkSpot>, v: Verdict?, mac: String?) {
    // faint grid every half metre
    var gx = 0f
    while (gx <= g.w + 0.01f) { val p = g.px(gx, 0f); drawLine(Line, p, g.px(gx, g.h), 1f); gx += 0.5f }
    var gy = 0f
    while (gy <= g.h + 0.01f) { val p = g.px(0f, gy); drawLine(Line, p, g.px(g.w, gy), 1f); gy += 0.5f }
    // shading: inverse-distance weighting of the spot readings, only near measured spots
    if (v != null && v.points.isNotEmpty() && v.max != null) {
        val cell = 0.15f
        var cx = cell / 2
        while (cx < g.w) {
            var cy = cell / 2
            while (cy < g.h) {
                var num = 0.0; var den = 0.0; var near = false
                for ((s, sv) in v.points) {
                    val d = hypot(cx - s.x, cy - s.y)
                    if (d < REACH_M) near = true
                    val wt = 1.0 / max(d, 0.1f).toDouble().let { it * it }
                    num += wt * sv.v; den += wt
                }
                if (near) {
                    val rel = (num / den - v.max).toFloat()
                    val a = max(0f, 1 + rel / 12f)
                    val col = when {
                        v.rough || (v.spread ?: 0) < SAME_DB -> Navy.copy(alpha = 0.05f)
                        v.hot -> Ember.copy(alpha = 0.08f + 0.55f * a)
                        else -> Navy.copy(alpha = 0.03f + 0.22f * a)    // "maybe not in this room": no alarm colour
                    }
                    drawRect(col, g.px(cx - cell / 2, cy - cell / 2), Size(cell * g.k + 1, cell * g.k + 1))
                }
                cy += cell
            }
            cx += cell
        }
    }
    drawRect(Navy, g.px(0f, 0f), Size(g.w * g.k, g.h * g.k), style = Stroke(4f))
    // corner marks: filled when a spot was measured within 1 m of that corner
    for ((cxm, cym) in listOf(0f to 0f, g.w to 0f, 0f to g.h, g.w to g.h)) {
        val done = spots.any { hypot(it.x - cxm, it.y - cym) < 1f }
        val p = g.px(cxm, cym)
        if (done) {
            drawCircle(Paper, 15f, p)
            drawLine(CocoBlack, p + Offset(-6f, 0f), p + Offset(-1.5f, 4.5f), 2.5f); drawLine(CocoBlack, p + Offset(-1.5f, 4.5f), p + Offset(6.5f, -4.5f), 2.5f)
        } else drawCircle(Paper, 13f, p, style = Stroke(3f))
    }
    for (s in spots) {
        val ctr = g.px(s.x, s.y)
        val sv = mac?.let { s.value(it) }
        val isBest = v?.best?.n == s.n
        if (isBest) drawCircle(if (v?.hot == true) Ember else Navy, 22f, ctr, style = Stroke(3f))
        when {
            sv == null -> drawCircle(Faint, 10f, ctr, style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))))
            sv.fine -> drawCircle(if (isBest && v?.hot == true) Ember else Navy, 10f, ctr)
            else -> drawCircle(Navy, 10f, ctr, style = Stroke(2.5f))     // hollow: coarse DEV value
        }
        // bearing arrow: which way the strongest reading came from (fine readings only)
        if (mac != null && s.target.equals(mac, true)) s.bearing(Walk.yaw0)?.let { b ->
            val a = Math.toRadians(b.toDouble())
            val dir = Offset(sin(a).toFloat(), -cos(a).toFloat())
            val tip = ctr + dir * (0.7f * g.k)
            drawLine(Ember, ctr + dir * 14f, tip, 3f)
            val back = Offset(-dir.y, dir.x)
            drawLine(Ember, tip, tip - dir * 12f + back * 7f, 3f)
            drawLine(Ember, tip, tip - dir * 12f - back * 7f, 3f)
        }
    }
}

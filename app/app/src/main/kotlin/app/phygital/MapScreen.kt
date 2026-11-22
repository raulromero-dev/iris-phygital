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
// once at each, read where the signal was strongest. Opened from Sweep's "Room map"
// card, drawn as the Figma Sweep screen's ROOM MAP card (grid, corner marks, "you"
// dot with its facing cone, ember shading, calm words). Logic in Walk.kt, phone
// sensors in Motion.kt; nothing here changes what counts as a suspect.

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
fun MapScreen(onBack: () -> Unit, onTarget: (String) -> Unit, onFind: () -> Unit, onSave: () -> String?,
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

    // leads shown like Sweep: below weight 30 only in debug
    val cands = if (debug) all else all.filter { it.weight >= Log.SUSPECT }
    val target = st?.mac?.takeIf { it.isNotBlank() && it != "-" }
    val sel = cands.firstOrNull { it.mac.equals(target, true) }
    val verdict = if (target != null) Walk.analyse(spots, target, sel?.radio ?: 'W') else null
    val guide = target?.let { Walk.guide(spots, it) }
    val measure = rememberTextMeasurer()
    // the tap handler is installed once (pointerInput(Unit)); this keeps it reading the current room size
    val tap by rememberUpdatedState(newValue = { o: Offset, size: Size ->
        val (x, y) = Geo(size, w, h).m(o)
        if (x in -0.2f..(w + 0.2f) && y in -0.2f..(h + 0.2f)) Walk.tapAt(x, y)
    })
    val c = cap

    Backdrop(verdict?.hot == true) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)
            .padding(top = 16.dp, bottom = TAB_BAR_SPACE),   // scrolls under the floating tab bar
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).background(Glass, CircleShape).border(1.dp, GlassEdge, CircleShape).clickable(onClick = onBack),
                    contentAlignment = Alignment.Center) { Ico(Ic.BACK, Navy, 20.dp) }
                Column {
                    Eyebrow(if (link == LinkState.CONNECTED) "Walk the room" else "Pair the companion first", if (link == LinkState.CONNECTED) Slate else Amber)
                    Text("Room map", style = MaterialTheme.typography.headlineMedium)
                }
            }

            // which lead to map: choosing one makes it the locator target (fine readings)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cands.isEmpty()) Text("No leads yet.", style = MaterialTheme.typography.bodySmall)
                cands.forEach { cd ->
                    Chip(cd.name, cd.mac.equals(target, true), { onTarget(cd.mac) }, if (cd.radio == 'W') Ic.WIFI else Ic.BT, enabled = c == null)
                }
            }

            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Eyebrow("Room map"); Spacer(Modifier.weight(1f))
                    Text("${spots.size} spot${if (spots.size == 1) "" else "s"} measured", style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(10.dp))
                Canvas(Modifier.fillMaxWidth().aspectRatio((w + 0.6f) / (h + 0.6f))
                    .background(Paper.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .pointerInput(Unit) { detectTapGestures { o -> tap(o, Size(size.width.toFloat(), size.height.toFloat())) } }) {
                    val g = Geo(size, w, h)
                    drawMap(g, spots, verdict, target)
                    // you: facing cone, error circle, dot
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
                            drawPath(path, Sky.copy(alpha = 0.25f))
                        }
                        drawCircle(Faint, p.err * g.k, ctr, style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
                        drawCircle(Paper, 13f, ctr); drawCircle(if (c != null) Ember else Sky, 9f, ctr)
                    }
                    spots.forEach { s ->
                        drawText(measure, "${s.n}", g.px(s.x, s.y) + Offset(-26f, -34f), TextStyle(fontSize = 11.sp, color = Slate))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(Sky, 7); Text("you + facing", style = MaterialTheme.typography.labelMedium)
                    Dot(Ember, 7); Text("signal strength", style = MaterialTheme.typography.labelMedium)
                    Dot(Navy, 7); Text("spot measured", style = MaterialTheme.typography.labelMedium)
                }
            }

            // room size and step length: rough is fine, the map is relative
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stepper("${"%.1f".format(w)} m wide", { Walk.roomW.value = max(2f, w - 0.5f) }, { Walk.roomW.value = min(15f, w + 0.5f) }, Modifier.weight(1f))
                Stepper("${"%.1f".format(h)} m deep", { Walk.roomH.value = max(2f, h - 0.5f) }, { Walk.roomH.value = min(15f, h + 0.5f) }, Modifier.weight(1f))
                Stepper("${"%.2f".format(step)} m step", { Walk.stepLen.value = max(0.4f, step - 0.05f) }, { Walk.stepLen.value = min(1.0f, step + 0.05f) }, Modifier.weight(1.1f))
            }

            // what to do now, as the Sweep guide card
            GlassCard {
                Eyebrow("Walk guide")
                Spacer(Modifier.height(8.dp))
                when {
                    c != null -> {
                        val pct = if (rotation) (c.turned / TURN_DEG).coerceIn(0f, 1f) else 0f
                        Text(if (rotation) "Turn slowly, all the way round" else "Turn slowly once, about 8 s", style = MaterialTheme.typography.titleMedium)
                        Text(if (rotation) "${c.turned.toInt()}° of 360° · ${if (c.tooFast) "slower" else "${c.readings} readings"}" else "${c.readings} readings",
                            style = MaterialTheme.typography.bodySmall, color = if (c.tooFast) Ember else Slate)
                        if (rotation) { Spacer(Modifier.height(8.dp)); Progress(pct, if (c.tooFast) Ember else Navy) }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Stop here", { Walk.finish(System.currentTimeMillis()) }, Modifier.weight(1f), filled = false)
                            PillButton("Cancel", { Walk.cancel() }, Modifier.weight(1f), filled = false, color = Slate)
                        }
                    }
                    // guided walk (Walk.guide, 2026-11-20): start in the middle; no tap needed
                    !started -> {
                        Text("Stand in the middle, face the far wall", style = MaterialTheme.typography.titleMedium)
                        Text(if (you == null) "The far wall is the top of the sketch. Not in the middle? Tap where you are."
                             else if (rotation) "Turns and steps are tracked from here." else "No rotation sensor: tap each spot.",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                        if (rotation) PillButton("Start the walk", { Walk.start() }, Modifier.fillMaxWidth(), trailing = Ic.ARROW)
                        else PillButton("Tap-only walk", { Walk.start() }, Modifier.fillMaxWidth(), trailing = Ic.ARROW)
                    }
                    else -> {
                        Text(guide?.head ?: "Pick a lead above", style = MaterialTheme.typography.titleMedium,
                            color = if (guide?.close == true) Ember else Navy)
                        Text(guide?.body ?: "Choosing one makes Phygital follow it.", style = MaterialTheme.typography.bodySmall)
                        // live direction: the arrow's bearing against where the phone faces now (same frame, both from yaw0),
                        // shown only near the spot the arrow belongs to, since it was measured there
                        val g = guide
                        val near = g?.at != null && you != null && hypot(you!!.x - g.at.x, you!!.y - g.at.y) < GUIDE_STEP_M + 0.5f
                        if (g?.bearing != null && heading != null && near && !g.close) {
                            val d = norm180(g.bearing - heading!!)
                            Spacer(Modifier.height(6.dp))
                            Text(when { kotlin.math.abs(d) < AHEAD_DEG -> "Straight ahead"
                                        d < 0 -> "Turn left ${(-d).toInt()}°" else -> "Turn right ${d.toInt()}°" },
                                style = MaterialTheme.typography.titleLarge, color = Ember)
                        }
                        Spacer(Modifier.height(12.dp))
                        if (g?.close == true) { PillButton("Find", onFind, Modifier.fillMaxWidth(), icon = Ic.LOCATE); Spacer(Modifier.height(8.dp)) }
                        PillButton("Measure here", { target?.let { Walk.beginCapture(it, System.currentTimeMillis()) } }, Modifier.fillMaxWidth(),
                            enabled = target != null && you != null, icon = Ic.LOCATE)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Undo", { Walk.undo() }, Modifier.weight(1f), filled = false, enabled = spots.isNotEmpty())
                            PillButton("Clear", { Walk.clear() }, Modifier.weight(1f), filled = false, color = Slate)
                        }
                    }
                }
            }

            // the answer, for the selected lead
            if (verdict != null && started) GlassCard {
                Text(verdict.head.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge, color = if (verdict.hot) Ember else Navy)
                Spacer(Modifier.height(4.dp))
                Text(verdict.body, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val fine = spots.count { it.value(target!!)?.fine == true }
                    Text("${spots.size} spots" + (verdict.spread?.let { " · spread $it dB" } ?: "") + " · $fine fine",
                        style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    if (verdict.best != null) PillButton("Find", onFind, icon = Ic.LOCATE)
                }
                Spacer(Modifier.height(6.dp))
                Text("A lead, not a verdict.", style = MaterialTheme.typography.labelMedium)
            }
            if (spots.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Save walk", { onSave() }, filled = false, icon = Ic.DOWNLOAD)
                Text("Stays on the phone.", style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(4.dp))
        }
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
        Box(Modifier.size(26.dp).background(Color(0xFFE6EDF7), CircleShape).clickable { minus() }, contentAlignment = Alignment.Center) { Text("–", color = Navy, fontWeight = FontWeight.Bold) }
        Text(label, style = MaterialTheme.typography.labelMedium, color = Navy, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Box(Modifier.size(26.dp).background(Color(0xFFE6EDF7), CircleShape).clickable { plus() }, contentAlignment = Alignment.Center) { Text("+", color = Navy, fontWeight = FontWeight.Bold) }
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
        drawCircle(if (done) Navy else Paper, 11f, p)
        drawCircle(if (done) Navy else Faint, 11f, p, style = Stroke(2f, pathEffect = if (done) null else PathEffect.dashPathEffect(floatArrayOf(4f, 4f))))
        if (done) { drawLine(Paper, p + Offset(-5f, 0f), p + Offset(-1f, 4f), 2.5f); drawLine(Paper, p + Offset(-1f, 4f), p + Offset(6f, -4f), 2.5f) }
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

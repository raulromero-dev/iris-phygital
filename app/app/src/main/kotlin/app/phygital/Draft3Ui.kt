package app.phygital

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

// Draft 3 pieces (docs/design/draft3-2026-12-02, 2026-12-01), shared by the redesigned screens.
// Port: Draft3Ui.swift. Colours come from Theme.kt; the frames' darker "list" cards are Dark.

val Dark = Color.Black.copy(alpha = 0.42f)                      // "Found in this room", sheets' cards
val SheetBg = Color(0xFF1B1D1A)

/** Page title: caps eyebrow, then a back chevron and the big title; something on the right. */
@Composable
fun Header(eyebrow: String, title: String, onBack: (() -> Unit)? = null, onTitle: (() -> Unit)? = null,
           right: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (eyebrow.isNotEmpty()) Text(eyebrow.uppercase(), style = MaterialTheme.typography.labelSmall, color = HeadInkSoft, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = if (onTitle != null) Modifier.clickable(onClick = onTitle) else Modifier) {
                if (onBack != null) Box(Modifier.size(32.dp, 44.dp).clickable(onClick = onBack), contentAlignment = Alignment.CenterStart) {
                    Ico(Ic.BACK_CHEV, HeadInk, 26.dp, stroke = 2.2f)
                }
                Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                if (onTitle != null) Ico(Ic.EDIT, HeadInkSoft, 16.dp)
            }
        }
        right()
    }
}

/** The companion as the header pill: "● Device" (its name), "● Searching", "● No device".
 *  The frames add the battery ("▭ 72 %"); the board doesn't report one yet, so it is left out. */
@Composable
fun DevicePill(onPair: () -> Unit, onOpen: () -> Unit) {
    val link by AppState.link.collectAsStateWithLifecycle()
    val name = companionName()
    val (text, dot) = when (link) {
        LinkState.CONNECTED -> short(name ?: "Device") to Good
        LinkState.SEARCHING -> "Searching" to Warn
        else -> "No device" to Warn
    }
    Row(Modifier.background(Solid, RoundedCornerShape(999.dp)).clickable { if (link == LinkState.OFF) onPair() else onOpen() }
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Dot(dot, 8)
        Text(text, color = TextHi, fontSize = 16.sp)
    }
}

/** Four signal bars, filled by RSSI (the board's −90…−30 scale). */
@Composable
fun SignalBars(rssi: Int, color: Color = TextHi, height: Int = 18) {
    val n = when { rssi > -55 -> 4; rssi > -65 -> 3; rssi > -75 -> 2; else -> 1 }
    Row(horizontalArrangement = Arrangement.spacedBy(2.5.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 1..4) Box(Modifier.width(4.5.dp).height((height * (0.35f + 0.65f * i / 4f)).dp)
            .background(if (i <= n) color else color.copy(alpha = 0.25f), RoundedCornerShape(1.5.dp)))
    }
}

/** What the four-petal hero says (Sweep's flower). */
sealed class Flower {
    object NoDevice : Flower()
    object Ready : Flower()
    data class Scanning(val pct: Float) : Flower()
    data class Result(val risk: Risk?, val n: Int) : Flower()
}

/** The Draft 3 flower: four outlined petals, a disc in the middle; `petal` (0 ahead, 1 right,
 *  2 behind, 3 left) is drawn in pink when the walk knows where the strongest signal is. */
@Composable
fun PetalFlower(mode: Flower, petal: Int? = null, modifier: Modifier = Modifier) {
    val spin = rememberInfiniteTransition(label = "spin")
    val turn by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "turn")
    Box(modifier.fillMaxWidth().aspectRatio(1.18f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1.18f)) {
            val u = size.height / 380f
            val c = center
            val dashed = mode is Flower.NoDevice
            val petals = listOf(Offset(0f, -1f), Offset(1f, 0f), Offset(0f, 1f), Offset(-1f, 0f))
            petals.forEachIndexed { i, d ->
                val pc = Offset(c.x + d.x * 112 * u, c.y + d.y * 112 * u)
                drawCircle(Color.White.copy(alpha = 0.10f), 78 * u, pc)
                drawCircle(if (petal == i) Accent else Color.White.copy(alpha = 0.32f), 78 * u, pc,
                    style = Stroke((if (petal == i) 3f else 1.2f) * u * 2, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null))
            }
            val r = 120 * u
            when (mode) {
                is Flower.Result -> if (mode.risk != null) {
                    val col = when (mode.risk) { Risk.HIGH -> Accent; Risk.MEDIUM -> Warn; else -> SilverFern }
                    drawCircle(col.copy(alpha = 0.35f), r + 18 * u, c, style = Stroke(1.5f * u * 2))
                    drawCircle(col, r, c)
                } else drawCircle(Color(0xFF2F4A3E), r, c)
                is Flower.Scanning -> {
                    drawCircle(Solid, r, c)
                    drawCircle(Color.White.copy(alpha = 0.10f), r - 14 * u, c, style = Stroke(7 * u))
                    drawArc(Accent, -90f, 360f * mode.pct.coerceAtLeast(0.01f), false, Offset(c.x - r + 14 * u, c.y - r + 14 * u),
                        Size(2 * (r - 14 * u), 2 * (r - 14 * u)), style = Stroke(7 * u, cap = StrokeCap.Round))
                }
                Flower.Ready -> { drawCircle(Solid, r, c); drawCircle(Color.White.copy(alpha = 0.12f), r - 14 * u, c, style = Stroke(5 * u)) }
                Flower.NoDevice -> drawCircle(Solid, r * 0.92f, c)
            }
            if (mode is Flower.Scanning) drawArc(Color.White.copy(alpha = 0.08f), turn, 40f, true, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val (big, small) = when (mode) {
                Flower.NoDevice -> "Pair a device" to "to start scanning"
                Flower.Ready -> "Start" to "Tap to sweep"
                is Flower.Scanning -> "${(mode.pct * 100).toInt()}%" to "Scanning room"
                is Flower.Result -> when (mode.risk) {
                    null -> "All clear" to "Nothing found"
                    else -> "${mode.risk.label} risk" to "${mode.n} device${if (mode.n == 1) "" else "s"} found"
                }
            }
            Text(big, color = TextHi, fontSize = when (mode) { Flower.NoDevice -> 26.sp; Flower.Ready -> 44.sp; is Flower.Scanning -> 46.sp; else -> 34.sp },
                fontWeight = FontWeight.Medium)
            Text(small, color = TextHi.copy(alpha = 0.85f), fontSize = 17.sp)
        }
    }
}

/** The line under the flower: an icon and a short hint ("Hold your phone at chest height"). */
@Composable
fun HintLine(text: String, ic: Ic = Ic.SWEEP, color: Color = Accent) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Ico(ic, color, 18.dp); Spacer(Modifier.width(10.dp))
        Text(text, color = TextHi, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    }
}

/** IR glint / Thermal: the tool cards under Sweep and Locate. */
@Composable
fun ToolTile(ic: Ic, tag: String, title: String, sub: String, modifier: Modifier, enabled: Boolean = true, hot: Boolean = false, onClick: () -> Unit) {
    Column(modifier.background(Dark, CardShape).border(1.dp, GlassEdge, CardShape).clickable(enabled = enabled, onClick = onClick)
        .padding(16.dp).alpha(if (enabled) 1f else 0.6f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(if (hot) Accent else Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Ico(ic, TextHi, 22.dp)
            }
            Spacer(Modifier.weight(1f))
            Text(tag.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp, color = TextMid,
                modifier = Modifier.background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(999.dp)).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Ico(Ic.ARROW, TextHi, 18.dp)
        }
        Text(sub, style = MaterialTheme.typography.bodySmall, color = if (hot) AccentText else TextMid, maxLines = 2)
    }
}

@Composable
fun Tools(onGlint: () -> Unit, onThermal: () -> Unit, heat: Int = 0) {
    val glintOn by Prefs.glint.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (glintOn) ToolTile(Ic.GLINT, "Phone", "IR glint", "Spot camera lenses", Modifier.weight(1f), onClick = onGlint)
        ToolTile(Ic.THERMO, "Device", "Thermal", when { st?.thermal == false -> "No camera on the device"; heat >= 1 -> "Warm spot"; else -> "See warm electronics" },
            Modifier.weight(1f), hot = heat >= 1, onClick = onThermal)
    }
}

/** "Dismissed signal · saved to your Log   View" (white) / "Located threat · …" (pink). */
@Composable
fun SaveToast(t: SweepRun.Toast, onView: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().background(if (t.threat) Accent else LightPill, RoundedCornerShape(999.dp)).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val fg = if (t.threat) TextHi else CocoBlack
        Ico(Ic.CHECK, fg, 18.dp); Spacer(Modifier.width(12.dp))
        Text(t.text, color = fg, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1)
        Text("View", color = if (t.threat) CocoBlack else Wineberry, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable(onClick = onView).padding(start = 8.dp))
    }
}

enum class Btn { LIGHT, ACCENT, GHOST, DARK }

/** The frames' big uppercase buttons: FOUND IT (light), MARK AS THREAT (pink), NOT NOW (outlined). */
@Composable
fun ActionButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, style: Btn = Btn.LIGHT, icon: Ic? = null, enabled: Boolean = true) {
    val (bg, fg) = when (style) { Btn.LIGHT -> LightPill to CocoBlack; Btn.ACCENT -> Accent to TextHi; Btn.GHOST -> Color.Transparent to TextHi; Btn.DARK -> Solid to TextHi }
    Row(modifier.height(58.dp).alpha(if (enabled) 1f else 0.45f).background(bg, RoundedCornerShape(999.dp))
        .then(if (style == Btn.GHOST) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(999.dp)) else Modifier)
        .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (icon != null) { Ico(icon, if (style == Btn.ACCENT) TextHi else fg, 17.dp); Spacer(Modifier.width(8.dp)) }
        // the frames' caps: 15 sp with a little tracking fits "MARK AS THREAT" in half the width
        Text(text.uppercase(), color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, maxLines = 1, softWrap = false)
    }
}

/** A numbered step: pink disc, title, body (Sweep guide, pairing). */
@Composable
fun StepRow(n: String, title: String, body: String? = null, disc: Color = Accent, titleColor: Color = TextHi) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(32.dp).background(disc, CircleShape), contentAlignment = Alignment.Center) {
            Text(n, color = TextHi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = titleColor, fontSize = 19.sp)
            if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = TextMid)
        }
    }
}

/** Dashes for a step count: done white, current white, the rest faint (Sweep guide, Manual check). */
@Composable
fun StepDashes(total: Int, done: Int, color: Color = TextHi) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(total) { i -> Box(Modifier.weight(1f).height(4.dp).background(if (i < done) color else Color.White.copy(alpha = 0.18f), RoundedCornerShape(2.dp))) }
    }
}

@Composable
fun Italic(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, color = TextMid, modifier = modifier)

/** The frames' bottom sheets: dark, a grab bar, a title, the body, two buttons. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SheetBg, scrimColor = Color.Black.copy(alpha = 0.55f), dragHandle = {
            Box(Modifier.padding(top = 12.dp).size(44.dp, 5.dp).background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(3.dp)))
        }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 14.dp, bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

@Composable
fun SheetTitle(t: String) = Text(t, color = TextHi, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)

@Composable
fun SheetBody(t: String, color: Color = TextMid) = Text(t, color = color, fontSize = 17.sp, lineHeight = 25.sp)

/** Caps title, something small on the right (a date, "Step 2 of 4"). */
@Composable
fun CardHead(left: String, right: String? = null, rightColor: Color = TextMid) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Eyebrow(left, TextHi); Spacer(Modifier.weight(1f))
        if (right != null) Text(right, style = MaterialTheme.typography.bodySmall, color = rightColor, textAlign = TextAlign.End)
    }
}

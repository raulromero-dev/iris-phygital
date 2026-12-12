package app.phygital

import androidx.activity.compose.BackHandler
import android.view.HapticFeedbackConstants
import android.os.Build
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

// Screens after the Figma "UI Iteration · Draft v1" set (2026-11-19): Sweep, Log, Help,
// Profile (with the companion device), plus Heat and Locate opened from Sweep and the
// debug screen. Calm wording: a lead is "something to look at", never a verdict.

val PAGE_NAMES = listOf("HEAT", "WIFI", "LOCATOR", "TRACKERS")   // the companion's own screen, PAGE,<0-3>

@Composable
internal fun Page(alert: Boolean = false, content: @Composable () -> Unit) {
    Backdrop(alert) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
            // the tab bar sits above the phone's own navigation bar (navigationBarsPadding in TabBar), so the
            // page's last row needs both (2026-12-01: on the Pixel, Export weekly report sat under the bar)
            .navigationBarsPadding().padding(horizontal = 18.dp)
            .padding(top = 16.dp, bottom = TAB_BAR_SPACE),   // scrolls under the floating tab bar; the backdrop runs under the status bar
            verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
    }
}

@Composable
internal fun SubHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) { Ico(Ic.BACK, HeadInk, 24.dp) }
        Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
    }
}

@Composable
fun RenameDialog(current: String, onDone: (String?) -> Unit) {
    var v by remember { mutableStateOf(current) }
    AlertDialog(onDismissRequest = { onDone(null) }, containerColor = Solid,
        title = { Text("Where are you?", style = MaterialTheme.typography.titleLarge) },
        text = { OutlinedTextField(v, { v = it }, singleLine = true, label = { Text("Room") }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onDone(v.trim().ifBlank { "This room" }) }) { Text("Save", color = Navy) } },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel", color = Slate) } })
}

// "This is mine" (Known.kt): name the device; it moves to the Mine list
@Composable
fun MarkMineDialog(c: Cand, onDone: (String?) -> Unit) {
    var v by remember { mutableStateOf(c.name) }
    AlertDialog(onDismissRequest = { onDone(null) }, containerColor = Solid,
        title = { Text("This is mine", style = MaterialTheme.typography.titleLarge) },
        text = { Column {
            OutlinedTextField(v, { v = it }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Text("It stays listed under Mine and no longer raises an alert. The companion still hears it." +
                if (Known.rotating(c.radio, c.name)) " This tag changes its address about every 15 minutes, so it may show up again." else "",
                style = MaterialTheme.typography.bodySmall)
        } },
        confirmButton = { TextButton(onClick = { onDone(v.trim()) }) { Text("Mark as mine", color = Navy) } },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel", color = Slate) } })
}

// one of the user's own devices: rename it, or put it back under Around you
@Composable
fun EditMineDialog(k: Known, onRename: (String) -> Unit, onRemove: () -> Unit, onClose: () -> Unit) {
    var v by remember { mutableStateOf(k.label) }
    AlertDialog(onDismissRequest = onClose, containerColor = Solid,
        title = { Text("Your device", style = MaterialTheme.typography.titleLarge) },
        text = { Column {
            OutlinedTextField(v, { v = it }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text("${k.kind} · ${k.mac}", style = MaterialTheme.typography.labelMedium)
        } },
        confirmButton = { TextButton(onClick = { onRename(v.trim()); onClose() }) { Text("Save", color = Navy) } },
        dismissButton = { Row {
            TextButton(onClick = { onRemove(); onClose() }) { Text("Not mine", color = Ember) }
            TextButton(onClick = onClose) { Text("Cancel", color = Slate) }
        } })
}

// ---------------------------------------------------------------- welcome
@Composable
fun WelcomeScreen(onContinue: () -> Unit) {
    Backdrop {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val p = Path(); val c = center; val r = size.minDimension / 2
                    p.moveTo(c.x, c.y - r); p.lineTo(c.x + r, c.y); p.lineTo(c.x, c.y + r); p.lineTo(c.x - r, c.y); p.close()
                    drawPath(p, Navy, style = Stroke(2.5f * density))
                }
                Text("phygital", fontSize = 26.sp, color = Navy, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.weight(1f))
            GlassCard(pad = 22) {
                Text("Feel safe in any room again.", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text("Check for hidden cameras and trackers with your phone and a small companion. Nothing joins a network.",
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(18.dp))
                PillButton("Continue", onContinue, Modifier.fillMaxWidth(), trailing = Ic.ARROW)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Ico(Ic.LOCK, Slate, 14.dp)
                    Text("Your log stays on this phone unless you export it.", style = MaterialTheme.typography.labelMedium)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// Sweep and pairing moved to SweepScreens.kt (Draft 3, 2026-12-01).

// Locate and the manual check moved to Locate.kt (Draft 3, 2026-12-01).

// The follow check's card and screens moved to FollowScreens.kt (2026-12-01).

// ---------------------------------------------------------------- device info (from sweep)
// "What is this?" (2026-11-23, pinup feedback): tap a lead on Sweep to see what that kind of
// device can see, hear and send (DeviceGuide.kt), whether it is sending right now (our FEAT
// measurement), and what to do. Locate / Confirm / Mine moved here as buttons.
@Composable
fun DeviceScreen(c: Cand, onBack: () -> Unit, onLocate: () -> Unit, onConfirm: () -> Unit) {
    val feats by AppState.feats.collectAsStateWithLifecycle()
    val all by AppState.cands.collectAsStateWithLifecycle()
    val live = all.firstOrNull { it.mac.equals(c.mac, true) && it.radio == c.radio } ?: c   // fresh RSSI while open
    val p = DeviceGuide.of(c)
    val (sending, kbps) = DeviceGuide.sending(feats.firstOrNull { it.mac.equals(c.mac, true) })
    var marking by remember { mutableStateOf(false) }
    if (marking) MarkMineDialog(c) { label -> if (label != null) { KnownDevices.add(c, label); onBack() }; marking = false }
    val high = c.weight >= 70

    Page(high) {
        SubHeader("What is this?", onBack)
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconCircle(when { p?.camera == true -> Ic.CAMERA; c.radio == 'B' -> Ic.BT; else -> Ic.WIFI },
                    if (high) Accent.copy(alpha = 0.22f) else Tile, if (high) Ember else Navy, 44, square = true)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p?.title ?: c.name, style = MaterialTheme.typography.titleLarge)
                    Text(p?.kind ?: if (c.radio == 'B') "Bluetooth device" else "Wi-Fi device", style = MaterialTheme.typography.bodySmall)
                }
                if (c.weight >= Log.SUSPECT) RiskBadge(riskOf(c.weight))
            }
            Spacer(Modifier.height(10.dp))
            Text("${signalWord(live.rssi)} · ${live.rssi} dBm · ${if (c.radio == 'W') "Wi-Fi" else "Bluetooth"}",
                style = MaterialTheme.typography.labelMedium)
            Text(c.name + " · " + c.mac, style = MaterialTheme.typography.labelMedium, color = Faint)
            Spacer(Modifier.height(8.dp))
            Text((p?.basis ?: "We only know who made its radio."),
                style = MaterialTheme.typography.bodySmall)
        }

        // Sending now: our own measurement, the most concrete thing we can say
        if (c.radio == 'W') GlassCard {
            Eyebrow("Sending now")
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Dot(when (sending) { DeviceGuide.Sending.HEAVY -> Ember; DeviceGuide.Sending.SOME -> Amber
                    DeviceGuide.Sending.QUIET -> Leaf; else -> Line }, 10)
                Text(sending.words, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                    color = if (sending == DeviceGuide.Sending.HEAVY) Ember else Navy)
            }
            if (sending != DeviceGuide.Sending.UNKNOWN) Text("About ${if (kbps >= 10) "%.0f".format(kbps) else "%.1f".format(kbps)} kB/s over the last 5 s",
                style = MaterialTheme.typography.labelMedium)
            if (sending == DeviceGuide.Sending.HEAVY && p?.camera == true) {
                Spacer(Modifier.height(6.dp))
                Text("If this is a camera, someone may be watching live or it is uploading a clip.", style = MaterialTheme.typography.bodySmall)
            }
        }

        if (p != null) {
            if (p.camera) GlassCard {
                Eyebrow("What it can see")
                Spacer(Modifier.height(8.dp))
                FovFan(p.fovMin, p.fovMax)
                Spacer(Modifier.height(8.dp))
                Text(if (p.fovMin == p.fovMax) "About ${p.fovMin}° wide" else "About ${p.fovMin}–${p.fovMax}° wide",
                    style = MaterialTheme.typography.titleMedium)
                Text("Typical for this maker; it sees whatever it faces. We can't tell which way it points.",
                    style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(10.dp))
                Fact(Ic.CAMERA, "Picture", p.sees)
            }
            GlassCard {
                Eyebrow("What it does")
                Spacer(Modifier.height(8.dp))
                if (!p.camera) Fact(Ic.CAMERA, "Picture", p.sees)
                Fact(Ic.SOUND, "Sound", p.hears)
                Fact(Ic.LINK, "Where its data goes", p.sends)
                Fact(Ic.SCAN, "What it looks like", p.spot)
            }
            GlassCard {
                Eyebrow("What you can do")
                Spacer(Modifier.height(8.dp))
                p.steps.forEachIndexed { i, s ->
                    Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(22.dp).background(LightPill, CircleShape), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", color = CocoBlack, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(s, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    }
                }
            }
        } else GlassCard {
            Text("We don't have a card for this maker yet.", style = MaterialTheme.typography.titleMedium)
            Text("Use Locate to find it and see what it is.", style = MaterialTheme.typography.bodySmall)
        }

        PillButton("Find it", onLocate, Modifier.fillMaxWidth(), trailing = Ic.LOCATE)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (c.radio == 'W') PillButton("Confirm camera", onConfirm, Modifier.weight(1f), filled = false)
            PillButton("This is mine", { marking = true }, Modifier.weight(1f), filled = false)
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Fact(ic: Ic, title: String, body: String) {
    Row(Modifier.padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Ico(ic, Slate, 18.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = Navy)
        }
    }
}

// A camera at the bottom and its view fanning out: the narrow edge of the typical range solid,
// the wide edge faint. Illustration only: no direction, no distance.
@Composable
private fun FovFan(minDeg: Int, maxDeg: Int) {
    Canvas(Modifier.fillMaxWidth().height(130.dp)) {
        val o = Offset(size.width / 2, size.height - 6 * density); val r = size.height - 14 * density
        fun wedge(deg: Int) = Path().apply {
            moveTo(o.x, o.y)
            arcTo(androidx.compose.ui.geometry.Rect(o.x - r, o.y - r, o.x + r, o.y + r), -90f - deg / 2f, deg.toFloat(), false); close()
        }
        drawPath(wedge(maxDeg), Ember.copy(alpha = 0.12f))
        drawPath(wedge(minDeg), Ember.copy(alpha = 0.22f))
        drawPath(wedge(minDeg), Ember.copy(alpha = 0.6f), style = Stroke(1.5f * density))
        for (k in 1..2) drawArc(Line, -90f - maxDeg / 2f, maxDeg.toFloat(), false, Offset(o.x - r * k / 3, o.y - r * k / 3),
            Size(2 * r * k / 3, 2 * r * k / 3), style = Stroke(density))
        drawCircle(Navy, 7 * density, o)
        drawCircle(Paper, 3 * density, o)
    }
}

// ---------------------------------------------------------------- heat (from sweep)
private val STOPS = listOf(
    0f to Color(0xFF1B0C41), 0.25f to Color(0xFF781C6D), 0.5f to Color(0xFFCF4446),
    0.75f to Color(0xFFF99E1B), 1f to Color(0xFFFCFFA4),
)

fun heat(v: Float): Color {
    val x = v.coerceIn(0f, 1f)
    for (i in 1 until STOPS.size) if (x <= STOPS[i].first) {
        val (a, ca) = STOPS[i - 1]; val (b, cb) = STOPS[i]
        val t = (x - a) / (b - a)
        return Color(ca.red + (cb.red - ca.red) * t, ca.green + (cb.green - ca.green) * t, ca.blue + (cb.blue - ca.blue) * t)
    }
    return STOPS.last().second
}

// HeatScreen moved to Tools.kt (Draft 3 thermal view, 2026-12-01).

@Composable
fun Flag(name: String, on: Boolean?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Dot(if (on == true) Ember else if (on == null) Line else Leaf)
        Text(name, style = MaterialTheme.typography.labelMedium)
    }
}

// The log moved to LogScreens.kt (Draft 3, 2026-12-01).

// ---------------------------------------------------------------- help (Draft 3 04-help, 2026-12-01)
// Numbers checked against the official sites by the design team on 2026-12-01 (draft3 README).
private val LINES = listOf(
    Triple("National Domestic Violence Hotline", "24/7 · or text START to 88788", "1-800-799-7233"),
    Triple("SafeLink · Massachusetts", "Statewide DV hotline · 24/7 · or dial 711", "1-877-785-2020"),
    Triple("VictimConnect Resource Center", "Stalking & crime victims · call or text", "1-855-484-2846"),
    // Draft 4 (2026-12-06, f23): RAINN added (Aaron); 1-800-656-HOPE, the number on rainn.org
    Triple("RAINN Sexual Assault Hotline", "24/7 · Confidential", "1-800-656-4673"),
)
private const val SAFETY_PLAN = "https://www.thehotline.org/plan-for-safety/"
private const val PROTECTIVE_ORDERS = "https://www.mass.gov/how-to/request-an-abuse-prevention-order"

@Composable
fun HelpScreen(onDial: (String) -> Unit, onText: (String) -> Unit, onLink: (String) -> Unit) {
    Page {
        Header("", "Get Help")
        GlassCard(pad = 18) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(52.dp).background(Color.White.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) { Ico(Ic.ALERT, TextHi, 24.dp) }
                Column(Modifier.weight(1f)) {
                    Text("In immediate danger?", style = MaterialTheme.typography.titleLarge)
                    Text("Call 911 now. If you can't talk safely, text 911 instead, and send your address first.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton("Call 911", { onDial("911") }, Modifier.weight(1f), Btn.ACCENT, Ic.PHONE)
                Row(Modifier.weight(1f).height(58.dp).border(2.dp, Accent, RoundedCornerShape(999.dp)).clickable { onText("911") },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Ico(Ic.MESSAGE, TextHi, 20.dp); Spacer(Modifier.width(10.dp))
                    Text("TEXT 911", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = TIGHT)
                }
            }
        }
        GlassCard(pad = 18) {
            Eyebrow("Support lines", TextHi)
            LINES.forEachIndexed { i, (name, sub, number) ->
                if (i > 0) Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleMedium, fontSize = 19.sp)
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = TextHi)
                        Spacer(Modifier.height(6.dp))
                        Text(number, color = TextHi, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(Modifier.size(58.dp).background(Accent, CircleShape).clickable { onDial(number) }, contentAlignment = Alignment.Center) { Ico(Ic.PHONE, TextHi, 22.dp) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(Triple(Ic.SHIELD, "Make a safety plan", SAFETY_PLAN), Triple(Ic.DOC, "Protective orders", PROTECTIVE_ORDERS)).forEach { (ic, t, url) ->
                Column(Modifier.weight(1f).background(Dark, CardShape).border(1.dp, GlassEdge, CardShape).clickable { onLink(url) }.padding(16.dp)) {
                    Row { Box(Modifier.size(40.dp).background(Color.White.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) { Ico(ic, TextHi, 20.dp) }
                        Spacer(Modifier.weight(1f)); Ico(Ic.EXTERNAL, TextMid, 20.dp) }
                    Spacer(Modifier.height(16.dp))
                    Text(t, style = MaterialTheme.typography.titleMedium, fontSize = 19.sp)
                }
            }
        }
        // Draft 4 (f23): a call from Iris is an ordinary phone call, so it is in the call history
        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ico(Ic.INFO, TextMid, 16.dp)
            Text(CALL_HISTORY_NOTE, style = MaterialTheme.typography.bodySmall, color = TextMid)
        }
    }
}

private const val CALL_HISTORY_NOTE = "Calls show up in your phone's call history. Clear it if someone else might check your phone."

// Profile moved to Settings.kt (Draft 3, 2026-12-01).

// ---------------------------------------------------------------- debug
@Composable
fun DebugScreen(onConnect: () -> Unit, onSend: (String) -> Unit) {
    val lines by AppState.lines.collectAsStateWithLifecycle()
    val transport by AppState.transport.collectAsStateWithLifecycle()
    val host by AppState.bridgeHost.collectAsStateWithLifecycle()
    val runSpire by AppState.runSpire.collectAsStateWithLifecycle()
    val info by AppState.info.collectAsStateWithLifecycle()
    val feats by AppState.feats.collectAsStateWithLifecycle()
    var cmd by remember { mutableStateOf("") }
    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = TAB_BAR_SPACE),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Header("Internal", "Debug")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("ble", "usb", "bridge").forEach { t -> Chip(t, transport == t, { AppState.transport.value = t }) }
                OutlinedButton(onClick = onConnect) { Text("connect", color = Navy) }
            }
            if (transport == "bridge") OutlinedTextField(host, { AppState.bridgeHost.value = it }, label = { Text("laptop host:port") },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("S model (internal only)", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(8.dp)); Toggle(runSpire, { AppState.runSpire.value = it })
            }
            Text(info, style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(cmd, { cmd = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("command") })
                OutlinedButton(onClick = { if (cmd.isNotBlank()) { onSend(cmd.trim()); cmd = "" } }) { Text("send", color = Navy) }
            }
            // Traffic per busy transmitter (FEAT), per second of listening on its channel
            if (feats.isNotEmpty()) Column(Modifier.background(Glass, RoundedCornerShape(14.dp)).padding(8.dp)) {
                Text("addr      ch  dBm  fr/s null/s rcpt/s kB/s", fontSize = 11.sp, color = Navy, fontFamily = FontFamily.Monospace)
                feats.forEach { t ->
                    Text("%-8s %3d %4d %5.0f %6.0f %6.0f %4.1f".format(t.mac.takeLast(8), t.ch, t.rssi, t.perS(t.frames), t.perS(t.nulls),
                        t.perS(t.receipts), t.perS(t.bytes) / 1000f),
                        fontSize = 11.sp, color = Slate, fontFamily = FontFamily.Monospace)
                }
            }
            LazyColumn(Modifier.weight(1f).background(Glass, RoundedCornerShape(14.dp)).border(1.dp, GlassEdge, RoundedCornerShape(14.dp)).padding(8.dp), reverseLayout = true) {
                items(lines.asReversed()) { Text(it, fontSize = 11.sp, color = Slate, fontFamily = FontFamily.Monospace) }
            }
        }
    }
}

// ---------------------------------------------------------------- confirm this camera (Confirm.kt)
@Composable
fun ConfirmScreen(onBack: () -> Unit) {
    val phase by ConfirmRun.phase.collectAsStateWithLifecycle()
    val elapsed by ConfirmRun.elapsed.collectAsStateWithLifecycle()
    val lightOn by ConfirmRun.lightOn.collectAsStateWithLifecycle()
    val samples by ConfirmRun.samples.collectAsStateWithLifecycle()
    val verdict by ConfirmRun.verdict.collectAsStateWithLifecycle()
    val failure by ConfirmRun.failure.collectAsStateWithLifecycle()
    BackHandler { ConfirmRun.cancel(); onBack() }
    Page(verdict == ConfirmRun.Verdict.REACTS) {
        SubHeader("Confirm", onBack = { ConfirmRun.cancel(); onBack() })
        GlassCard {
            Text(ConfirmRun.name.ifBlank { "Wi-Fi device" }, style = MaterialTheme.typography.titleMedium)
            Text(ConfirmRun.mac, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(8.dp))
            Text("Point your phone's light at where you think the camera is, from 1 to 3 m, and hold still. The light blinks slowly for about 40 s; a camera that sees it sends more data when it's on. Works best in a dim room.",
                style = MaterialTheme.typography.bodySmall)
        }
        GlassCard {
            when (phase) {
                ConfirmRun.Phase.IDLE, ConfirmRun.Phase.STARTING -> Text("Asking the companion to listen to this device…", style = MaterialTheme.typography.titleMedium)
                ConfirmRun.Phase.RUNNING -> {
                    Text(if (elapsed < ConfirmRun.BASE_S) "Measuring the quiet level…" else if (lightOn) "Light ON" else "Light off",
                        style = MaterialTheme.typography.titleLarge, color = if (lightOn) Ember else Navy)
                    Text("${maxOf(0, ConfirmRun.TOTAL_S - elapsed)} s left · hold still", style = MaterialTheme.typography.bodySmall)
                }
                ConfirmRun.Phase.DONE -> {
                    val (t, b) = when (verdict) {
                        ConfirmRun.Verdict.REACTS -> "It reacts to your light" to "Its traffic rose and fell with the light. That suggests it can see where you pointed. A strong lead, not proof: look there."
                        ConfirmRun.Verdict.NO_REACTION -> "No clear reaction" to "Its traffic didn't follow the light. It may face elsewhere, be recording to a card, or not be a camera. Try another direction."
                        else -> "Too quiet to tell" to "It sent almost nothing during the test (idle, asleep, or on another channel). Try again later, or move closer."
                    }
                    Text(t, style = MaterialTheme.typography.titleLarge, color = if (verdict == ConfirmRun.Verdict.REACTS) Ember else Navy)
                    Text(b, style = MaterialTheme.typography.bodySmall)
                    Text("best match: ${ConfirmRun.bestMetric.ifBlank { "-" }} · r ${"%.2f".format(ConfirmRun.bestR)} · on/off ×${"%.1f".format(ConfirmRun.bestRatio)}",
                        style = MaterialTheme.typography.labelMedium)
                }
                ConfirmRun.Phase.FAILED -> { Text("Couldn't start", style = MaterialTheme.typography.titleMedium); Text(failure, style = MaterialTheme.typography.bodySmall) }
            }
            if (samples.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                // one bar per second: height = activity (frames + receipts), red = light was on
                val vals = samples.map { (it.frames + it.receipts).toFloat() }
                val top = maxOf(1f, vals.maxOrNull() ?: 1f)
                Row(Modifier.fillMaxWidth().height(72.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                    samples.forEachIndexed { i, s ->
                        Box(Modifier.weight(1f).height((3 + 69 * vals[i] / top).dp).background(if (s.on) Ember else Slate.copy(alpha = 0.4f), RoundedCornerShape(2.dp)))
                    }
                }
            }
        }
        if (phase == ConfirmRun.Phase.DONE || phase == ConfirmRun.Phase.FAILED)
            PillButton("Run again", { ConfirmRun.start(ConfirmRun.mac, ConfirmRun.name) }, Modifier.fillMaxWidth(), filled = false)
    }
}

// ---------------------------------------------------------------- companion picker (2026-11-23)
/** The companion's name as the user sees it: what the board reports while connected, else
 *  what this phone remembers for the chosen board (Companions in Link.kt); null if unnamed. */
@Composable
fun companionName(): String? {
    val dev by AppState.device.collectAsStateWithLifecycle()
    val chosen by Companions.chosen.collectAsStateWithLifecycle()
    val names by Companions.names.collectAsStateWithLifecycle()
    return dev?.name?.takeIf { it.isNotBlank() } ?: chosen?.let { names[it] }?.takeIf { it.isNotBlank() }
}

/** A name cut to fit the header pill. */
fun short(s: String, max: Int = 14) = if (s.length <= max) s else s.take(max - 1) + "…"

/** Signal as words, for people rather than dBm. */
fun signalWord(rssi: Int) = when { rssi > -60 -> "Very close"; rssi > -75 -> "Nearby"; else -> "Farther away" }

/** Every companion advertising nearby, closest first; tap one to pair with it and make it this
 *  phone's companion. Boards advertise no name, so one this phone has paired before shows its
 *  remembered name and the rest "Phygital companion" plus the end of its address, to tell two
 *  apart. Port of CompanionPicker in Screens.swift. */
@Composable
fun CompanionPicker(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scanner = remember { BoardScanner(ctx) }
    DisposableEffect(Unit) { scanner.start(); onDispose { scanner.stop() } }
    val found by scanner.found.collectAsStateWithLifecycle()
    val chosen by Companions.chosen.collectAsStateWithLifecycle()
    val names by Companions.names.collectAsStateWithLifecycle()
    // 10 dB steps, then first seen: closest first without rows trading places every second
    val boards = found.sortedWith(compareByDescending<BoardScanner.Found> { it.rssi / 10 }.thenBy { it.first })
    AlertDialog(onDismissRequest = onDismiss, containerColor = Solid,
        title = { Text("Choose your companion", style = MaterialTheme.typography.titleLarge) },
        text = { Column {
            Text("Turn it on and keep it close. You'll type the code its screen shows.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            if (boards.isEmpty()) Text("Looking for companions…", style = MaterialTheme.typography.bodyMedium, color = Slate)
            boards.forEachIndexed { i, b ->
                if (i > 0) Divider()
                val name = names[b.addr]?.takeIf { it.isNotBlank() }
                RowItem(Ic.DEVICE, name ?: "Iris companion · ${b.addr.takeLast(5)}",
                    signalWord(b.rssi) + when { b.addr == chosen -> " · last used"; name != null -> " · paired before"; else -> "" },
                    onClick = { onPick(b.addr) }, square = true) { Chevron() }
            }
            Spacer(Modifier.height(12.dp))
            // the usual cause of "it connects, then drops": the phone still holds a pairing the
            // board has forgotten (reflashed, or PAIR,FORGET), and only Settings can remove it
            Text("Pairing keeps failing? Forget \"Phygital\" in the phone's Bluetooth settings, then try again.",
                style = MaterialTheme.typography.labelMedium)
        } },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Slate) } })
}

// ---------------------------------------------------------------- discreet mode (Settings → Display)
/** "Choose a code" (twice), shared by Display's switch and disguise picker and the Sweep tab's hide
 *  gesture. hideAfter: the gesture turns discreet mode on and hides at once. digits: for the
 *  calculator, digits only (Draft 4, 2026-12-06); [then] runs after a good code is saved (picking
 *  Calculator). Port of DiscreetCodeAlert in Screens.swift. */
@Composable
fun DiscreetCodeDialog(hideAfter: Boolean, digits: Boolean = false, then: (() -> Unit)? = null, onClose: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val g by Discreet.disguise.collectAsStateWithLifecycle()
    val how = (if (digits) Disguise.CALCULATOR else g).unlockHow.let { it.take(1).lowercase() + it.drop(1) }
    val kb = androidx.compose.foundation.text.KeyboardOptions(
        keyboardType = if (digits) androidx.compose.ui.text.input.KeyboardType.NumberPassword else androidx.compose.ui.text.input.KeyboardType.Password,
        autoCorrectEnabled = false)
    val dots = androidx.compose.ui.text.input.PasswordVisualTransformation()
    AlertDialog(onDismissRequest = onClose, containerColor = Solid,
        title = { Text("Choose a code", style = MaterialTheme.typography.titleLarge) },
        text = { Column {
            Text(if (hideAfter) "Iris will look like ${g.asApp}. To get back in: $how" else "To open Iris: $how",
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(code, { code = it.filter(Char::isLetterOrDigit).take(Discreet.MAX_CODE) }, singleLine = true,
                label = { Text(if (digits) "4 to 20 digits" else "A word or number") },
                keyboardOptions = kb, visualTransformation = dots, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(again, { again = it.filter(Char::isLetterOrDigit).take(Discreet.MAX_CODE) }, singleLine = true, label = { Text("Same code again") },
                keyboardOptions = kb, visualTransformation = dots, modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Ember) }
        } },
        confirmButton = { TextButton(onClick = {
            val clash = Discreet.codeClash(code)
            if (clash != null) error = clash
            else if (digits && !Discreet.norm(code).all(Char::isDigit)) error = "The calculator can only take digits."
            else if (Discreet.validCode(code) && Discreet.norm(code) == Discreet.norm(again)) {
                Discreet.setCode(code); Discreet.setEnabled(true)
                then?.invoke()
                onClose()
                if (hideAfter) Discreet.hideAll()
            } else error = "Use 4 to 20 ${if (digits) "digits" else "letters or numbers"}, the same in both boxes."
        }) { Text(if (hideAfter) "Save and hide" else "Save", color = Navy) } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel", color = Slate) } })
}

/** The rows under Display's disguise picker while discreet mode is on (Draft 4, 2026-12-06; was the
 *  Discreet mode card on Profile): the weather decoy's cities, the emergency contact and help word,
 *  the code, and Hide now. See Discreet.kt for how it works and what it doesn't protect.
 *  Port of DiscreetCard in Screens.swift. */
@Composable
fun DiscreetCard() {
    val g by Discreet.disguise.collectAsStateWithLifecycle()
    val cities by Discreet.cities.collectAsStateWithLifecycle()
    val contactName by Discreet.contactName.collectAsStateWithLifecycle()
    val contactPhone by Discreet.contactPhone.collectAsStateWithLifecycle()
    val helpCity by Discreet.helpCity.collectAsStateWithLifecycle()
    val live by LiveWeather.enabled.collectAsStateWithLifecycle()
    var askCode by remember { mutableStateOf(false) }
    var askCities by remember { mutableStateOf(false) }
    var editContact by remember { mutableStateOf(false) }

    if (askCode) DiscreetCodeDialog(hideAfter = false, digits = g == Disguise.CALCULATOR) { askCode = false }
    if (editContact) EmergencyContactDialog { editContact = false }
    if (askCities) {
        var v by remember { mutableStateOf(cities.joinToString(", ")) }
        AlertDialog(onDismissRequest = { askCities = false }, containerColor = Solid,
            title = { Text("Weather cities", style = MaterialTheme.typography.titleLarge) },
            text = { Column {
                Text("The weather screen shows these, first one first. You can also add one from its search.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(v, { v = it }, label = { Text("Cities, separated by commas") }, modifier = Modifier.fillMaxWidth())
            } },
            confirmButton = { TextButton(onClick = { Discreet.setCities(v.split(",")); askCities = false }) { Text("Save", color = Navy) } },
            dismissButton = { TextButton(onClick = { askCities = false }) { Text("Cancel", color = Slate) } })
    }

    GlassCard(pad = 12) {
        if (g == Disguise.WEATHER) {
            RowItem(Ic.PIN, "Weather cities", cities.joinToString(", "), onClick = { askCities = true }, square = true) { Chevron() }
            Divider()
            // Weather.kt: real weather for saved cities (coordinates only go to Open-Meteo), or built in only
            RowItem(Ic.LINK, "Live weather", if (live) "Real weather for saved cities. Goes online" else "Built-in weather only. Never goes online", square = true) {
                Toggle(live, { LiveWeather.setEnabled(it) })
            }
            Divider()
        }
        // the calculator has no text box, so no help word (the board's 911 button still works)
        if (g != Disguise.CALCULATOR) {
            RowItem(Ic.PHONE, "Emergency contact",
                if (Discreet.hasContact()) "${contactName.ifEmpty { contactPhone }} · search $helpCity" else "Text someone from the ${g.title.lowercase()} search",
                onClick = { editContact = true }, square = true) { Chevron() }
            Divider()
        }
        RowItem(Ic.EDIT, "Change code", g.unlockHow, onClick = { askCode = true }, square = true) { Chevron() }
        Spacer(Modifier.height(10.dp))
        PillButton("Hide now", { Discreet.hideAll() }, Modifier.fillMaxWidth(), icon = Ic.LOCK)
        Spacer(Modifier.height(8.dp))
        Text("To hide from anywhere: hold Sweep 2 s, or double-tap it. Iris goes back to ${g.asApp} every time you leave it, and your home screen shows it as ${g.title} (re-add the shortcut if it disappears). Hide also turns the companion into a power bank; your code turns it back. The companion keeps listening underneath. Forgot the code? Clearing Iris's storage or reinstalling clears it, and your log with it.",
            style = MaterialTheme.typography.labelMedium)
    }
}

/** Emergency contact for discreet mode: who gets the help text, what it says, whether it carries
 *  the phone's location, and the "help city" that opens it from the weather search.
 *  Port of EmergencyContactSheet in Screens.swift. */
@Composable
fun EmergencyContactDialog(onClose: () -> Unit) {
    var name by remember { mutableStateOf(Discreet.contactName.value) }
    var phone by remember { mutableStateOf(Discreet.contactPhone.value) }
    var city by remember { mutableStateOf(Discreet.helpCity.value) }
    var message by remember { mutableStateOf(Discreet.message.value) }
    var location by remember { mutableStateOf(Discreet.shareLocation.value) }
    val cityOk = city.isEmpty() || Discreet.validHelpCity(city)
    val clash = Discreet.cities.value.any { it.equals(city.trim(), true) }
    val isCode = city.isNotEmpty() && Discreet.matchesCode(city)
    val canSave = phone.count { it.isDigit() } >= 3 && Discreet.validHelpCity(city) && !clash && !isCode
    AlertDialog(onDismissRequest = onClose, containerColor = Solid,
        title = { Text("Emergency contact", style = MaterialTheme.typography.titleLarge) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(phone, { phone = it }, singleLine = true, label = { Text("Phone number") },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(city, { city = it }, singleLine = true, label = { Text("Help word: a city name, e.g. Lisbon") }, modifier = Modifier.fillMaxWidth())
            Text(if (!cityOk) "Use letters only, 3 or more."
                 else if (clash) "Pick a city that isn't in your weather list."
                 else if (isCode) "That's your unlock code. Pick a different city."
                 else "Search for this word in the notes or weather app to open a text to your contact with the message below. You still press Send. Afterwards the search looks like any other.",
                style = MaterialTheme.typography.bodySmall, color = if (!cityOk || clash || isCode) Ember else Slate)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(message, { message = it }, label = { Text("Message") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text("Add my location", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Toggle(location, { location = it })
            }
            Text("With location on, the text ends with a map link to where your phone last was. It stays on this phone until you send it.",
                style = MaterialTheme.typography.bodySmall)
            if (Discreet.hasContact()) TextButton(onClick = { Discreet.setContact("", "", "", Discreet.message.value, false); onClose() }) {
                Text("Remove emergency contact", color = Ember)
            }
        } },
        confirmButton = { TextButton(enabled = canSave, onClick = {
            Discreet.setContact(name, phone, city, message, location)
            if (location) Discreet.askLocation?.invoke()          // asked here, never from the weather screen
            onClose()
        }) { Text("Save", color = if (canSave) Navy else Slate) } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel", color = Slate) } })
}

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
private fun Page(alert: Boolean = false, content: @Composable () -> Unit) {
    Backdrop(alert) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 18.dp)
            .padding(top = 16.dp, bottom = TAB_BAR_SPACE),   // scrolls under the floating tab bar; the backdrop runs under the status bar
            verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
    }
}

@Composable
private fun Header(eyebrow: String, title: String, eyebrowColor: Color = HeadInkSoft, onTitle: (() -> Unit)? = null,
                   right: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Eyebrow(eyebrow, eyebrowColor)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = if (onTitle != null) Modifier.clickable(onClick = onTitle) else Modifier) {
                Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                if (onTitle != null) Ico(Ic.EDIT, HeadInkSoft, 16.dp)
            }
        }
        right()
    }
}

@Composable
private fun SubHeader(title: String, onBack: () -> Unit) {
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

// ---------------------------------------------------------------- sweep
private val GUIDE = listOf(
    Triple("Start in the middle", "Hold the companion at chest height. Give it a few seconds.", "Stand in each corner"),
    Triple("Stand in each corner", "Turn slowly in place at each one.", "Walk along each wall"),
    Triple("Walk along each wall", "Watch for a signal that grows near clocks, chargers, vents.", "Check warm spots"),
    Triple("Check warm spots", "Open Heat. Point it at anything that could hide a lens.", "Done, read the log"),
)

@Composable
fun SweepScreen(onPair: () -> Unit, onCompanion: () -> Unit, onPick: (Cand) -> Unit, onOpen: (String) -> Unit, onRoom: (String) -> Unit,
                onFollow: (FollowPreset) -> Unit = {}) {
    val link by AppState.link.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val all by AppState.cands.collectAsStateWithLifecycle()
    val det by AppState.det.collectAsStateWithLifecycle()
    val debug by AppState.debug.collectAsStateWithLifecycle()
    val room by AppState.room.collectAsStateWithLifecycle()
    val step by AppState.sweepStep.collectAsStateWithLifecycle()
    val known by KnownDevices.list.collectAsStateWithLifecycle()
    var rename by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }                 // 0 Around you, 1 Mine
    var marking by remember { mutableStateOf<Cand?>(null) }
    var editing by remember { mutableStateOf<Known?>(null) }
    var acting by remember { mutableStateOf<Cand?>(null) }      // long press on a Wi-Fi lead: Confirm or Mine
    val connected = link == LinkState.CONNECTED
    val boardName = companionName()
    // The user's own devices (Known.kt) leave "Around you", the radar and the count;
    // the board still hears them and they stay listed under Mine.
    val mineKeys = known.map { KnownDevices.key(it.mac, it.radio) }.toSet()
    val around = all.filter { KnownDevices.key(it.mac, it.radio) !in mineKeys }
    val cands = (if (debug) around else around.filter { it.weight >= Log.SUSPECT }).sortedWith(compareByDescending<Cand> { it.weight }.thenByDescending { it.rssi })
    val heat = det?.heat ?: 0
    // Bluetooth alert: every tracker is in the DEV list, so if all Bluetooth leads are
    // the user's own, they explain it. The Wi-Fi alert stays as the board sends it: it
    // can also come from streaming or camera-like network names that DEV doesn't list.
    val btOwnOnly = all.any { it.radio == 'B' && it.weight >= Log.SUSPECT } &&
        around.none { it.radio == 'B' && it.weight >= Log.SUSPECT }
    val alert = st?.wifiAlert == true || (st?.tagAlert == true && !btOwnOnly) || heat >= 1
    val signals = around.count { it.weight >= Log.SUSPECT }

    if (rename) RenameDialog(room) { it?.let(onRoom); rename = false }
    marking?.let { c -> MarkMineDialog(c) { label -> if (label != null) KnownDevices.add(c, label); marking = null } }
    acting?.let { c ->
        AlertDialog(onDismissRequest = { acting = null }, containerColor = Solid,
            title = { Text(c.name, style = MaterialTheme.typography.titleLarge) },
            text = { Text("Confirm blinks your phone's light at it and checks whether its traffic follows (about 40 s).", style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton(onClick = { ConfirmRun.start(c.mac, c.name); acting = null; onOpen("confirm") }) { Text("Confirm it's a camera", color = Navy) } },
            dismissButton = { TextButton(onClick = { marking = c; acting = null }) { Text("This is mine", color = Slate) } })
    }
    editing?.let { k -> EditMineDialog(k, { KnownDevices.rename(k, it) }, { KnownDevices.remove(k) }, { editing = null }) }
    Page(alert) {
        Header(
            eyebrow = when (link) { LinkState.CONNECTED -> "● Scanning"; LinkState.SEARCHING -> "● Looking for ${boardName ?: "companion"}"; else -> "○ Not connected" },
            eyebrowColor = HeadInkSoft,   // on the pink top; the status pill carries the colour
            title = room, onTitle = { rename = true },
        ) {
            // the board's name while connected (2026-11-23; was always "Companion")
            StatusChip(when (link) { LinkState.CONNECTED -> short(boardName ?: "Companion"); LinkState.SEARCHING -> "Searching"; else -> "Pair" },
                when (link) { LinkState.CONNECTED -> Leaf; LinkState.SEARCHING -> Amber; else -> Faint },
                onClick = { if (link == LinkState.OFF) onPair() else onCompanion() }) {
                Ico(Ic.DEVICE, Navy, 14.dp)
            }
        }

        // What the companion hears, as a radar: closeness, not direction. Not connected, the
        // card itself is the pair button (2026-11-23, like the iOS flower).
        GlassCard(Modifier.clickable(enabled = link == LinkState.OFF) { onPair() }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Nearby")
                Spacer(Modifier.weight(1f))
                Ico(Ic.WIFI, if (st?.wifiAlert == true) Ember else Slate, 14.dp); Spacer(Modifier.width(4.dp))
                Ico(Ic.BT, if (st?.tagAlert == true) Ember else Slate, 14.dp); Spacer(Modifier.width(6.dp))
                Text(if (!connected) "—" else if (signals == 1) "1 signal nearby" else "$signals signals nearby",
                    style = MaterialTheme.typography.bodySmall, color = if (alert) Ember else Slate, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            Text(when { !connected -> "Tap here to pair"; alert -> "Something is here"; else -> "Looks quiet so far" },
                style = MaterialTheme.typography.titleLarge, color = if (alert) Ember else Navy)
            Text(when { !connected -> "Listens for cameras, trackers and warm electronics."
                alert -> "A place to look, not proof." ; else -> "Keep sweeping." },
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            Radar(cands.take(8), alert, connected)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(Paper, CircleShape).border(1.5.dp, Navy, CircleShape)); Text("you", style = MaterialTheme.typography.labelMedium)
                Dot(Ember, 7); Text("strong lead", style = MaterialTheme.typography.labelMedium)
                Dot(Amber, 7); Text("lead", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                Text("closer in = stronger", style = MaterialTheme.typography.labelMedium)
            }
        }

        // Around you / Mine (Known.kt)
        if (connected || known.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Around you · ${cands.size}", tab == 0, { tab = 0 })
            Chip("Mine · ${known.size}", tab == 1, { tab = 1 })
        }

        if (tab == 0 && cands.isNotEmpty()) GlassCard(pad = 12) {
            cands.forEachIndexed { i, c ->
                if (i > 0) Divider()
                val lead = c.weight >= Log.SUSPECT
                RowItem(if (c.radio == 'W') Ic.WIFI else Ic.BT, c.name,
                    "${if (c.radio == 'W') "Wi-Fi" else "Bluetooth"} · ${c.rssi} dBm${if (c.age > 10) " · ${c.age} s ago" else ""}",
                    onClick = { onPick(c) }, onLongClick = { if (c.radio == 'W') acting = c else marking = c }, titleColor = if (lead) Navy else Faint,
                    iconBg = if (lead && c.weight >= 70) Accent.copy(alpha = 0.22f) else Tile, iconTint = if (lead && c.weight >= 70) Ember else Navy) {
                    if (lead) RiskBadge(riskOf(c.weight)) else Text("${c.weight}", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(8.dp)); Chevron()
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Hold a device to mark it as yours.", style = MaterialTheme.typography.labelMedium)
        }

        if (tab == 1) GlassCard(pad = 12) {
            if (known.isEmpty()) {
                Text("Nothing marked yet", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Under Around you, hold one of your own devices (your Tile, your AirTag) to mark it as yours.",
                    style = MaterialTheme.typography.bodySmall)
            }
            known.sortedByDescending { it.lastSeen }.forEachIndexed { i, k ->
                if (i > 0) Divider()
                val now = all.firstOrNull { KnownDevices.key(it.mac, it.radio) == KnownDevices.key(k.mac, k.radio) }
                RowItem(if (k.radio == 'W') Ic.WIFI else Ic.BT, k.label,
                    "${k.kind}${if (now != null) " · ${now.rssi} dBm now" else " · not heard"}${if (k.rotates) " · changes address" else ""}",
                    onClick = { editing = k }) { Chevron() }
            }
            if (known.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Still heard, just no alerts. Tap one to rename it or put it back.", style = MaterialTheme.typography.labelMedium)
            }
        }

        // Room map (Aaron's walk, docs/MAP.md): the design's ROOM MAP card, opened full screen
        GlassCard(pad = 14) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.clickable(enabled = connected) { onOpen("map") }) {
                IconCircle(Ic.PIN, Solid, TextHi, 40, square = true)
                Column(Modifier.weight(1f)) {
                    Text("Room map", style = MaterialTheme.typography.titleMedium, color = if (connected) Navy else Faint)
                    Text("Find where a lead is strongest", style = MaterialTheme.typography.labelMedium)
                }
                Ico(Ic.CHEVRON, if (connected) Navy else Faint, 18.dp)
            }
        }

        // Follow check (Follow.kt): has an unknown tracker stayed with you across places?
        FollowCard(onOpen = { onOpen("follow") }, onStart = onFollow)

        // The two companion tools, as in the design's IR glint / Thermal cards
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolCard(Ic.LOCATE, "Locate", if (st?.mac != null && st?.mac != "-" && st?.name?.isNotBlank() == true) st!!.name else "Hot or cold",
                Modifier.weight(1f), enabled = connected) { onOpen("locate") }
            ToolCard(Ic.THERMO, "Heat", when { st?.thermal == false -> "No camera"; heat >= 2 -> "Warm spot · strong"; heat == 1 -> "Warm spot"; else -> "Warm electronics" },
                Modifier.weight(1f), enabled = connected, hot = heat >= 1) { onOpen("heat") }
        }

        // Sweep guide: one step at a time; "next" advances (no sensors drive it here)
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Sweep guide"); Spacer(Modifier.weight(1f))
                Text("Step ${step + 1} of ${GUIDE.size}", style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(GUIDE.size) { i -> Box(Modifier.weight(1f).height(3.dp).background(if (i <= step) Navy else Line, Pill)) }
            }
            Spacer(Modifier.height(14.dp))
            val (title, body, next) = GUIDE[step]
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(28.dp).background(LightPill, CircleShape), contentAlignment = Alignment.Center) {
                    Text("${step + 1}", color = CocoBlack, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(body, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().clickable { AppState.sweepStep.value = (step + 1) % GUIDE.size }, verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Next"); Spacer(Modifier.width(10.dp))
                Text(next, style = MaterialTheme.typography.bodySmall, color = Navy, modifier = Modifier.weight(1f))
                Ico(Ic.ARROW, Navy, 16.dp)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ToolCard(ic: Ic, title: String, sub: String, modifier: Modifier, enabled: Boolean, hot: Boolean = false, onClick: () -> Unit) {
    Column(modifier.background(Glass, CardShape).border(1.dp, GlassEdge, CardShape).clickable(enabled = enabled, onClick = onClick).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconCircle(ic, if (hot) Accent else Solid, TextHi, 36, square = true)
            Spacer(Modifier.weight(1f))
            Text("COMPANION", fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Slate,
                modifier = Modifier.background(Tile, Pill).padding(horizontal = 8.dp, vertical = 3.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (enabled) Navy else Faint, modifier = Modifier.weight(1f))
            Ico(Ic.ARROW, if (enabled) Navy else Faint, 16.dp)
        }
        Text(sub, style = MaterialTheme.typography.labelMedium, color = if (hot) Ember else Faint, maxLines = 2)
    }
}

// Dark disc, rings, a facing cone and the "you" arrow; each signal is a dot whose
// distance from the centre follows its RSSI. Angles are spread evenly and mean nothing:
// the board has no bearing. Strong leads are ember, leads amber, the rest grey.
@Composable
fun Radar(cands: List<Cand>, alert: Boolean, live: Boolean) {
    Canvas(Modifier.fillMaxWidth().aspectRatio(1.25f)) {
        val c = center; val r = size.minDimension / 2 * 0.95f
        drawCircle(Brush.radialGradient(listOf(Color(0xFF5A4745), Color(0xFF2E2626)), c, r), r, c)
        val cone = Path().apply {
            moveTo(c.x, c.y); lineTo(c.x + r * cos(Math.toRadians(-120.0)).toFloat(), c.y + r * sin(Math.toRadians(-120.0)).toFloat())
            arcTo(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r), -120f, 60f, false); close()
        }
        drawPath(cone, Paper.copy(alpha = 0.16f))
        for (k in 1..3) drawCircle(Paper.copy(alpha = if (k == 3) 0.6f else 0.35f), r * k / 3, c, style = Stroke(1.2f * density))
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0); drawLine(Paper.copy(alpha = 0.14f), c, Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat()), density)
        }
        if (alert) drawCircle(Brush.radialGradient(listOf(Ember.copy(alpha = 0.45f), Color.Transparent), c, r), r, c)
        val n = cands.size
        cands.forEachIndexed { i, d ->
            val a = Math.toRadians(-90.0 + 360.0 * i / n + (if (n > 1) 17.0 else 0.0))
            val dist = r * (0.18f + 0.76f * (1f - rssiPct(d.rssi)))
            val p = Offset(c.x + dist * cos(a).toFloat(), c.y + dist * sin(a).toFloat())
            val col = when { d.weight >= 70 -> Ember; d.weight >= Log.SUSPECT -> Amber; else -> Color.White.copy(alpha = 0.6f) }
            if (d.weight >= 70) drawCircle(col.copy(alpha = 0.3f), 11 * density, p)
            drawCircle(col, (if (d.weight >= Log.SUSPECT) 5.5f else 4f) * density, p)
        }
        val s = 13 * density
        val arrow = Path().apply { moveTo(c.x, c.y - s * 1.4f); lineTo(c.x + s, c.y + s); lineTo(c.x, c.y + s * 0.45f); lineTo(c.x - s, c.y + s); close() }
        drawPath(arrow, if (live) Paper else Paper.copy(alpha = 0.4f))
    }
}

// ---------------------------------------------------------------- locate (from sweep)
// 2026-11-30: laid out like the touch screen's Locate page (tft_ui.h renderLocate), same as the
// iPhone's FindCard: the target's name, a big ring with a glow that warms as you get closer (leaf
// green, then ember within arm's reach), the number, the distance word, Next and Auto. Same scale
// as the board (-90 empty .. -30 full) and the same -55 dBm "close" line. The ring glides between
// LOC lines (one every 250 ms, LOC_MS) so "warmer" reads as a trend; the number stays instant.
// Then the ending from the team's flow chart: Found it (logged as found by you, with Undo) or
// Not found (check by hand, mark it as yours, or keep looking). Port of Screens.swift FindCard.
@Composable
fun LocateScreen(onBack: () -> Unit, onSound: (Boolean) -> Unit, onAuto: () -> Unit, onTarget: (String) -> Unit,
                 onLog: () -> Unit, onInfo: (Cand) -> Unit) {
    val loc by AppState.loc.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val cands by AppState.cands.collectAsStateWithLifecycle()
    var hist by remember { mutableStateOf(listOf<Int>()) }
    var saved by remember { mutableStateOf<Entry?>(null) }      // "Saved to your Log", with Undo
    var notFound by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    val view = LocalView.current
    val fused = loc?.fused
    if (fused != null && (hist.lastOrNull() != fused)) hist = (hist + fused).takeLast(8)
    val trend = if (hist.size >= 6) hist.takeLast(3).average() - hist.dropLast(3).takeLast(3).average() else 0.0
    val close = fused != null && fused > -55
    val hasTarget = st?.mac?.isNotBlank() == true && st?.mac != "-"
    // the target as a candidate (for the log and "It's mine"); it may have dropped off the board's list
    val target: Cand? = st?.takeIf { hasTarget }?.let { s ->
        cands.firstOrNull { it.mac.equals(s.mac, true) }
            ?: Cand(s.mac, if (loc?.wifi != null) 'W' else 'B', fused ?: -100, 0, 0, s.name.ifBlank { "Device" })
    }
    val pct by animateFloatAsState(fused?.let { rssiPct(it) } ?: 0f, tween(250, easing = LinearEasing), label = "ring")
    val tint by animateColorAsState(if (close) Ember else Leaf, tween(200), label = "tint")   // the board's rose / leaf

    fun markFound(how: String) {
        val t = target ?: return
        saved = Log.markFound(t.mac, t.radio, t.name, t.weight, fused ?: t.rssi, AppState.room.value, how)
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
    }
    // The board's Next (cycleTarget in Phygital.ino) from the phone: the candidate after the current
    // one in the board's own order, AUTO after the last, as the board does.
    fun next() {
        val i = st?.takeIf { it.mode == "fixed" }?.let { s -> cands.indexOfFirst { it.mac.equals(s.mac, true) } } ?: -1
        val n = i + 1
        if (n >= cands.size) onAuto() else onTarget(cands[n].mac)
    }

    if (manual) {
        BackHandler { manual = false }
        ManualCheckScreen(onFound = { manual = false; markFound("hand") }, onDone = { manual = false })
        return
    }
    saved?.let { e ->
        AlertDialog(onDismissRequest = { saved = null }, containerColor = Solid,
            title = { Text("Saved to your Log", style = MaterialTheme.typography.titleLarge) },
            text = { Text("Marked as found by you, with the time, room and signal. Take a photo of it where it is before you touch it.",
                style = MaterialTheme.typography.bodySmall) },
            confirmButton = { Row {
                TextButton(onClick = { Log.remove(e); saved = null }) { Text("Undo", color = Ember) }
                TextButton(onClick = { saved = null; onLog() }) { Text("Open Log", color = Navy) }
                TextButton(onClick = { saved = null }) { Text("OK", color = Navy) }
            } })
    }
    if (notFound) {
        AlertDialog(onDismissRequest = { notFound = false }, containerColor = Solid,
            title = { Text("Not found yet?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("Signals bounce off walls and furniture, so the strongest spot isn't always where the device is.",
                style = MaterialTheme.typography.bodySmall) },
            confirmButton = { Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { notFound = false; manual = true }) { Text("Check by hand", color = Navy) }
                target?.let { t -> TextButton(onClick = { notFound = false; KnownDevices.add(t, "") }) { Text("It's mine", color = Navy) } }
                TextButton(onClick = { notFound = false }) { Text("Keep looking", color = Slate) }
            } })
    }

    Page(close) {
        SubHeader("Locate", onBack)
        GlassCard {
            Text(if (hasTarget) st?.name?.ifBlank { null } ?: "Device" else if (st?.mode == "none") "No target" else "No lead yet",
                style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 1,
                modifier = Modifier.fillMaxWidth())
            // the item's info stays one tap away (the "What is this?" card it was opened from)
            target?.let { t ->
                Text("What is this?", color = Ember, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clickable { onInfo(t) }.padding(vertical = 2.dp))
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(220.dp)) {
                    val r = size.minDimension / 2 - 10 * density
                    // the glow inside the ring: faint when far, warmer as you close in (board: 0.05 + 0.35 × pct)
                    drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.05f + 0.35f * pct), Color.Transparent), center, r), r, center)
                    drawCircle(Line, r, center, style = Stroke(12 * density))
                    drawArc(tint, -90f, 360f * pct, false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r),
                        style = Stroke(12 * density, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (fused != null) "$fused" else "…", fontSize = 60.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-1.5).sp, color = Navy)
                    Text("dBm", style = MaterialTheme.typography.labelMedium)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(when {
                !hasTarget -> "Pick a lead on Sweep"
                fused == null -> "Not heard, move slowly"
                trend > 1.5 -> "Warmer ↑"
                trend < -1.5 -> "Colder ↓"
                else -> loc?.label?.lowercase()?.replaceFirstChar { it.uppercase() } ?: ""
            }, style = MaterialTheme.typography.titleLarge, color = if (hasTarget && (close || trend > 1.5)) Ember else Navy,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text("Wi-Fi ${loc?.wifi ?: "–"} · Bluetooth ${loc?.ble ?: "–"}", style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(14.dp))
            // the board's two buttons: Next (rose, wide) and Auto (dim while already on auto)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Next", ::next, Modifier.weight(1f), color = Ember, enabled = st != null)
                PillButton("Auto", onAuto, filled = false, enabled = st != null && st?.mode != "auto")
            }
            if (hasTarget) {
                Spacer(Modifier.height(16.dp))
                Text("Did you find it?", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Found it", { markFound("locate") }, Modifier.weight(1f), icon = Ic.CHECK)
                    PillButton("Not found", { notFound = true }, Modifier.weight(1f), filled = false)
                }
            }
        }
        GlassCard(pad = 12) {
            RowItem(Ic.SOUND, "Companion clicks", "Faster as you get closer", square = true) {
                Toggle(st?.sound ?: true, onSound, enabled = st != null)
            }
        }
        Text("Above −55 dBm: within arm's reach.", style = MaterialTheme.typography.labelMedium)
    }
}

// ---------------------------------------------------------------- manual check (from Not found)
// The flow chart's "Suggest manual check → Manual sweep guide" (2026-11-30): where small cameras
// are usually hidden, and a flashlight check for a lens glint until the board can look for one
// itself (IR glint isn't built). Found something → logged as found by hand. Same text as iOS.
private val MANUAL_STEPS = listOf(
    Triple(Ic.CAMERA, "Look where it can see you", "Facing the bed, the shower, the sofa or a desk. Start with what points at those."),
    Triple(Ic.DEVICE, "Check things that are always plugged in", "Phone chargers, USB plugs, clocks, smoke detectors, speakers, TV boxes, air purifiers."),
    Triple(Ic.SCAN, "Check small gaps", "Picture frames, plants, shelves, vents, books, tissue boxes, holes that look out of place."),
    Triple(Ic.LOCATE, "Look for a lens glint", "Turn the lights off. Hold your phone's flashlight next to your eyes and sweep slowly: a lens shines back as a small blue or purple dot."),
    Triple(Ic.HEAT, "Feel for warmth", "Cameras run warm. The Heat view on Sweep can help when the companion has its thermal camera."),
)

@Composable
fun ManualCheckScreen(onFound: () -> Unit, onDone: () -> Unit) {
    Page {
        SubHeader("Check by hand", onDone)
        Text("Go slowly, one wall at a time. Don't unplug or break anything you don't own: take photos instead.",
            style = MaterialTheme.typography.bodyMedium)
        GlassCard {
            MANUAL_STEPS.forEachIndexed { i, (ic, t, d) ->
                if (i > 0) Divider()
                RowItem(ic, t, d)
            }
        }
        PillButton("I found something", onFound, Modifier.fillMaxWidth(), color = Ember, icon = Ic.CHECK)
        PillButton("Nothing found", onDone, Modifier.fillMaxWidth(), filled = false)
        Text("A lead, not a verdict. If you feel unsafe, leave and get help first.", style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------------------------------------------------- follow check (Follow.kt)
// Android port of the iOS FollowCard / FollowScreen (2026-11-30), same wording.

/** Sweep's card for the follow check: start it (Normal or Demo), or see how it's going. */
@Composable
fun FollowCard(onOpen: () -> Unit, onStart: (FollowPreset) -> Unit) {
    val running by FollowCheck.running.collectAsStateWithLifecycle()
    val preset by FollowCheck.preset.collectAsStateWithLifecycle()
    val tracks by FollowCheck.tracks.collectAsStateWithLifecycle()
    val stops by FollowCheck.stopCount.collectAsStateWithLifecycle()
    val atStop by FollowCheck.atStop.collectAsStateWithLifecycle()
    val denied by FollowCheck.locationDenied.collectAsStateWithLifecycle()
    val warnings = tracks.count { it.level == FollowLevel.WARNING }
    GlassCard(pad = 16) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Eyebrow("Follow check", TextHi); Spacer(Modifier.weight(1f))
            if (running) Text(preset.name, style = MaterialTheme.typography.labelMedium, color = TextMid)
        }
        Spacer(Modifier.height(8.dp))
        if (running) {
            Text(when { warnings > 0 -> "Something may be following you"; tracks.isEmpty() -> "Nothing with you so far"
                        else -> "Watching ${tracks.size} tracker${if (tracks.size == 1) "" else "s"}" },
                style = MaterialTheme.typography.titleMedium, color = if (warnings > 0) AccentText else TextHi)
            Text("$stops stop${if (stops == 1) "" else "s"} · ${if (atStop == null) "moving" else "stopped"}" +
                (if (denied) " · location off, using Wi-Fi places" else ""), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Details", onOpen, Modifier.weight(1f), color = LightPill)
                PillButton("Stop", { FollowCheck.stop() }, Modifier.weight(1f), color = LightPill)
            }
        } else {
            Text("Checks whether an unknown tracker stays with you as you move between places.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Start", { onStart(FollowPreset.NORMAL); onOpen() }, Modifier.weight(1f), color = LightPill, icon = Ic.LOCATE)
                PillButton("Demo", { onStart(FollowPreset.DEMO); onOpen() }, Modifier.weight(1f), color = LightPill)
            }
        }
    }
}

/** The follow check's details: every tracker that has been with the user, with its time and stops. */
@Composable
fun FollowScreen(onBack: () -> Unit, onFind: (String) -> Unit) {
    val running by FollowCheck.running.collectAsStateWithLifecycle()
    val p by FollowCheck.preset.collectAsStateWithLifecycle()
    val tracks by FollowCheck.tracks.collectAsStateWithLifecycle()
    val stops by FollowCheck.stopCount.collectAsStateWithLifecycle()
    val atStop by FollowCheck.atStop.collectAsStateWithLifecycle()
    var picked by remember { mutableStateOf<FollowTrack?>(null) }
    picked?.let { t ->
        AlertDialog(onDismissRequest = { picked = null }, containerColor = Solid,
            title = { Text(t.name, style = MaterialTheme.typography.titleLarge) },
            text = { Text("Seen with you for ${(t.timeWithS / 60).toInt()} min at ${t.stops} stops.", style = MaterialTheme.typography.bodySmall) },
            confirmButton = { Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { picked = null; onFind(t.mac) }) { Text("Find it", color = Navy) }
                TextButton(onClick = { picked = null; KnownDevices.add(Cand(t.mac, 'B', t.rssi, 0, 0, t.name), t.name) }) {
                    Text(if (t.kind == "away") "It's mine" else "It's mine or a friend's", color = Navy) }
                TextButton(onClick = { picked = null }) { Text("Cancel", color = Slate) }
            } })
    }
    val stopTxt = if (p.stopDwellS >= 60) "${(p.stopDwellS / 60).toInt()} min" else "${p.stopDwellS.toInt()} s"
    Page(tracks.any { it.level == FollowLevel.WARNING }) {
        SubHeader("Following", onBack)
        GlassCard(pad = 16) {
            Text(if (running) "$stops stop${if (stops == 1) "" else "s"} so far · ${if (atStop == null) "moving" else "stopped"}" else "Not running",
                style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text("A tag away from its owner is flagged after ${(p.awayTimeS / 60).toInt()} min with you across ${p.awayStops} stops; " +
                "other trackers get a note after ${(p.tagTimeS / 60).toInt()} min across ${p.tagStops} stops. A stop is $stopTxt in one place. " +
                "Tags with their owner nearby never count. Keep the screen on while it runs.", style = MaterialTheme.typography.bodySmall)
        }
        if (tracks.isEmpty()) GlassCard {
            Text(if (running) "No unknown tracker with you yet. Keep the app open and carry the companion." else "Start a check from Sweep.",
                style = MaterialTheme.typography.bodySmall)
        } else GlassCard(pad = 14) {
            tracks.forEachIndexed { i, t ->
                if (i > 0) Divider()
                RowItem(Ic.BT, t.name, "${(t.timeWithS / 60).toInt()} min with you · ${t.stops} stop${if (t.stops == 1) "" else "s"} · ${t.rssi} dBm",
                    onClick = { picked = t },
                    iconBg = when (t.level) { FollowLevel.WARNING -> Accent; FollowLevel.NOTE -> Warn.copy(alpha = 0.25f); else -> Color.Black.copy(alpha = 0.35f) },
                    iconTint = if (t.level == FollowLevel.NOTE) Warn else TextHi) {
                    if (t.level == FollowLevel.WARNING) Text("FOLLOWING?", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentText)
                    else if (t.level == FollowLevel.NOTE) Text("NOTE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Warn)
                    Spacer(Modifier.width(6.dp)); Chevron()
                }
            }
        }
        Text("A lead, not proof: find it and look before you decide.", style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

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

@Composable
fun HeatScreen(onBack: () -> Unit) {
    val frame by AppState.frame.collectAsStateWithLifecycle()
    val det by AppState.det.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val debug by AppState.debug.collectAsStateWithLifecycle()
    val fps by AppState.fps.collectAsStateWithLifecycle()
    val level = det?.heat ?: 0
    Page(level >= 1) {
        SubHeader("Heat", onBack)
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Companion · thermal"); Spacer(Modifier.weight(1f))
                Text(when (level) { 2 -> "Warm spot · strong"; 1 -> "Warm spot"; else -> if (frame == null) "" else "Nothing warm" },
                    style = MaterialTheme.typography.bodySmall, color = if (level >= 1) Ember else Slate, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            val f = frame
            if (f == null) {
                Text(if (st?.thermal == false) "No camera" else "Waiting…", style = MaterialTheme.typography.bodySmall)
            } else {
                val lo = f.min(); val hi = f.max(); val span = maxOf(hi - lo, 0.5f)
                Canvas(Modifier.fillMaxWidth().aspectRatio(W / H.toFloat()).background(Color.Black, RoundedCornerShape(14.dp))) {
                    val cw = size.width / W; val ch = size.height / H
                    for (y in 0 until H) for (x in 0 until W)
                        drawRect(heat((f[y * W + x] - lo) / span), Offset(x * cw, y * ch), Size(cw + 1, ch + 1))
                    val d = det
                    if (d != null && d.x >= 0 && System.currentTimeMillis() - d.at < 3000)
                        drawCircle(Color.White, cw * 2.5f, Offset((d.x + 0.5f) * cw, (d.y + 0.5f) * ch), style = Stroke(3f))
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (det?.x != null && det!!.x >= 0) Text("+${"%.1f".format(det!!.dc)} °C", style = MaterialTheme.typography.bodySmall, color = Navy)
                    Spacer(Modifier.weight(1f))
                    Text("${"%.1f".format(lo)}° – ${"%.1f".format(hi)}°", style = MaterialTheme.typography.labelMedium)
                }
                if (debug) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Flag("R", det?.r); Flag("A", det?.a); Flag("S", det?.s)
                    Text("${"%.1f".format(fps)} fps", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Text("A warm spot is a place to look, not proof.", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun Flag(name: String, on: Boolean?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Dot(if (on == true) Ember else if (on == null) Line else Leaf)
        Text(name, style = MaterialTheme.typography.labelMedium)
    }
}

// ---------------------------------------------------------------- log
private val WINDOWS = listOf("24 h" to 1L, "7 days" to 7L, "30 days" to 30L, "All" to 0L)

@Composable
fun LogScreen(onExport: () -> Unit) {
    val all by Log.entries.collectAsStateWithLifecycle()
    val sweeps by Log.sweeps.collectAsStateWithLifecycle()
    var win by remember { mutableStateOf(1) }
    val now = System.currentTimeMillis()
    val days = WINDOWS[win].second
    val since = if (days == 0L) 0L else now - days * 86_400_000L
    val entries = all.filter { it.at >= since }.sortedByDescending { it.at }
    val nSweeps = sweeps.count { it >= since }
    val flagged = entries.map { it.mac + it.kind }.toSet().size
    val high = entries.count { it.risk == Risk.HIGH }
    val dayFmt = SimpleDateFormat("EEE, MMM d", Locale.US); val timeFmt = SimpleDateFormat("h:mm a", Locale.US)

    Page {
        Header("Detection history", "Log")   // the design's calendar button is not built: no date picker yet
        Segmented(WINDOWS.map { it.first }, win) { win = it }
        GlassCard {
            Row {
                BigStat(nSweeps, "Sweeps", Modifier.weight(1f)); BigStat(flagged, "Devices flagged", Modifier.weight(1.3f)); BigStat(high, "High risk", Modifier.weight(1f), Ember)
            }
            Spacer(Modifier.height(14.dp))
            WeekBars(all)
        }
        if (entries.isEmpty()) GlassCard {
            Text(if (all.isEmpty()) "No sweeps yet" else "Nothing in this window", style = MaterialTheme.typography.titleMedium)
            Text("Anything flagged is listed here, on this phone only.", style = MaterialTheme.typography.bodySmall)
        }
        entries.groupBy { dayFmt.format(Date(it.at)) }.forEach { (day, list) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Eyebrow(day)
                GlassCard(pad = 12) {
                    list.forEachIndexed { i, e ->
                        if (i > 0) Divider()
                        RowItem(when (e.kind) { "wifi" -> Ic.CAMERA; "ble" -> Ic.BT; else -> Ic.THERMO },
                            "${e.name} · ${when (e.kind) { "wifi" -> "Wi-Fi"; "ble" -> "BLE"; else -> "Heat" }}",
                            // "Found by you" first: the user's own word outranks the automatic entries
                            (if (e.found != null) "Found by you · " else "") +
                            "${e.room} · ${timeFmt.format(Date(e.at))}${if (e.kind != "heat") " · ${e.rssi} dBm" else ""}") {
                            RiskBadge(e.risk)   // rows open nothing yet, so no chevron
                        }
                    }
                }
            }
        }
        PillButton("Export evidence report", onExport, Modifier.fillMaxWidth(), icon = Ic.DOWNLOAD, enabled = all.isNotEmpty())
        Text("CSV with times, rooms, addresses and signal readings.",
            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp))
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun BigStat(n: Int, label: String, modifier: Modifier, color: Color = Navy) {
    Column(modifier) {
        Text("$n", fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = color)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

// Entries per day for the last seven days, today on the right
@Composable
private fun WeekBars(all: List<Entry>) {
    val cal = Calendar.getInstance()
    val days = (6 downTo 0).map { back ->
        val c = cal.clone() as Calendar; c.add(Calendar.DAY_OF_YEAR, -back)
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        val start = c.timeInMillis
        SimpleDateFormat("EEEEE", Locale.US).format(c.time) to all.count { it.at >= start && it.at < start + 86_400_000L }
    }
    val max = maxOf(1, days.maxOf { it.second })
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        days.forEachIndexed { i, (d, n) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height((6 + 30f * n / max).dp).background(if (n == 0) Color.White.copy(alpha = 0.25f) else if (i == 6) Accent else Color.White.copy(alpha = 0.7f), RoundedCornerShape(5.dp)))
                Spacer(Modifier.height(6.dp))
                Text(d, style = MaterialTheme.typography.labelMedium, color = if (i == 6) Navy else Faint)
            }
        }
    }
}

// ---------------------------------------------------------------- help
private val LINES = listOf(
    Triple("National Domestic Violence Hotline", "24/7 · or text START to 88788", "1-800-799-7233"),
    Triple("VictimConnect Resource Center", "Stalking & crime victim support", "1-855-484-2846"),
    Triple("SafeLink · Massachusetts", "Statewide DV hotline · 24/7", "1-877-785-2020"),
    Triple("RAINN Sexual Assault Hotline", "24/7 · Confidential", "1-800-656-4673"),
)

@Composable
fun HelpScreen(onDial: (String) -> Unit) {
    Page {
        Header("You are not alone", "Help")
        GlassCard {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconCircle(Ic.ALERT, Accent.copy(alpha = 0.22f), Ember)
                Column(Modifier.weight(1f)) {
                    Text("In immediate danger?", style = MaterialTheme.typography.titleMedium)
                    Text("Call emergency services now. Say your address first if you can.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(14.dp))
            PillButton("Call 911", { onDial("911") }, Modifier.fillMaxWidth(), color = Ember, icon = Ic.PHONE)
        }
        GlassCard {
            Row { Eyebrow("Support lines"); Spacer(Modifier.weight(1f)); Text("Free · Confidential", style = MaterialTheme.typography.labelMedium) }
            Spacer(Modifier.height(4.dp))
            LINES.forEachIndexed { i, (name, sub, number) ->
                if (i > 0) Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(sub, style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(3.dp))
                        Text(number, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.size(44.dp).background(LightPill, CircleShape).clickable { onDial(number) }, contentAlignment = Alignment.Center) { Ico(Ic.PHONE, CocoBlack, 18.dp) }
                }
            }
        }
        GlassCard(fill = Glass) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Ico(Ic.INFO, Slate, 18.dp)
                Text("Calls show up in your phone's call history. Clear it if someone else might check your phone.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ---------------------------------------------------------------- profile + companion device
@Composable
fun ProfileScreen(onPair: () -> Unit, onStop: () -> Unit, onSwitch: () -> Unit, onForget: () -> Unit, onSend: (String) -> Unit, onClearLog: () -> Unit, onRoom: (String) -> Unit) {
    val link by AppState.link.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val dev by AppState.device.collectAsStateWithLifecycle()
    val transport by AppState.transport.collectAsStateWithLifecycle()
    val debug by AppState.debug.collectAsStateWithLifecycle()
    val room by AppState.room.collectAsStateWithLifecycle()
    val lastAt by AppState.lastLineAt.collectAsStateWithLifecycle()
    val entries by Log.entries.collectAsStateWithLifecycle()
    var rename by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var nameBoard by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    var forgotten by remember { mutableStateOf(false) }       // then: how to clear the pairing on both sides
    val chosen by Companions.chosen.collectAsStateWithLifecycle()
    val connected = link == LinkState.CONNECTED
    val transportName = when (transport) { "usb" -> "USB-C cable"; "bridge" -> "Laptop bridge"; else -> "Bluetooth" }
    // its own name while connected, the remembered one while it's away (Companions in Link.kt)
    val remembered = companionName()
    val boardName = if (connected) dev?.name?.takeIf { it.isNotBlank() } else remembered

    // the board's own name (NAME command, saved on the board, never broadcast)
    if (nameBoard) {
        var v by remember { mutableStateOf(boardName ?: "") }
        AlertDialog(onDismissRequest = { nameBoard = false }, containerColor = Solid,
            title = { Text("Name this companion", style = MaterialTheme.typography.titleLarge) },
            text = { Column {
                OutlinedTextField(v, { v = it.take(24) }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("Saved on the companion itself, so every paired phone sees it. It is not broadcast: nearby phones still see only a generic name.",
                    style = MaterialTheme.typography.bodySmall)
            } },
            confirmButton = { TextButton(onClick = { onSend("NAME," + boardNameOf(v)); nameBoard = false }) { Text("Save", color = Navy) } },
            dismissButton = { TextButton(onClick = { nameBoard = false }) { Text("Cancel", color = Slate) } })
    }

    if (confirmForget) AlertDialog(onDismissRequest = { confirmForget = false }, containerColor = Solid,
        title = { Text("Forget ${boardName ?: "this companion"}?", style = MaterialTheme.typography.titleLarge) },
        text = { Text("Iris stops connecting to it. Your log stays.", style = MaterialTheme.typography.bodySmall) },
        confirmButton = { TextButton(onClick = { onForget(); confirmForget = false; forgotten = true }) { Text("Forget", color = Ember) } },
        dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancel", color = Slate) } })
    // The pairing itself is kept by Android and by the board, out of the app's reach: to show
    // the whole pairing again (a demo), both sides have to drop it.
    if (forgotten) AlertDialog(onDismissRequest = { forgotten = false }, containerColor = Solid,
        title = { Text("To pair from scratch", style = MaterialTheme.typography.titleLarge) },
        text = { Text("1. Hold the companion's button for 5 seconds until it says Phones forgotten.\n" +
            "2. In the phone's Bluetooth settings, forget Phygital.\nThen tap Pair: it will ask for a new code.",
            style = MaterialTheme.typography.bodySmall) },
        confirmButton = { TextButton(onClick = { forgotten = false }) { Text("OK", color = Navy) } })

    if (rename) RenameDialog(room) { it?.let(onRoom); rename = false }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, containerColor = Solid,
        title = { Text("Clear the log?", style = MaterialTheme.typography.titleLarge) },
        text = { Text("Every sweep and reading on this phone is deleted. This cannot be undone.", style = MaterialTheme.typography.bodySmall) },
        confirmButton = { TextButton(onClick = { onClearLog(); confirmClear = false }) { Text("Clear", color = Ember) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep", color = Slate) } })

    Page {
        Header("Settings", "Profile")

        // The companion's "connected screen": its state, and its own screen mirrored
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Companion device"); Spacer(Modifier.weight(1f))
                StatusChip(when (link) { LinkState.CONNECTED -> "Connected"; LinkState.SEARCHING -> "Searching…"; else -> "Not connected" },
                    when (link) { LinkState.CONNECTED -> Leaf; LinkState.SEARCHING -> Amber; else -> Faint })
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.clickable(enabled = connected) { nameBoard = true }) {
                IconCircle(Ic.DEVICE, Solid, TextHi, 44)
                Column(Modifier.weight(1f)) {
                    // the pencil (2026-11-23) shows the name can be changed: it used to be a hidden tap
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(boardName ?: "Iris companion", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        if (connected) Ico(Ic.EDIT, Slate, 16.dp)
                    }
                    Text(if (connected) "$transportName · synced ${ago(lastAt)}" else if (lastAt > 0) "Last seen ${ago(lastAt)}" else "Pair to start a sweep",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(14.dp))
            Row { Spec("Model", "XIAO ESP32-S3 · Rev A", Modifier.weight(1f)); Spec("Firmware", dev?.fw?.let { "v$it" } ?: "—", Modifier.weight(1f)) }
            Spacer(Modifier.height(10.dp))
            Row {
                Spec("Sensors", if (st == null) "Wi-Fi · BLE · Thermal" else "Wi-Fi · BLE" + if (st?.thermal == true) " · Thermal" else " · no camera", Modifier.weight(1f))
                Spec("Link", if (connected) transportName + (dev?.mtu?.takeIf { transport == "ble" }?.let { " · MTU $it" } ?: "") +
                    when (dev?.link) { "dev" -> " · dev access"; "paired" -> " · paired"; else -> "" } else "—", Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Eyebrow("Its own screen")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PAGE_NAMES.forEachIndexed { i, n ->
                    Chip(n.lowercase().replaceFirstChar { it.uppercase() }, st?.page == i, { onSend("PAGE,$i") }, enabled = connected)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(if (connected) "What it shows on its own screen. Tap to switch." else "Four pages, one button.", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (connected) {
                    PillButton("Find device", { onSend("PING") }, Modifier.weight(1f), filled = false, icon = Ic.VIBRATE)
                    PillButton("Unpair", onStop, Modifier.weight(1f), filled = false, icon = Ic.LINK)
                } else PillButton(if (link == LinkState.SEARCHING) "Searching…" else "Pair companion", onPair, Modifier.fillMaxWidth(), icon = Ic.DEVICE, enabled = link == LinkState.OFF)
            }
            // another board (a teammate's, a spare): the picker lists every companion in range
            if (transport == "ble") {
                Spacer(Modifier.height(10.dp))
                PillButton("Switch companion", onSwitch, Modifier.fillMaxWidth(), filled = false, icon = Ic.SCAN)
                if (chosen != null) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = { confirmForget = true }, Modifier.fillMaxWidth()) {
                        Text("Forget this companion", color = Ember, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        GlassCard(pad = 12) {
            // was called "Discreet mode" until 2026-11-23; that name now means the app disguise below
            RowItem(Ic.VIBRATE, "Silent companion", "No chirps or clicks", square = true) {
                Toggle(st?.sound == false, { onSend("SOUND,${if (it) 0 else 1}") }, enabled = connected)
            }
            Divider()
            RowItem(Ic.PIN, "Room", room, onClick = { rename = true }, square = true) { Chevron() }
            Divider()
            RowItem(Ic.SHIELD, "Data & privacy", "${entries.size} readings, on this phone only", onClick = { if (entries.isNotEmpty()) confirmClear = true }, square = true) {
                Text(if (entries.isEmpty()) "" else "Clear", style = MaterialTheme.typography.bodySmall, color = Ember, fontWeight = FontWeight.SemiBold)
            }
            Divider()
            RowItem(Ic.INFO, "Debug", "Raw lines and transport", square = true) {
                Toggle(debug, { AppState.debug.value = it })
            }
        }
        DiscreetCard()
        Text("Listens only. A lead is a place to look, not proof.",
            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp))
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Spec(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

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
        Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = TAB_BAR_SPACE),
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

// ---------------------------------------------------------------- discreet mode (Profile)
/** "Choose a code" (twice, 4-20 letters or digits), shared by Profile's Discreet mode switch and the tab
 *  bar's Hide item. hideAfter: the Hide item turns discreet mode on and hides at once.
 *  Port of DiscreetCodeAlert in Screens.swift. */
@Composable
fun DiscreetCodeDialog(hideAfter: Boolean, onClose: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val digits = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, autoCorrectEnabled = false)
    val dots = androidx.compose.ui.text.input.PasswordVisualTransformation()
    AlertDialog(onDismissRequest = onClose, containerColor = Solid,
        title = { Text("Choose a code", style = MaterialTheme.typography.titleLarge) },
        text = { Column {
            Text(if (hideAfter) "Iris will turn into a weather app. To get back in, type this code in its search box."
                 else "You'll type it into the weather app's search box to open Iris.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(code, { code = it.filter(Char::isLetterOrDigit).take(Discreet.MAX_CODE) }, singleLine = true, label = { Text("A word or number") },
                keyboardOptions = digits, visualTransformation = dots, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(again, { again = it.filter(Char::isLetterOrDigit).take(Discreet.MAX_CODE) }, singleLine = true, label = { Text("Same code again") },
                keyboardOptions = digits, visualTransformation = dots, modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Ember) }
        } },
        confirmButton = { TextButton(onClick = {
            val clash = Discreet.codeClash(code)
            if (clash != null) error = clash
            else if (Discreet.validCode(code) && Discreet.norm(code) == Discreet.norm(again)) {
                Discreet.setCode(code); Discreet.setEnabled(true); onClose()
                if (hideAfter) Discreet.hideAll()
            } else error = "Use 4 to 20 letters or numbers, the same in both boxes."
        }) { Text(if (hideAfter) "Save and hide" else "Save", color = Navy) } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel", color = Slate) } })
}

/** Turn the weather disguise on (choosing a code first), change the code, edit the decoy's
 *  cities, set the emergency contact and help city, or hide right now. See Discreet.kt for how
 *  it works and what it doesn't protect. Port of DiscreetCard in Screens.swift. */
@Composable
fun DiscreetCard() {
    val on by Discreet.enabled.collectAsStateWithLifecycle()
    val cities by Discreet.cities.collectAsStateWithLifecycle()
    val contactName by Discreet.contactName.collectAsStateWithLifecycle()
    val contactPhone by Discreet.contactPhone.collectAsStateWithLifecycle()
    val helpCity by Discreet.helpCity.collectAsStateWithLifecycle()
    val live by LiveWeather.enabled.collectAsStateWithLifecycle()
    var askCode by remember { mutableStateOf(false) }
    var askCities by remember { mutableStateOf(false) }
    var editContact by remember { mutableStateOf(false) }

    if (askCode) DiscreetCodeDialog(hideAfter = false) { askCode = false }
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
        RowItem(Ic.LOCK, "Discreet mode", if (on) "Opens as a weather app" else "Disguise Iris as a weather app", square = true) {
            Toggle(on, { if (it) askCode = true else Discreet.setEnabled(false) })
        }
        if (on) {
            Divider()
            RowItem(Ic.PIN, "Weather cities", cities.joinToString(", "), onClick = { askCities = true }, square = true) { Chevron() }
            Divider()
            // Weather.kt: real weather for saved cities (coordinates only go to Open-Meteo), or built in only
            RowItem(Ic.LINK, "Live weather", if (live) "Real weather for saved cities. Goes online" else "Built-in weather only. Never goes online", square = true) {
                Toggle(live, { LiveWeather.setEnabled(it) })
            }
            Divider()
            RowItem(Ic.PHONE, "Emergency contact",
                if (Discreet.hasContact()) "${contactName.ifEmpty { contactPhone }} · search $helpCity" else "Text someone from the weather app",
                onClick = { editContact = true }, square = true) { Chevron() }
            Divider()
            RowItem(Ic.EDIT, "Change code", "Type it in the weather search to get back in", onClick = { askCode = true }, square = true) { Chevron() }
            Spacer(Modifier.height(10.dp))
            PillButton("Hide now", { Discreet.hideAll() }, Modifier.fillMaxWidth(), icon = Ic.LOCK)
        }
        Spacer(Modifier.height(8.dp))
        Text(if (on) "Iris goes back to the weather screen every time you leave it, and your home screen shows it as Weather (re-add the shortcut if it disappears). To get back in, search for your code. Hide also turns the companion into a power bank; your code turns it back. The companion keeps listening underneath. Forgot the code? Clearing Iris's storage or reinstalling clears it, and your log with it."
             else "For when someone might look at your phone. Iris opens as a weather app; searching for your code brings it back.",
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
            OutlinedTextField(city, { city = it }, singleLine = true, label = { Text("Help city, e.g. Lisbon") }, modifier = Modifier.fillMaxWidth())
            Text(if (!cityOk) "Use letters only, 3 or more."
                 else if (clash) "Pick a city that isn't in your weather list."
                 else if (isCode) "That's your unlock code. Pick a different city."
                 else "Search for this city in the weather app to open a text to your contact with the message below. You still press Send. Afterwards the screen shows that city's weather, like any search.",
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

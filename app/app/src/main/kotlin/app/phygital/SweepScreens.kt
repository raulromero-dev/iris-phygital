package app.phygital

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------- sweep (Draft 3, 2026-12-01)
// Frames 01b-pair-no-device, 02-sweep-pair / -scanning / -high-risk / -swipe-dismiss / -dismissed /
// -marked. The flower is the Start button; the list under it is this sweep's devices (or the last
// sweep's while idle). Port: SweepScreens.swift.

private val SWEEP_DATE = SimpleDateFormat("MMM d · h:mm a", Locale.US)

/** "Very close" / "Nearby" / "Farther away", then the radio. */
fun leadLine(c: Cand) = "${signalWord(c.rssi)} · ${if (c.radio == 'W') "Wi-Fi" else "Bluetooth"}"

/** Where the strongest reading came from, relative to where the phone faces now: 0 ahead, 1 right,
 *  2 behind, 3 left. Only when the room-map walk measured a bearing for this lead (Walk.kt). */
fun petalFor(mac: String?): Int? {
    mac ?: return null
    val g = Walk.guide(Walk.spots.value, mac)
    val b = g?.bearing ?: return null
    val h = Walk.heading.value ?: return null
    val d = norm180(b - h)
    return when { kotlin.math.abs(d) < 45 -> 0; d in 45f..135f -> 1; d in -135f..-45f -> 3; else -> 2 }
}

private val PETAL_WORDS = listOf("Strongest signal is ahead", "Strongest signal is to your right", "Strongest signal is behind you", "Strongest signal is to your left")

@Composable
fun SweepScreen(onPair: () -> Unit, onCompanion: () -> Unit, onLocate: (Cand) -> Unit, onOpen: (String) -> Unit,
                onEntry: (Entry) -> Unit, onFollow: (FollowPreset) -> Unit = {}) {
    val link by AppState.link.collectAsStateWithLifecycle()
    val det by AppState.det.collectAsStateWithLifecycle()
    val phase by SweepRun.phase.collectAsStateWithLifecycle()
    val pct by SweepRun.progress.collectAsStateWithLifecycle()
    val found by SweepRun.found.collectAsStateWithLifecycle()
    val last by SweepRun.last.collectAsStateWithLifecycle()
    val doneAt by SweepRun.doneAt.collectAsStateWithLifecycle()
    val toast by SweepRun.toast.collectAsStateWithLifecycle()
    val alwaysOn by Prefs.alwaysOn.collectAsStateWithLifecycle()
    val heading by Walk.heading.collectAsStateWithLifecycle()
    var marking by remember { mutableStateOf<Cand?>(null) }
    val connected = link == LinkState.CONNECTED
    val heat = det?.heat ?: 0
    val live = phase == SweepRun.Phase.DONE || (phase == SweepRun.Phase.SCANNING && alwaysOn)
    val top: Risk? = found.map { riskOf(it.weight) }.let { r -> when { Risk.HIGH in r -> Risk.HIGH; Risk.MEDIUM in r -> Risk.MEDIUM; r.isEmpty() -> null; else -> Risk.LOW } }
    val mode = when {
        !connected -> Flower.NoDevice
        phase == SweepRun.Phase.SCANNING && !alwaysOn -> Flower.Scanning(pct)
        live -> Flower.Result(top, found.size)
        else -> Flower.Ready
    }
    val petal = if (live && heading != null) petalFor(found.firstOrNull()?.mac) else null
    // the toast stays 4 s, as a snackbar would
    LaunchedEffect(toast) { if (toast != null) { delay(4000); SweepRun.toast.value = null } }
    marking?.let { c -> MarkMineDialog(c) { label -> if (label != null) KnownDevices.add(c, label); marking = null } }

    Box {
        Page(live && top == Risk.HIGH) {
            Header(when { !connected -> "Welcome to Iris"; phase == SweepRun.Phase.IDLE -> "Ready · Wi-Fi + BLE on"; else -> "Scanning Wi-Fi + BLE" }, "Sweep") {
                DevicePill(onPair, onCompanion)
            }
            GlassCard(pad = 14) {
                Box(Modifier.fillMaxWidth().clickable {
                    when { !connected -> onPair(); phase != SweepRun.Phase.SCANNING -> SweepRun.start() }
                }) { PetalFlower(mode, petal) }
                when {
                    !connected -> {}
                    petal != null -> HintLine(PETAL_WORDS[petal], Ic.ARROW)
                    mode is Flower.Scanning -> HintLine("From your current position")
                    mode is Flower.Result -> HintLine(if (alwaysOn) "Always on · listening" else "Tap the flower to sweep again")
                    else -> HintLine("Hold your phone at chest height")
                }
                Spacer(Modifier.height(4.dp))
            }

            // this sweep's devices, or the last sweep's while idle (frames: "Found in this room" / "Your last sweep")
            val shown = if (live) found else last?.found ?: emptyList()
            val title = if (live) "Found in this room" else "Your last sweep"
            val whenTxt = if (live) SWEEP_DATE.format(Date(if (phase == SweepRun.Phase.DONE) doneAt else System.currentTimeMillis())) else last?.let { SWEEP_DATE.format(Date(it.at)) }
            if (connected && (live || last != null)) GlassCard(fill = Dark, pad = 16) {
                CardHead(title, whenTxt)
                Spacer(Modifier.height(4.dp))
                if (shown.isEmpty()) Text(if (live) "Nothing to look at in this room." else "Nothing was found last time.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp))
                shown.forEachIndexed { i, c ->
                    key(c.mac + c.radio) {
                        if (i > 0) Divider()
                        if (live) SwipeRow(c, onDismiss = { SweepRun.dismiss(c) }) { LeadRow(c, { onLocate(c) }, { marking = c }) }
                        else LeadRow(c, { onLocate(c) }, { marking = c })
                    }
                }
                if (live && shown.isNotEmpty()) Text("Tap one to find it. Swipe left to dismiss it.", style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 8.dp))
            }

            Tools(onThermal = { onOpen("heat") }, heat = heat)
            // Not in Draft 3, kept: the follow check's walk test depends on it
            FollowCard(onOpen = { onOpen("follow") }, onStart = onFollow)
        }
        toast?.let { t ->
            SaveToast(t, onView = { SweepRun.toast.value = null; t.entry?.let(onEntry) },
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = TAB_BAR_SPACE + 8.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LeadRow(c: Cand, onClick: () -> Unit, onLong: () -> Unit) {
    val high = riskOf(c.weight) == Risk.HIGH
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLong).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(52.dp).background(if (high) Accent else Color.White.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
            Ico(if (c.radio == 'W') Ic.WIFI else Ic.BT, TextHi, 24.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(c.name, style = MaterialTheme.typography.titleMedium, fontSize = 19.sp, maxLines = 1)
            Text(leadLine(c), style = MaterialTheme.typography.bodySmall)
        }
        if (riskOf(c.weight) == Risk.MEDIUM) RiskBadge(Risk.MEDIUM)
        SignalBars(c.rssi)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeRow(c: Cand, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v -> if (v == SwipeToDismissBoxValue.EndToStart) { onDismiss(); true } else false })
    SwipeToDismissBox(state, enableDismissFromStartToEnd = false, backgroundContent = {
        // the frame's white wipe behind the row, only while it slides away
        if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.85f)))))
    }) { content() }
}

// ---------------------------------------------------------------- pair (01b-pair-searching)
/** "Pair device": every companion advertising nearby, closest first, with a Pair button. The code is
 *  typed in the phone's own Bluetooth dialog (apps can't type it), as before. Replaces the picker
 *  dialog (2026-11-23). Boards advertise no name: one paired before shows its remembered name. */
@Composable
fun PairScreen(onPick: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scanner = remember { BoardScanner(ctx) }
    DisposableEffect(Unit) { scanner.start(); onDispose { scanner.stop() } }
    val found by scanner.found.collectAsStateWithLifecycle()
    val chosen by Companions.chosen.collectAsStateWithLifecycle()
    val names by Companions.names.collectAsStateWithLifecycle()
    val boards = found.sortedWith(compareByDescending<BoardScanner.Found> { it.rssi / 10 }.thenBy { it.first })
    val pulse = rememberInfiniteTransition(label = "pulse")
    val p by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "p")
    Page {
        Header("Sweep", "Pair device", onBack = onBack)
        GlassCard(pad = 18) {
            Box(Modifier.fillMaxWidth().aspectRatio(1.6f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2
                    drawCircle(Color.White.copy(alpha = 0.25f), r * 0.95f, center, style = Stroke(2f))
                    drawCircle(Color.White.copy(alpha = 0.45f), r * 0.68f, center, style = Stroke(2.5f))
                    drawCircle(Accent.copy(alpha = 0.6f * (1 - p)), r * (0.35f + 0.6f * p), center, style = Stroke(2f))
                }
                FlowerGlyph()
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = Accent, strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(if (boards.isEmpty()) "Looking for your device…" else "Found ${boards.size} nearby", color = TextHi, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }
        }
        GlassCard(fill = Dark, pad = 18) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                StepRow("1", "Turn it on", "Switch it on until its screen lights up.", disc = Color.White.copy(alpha = 0.18f))
                StepRow("2", "Hold it near your phone", "Keep them within about 1 m.", disc = Color.White.copy(alpha = 0.18f))
                StepRow("3", "Enter the code it shows", "Your phone asks for the code on the device's screen.", disc = Color.White.copy(alpha = 0.18f))
            }
        }
        boards.forEach { b ->
            val name = names[b.addr]?.takeIf { it.isNotBlank() }
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(58.dp).background(LightPill, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) { Ico(Ic.TARGET, CocoBlack, 28.dp) }
                Column(Modifier.weight(1f)) {
                    Text(name ?: "Iris companion · ${b.addr.takeLast(5)}", style = MaterialTheme.typography.titleMedium, fontSize = 19.sp)
                    Text("Found nearby · ${if (b.rssi > -60) "strong signal" else if (b.rssi > -75) "good signal" else "weak signal"}" +
                        if (b.addr == chosen) " · last used" else "", style = MaterialTheme.typography.bodySmall)
                }
                Text("PAIR", color = CocoBlack, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, letterSpacing = TIGHT,
                    modifier = Modifier.background(LightPill, RoundedCornerShape(999.dp)).clickable { onPick(b.addr) }.padding(horizontal = 22.dp, vertical = 12.dp))
            }
        }
        // the usual cause of "it connects, then drops": the phone still holds a pairing the board has
        // forgotten (reflashed, or PAIR,FORGET), and only Settings can remove it
        Text("Pairing keeps failing? Forget \"Phygital\" in the phone's Bluetooth settings, then try again.",
            style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

/** The four-petal mark from the pairing frame. */
@Composable
private fun FlowerGlyph() {
    Canvas(Modifier.size(70.dp)) {
        val r = size.minDimension * 0.2f
        val c = center
        for ((dx, dy) in listOf(0f to -1f, 1f to 0f, 0f to 1f, -1f to 0f)) {
            val pc = androidx.compose.ui.geometry.Offset(c.x + dx * r * 1.1f, c.y + dy * r * 1.1f)
            drawCircle(Color.White, r, pc, style = Stroke(5f))
        }
        drawCircle(Color.White, r * 1.05f, c)
    }
}

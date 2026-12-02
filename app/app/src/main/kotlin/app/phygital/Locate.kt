package app.phygital

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.hypot

// ---------------------------------------------------------------- locate (Draft 3, 2026-12-01)
// Frames 02.5-locate, -found-not-found, -mark-threat, -manual-check-start and 02.6-manual-check-step-*.
// One screen, as on the iPhone since look v2: the room map (Walk.kt, Aaron's walk) on top, the signal
// as a 10-step bar, then the Sweep guide (start in the middle, the corners, follow the signal, "Have you
// found it?"), or the manual check when the signal doesn't lead anywhere. The board's ring, Next/Auto
// and the lead chips are gone (Draft 3 picks the target on Sweep); the clicks switch moved to Sweep
// settings. Nothing here changes what counts as a suspect. Port: Locate.swift.

/** Where Locate is, kept while the user steps out to IR glint or Thermal and back. */
object LocateState {
    val step = MutableStateFlow(0)               // Sweep guide: 0..3
    val manual = MutableStateFlow(-1)            // manual check step, -1 off, MANUAL.size = done
    val found = MutableStateFlow(false)          // "If you find something" card
    fun reset() { step.value = 0; manual.value = -1; found.value = false }
}

/** Distance as words (UNCALIBRATED; −55 is the board's own "close" line). */
fun distanceWord(rssi: Int) = when { rssi > -55 -> "Right here"; rssi > -65 -> "About 1 m away"; rssi > -75 -> "A few metres away"; else -> "Far" }

/** The manual check (02.6): eleven places to look, each with a hint. Same text on iOS. */
val MANUAL = listOf(
    Triple("Look where it can see you", "Facing the bed, the shower, the sofa or a desk. Start with what points at those.", "Think about where someone would want to watch."),
    Triple("Check shelves and decor", "Books, frames, plants, and soft toys. Look closely at items with many parts.", "Some lenses are as small as a screw head."),
    Triple("Check things that are always plugged in", "Phone chargers, USB plugs, clocks, speakers, TV boxes, air purifiers.", "A charger with no phone on it is worth a second look."),
    Triple("Check smoke detectors and vents", "Ceiling detectors, air vents, sprinklers: anything on the ceiling that faces down.", "Use a chair only if it's safe."),
    Triple("Check the bathroom", "Towel hooks, shelves, mirrors, and anything facing the shower or toilet.", "Start with what faces the shower."),
    Triple("Check TVs and screens", "TV frames, set-top boxes, game consoles, remotes.", "A tiny hole with no reason to be there is a lead."),
    Triple("Check small gaps and holes", "Picture frames, wall holes, tissue boxes, things that look out of place.", "Compare with rooms you know."),
    Triple("Look for a lens glint", "Lights off. Use IR glint, or hold your phone's flashlight next to your eyes and sweep slowly.", "A lens shines back as a small blue or purple dot."),
    Triple("Look for small lights", "In the dark, look for tiny red or green lights on things that shouldn't have them.", "Many cameras hide their light: not seeing one proves nothing."),
    Triple("Feel for warmth", "Cameras run warm. Use Thermal near anything plugged in.", "Small warm spots in odd places can be electronics."),
    Triple("Check the Wi-Fi list", "Open your phone's Wi-Fi settings and look for names like CAM, IPC, HD or long codes.", "Don't join them. Just note the names."),
)

@Composable
fun LocateScreen(onBack: () -> Unit, onPair: () -> Unit, onCompanion: () -> Unit, onTool: (String) -> Unit, onInfo: (Cand) -> Unit,
                 onLog: () -> Unit, onPhoto: (Entry?) -> Unit, onDone: () -> Unit, motionStart: () -> Unit, motionStop: () -> Unit) {
    val loc by AppState.loc.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val cands by AppState.cands.collectAsStateWithLifecycle()
    val det by AppState.det.collectAsStateWithLifecycle()
    val step by LocateState.step.collectAsStateWithLifecycle()
    val manual by LocateState.manual.collectAsStateWithLifecycle()
    val findSomething by LocateState.found.collectAsStateWithLifecycle()
    val started by Walk.started.collectAsStateWithLifecycle()
    val spots by Walk.spots.collectAsStateWithLifecycle()
    val cap by Walk.capture.collectAsStateWithLifecycle()
    val you by Walk.you.collectAsStateWithLifecycle()
    val rotation by Walk.hasRotation.collectAsStateWithLifecycle()
    val heading by Walk.heading.collectAsStateWithLifecycle()
    val w by Walk.roomW.collectAsStateWithLifecycle()
    val h by Walk.roomH.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<String?>(null) }      // "threat" or "manual"
    var lastHeard by remember { mutableStateOf(System.currentTimeMillis()) }
    var offeredManual by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }

    // sensors and the walk's clock only while Locate is open
    DisposableEffect(Unit) { motionStart(); onDispose { motionStop() } }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); Walk.tick(now); delay(100) } }

    val fused = loc?.fused
    if (fused != null) lastHeard = now
    val hasTarget = st?.mac?.isNotBlank() == true && st?.mac != "-"
    val mac = st?.mac?.takeIf { hasTarget }
    val target: Cand? = mac?.let { m -> cands.firstOrNull { it.mac.equals(m, true) }
        ?: Cand(m, if (loc?.wifi != null) 'W' else 'B', fused ?: -100, 0, 0, st?.name?.ifBlank { null } ?: "Device") }
    val lostS = ((now - lastHeard) / 1000).toInt()
    val lost = hasTarget && lostS >= 30
    // signal lost for 30 s: offer the manual check once (02.5-locate-manual-check-start)
    LaunchedEffect(lost) { if (lost && !offeredManual && manual < 0) { offeredManual = true; sheet = "manual" } }
    // close enough: the guide moves on to "Have you found it?"
    LaunchedEffect(fused) { if (fused != null && fused > -55 && step == 2) LocateState.step.value = 3 }
    val corners = listOf(0f to 0f, w to 0f, 0f to h, w to h).count { (cx, cy) -> spots.any { hypot(it.x - cx, it.y - cy) < 1f } }
    LaunchedEffect(corners) { if (corners >= 4 && step == 1) LocateState.step.value = 2 }
    val leads = cands.count { it.weight >= Log.SUSPECT }

    when (sheet) {
        "threat" -> Sheet({ sheet = null }) {
            SheetTitle("Mark it as a threat?")
            SheetBody("Iris saves it to your Log with the time, place, and signal data, so you can use it as evidence.")
            Text("Don't touch or unplug it. It may have fingerprints on it.", color = Warn, fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton("Dismiss signal", { sheet = null; target?.let { SweepRun.dismiss(it) }; onDone() }, Modifier.weight(1f), Btn.GHOST)
                ActionButton("Mark as threat", { sheet = null; target?.let { SweepRun.markThreat(it, fused ?: it.rssi) }; onDone() }, Modifier.weight(1f), Btn.ACCENT, Ic.ALERT)
            }
        }
        "manual" -> Sheet({ sheet = null }) {
            SheetTitle("Try a manual check.")
            SheetBody("Some cameras only record and send no signal. A 10-minute check by hand covers what scans can miss.")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton("Not now", { sheet = null }, Modifier.weight(1f), Btn.GHOST)
                ActionButton("Start check", { sheet = null; LocateState.manual.value = 0; LocateState.found.value = false }, Modifier.weight(1f), Btn.LIGHT, Ic.SHIELD)
            }
        }
    }
    BackHandler(enabled = manual >= 0) { LocateState.manual.value = -1 }

    Page(fused != null && fused > -55) {
        Header(if (hasTarget) "Targeting ${target?.name ?: "a device"}" else "Pick a lead on Sweep", "Locate", onBack = onBack) {
            DevicePill(onPair, onCompanion)
        }
        // room map (Walk.kt): tap where you are; spots and the shading come from the walk
        GlassCard(pad = 16) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Room map", TextHi); Spacer(Modifier.weight(1f))
                Ico(Ic.WIFI, TextHi, 16.dp); Spacer(Modifier.width(4.dp)); Ico(Ic.BT, TextHi, 16.dp); Spacer(Modifier.width(6.dp))
                Text(if (leads == 1) "1 signal nearby" else "$leads signals nearby", style = MaterialTheme.typography.bodySmall, color = TextHi)
            }
            Spacer(Modifier.height(12.dp))
            RoomMap(mac)
        }
        // the signal, as the frame's bar: Far … Right here
        GlassCard(fill = Dark, pad = 18) {
            Text(when {
                !hasTarget -> "No target yet"
                lost -> "Signal lost · ${if (target?.radio == 'W') "Wi-Fi" else "Bluetooth"} signal lost for ${lostS}s"
                fused == null -> "Listening…"
                else -> "${distanceWord(fused)} · ${if (loc?.wifi != null) "Wi-Fi" else "Bluetooth"} signal $fused dBm"
            }, color = TextMid, fontSize = 18.sp)
            Spacer(Modifier.height(14.dp))
            SignalSegments(if (lost || fused == null) 0f else rssiPct(fused))
            Spacer(Modifier.height(10.dp))
            Row { Text("Far", style = MaterialTheme.typography.bodySmall); Spacer(Modifier.weight(1f)); Text("Right here", style = MaterialTheme.typography.bodySmall) }
            target?.let { t ->
                Text("What is this?", color = AccentText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                    modifier = Modifier.padding(top = 10.dp).clickable { onInfo(t) })
            }
        }

        when {
            manual >= 0 && findSomething -> FoundSomethingCard(onPhoto = { onPhoto(target?.let { Log.latestFor(it.mac) }) },
                onThreat = { sheet = "threat" }, onBack = { LocateState.found.value = false })
            manual >= 0 -> ManualCheckCard(manual, onFlag = { LocateState.found.value = true },
                onNext = { LocateState.manual.value = manual + 1; if (manual + 1 == MANUAL.size) Log.addFinding("check", "Manual check · nothing found", null, AppState.room.value) },
                onLog = onLog)
            else -> GlassCard(fill = Dark, pad = 18) {
                CardHead("Sweep guide", "Step ${step + 1} of 4")
                Spacer(Modifier.height(12.dp)); StepDashes(4, step + 1); Spacer(Modifier.height(18.dp))
                when (step) {
                    0 -> {
                        StepRow("1", "Start in the middle of the room", if (you == null) "Face the far wall: it's the top of the map. Not in the middle? Tap where you are."
                            else if (rotation) "Turns and steps are tracked from here." else "No rotation sensor: tap each spot you stand on.")
                        Spacer(Modifier.height(16.dp))
                        ActionButton(if (rotation) "Start the walk" else "Tap-only walk", { Walk.start(); LocateState.step.value = 1 }, Modifier.fillMaxWidth(), icon = Ic.ARROW)
                    }
                    1, 2 -> {
                        val g = mac?.let { Walk.guide(spots, it) }
                        if (step == 1) StepRow("2", "Stand in each corner of the room", "Hold your phone at chest height and turn slowly in place. $corners of 4 corners mapped.")
                        else StepRow("3", g?.head?.replaceFirstChar { it.uppercase() } ?: "Follow the signal", g?.body ?: "Walk toward where the bar fills up.",
                            titleColor = if (g?.close == true) AccentText else TextHi)
                        // live direction near the spot the arrow belongs to (same rule as before)
                        if (step == 2 && g?.bearing != null && heading != null && g.at != null && you != null && !g.close &&
                            hypot(you!!.x - g.at.x, you!!.y - g.at.y) < GUIDE_STEP_M + 0.5f) {
                            val d = norm180(g.bearing - heading!!)
                            Text(when { kotlin.math.abs(d) < AHEAD_DEG -> "Straight ahead"; d < 0 -> "Turn left ${(-d).toInt()}°"; else -> "Turn right ${d.toInt()}°" },
                                style = MaterialTheme.typography.titleLarge, color = AccentText, modifier = Modifier.padding(start = 46.dp, top = 8.dp))
                        }
                        Spacer(Modifier.height(16.dp))
                        val c = cap
                        if (c != null) {
                            Text(if (rotation) "${c.turned.toInt()}° of 360° · ${if (c.tooFast) "slower" else "${c.readings} readings"}" else "${c.readings} readings",
                                color = if (c.tooFast) AccentText else TextMid, fontSize = 15.sp)
                            Spacer(Modifier.height(10.dp))
                            ActionButton("Stop here", { Walk.finish(System.currentTimeMillis()) }, Modifier.fillMaxWidth(), Btn.GHOST)
                        } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ActionButton("Measure here", { mac?.let { Walk.beginCapture(it, System.currentTimeMillis()) } }, Modifier.weight(1f),
                                Btn.LIGHT, Ic.LOCATE, enabled = mac != null && you != null)
                            ActionButton("Next", { LocateState.step.value = step + 1 }, Modifier.weight(0.6f), Btn.GHOST)
                        }
                    }
                    else -> {
                        StepRow("4", "Have you found it?")
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ActionButton("Can't find it", { sheet = "manual" }, Modifier.weight(1f), Btn.GHOST)
                            ActionButton("Found it", { sheet = "threat" }, Modifier.weight(1f), Btn.LIGHT, Ic.CHECK, enabled = hasTarget)
                        }
                    }
                }
            }
        }
        Tools(onGlint = { onTool("glint") }, onThermal = { onTool("heat") }, heat = det?.heat ?: 0)
    }
}

/** Ten segments: three sage, three amber, four pink as they light up; dark when not reached. */
@Composable
fun SignalSegments(pct: Float) {
    val lit = (pct * 10).toInt().coerceIn(0, 10)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(10) { i ->
            val col = when { i >= lit -> Color.White.copy(alpha = 0.10f); i < 3 -> SilverFern; i < 6 -> Warn; else -> Accent }
            Box(Modifier.weight(1f).height(10.dp).background(col, RoundedCornerShape(5.dp)))
        }
    }
}

@Composable
private fun ManualCheckCard(i: Int, onFlag: () -> Unit, onNext: () -> Unit, onLog: () -> Unit) {
    GlassCard(fill = Dark, pad = 18) {
        CardHead("Manual check", if (i >= MANUAL.size) "Done" else "Step ${i + 1} of ${MANUAL.size}")
        Spacer(Modifier.height(12.dp)); StepDashes(MANUAL.size, minOf(i + 1, MANUAL.size)); Spacer(Modifier.height(18.dp))
        if (i >= MANUAL.size) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(32.dp).background(LightPill, CircleShape), contentAlignment = Alignment.Center) { Ico(Ic.CHECK, CocoBlack, 16.dp) }
                Column(Modifier.weight(1f)) {
                    Text("Nothing suspicious found", style = MaterialTheme.typography.titleMedium, fontSize = 19.sp)
                    Text("You finished all ${MANUAL.size} checks. Your results are saved to the Log.", style = MaterialTheme.typography.bodyMedium, color = TextMid)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Italic("Re-check if the room changes.", Modifier.weight(1f))
                SmallPill("View log", Ic.ARROW, onLog)
            }
        } else {
            val (title, body, hint) = MANUAL[i]
            Box(Modifier.clickable(onClick = onNext)) { StepRow("${i + 1}", title, body, disc = Solid) }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Italic(hint, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(40.dp).background(Color.White.copy(alpha = 0.12f), CircleShape).clickable(onClick = onFlag), contentAlignment = Alignment.Center) {
                    Ico(Ic.FLAG, TextHi, 18.dp)
                }
            }
            Spacer(Modifier.height(12.dp))
            ActionButton(if (i + 1 == MANUAL.size) "Finish" else "Next", onNext, Modifier.fillMaxWidth(), Btn.GHOST)
        }
    }
}

/** "If you find something" (02.6-manual-check-step-2): don't touch it, take photos, then mark it. */
@Composable
private fun FoundSomethingCard(onPhoto: () -> Unit, onThreat: () -> Unit, onBack: () -> Unit) {
    var part by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxWidth().background(Dark, CardShape).border(1.5.dp, Accent, CardShape).padding(18.dp)) {
        CardHead("If you find something", "${part + 1} of 2")
        Spacer(Modifier.height(12.dp)); StepDashes(2, part + 1, Accent); Spacer(Modifier.height(18.dp))
        if (part == 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(32.dp).background(Accent, CircleShape), contentAlignment = Alignment.Center) { Ico(Ic.CAMERA, TextHi, 16.dp) }
                Column(Modifier.weight(1f)) {
                    Text("Don't touch or unplug it", style = MaterialTheme.typography.titleMedium, fontSize = 19.sp)
                    Text("Take photos first. Then cover it with a towel, or move out of its view.", style = MaterialTheme.typography.bodyMedium, color = TextMid)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Italic("Fingerprints may be on it.", Modifier.weight(1f))
                SmallPill("Take photo", Ic.CAMERA, onPhoto)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton("Back", onBack, Modifier.weight(1f), Btn.GHOST)
                ActionButton("Next", { part = 1 }, Modifier.weight(1f), Btn.LIGHT)
            }
        } else {
            StepRow("2", "Save it as evidence", "Iris logs it with the time, room and signal. Then leave, and get help if you feel unsafe.")
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton("Back", { part = 0 }, Modifier.weight(1f), Btn.GHOST)
                ActionButton("Mark as threat", onThreat, Modifier.weight(1f), Btn.ACCENT, Ic.ALERT)
            }
        }
    }
}

/** A small light pill with an icon: "View log →", "Take photo". */
@Composable
fun SmallPill(text: String, ic: Ic, onClick: () -> Unit) {
    Row(Modifier.background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ic != Ic.ARROW) Ico(ic, TextHi, 16.dp)
        Text(text, color = TextHi, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        if (ic == Ic.ARROW) Ico(ic, TextHi, 16.dp)
    }
}

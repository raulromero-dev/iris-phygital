package app.phygital

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------- follow check (Follow.kt)
// Android port of the iOS FollowCard / FollowScreen (2026-11-30), same wording. Moved here from
// Screens.kt on 2026-12-01 when the Normal check became a saved record (History screen) and the
// cellular receiver joined it (CellCard). iOS has neither yet.

private fun s(n: Int, word: String) = "$n $word${if (n == 1) "" else "s"}"
private fun day(t: Double) = SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault()).format(Date((t * 1000).toLong()))

/** Sweep's card for the follow check: start it (Normal records, Demo doesn't), or see how it's going. */
@Composable
fun FollowCard(onOpen: () -> Unit, onStart: (FollowPreset) -> Unit) {
    val running by FollowCheck.running.collectAsStateWithLifecycle()
    val preset by FollowCheck.preset.collectAsStateWithLifecycle()
    val tracks by FollowCheck.tracks.collectAsStateWithLifecycle()
    val stops by FollowCheck.stopCount.collectAsStateWithLifecycle()
    val atStop by FollowCheck.atStop.collectAsStateWithLifecycle()
    val denied by FollowCheck.locationDenied.collectAsStateWithLifecycle()
    val history by FollowCheck.history.collectAsStateWithLifecycle()
    val since by FollowCheck.since.collectAsStateWithLifecycle()
    val cellLive by CellListener.live.collectAsStateWithLifecycle()
    val warnings = tracks.count { it.level == FollowLevel.WARNING }
    val recording = running && preset == FollowPreset.NORMAL
    GlassCard(pad = 16) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Eyebrow("Follow check", TextHi); Spacer(Modifier.weight(1f))
            if (running) Text(if (recording) "Recording" else preset.name, style = MaterialTheme.typography.labelMedium,
                color = if (recording) AccentText else TextMid)
        }
        Spacer(Modifier.height(8.dp))
        if (running) {
            Text(when { warnings > 0 -> "Something may be following you"; tracks.isEmpty() -> "Nothing with you so far"
                        else -> "Watching ${s(tracks.size, "tracker")}" },
                style = MaterialTheme.typography.titleMedium, color = if (warnings > 0) AccentText else TextHi)
            Text("${s(stops, "stop")}${if (recording) " in the last 3 h" else ""} · ${if (atStop == null) "moving" else "stopped"}" +
                (if (denied) " · location off, using Wi-Fi places" else "") +
                (if (cellLive.isNotEmpty()) " · cellular upload nearby" else ""), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Details", onOpen, Modifier.weight(1f), color = LightPill)
                PillButton("Stop", { FollowCheck.stop() }, Modifier.weight(1f), color = LightPill)
            }
        } else {
            Text("Checks whether an unknown tracker stays with you as you move between places. Start keeps a 14-day record on this phone.",
                style = MaterialTheme.typography.bodySmall)
            if (history.isNotEmpty() && since > 0)
                Text("Record: ${s(history.size, "tracker")} since ${day(since)}.", style = MaterialTheme.typography.bodySmall, color = TextMid)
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
fun FollowScreen(onBack: () -> Unit, onFind: (String) -> Unit, onHistory: () -> Unit, onCell: (Boolean) -> Unit) {
    val running by FollowCheck.running.collectAsStateWithLifecycle()
    val p by FollowCheck.preset.collectAsStateWithLifecycle()
    val tracks by FollowCheck.tracks.collectAsStateWithLifecycle()
    val stops by FollowCheck.stopCount.collectAsStateWithLifecycle()
    val atStop by FollowCheck.atStop.collectAsStateWithLifecycle()
    var picked by remember { mutableStateOf<FollowTrack?>(null) }
    picked?.let { t ->
        AlertDialog(onDismissRequest = { picked = null }, containerColor = Solid,
            title = { Text(t.name, style = MaterialTheme.typography.titleLarge) },
            text = { Text("Seen with you for ${(t.timeWithS / 60).toInt()} min at ${t.stops} stops." +
                (if (t.days > 1) " In your record it was around on ${t.days} different days." else ""), style = MaterialTheme.typography.bodySmall) },
            confirmButton = { Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { picked = null; onFind(t.mac) }) { Text("Find it", color = Navy) }
                TextButton(onClick = { picked = null; KnownDevices.add(Cand(t.mac, 'B', t.rssi, 0, 0, t.name), t.name) }) {
                    Text(if (t.kind == "away") "It's mine" else "It's mine or a friend's", color = Navy) }
                TextButton(onClick = { picked = null }) { Text("Cancel", color = Slate) }
            } })
    }
    val recording = running && p == FollowPreset.NORMAL
    val stopTxt = if (p.stopDwellS >= 60) "${(p.stopDwellS / 60).toInt()} min" else "${p.stopDwellS.toInt()} s"
    Page(tracks.any { it.level == FollowLevel.WARNING }) {
        SubHeader("Following", onBack)
        GlassCard(pad = 16) {
            Text(if (running) "${s(stops, "stop")}${if (recording) " in the last 3 h" else " so far"} · ${if (atStop == null) "moving" else "stopped"}" else "Not running",
                style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text("A tag away from its owner is flagged after ${(p.awayTimeS / 60).toInt()} min with you across ${p.awayStops} stops; " +
                "other trackers get a note after ${(p.tagTimeS / 60).toInt()} min across ${p.tagStops} stops. A stop is $stopTxt in one place. " +
                "Tags with their owner nearby never count. " +
                if (recording) "Recording: it keeps going with the screen off and keeps 14 days on this phone. Don't swipe the app away."
                else "Keep the screen on while it runs.", style = MaterialTheme.typography.bodySmall)
        }
        if (tracks.isEmpty()) GlassCard {
            Text(if (running) "No unknown tracker with you yet. Keep the app open and carry the companion." else "Start a check from Sweep.",
                style = MaterialTheme.typography.bodySmall)
        } else GlassCard(pad = 14) {
            tracks.forEachIndexed { i, t ->
                if (i > 0) Divider()
                RowItem(Ic.BT, t.name, "${(t.timeWithS / 60).toInt()} min with you · ${s(t.stops, "stop")} · ${t.rssi} dBm" +
                    (if (t.days > 1) " · ${t.days} days" else ""),
                    onClick = { picked = t },
                    iconBg = when (t.level) { FollowLevel.WARNING -> Accent; FollowLevel.NOTE -> Warn.copy(alpha = 0.25f); else -> Color.Black.copy(alpha = 0.35f) },
                    iconTint = if (t.level == FollowLevel.NOTE) Warn else TextHi) {
                    if (t.level == FollowLevel.WARNING) Text("FOLLOWING?", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentText)
                    else if (t.level == FollowLevel.NOTE) Text("NOTE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Warn)
                    Spacer(Modifier.width(6.dp)); Chevron()
                }
            }
        }
        CellCard(onCell)
        PillButton("Record and history", onHistory, Modifier.fillMaxWidth(), color = LightPill, icon = Ic.CALENDAR)
        Text("A lead, not proof: find it and look before you decide.", style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/** The experimental cellular receiver on the USB-C port (Cellular.kt): listen, and what it hears. */
@Composable
fun CellCard(onCell: (Boolean) -> Unit) {
    val phase by CellListener.phase.collectAsStateWithLifecycle()
    val wanted by CellListener.wanted.collectAsStateWithLifecycle()
    val slices by CellListener.slices.collectAsStateWithLifecycle()
    val live by CellListener.live.collectAsStateWithLifecycle()
    val rounds by CellListener.rounds.collectAsStateWithLifecycle()
    val cur by CellListener.current.collectAsStateWithLifecycle()
    val own by CellListener.ownSending.collectAsStateWithLifecycle()
    val stopsNow by FollowCheck.atStop.collectAsStateWithLifecycle()
    GlassCard(pad = 16) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Eyebrow("Cellular uploads · experiment", TextHi); Spacer(Modifier.weight(1f))
            if (phase == CellListener.Phase.LISTENING) Text("Listening", style = MaterialTheme.typography.labelMedium, color = Good)
        }
        Spacer(Modifier.height(6.dp))
        when (phase) {
            CellListener.Phase.LISTENING -> {
                val learning = slices.isEmpty() || slices.all { it.state == CellState.LEARNING || it.state == CellState.REF }
                Text(when {
                    live.isNotEmpty() -> "Heavy upload nearby"
                    learning -> "Learning this place (${3 - rounds.coerceAtMost(3)} more scans, ~${(3 - rounds.coerceAtMost(3)) * 75 / 60 + 1} min)"
                    else -> "No heavy uploads"
                }, style = MaterialTheme.typography.titleMedium, color = if (live.isNotEmpty()) AccentText else TextHi)
                Text("Scan ${rounds + 1}${cur?.let { " · now at $it MHz" } ?: ""}. Short bursts are ignored; only a few minutes of steady sending shows here.",
                    style = MaterialTheme.typography.bodySmall)
                if (own) Text("This phone sent data itself during the last scan; those slices were skipped. Airplane mode with Bluetooth on avoids that.",
                    style = MaterialTheme.typography.bodySmall, color = Warn)
                for (e in live) {
                    val b = CellBands.of(e.mhz)
                    Spacer(Modifier.height(8.dp))
                    Text("${e.mhz} MHz · ${b.band}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
                    Text("${b.carriers} · for ${CellWords.minutes(e)} min, +${e.peakRise.toInt()} points busy", style = MaterialTheme.typography.bodySmall)
                    Text(CellWords.kind(e.stops.size), style = MaterialTheme.typography.bodySmall, color = TextMid)
                }
                if (slices.isNotEmpty()) { Spacer(Modifier.height(10.dp)); SliceBars(slices) }
                if (stopsNow == null && FollowCheck.running.value) Text("Moving: readings count toward \"with you\" once you stop.",
                    fontSize = 12.sp, color = TextLo)
                Spacer(Modifier.height(10.dp))
                PillButton("Stop listening", { onCell(false) }, Modifier.fillMaxWidth(), color = LightPill)
            }
            CellListener.Phase.CONNECTING -> Text("Connecting to the receiver…", style = MaterialTheme.typography.bodySmall)
            else -> {
                Text(when (phase) {
                    CellListener.Phase.NO_DEVICE -> "No receiver on the USB-C port. Plug in the second board (cellular_test) and try again."
                    CellListener.Phase.DENIED -> "USB access was refused. Try again and allow it."
                    CellListener.Phase.NOT_RECEIVER -> "That's a Phygital board, not the receiver. The board can stay on Bluetooth; plug the receiver in instead."
                    else -> "With the second board (the cellular receiver) on this phone's USB-C port, this listens for phones and cameras " +
                        "sending a lot of data over T-Mobile 5G (2.5 GHz) or the 1900 MHz band, and adds it to the record. " +
                        "AT&T and Verizon's lower bands are out of its reach. Put this phone in airplane mode with Bluetooth on."
                }, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                PillButton(if (wanted) "Try again" else "Listen", { onCell(true) }, Modifier.fillMaxWidth(), color = LightPill, icon = Ic.SCAN)
            }
        }
    }
}

/** One bar per slice: how busy it was this scan, PCS on the left, n41 on the right. Pink = rising above its
 *  own normal, bright pink = highlighted (sustained), grey = skipped (this phone was sending), faint = learning. */
@Composable
private fun SliceBars(slices: List<CellSliceStatus>) {
    val order = CellBands.SLICES.filter { it.group != "ref" }.map { it.mhz }
    val by = slices.associateBy { it.mhz }
    Canvas(Modifier.fillMaxWidth().height(46.dp)) {
        val n = order.size + 1                        // a gap between the two bands
        val w = size.width / n
        var x = 0f
        for ((i, m) in order.withIndex()) {
            if (i == 4) x += w                        // after the four PCS slices
            val st = by[m]
            val h = ((st?.busyPct ?: 0f) / 100f).coerceIn(0.04f, 1f) * size.height
            val c = when {
                st == null -> Color.White.copy(alpha = 0.10f)
                st.highlighted -> Accent
                st.state == CellState.BUSY -> AccentText.copy(alpha = 0.6f)
                st.state == CellState.OWN -> Color.Gray.copy(alpha = 0.5f)
                st.state == CellState.LEARNING -> Color.White.copy(alpha = 0.18f)
                else -> Color.White.copy(alpha = 0.45f)
            }
            drawRect(c, Offset(x + w * 0.15f, size.height - h), Size(w * 0.7f, h))
            x += w
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text("1900 MHz (PCS)", fontSize = 12.sp, color = TextLo, modifier = Modifier.weight(5f))
        Text("2.5 GHz n41 (T-Mobile)", fontSize = 12.sp, color = TextLo, modifier = Modifier.weight(10f), textAlign = TextAlign.End)
    }
}

/** Everything the record holds: trackers over 14 days, the user's stops, cellular uploads; export and clear. */
@Composable
fun FollowHistoryScreen(onBack: () -> Unit, onExport: () -> Unit) {
    val history by FollowCheck.history.collectAsStateWithLifecycle()
    val stops by FollowCheck.stopsInfo.collectAsStateWithLifecycle()
    val eps by FollowCheck.cellEpisodes.collectAsStateWithLifecycle()
    val since by FollowCheck.since.collectAsStateWithLifecycle()
    var clearing by remember { mutableStateOf(false) }
    if (clearing) AlertDialog(onDismissRequest = { clearing = false }, containerColor = Solid,
        title = { Text("Clear the record?", style = MaterialTheme.typography.titleLarge) },
        text = { Text("Deletes every stop, tracker and cellular reading this phone kept. Export it first if you need it.", style = MaterialTheme.typography.bodySmall) },
        confirmButton = { TextButton(onClick = { FollowCheck.clearRecord(); clearing = false }) { Text("Clear", color = AccentText) } },
        dismissButton = { TextButton(onClick = { clearing = false }) { Text("Cancel", color = Slate) } })
    Page(false) {
        SubHeader("Follow record", onBack)
        GlassCard(pad = 16) {
            Text(if (since > 0) "Since ${day(since)}" else "Nothing recorded yet", style = MaterialTheme.typography.titleMedium)
            Text("${s(stops.size, "stop")} · ${s(history.size, "tracker")} · ${s(eps.size, "cellular upload")}. " +
                "Kept on this phone only, for 14 days. Start on the Follow check card records; Demo doesn't.",
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Export CSV", onExport, Modifier.weight(1f), color = LightPill, icon = Ic.DOWNLOAD, enabled = since > 0)
                PillButton("Clear", { clearing = true }, Modifier.weight(1f), filled = false, enabled = since > 0)
            }
        }
        if (history.isNotEmpty()) GlassCard(pad = 14) {
            Eyebrow("Trackers", TextHi)
            history.take(40).forEachIndexed { i, t ->
                if (i > 0) Divider()
                RowItem(Ic.BT, t.name, "${(t.totalS / 60).toInt()} min in all · ${s(t.totalStops, "stop")} · " +
                    "${s(t.days, "day")} · last ${ago((t.lastSeen * 1000).toLong())}" + (if (t.kind == "away") " · away from owner" else ""),
                    iconBg = if (t.days > 1 || t.totalStops >= 3) Accent.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.35f))
            }
        }
        if (stops.isNotEmpty()) GlassCard(pad = 14) {
            Eyebrow("Your stops", TextHi)
            stops.take(40).forEachIndexed { i, st ->
                if (i > 0) Divider()
                RowItem(Ic.PIN, "Stop ${st.id}", "${day(st.firstAt)} · ${s(st.visits, "visit")} · ${st.minutes} min · " +
                    if (st.lat != null) "GPS" else "Wi-Fi place (${st.aps} access points)")
            }
        }
        if (eps.isNotEmpty()) GlassCard(pad = 14) {
            Eyebrow("Cellular uploads", TextHi)
            eps.take(30).forEachIndexed { i, e ->
                if (i > 0) Divider()
                val b = CellBands.of(e.mhz)
                RowItem(Ic.SCAN, "${e.mhz} MHz · ${CellWords.minutes(e)} min", "${day(e.start)} · ${b.band} · ${b.carriers}" +
                    (if (e.stops.isNotEmpty()) " · stops ${e.stops.sorted().joinToString(", ")}" else ""),
                    iconBg = if (e.stops.size >= 2) Accent.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.35f))
            }
            Text("Uploads heard at several of your stops point to something with you that keeps sending.", fontSize = 12.sp, color = TextLo)
        }
    }
}

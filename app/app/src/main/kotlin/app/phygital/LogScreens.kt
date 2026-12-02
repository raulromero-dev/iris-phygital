package app.phygital

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------- log (Draft 3, 2026-12-01)
// Frames 03-log-7d and 03b-log-entry-signal-bars (option E1 of three). Everything stays on the phone.
// Port: LogScreens.swift.

private val WINDOWS = listOf("24 h" to 1L, "7 days" to 7L, "30 days" to 30L, "All" to 0L)
private val TIME = SimpleDateFormat("h:mm a", Locale.US)
private val DAY = SimpleDateFormat("EEE, MMM d", Locale.US)

fun entryIcon(e: Entry): Ic = when (e.kind) {
    "wifi" -> if (DeviceGuide.of(Cand(e.mac, 'W', e.rssi, e.weight, 0, e.name))?.camera == true || e.weight >= 70) Ic.CAMERA else Ic.WIFI
    "ble" -> Ic.BT; "heat" -> Ic.THERMO; "glint", "photo" -> Ic.GLINT; "check" -> Ic.SHIELD; else -> Ic.DEVICE
}
fun entryRadio(e: Entry) = when (e.kind) { "wifi" -> "Wi-Fi"; "ble" -> "BLE"; "heat" -> "Thermal"; "glint" -> "IR glint"; "check" -> "Manual check"; else -> "Photo" }
fun foundWord(f: String?) = when (f) { "threat" -> "Marked as threat"; "dismissed" -> "Dismissed"; "found", "locate", "hand" -> "Found by you"; else -> null }
private fun mask(mac: String) = if (mac.length >= 17) mac.take(5) + ":••:" + mac.takeLast(5) else mac
private fun hm(s: Double): String { val m = (s / 60).toInt(); return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m" }

@Composable
fun LogScreen(onExport: () -> Unit, onEntry: (Entry) -> Unit) {
    val all by Log.entries.collectAsStateWithLifecycle()
    val history by FollowCheck.history.collectAsStateWithLifecycle()
    var win by remember { mutableStateOf(1) }
    var expanded by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val days = WINDOWS[win].second
    val since = if (days == 0L) 0L else now - days * 86_400_000L
    val entries = all.filter { it.at >= since }.sortedByDescending { it.at }

    Page {
        Header("Detection history", "Log")
        Segmented(WINDOWS.map { it.first }, win) { win = it }

        // "Often seen with you": the follow record's tracker with the most days (Follow.kt)
        history.filter { it.days >= 2 || it.totalStops >= 2 }.maxByOrNull { it.days * 100 + it.totalStops }?.let { t ->
            GlassCard(fill = Dark, pad = 18) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).background(Accent, CircleShape), contentAlignment = Alignment.Center) { Ico(Ic.PIN, TextHi, 18.dp) }
                    Spacer(Modifier.width(12.dp)); Eyebrow("Often seen with you", AccentText)
                }
                Spacer(Modifier.height(12.dp))
                Text("Seen ${t.days} of 7 days at ${t.totalStops} place${if (t.totalStops == 1) "" else "s"}", style = MaterialTheme.typography.titleLarge)
                Text("${t.name} · ID ${mask(t.mac)} · ${hm(t.totalS)} with you", style = MaterialTheme.typography.bodySmall)
            }
        }

        // "Seen with you": the devices in this window, a dot per day of the last week
        val devices = entries.filter { it.mac.isNotBlank() }.groupBy { it.mac }.values.sortedByDescending { l -> l.maxOf { it.weight } * 1000 + l.size }.take(5)
        if (devices.isNotEmpty()) GlassCard(fill = Dark, pad = 16) {
            Eyebrow("Seen with you", TextHi)
            Spacer(Modifier.height(12.dp))
            val cal = Calendar.getInstance()
            val dayStarts = (6 downTo 0).map { back -> (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -back); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                dayStarts.forEachIndexed { i, d -> Text(SimpleDateFormat("EEEEE", Locale.US).format(Date(d)), modifier = Modifier.width(22.dp),
                    color = if (i == 6) TextHi else TextLo, fontSize = 13.sp, fontWeight = if (i == 6) FontWeight.Bold else FontWeight.Normal) }
                Text("Time nearby", style = MaterialTheme.typography.bodySmall, color = TextMid, modifier = Modifier.width(92.dp).padding(start = 8.dp))
            }
            devices.forEach { l ->
                val e = l.maxBy { it.weight }
                val hot = e.risk == Risk.HIGH
                Divider()
                Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp).background(if (hot) Accent else Color.White.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) { Ico(entryIcon(e), TextHi, 16.dp) }
                    Spacer(Modifier.width(10.dp))
                    Text(e.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    dayStarts.forEach { d ->
                        val seen = l.any { it.at >= d && it.at < d + 86_400_000L }
                        Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(if (seen) 14.dp else 4.dp).background(if (!seen) TextLo else if (hot) Accent else TextHi, CircleShape))
                        }
                    }
                    val t = history.firstOrNull { it.mac.equals(e.mac, true) }
                    Text(when { t != null -> hm(t.totalS); l.map { it.room }.toSet().size <= 1 -> "Fixed"; else -> "${l.map { it.room }.toSet().size} rooms" },
                        color = if (hot) AccentText else TextHi, fontSize = 17.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(92.dp).padding(start = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
        }

        if (entries.isEmpty()) GlassCard {
            Text(if (all.isEmpty()) "No sweeps yet" else "Nothing in this window", style = MaterialTheme.typography.titleMedium)
            Text("Anything flagged is listed here, on this phone only.", style = MaterialTheme.typography.bodySmall)
        } else GlassCard(fill = Dark, pad = 16) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("${WINDOWS[win].first.let { if (it == "7 days") "This week" else it }} (${entries.size}) · ${DAY.format(Date(entries.first().at))}", TextHi)
                Spacer(Modifier.weight(1f))
                if (entries.size > 5) Box(Modifier.size(30.dp).background(Color.White.copy(alpha = 0.15f), CircleShape).clickable { expanded = !expanded },
                    contentAlignment = Alignment.Center) { Ico(if (expanded) Ic.X else Ic.PLUS, TextHi, 14.dp) }
            }
            (if (expanded) entries else entries.take(5)).forEachIndexed { i, e ->
                if (i > 0) Divider()
                EntryRow(e) { onEntry(e) }
            }
        }
        ActionButton(if (win == 1) "Export weekly report" else "Export report", onExport, Modifier.fillMaxWidth(), Btn.DARK, Ic.DOWNLOAD, enabled = all.isNotEmpty())
    }
}

@Composable
private fun EntryRow(e: Entry, onClick: () -> Unit) {
    val hot = e.risk == Risk.HIGH && e.found != "dismissed"
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(52.dp).background(if (hot) Accent else Color.White.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
            Ico(entryIcon(e), TextHi, 24.dp)
        }
        Column(Modifier.weight(1f)) {
            Text("${e.name} · ${entryRadio(e)}", style = MaterialTheme.typography.titleMedium, fontSize = 18.sp, maxLines = 1)
            Text(listOfNotNull(foundWord(e.found), e.room, TIME.format(Date(e.at))).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        }
        if (e.kind == "wifi" || e.kind == "ble") SignalBars(e.rssi)
    }
}

// ---------------------------------------------------------------- one entry (03b, option E1)
@Composable
fun EntryScreen(start: Entry, onBack: () -> Unit, onPhoto: (Entry) -> Unit, onShare: (Entry) -> Unit) {
    val all by Log.entries.collectAsStateWithLifecycle()
    val e = all.firstOrNull { it.id == start.id } ?: start              // live: notes and photos added here show at once
    val guide = if (e.mac.isNotBlank()) DeviceGuide.of(Cand(e.mac, if (e.kind == "wifi") 'W' else 'B', e.rssi, e.weight, 0, e.name)) else null
    val title = when {
        e.kind == "heat" -> "Warm spot"; e.kind == "glint" || e.kind == "photo" -> "Possible lens"; e.kind == "check" -> "Manual check"
        guide?.camera == true -> "Likely a camera"; e.kind == "ble" -> "Likely a tracker"; else -> "Unknown device"
    }
    var page by remember(e.id) { mutableStateOf(0) }
    var draft by remember { mutableStateOf("") }
    val files = photoFiles(e)

    Page(e.risk == Risk.HIGH && e.found != "dismissed") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).background(Solid, CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) { Ico(Ic.BACK_CHEV, TextHi, 22.dp, stroke = 2.2f) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Eyebrow("${DAY.format(Date(e.at))} · ${TIME.format(Date(e.at))}", HeadInkSoft)
                Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
            }
            Box(Modifier.size(52.dp).background(Solid, CircleShape).clickable { onShare(e) }, contentAlignment = Alignment.Center) { Ico(Ic.SHARE, TextHi, 22.dp) }
        }
        if (files.isNotEmpty()) {
            val f = files[page.coerceIn(0, files.size - 1)]
            val bmp = remember(f.path) { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap() }
            Box(Modifier.fillMaxWidth().aspectRatio(1.5f).clip(CardShape).background(Solid)) {
                if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Row(Modifier.padding(12.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(999.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Ico(Ic.CAMERA, TextHi, 14.dp); Spacer(Modifier.width(6.dp)); Text("Your photo · ${TIME.format(Date(f.lastModified()))}", color = TextHi, fontSize = 14.sp)
                }
                Text("${page + 1} / ${files.size}", color = TextHi, fontSize = 15.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(999.dp)).padding(horizontal = 12.dp, vertical = 5.dp))
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            files.forEachIndexed { i, f ->
                val b = remember(f.path) { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap() }
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).border(if (i == page) 2.dp else 0.dp, TextHi, RoundedCornerShape(12.dp)).clickable { page = i }) {
                    if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
            Box(Modifier.size(64.dp).border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp)).clickable { onPhoto(e) }, contentAlignment = Alignment.Center) {
                Ico(Ic.PLUS, TextHi, 20.dp)
            }
            Column(Modifier.padding(start = 6.dp)) {
                Text(if (files.isEmpty()) "No photos yet" else "${files.size} photo${if (files.size == 1) "" else "s"}", style = MaterialTheme.typography.titleMedium)
                Text("Stored only on this phone", style = MaterialTheme.typography.bodySmall)
            }
        }

        // what it is (the network/maker match, from DeviceGuide), and how close it was
        GlassCard(pad = 18) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.background(e.risk.bg, RoundedCornerShape(999.dp)).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(e.risk.fg, 7); Spacer(Modifier.width(6.dp)); Text(e.risk.label.uppercase(), color = e.risk.fg, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = TIGHT)
                }
                if (e.rssi != 0) { Spacer(Modifier.width(10.dp)); Text(signalWord(e.rssi), style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.weight(1f))
                if (e.rssi != 0) SignalBars(e.rssi)
            }
            Spacer(Modifier.height(10.dp))
            Text(guide?.let { "${it.kind} (${if (e.kind == "wifi") "network match" else "maker match"})" } ?: e.name, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(guide?.basis ?: when (e.kind) {
                "heat" -> "The device's thermal camera saw a small warm spot here."
                "glint", "photo" -> "A bright pinpoint that stayed put under the flash. Lenses reflect light straight back; so do some shiny things."
                "check" -> "You went through the manual check."
                else -> "${e.name} · ${e.mac}"
            }, style = MaterialTheme.typography.bodyMedium, color = TextMid)
            val sweeps = if (e.mac.isNotBlank()) Log.sweepsFor(e.mac).takeLast(3) else emptyList()
            if (sweeps.size >= 2) {
                Spacer(Modifier.height(14.dp)); Divider(); Spacer(Modifier.height(14.dp))
                Eyebrow("Signal over sweeps", TextHi)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val first = Log.sweepsFor(e.mac).size - sweeps.size
                    sweeps.forEachIndexed { i, s ->
                        val best = s.rssi == sweeps.maxOf { it.rssi } && i == sweeps.size - 1
                        Column(Modifier.weight(1f).background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp)).padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            SignalBars(s.rssi, if (best) Accent else TextHi, 24)
                            Spacer(Modifier.height(8.dp))
                            Text(when { s.rssi > -60 -> "Very close"; s.rssi > -75 -> "Close"; else -> "Weak" }, color = if (best) AccentText else TextHi, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text("Sweep ${first + i + 1} · ${TIME.format(Date(s.at))}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        GlassCard(fill = Dark, pad = 18) {
            Eyebrow("Details", TextHi)
            Spacer(Modifier.height(10.dp))
            Detail("Detected", "${DAY.format(Date(e.at))} · ${TIME.format(Date(e.at))}")
            Detail("Room", e.room)
            foundWord(e.found)?.let { Detail("Status", it) }
            if (e.mac.isNotBlank()) Detail("Address", e.mac)
        }
        GlassCard(fill = Dark, pad = 18) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Your notes", TextHi); Spacer(Modifier.weight(1f))
                Ico(Ic.LOCK, TextMid, 14.dp); Spacer(Modifier.width(6.dp)); Text("Only on this phone", style = MaterialTheme.typography.bodySmall)
            }
            e.notes.forEach { n ->
                Spacer(Modifier.height(12.dp))
                Column(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(16.dp)).padding(16.dp)) {
                    Text(n.text, color = TextHi, fontSize = 17.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("${DAY.format(Date(n.at))} · ${TIME.format(Date(n.at))}", style = MaterialTheme.typography.bodySmall, color = TextLo)
                }
            }
            Spacer(Modifier.height(12.dp))
            val save = { if (draft.isNotBlank()) { Log.update(e) { it.copy(notes = it.notes + Note(System.currentTimeMillis(), draft.trim())) }; draft = "" } }
            OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(), placeholder = { Text("Add a note…", color = TextLo) },
                shape = RoundedCornerShape(18.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextHi, unfocusedTextColor = TextHi, focusedBorderColor = Color.White.copy(alpha = 0.4f),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.15f), cursorColor = Accent),
                trailingIcon = {
                    Row {
                        if (draft.isNotBlank()) Box(Modifier.size(40.dp).clickable { save() }, contentAlignment = Alignment.Center) { Ico(Ic.CHECK, TextHi, 20.dp) }
                        Box(Modifier.size(40.dp).clickable { onPhoto(e) }, contentAlignment = Alignment.Center) { Ico(Ic.CAMERA, TextHi, 20.dp) }
                    }
                })
        }
        GlassCard(fill = Dark, pad = 14) {
            RowItem(Ic.SHIELD, "Include in evidence report", "Adds photos, notes, and signal data to your export", square = true) {
                Toggle(e.include, { v -> Log.update(e) { it.copy(include = v) } })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionButton(if (e.found == "found" || e.found == "threat") "Found" else "Mark as found", { Log.update(e) { it.copy(found = "found") } }, Modifier.weight(1f), Btn.LIGHT, Ic.CHECK)
            ActionButton(if (e.found == "dismissed") "Not a threat ✓" else "Not a threat", { Log.update(e) { it.copy(found = "dismissed") } }, Modifier.weight(1f), Btn.GHOST)
        }
    }
}

@Composable
private fun Detail(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(k, style = MaterialTheme.typography.bodyMedium, color = TextMid)
        Spacer(Modifier.weight(1f))
        Text(v, color = TextHi, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    }
}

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

// ---------------------------------------------------------------- profile / settings (Draft 3, 2026-12-01)
// Frames 05-profile-settings (the tab), -device, -device-unpair, -sweep-settings, -notification-settings,
// -data-privacy-alt and -export-sheet. Not built: account frames (no accounts), Display (Hide stays as is).
// The app's rows that have no frame (room, my devices, trusted contact, Debug, Discreet mode) follow
// under "More". Port: Settings.swift.
// Draft 4 (2026-12-06, frames f24, f26-f30): the tab is called Settings; Display is built (discreet
// mode's disguise: Notes, Calculator or Weather, and its code/contact rows, which were a card on this
// page); Sweep settings lose "While you sweep" (Sound is Notifications' Haptics only, the device's
// haptics moved to Device); Data & Privacy puts the export choices on the page (f30).

class ProfileActions(
    val onPair: () -> Unit, val onForget: () -> Unit, val onSwitch: () -> Unit, val onSend: (String) -> Unit,
    val onRoom: (String) -> Unit, val onExport: (List<java.io.File>) -> Unit, val askNotify: () -> Unit,
)

@Composable
fun ProfileScreen(a: ProfileActions) {
    var page by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = page != null) { page = null }
    when (page) {
        "device" -> DeviceSettings(a) { page = null }
        "sweep" -> SweepSettings(a) { page = null }
        "notify" -> NotifySettings(a) { page = null }
        "privacy" -> PrivacySettings(a) { page = null }
        "display" -> DisplaySettings { page = null }
        "mine" -> MineScreen { page = null }
        else -> SettingsHome(a) { page = it }
    }
}

/** The companion in one row: white tile, name, Connected pill, battery when the board reports one. */
@Composable
private fun DeviceRow(onClick: (() -> Unit)?) {
    val link by AppState.link.collectAsStateWithLifecycle()
    val lastAt by AppState.lastLineAt.collectAsStateWithLifecycle()
    val name = companionName()
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(64.dp).background(LightPill, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) { Ico(Ic.TARGET, CocoBlack, 30.dp) }
        Column(Modifier.weight(1f)) {
            Text(name ?: "Iris companion", style = MaterialTheme.typography.titleLarge, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (t, c) = when (link) { LinkState.CONNECTED -> "Connected" to Good; LinkState.SEARCHING -> "Searching" to Warn; else -> "Not connected" to TextLo }
                Text(t, color = c, fontSize = 15.sp, modifier = Modifier.background(c.copy(alpha = 0.16f), RoundedCornerShape(999.dp)).padding(horizontal = 10.dp, vertical = 3.dp))
                if (lastAt > 0) { Spacer(Modifier.width(8.dp)); Text(if (link == LinkState.CONNECTED) "Synced ${ago(lastAt)}" else "Last seen ${ago(lastAt)}", style = MaterialTheme.typography.bodySmall) }
            }
        }
        if (onClick != null) Chevron()
    }
}

@Composable
private fun SettingsHome(a: ProfileActions, open: (String) -> Unit) {
    val link by AppState.link.collectAsStateWithLifecycle()
    val chosen by Companions.chosen.collectAsStateWithLifecycle()
    val thermal by Prefs.thermal.collectAsStateWithLifecycle()
    val quiet by Prefs.quiet.collectAsStateWithLifecycle()
    val discreet by Discreet.enabled.collectAsStateWithLifecycle()
    val disguise by Discreet.disguise.collectAsStateWithLifecycle()
    val debug by AppState.debug.collectAsStateWithLifecycle()
    val room by AppState.room.collectAsStateWithLifecycle()
    val known by KnownDevices.list.collectAsStateWithLifecycle()
    var rename by remember { mutableStateOf(false) }
    var contact by remember { mutableStateOf(false) }
    if (rename) RenameDialog(room) { it?.let(a.onRoom); rename = false }
    if (contact) EmergencyContactDialog { contact = false }
    var sos by remember { mutableStateOf(false) }
    if (sos) SosDialog(askNotify = a.askNotify) { sos = false }
    val sosOwn by Sos.own.collectAsStateWithLifecycle()
    val sosText by Sos.text.collectAsStateWithLifecycle()
    Page {
        Header("", "Settings")
        GlassCard(pad = 18) {
            if (chosen == null && link == LinkState.OFF) {
                Text("No device yet", style = MaterialTheme.typography.titleLarge)
                Text("Pair the Iris companion to sweep a room.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                ActionButton("Pair a device", a.onPair, Modifier.fillMaxWidth(), Btn.LIGHT, Ic.TARGET)
            } else DeviceRow { open("device") }
        }
        GlassCard(pad = 16) {
            Eyebrow("Preferences", TextHi)
            val on = 1 + (if (thermal) 1 else 0)
            PrefRow(Ic.SWEEP, "Sweep", "$on of 2 checks on", { open("sweep") }) {
                listOf(Ic.WIFI to true, Ic.THERMO to thermal).forEach { (ic, v) ->
                    Box(Modifier.size(34.dp).background(if (v) Color.White.copy(alpha = 0.16f) else Color.Transparent, CircleShape)
                        .border(1.dp, Color.White.copy(alpha = if (v) 0f else 0.3f), CircleShape), contentAlignment = Alignment.Center) { Ico(ic, if (v) TextHi else TextLo, 16.dp) }
                }
            }
            Divider()
            PrefRow(Ic.DEVICE, "Display", if (discreet) "App icon disguised as ${disguise.title}" else "Iris looks like Iris", { open("display") }) {
                if (discreet) DisguiseArt(disguise, 30.dp)
            }
            Divider()
            PrefRow(Ic.BELL, "Notifications", if (quiet) "Haptics only, no sound" else "Sound and banners", { open("notify") }) {
                if (quiet) Chiplet("Quiet")
            }
            Divider()
            PrefRow(Ic.SHIELD, "Data & Privacy", "Stored only on this phone", { open("privacy") }) { Chiplet("Export", Ic.DOWNLOAD) }
        }
        GlassCard(pad = 12) {
            Eyebrow("More", TextHi)
            RowItem(Ic.PIN, "Room", room, onClick = { rename = true }, square = true) { Chevron() }
            Divider()
            RowItem(Ic.DEVICE, "My devices", if (known.isEmpty()) "Hold a device on Sweep to mark it as yours" else "${known.size} marked as yours", onClick = { open("mine") }, square = true) { Chevron() }
            Divider()
            RowItem(Ic.USERS, "Trusted contact", listOf(Discreet.contactName.value, Discreet.contactPhone.value).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Who gets your help text" }, onClick = { contact = true }, square = true) { Chevron() }
            Divider()
            // the board's 911 pill (2026-12-05): which number the phone reaches, and call or text (Discreet.kt)
            RowItem(Ic.PHONE, "Board's 911 button", sosNumberOf(sosOwn, Discreet.contactPhone.value).let { n ->
                if (n.isEmpty()) "No number set" else "${if (sosText) "Texts" else "Calls"} ${if (sosOwn.isBlank()) "trusted contact" else n}" },
                onClick = { sos = true }, square = true) { Chevron() }
            Divider()
            RowItem(Ic.INFO, "Debug", "Raw lines and transport", square = true) { Toggle(debug, { AppState.debug.value = it }) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Ico(Ic.LOCK, TextMid, 14.dp); Spacer(Modifier.width(6.dp))
            Text("Iris · listens only · your log stays on this phone", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun PrefRow(ic: Ic, title: String, sub: String, onClick: () -> Unit, right: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconCircle(ic, Color.White.copy(alpha = 0.12f), TextHi, square = true)
        Column(Modifier.weight(1f)) { Text(title, fontSize = 19.sp, color = TextHi, fontWeight = FontWeight.Medium); Text(sub, style = MaterialTheme.typography.bodySmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { right() }
        Chevron()
    }
}

@Composable
private fun Chiplet(t: String, ic: Ic? = null) {
    Row(Modifier.background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (ic != null) { Ico(ic, TextHi, 14.dp); Spacer(Modifier.width(6.dp)) }
        Text(t, color = TextHi, fontSize = 15.sp)
    }
}

// ---- Device (05-profile-device, -device-unpair)
@Composable
private fun DeviceSettings(a: ProfileActions, onBack: () -> Unit) {
    val link by AppState.link.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val dev by AppState.device.collectAsStateWithLifecycle()
    val transport by AppState.transport.collectAsStateWithLifecycle()
    val chosen by Companions.chosen.collectAsStateWithLifecycle()
    val connected = link == LinkState.CONNECTED
    var unpair by remember { mutableStateOf(false) }
    var forgotten by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    val name = companionName()
    if (unpair) Sheet({ unpair = false }) {
        SheetTitle("Unpair ${name ?: "this device"}?")
        SheetBody("You'll need the code on its screen to pair again. Your log stays on this phone.")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionButton("Cancel", { unpair = false }, Modifier.weight(1f), Btn.GHOST)
            ActionButton("Unpair", { unpair = false; a.onForget(); forgotten = true }, Modifier.weight(1f), Btn.ACCENT, Ic.LINK)
        }
    }
    // The pairing itself is kept by Android and by the board, out of the app's reach
    if (forgotten) AlertDialog(onDismissRequest = { forgotten = false; onBack() }, containerColor = Solid,
        title = { Text("To pair from scratch", style = MaterialTheme.typography.titleLarge) },
        text = { Text("1. Hold the device's button for 5 seconds until it says Phones forgotten.\n2. In the phone's Bluetooth settings, forget Phygital.\nThen pair again: it will ask for a new code.",
            style = MaterialTheme.typography.bodySmall) },
        confirmButton = { TextButton(onClick = { forgotten = false; onBack() }) { Text("OK", color = Navy) } })
    if (naming) {
        var v by remember { mutableStateOf(name ?: "") }
        AlertDialog(onDismissRequest = { naming = false }, containerColor = Solid,
            title = { Text("Name this device", style = MaterialTheme.typography.titleLarge) },
            text = { Column {
                OutlinedTextField(v, { v = it.take(24) }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("Saved on the device itself, so every paired phone sees it. It is not broadcast.", style = MaterialTheme.typography.bodySmall)
            } },
            confirmButton = { TextButton(onClick = { a.onSend("NAME," + boardNameOf(v)); naming = false }) { Text("Save", color = Navy) } },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel", color = Slate) } })
    }
    Page {
        Header("Settings", "Device", onBack = onBack)
        GlassCard(pad = 18) {
            Box(Modifier.clickable(enabled = connected) { naming = true }) { DeviceRow(null) }
            if (!connected) { Spacer(Modifier.height(14.dp)); ActionButton(if (link == LinkState.SEARCHING) "Searching…" else "Connect", a.onPair, Modifier.fillMaxWidth(), Btn.LIGHT, enabled = link == LinkState.OFF) }
        }
        GlassCard(pad = 18) {
            Eyebrow("About this device", TextHi)
            Spacer(Modifier.height(6.dp))
            Fact2("Model", "XIAO ESP32-S3 · Rev A")
            Divider(); Fact2("Firmware", dev?.fw?.let { "v$it" } ?: "—")
            Divider(); Fact2("Serial", chosen?.let { "•••• " + it.replace(":", "").takeLast(4) } ?: "—")
            Divider(); Fact2("Link", if (connected) when (transport) { "usb" -> "USB-C cable"; "bridge" -> "Laptop bridge"; else -> "Bluetooth" } +
                when (dev?.link) { "dev" -> " · dev access"; "paired" -> " · paired"; else -> "" } else "—")
            Divider()
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Sensors", style = MaterialTheme.typography.bodyMedium, color = TextMid); Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chiplet("Wi-Fi", Ic.WIFI); Chiplet("BLE", Ic.BT); if (st?.thermal != false) Chiplet("Thermal", Ic.THERMO)
                }
            }
        }
        if (connected) GlassCard(pad = 16) {
            Eyebrow("Its own screen", TextHi)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PAGE_NAMES.forEachIndexed { i, n -> Chip(n.lowercase().replaceFirstChar { it.uppercase() }, st?.page == i, { a.onSend("PAGE,$i") }) }
            }
            Spacer(Modifier.height(6.dp))
            Text("What it shows on its own screen. Tap to switch.", style = MaterialTheme.typography.labelMedium)
        }
        // from Sweep settings' "While you sweep" (gone in Draft 4): the device's own buzz
        val haptics by Prefs.haptics.collectAsStateWithLifecycle()
        GlassCard(pad = 12) {
            RowItem(Ic.VIBRATE, "Haptics", "The device pulses faster as signals get stronger", square = true) {
                Toggle(haptics, { Prefs.set(Prefs.haptics, it) }, enabled = connected)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionButton("Find device", { a.onSend("PING") }, Modifier.weight(1f), Btn.GHOST, Ic.VIBRATE, enabled = connected)
            ActionButton("Unpair", { unpair = true }, Modifier.weight(1f), Btn.GHOST, Ic.LINK, enabled = chosen != null || connected)
        }
        if (transport == "ble") ActionButton("Switch device", a.onSwitch, Modifier.fillMaxWidth(), Btn.GHOST, Ic.SCAN)
    }
}

@Composable
private fun Fact2(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text(k, style = MaterialTheme.typography.bodyMedium, color = TextMid); Spacer(Modifier.weight(1f))
        Text(v, color = TextHi, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ---- Sweep (05-profile-sweep-settings)
@Composable
private fun SweepSettings(a: ProfileActions, onBack: () -> Unit) {
    val thermal by Prefs.thermal.collectAsStateWithLifecycle()
    val alwaysOn by Prefs.alwaysOn.collectAsStateWithLifecycle()
    val link by AppState.link.collectAsStateWithLifecycle()
    Page {
        Header("Settings", "Sweep", onBack = onBack)
        GlassCard(pad = 16) { DeviceRow(null) }
        GlassCard(pad = 12) {
            Eyebrow("What Iris checks", TextHi)
            RowItem(Ic.WIFI, "Wi-Fi + BLE scan", "Wireless signals from nearby devices. Always on.", square = true) { Toggle(true, {}, enabled = false) }
            Divider()
            RowItem(Ic.THERMO, "Thermal", "Hot spots from electronics", square = true) { Toggle(thermal, { Prefs.set(Prefs.thermal, it) }) }
        }
        GlassCard(pad = 16) {
            Eyebrow("Sweep mode", TextHi)
            Spacer(Modifier.height(10.dp))
            Segmented(listOf("On demand", "Always on"), if (alwaysOn) 1 else 0) { i ->
                Prefs.set(Prefs.alwaysOn, i == 1)
                if (i == 1 && link == LinkState.CONNECTED && SweepRun.phase.value != SweepRun.Phase.SCANNING) SweepRun.start() else if (i == 0) SweepRun.stop()
            }
            Spacer(Modifier.height(10.dp))
            Text(if (alwaysOn) "Always on lists what was heard in the last two minutes, and uses more battery." else "On demand: tap Start for a ${SweepRun.SWEEP_S} s sweep. Always on uses more battery.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ---- Notifications (05-profile-notification-settings)
@Composable
private fun NotifySettings(a: ProfileActions, onBack: () -> Unit) {
    val notify by Prefs.notify.collectAsStateWithLifecycle()
    val quiet by Prefs.quiet.collectAsStateWithLifecycle()
    val sweep by Prefs.notifySweep.collectAsStateWithLifecycle()
    val again by Prefs.notifySeenAgain.collectAsStateWithLifecycle()
    val discreet by Discreet.enabled.collectAsStateWithLifecycle()
    val g by Discreet.disguise.collectAsStateWithLifecycle()
    Page {
        Header("Settings", "Notifications", onBack = onBack)
        GlassCard(pad = 16) {
            Eyebrow("What your lock screen shows", TextHi)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(20.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(46.dp).background(LightPill, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Ico(if (discreet) g.ic else Ic.TARGET, CocoBlack, 24.dp)
                }
                Column(Modifier.weight(1f)) {
                    Text(if (discreet) g.quiet.first else "Iris", color = TextHi, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Text(if (discreet) g.quiet.second else "Sweep finished · 2 devices to look at", style = MaterialTheme.typography.bodySmall)
                }
                Text("now", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            Text(if (discreet) "Discreet mode is on: notifications look like ${g.asApp}'s." else "With discreet mode on (Display), they look like ${g.asApp}'s.",
                style = MaterialTheme.typography.labelMedium)
        }
        GlassCard(pad = 12) {
            Eyebrow("Alerts", TextHi)
            RowItem(Ic.BELL, "Allow notifications", "Sweep results and new detections", square = true) { Toggle(notify, { Prefs.set(Prefs.notify, it); if (it) a.askNotify() }) }
            Divider()
            RowItem(Ic.VIBRATE, "Haptics only", "No sound. The device stays quiet too.", square = true) { Toggle(quiet, { Prefs.set(Prefs.quiet, it) }) }
        }
        GlassCard(pad = 12) {
            Eyebrow("Send me", TextHi)
            RowItem(Ic.SWEEP, "Sweep finished", "When a sweep ends", square = true) { Toggle(sweep, { Prefs.set(Prefs.notifySweep, it) }, enabled = notify) }
            Divider()
            RowItem(Ic.ALERT, "Device seen again", "A device you marked as a threat shows up near you", square = true) { Toggle(again, { Prefs.set(Prefs.notifySeenAgain, it) }, enabled = notify) }
        }
    }
}

// ---- Data & Privacy (Draft 4 f30) and the export sheet
@Composable
private fun PrivacySettings(a: ProfileActions, onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val all by Log.entries.collectAsStateWithLifecycle()
    // f30: what "Download my data" puts in, on the page (was a sheet from an Export row and a ZIP
    // row). Remembered between visits; the Log's Export sheet still picks a range.
    val ep = remember { ctx.getSharedPreferences("export", android.content.Context.MODE_PRIVATE) }
    var pdf by remember { mutableStateOf(ep.getBoolean("pdf", true)) }
    var csv by remember { mutableStateOf(ep.getBoolean("csv", true)) }
    var photos by remember { mutableStateOf(ep.getBoolean("photos", true)) }
    var notes by remember { mutableStateOf(ep.getBoolean("notes", true)) }
    fun save(k: String, v: Boolean) = ep.edit().putBoolean(k, v).apply()
    var erase by remember { mutableStateOf(false) }
    if (erase) AlertDialog(onDismissRequest = { erase = false }, containerColor = Solid,
        title = { Text("Erase all data?", style = MaterialTheme.typography.titleLarge) },
        text = { Text("Deletes the log, its photos and notes, and the follow record from this phone. This can't be undone.", style = MaterialTheme.typography.bodySmall) },
        confirmButton = { TextButton(onClick = { Log.clear(); FollowCheck.clearRecord(); erase = false }) { Text("Erase", color = Ember) } },
        dismissButton = { TextButton(onClick = { erase = false }) { Text("Keep", color = Slate) } })
    Page {
        Header("Settings", "Data & Privacy", onBack = onBack)
        GlassCard(pad = 12) {
            Eyebrow("Your data", TextHi)
            RowItem(Ic.DOC, "PDF evidence report", "Summary, timeline, photos, and notes", square = true) { Toggle(pdf, { pdf = it; save("pdf", it) }) }
            Divider()
            RowItem(Ic.DOWNLOAD, "CSV data", "Every detection, for spreadsheets", square = true) { Toggle(csv, { csv = it; save("csv", it) }) }
            Divider()
            RowItem(Ic.CAMERA, "Include photos", "${all.sumOf { it.photos.size }} photos on this phone", square = true) { Toggle(photos, { photos = it; save("photos", it) }) }
            Divider()
            RowItem(Ic.SHIELD, "Include notes", "Only notes you wrote", square = true) { Toggle(notes, { notes = it; save("notes", it) }) }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Ico(Ic.LOCK, Good, 16.dp); Spacer(Modifier.width(8.dp))
                Text("${all.size} log entries, stored only on this phone. Never uploaded.", style = MaterialTheme.typography.bodySmall, color = TextHi)
            }
        }
        ActionButton("Download my data", { a.onExport(Exporter.build(ctx, 0L, pdf, csv, photos, notes)) }, Modifier.fillMaxWidth(), Btn.DARK,
            Ic.DOWNLOAD, enabled = (pdf || csv) && all.isNotEmpty())
        GlassCard(pad = 12) {
            RowItem(Ic.ALERT, "Erase all data", "Log, photos, and notes · can't be undone", onClick = { erase = true }, titleColor = AccentText, square = true,
                iconBg = Accent.copy(alpha = 0.2f), iconTint = AccentText) { Chevron() }
        }
    }
}

// ---- Display (Draft 4 f28): discreet mode's disguise. Port of DisplaySettings in Settings.swift.
@Composable
private fun DisplaySettings(onBack: () -> Unit) {
    val on by Discreet.enabled.collectAsStateWithLifecycle()
    val g by Discreet.disguise.collectAsStateWithLifecycle()
    val codeDigits by Discreet.codeDigits.collectAsStateWithLifecycle()
    var askCode by remember { mutableStateOf(false) }
    var askDigits by remember { mutableStateOf(false) }
    if (askCode) DiscreetCodeDialog(hideAfter = false, digits = g == Disguise.CALCULATOR) { askCode = false }
    if (askDigits) DiscreetCodeDialog(hideAfter = false, digits = true, then = { Discreet.setDisguise(Disguise.CALCULATOR) }) { askDigits = false }
    Page {
        Header("Settings", "Display", onBack = onBack)
        GlassCard(pad = 12) {
            // on asks for a code each time (as Profile's switch did): the code is the way back in
            RowItem(Ic.LOCK, "Disguise app icon", "Iris shows up as the app you pick", square = true) {
                Toggle(on, { if (it) askCode = true else Discreet.setEnabled(false) })
            }
        }
        GlassCard(pad = 16) {
            Eyebrow("Choose a disguise", TextHi)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                Disguise.values().forEach { d ->
                    val sel = d == g
                    Column(Modifier.weight(1f).clickable {
                        // the calculator takes digits only: a code with letters (or one from before
                        // 2026-12-06, unknown) is replaced first, then the disguise switches
                        if (d == Disguise.CALCULATOR && on && !codeDigits) askDigits = true else Discreet.setDisguise(d)
                    }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            Box(Modifier.size(60.dp).background(if (sel) LightPill else Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                .border(2.dp, if (sel) Accent else Color.Transparent, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                                Ico(d.ic, if (sel) CocoBlack else TextHi, 26.dp)
                            }
                            if (sel) Box(Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-8).dp).size(22.dp).background(Accent, CircleShape),
                                contentAlignment = Alignment.Center) { Ico(Ic.CHECK, TextHi, 12.dp) }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(d.title, style = MaterialTheme.typography.bodySmall, color = if (sel) TextHi else TextMid)
                    }
                }
            }
        }
        GlassCard(pad = 16) {
            Eyebrow("On your home screen", TextHi)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp)).padding(vertical = 12.dp)) {
                listOf("Photos", "Maps", "", "Mail").forEach { n ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (n.isEmpty()) DisguiseArt(g, 52.dp)
                        else Box(Modifier.size(52.dp).background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp)))
                        Spacer(Modifier.height(6.dp))
                        // Android swaps the label with the icon (launcher aliases in the manifest)
                        Text(if (n.isEmpty()) (if (on) g.title else "Iris") else n, style = MaterialTheme.typography.labelMedium, color = if (n.isEmpty()) TextHi else TextMid)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("The icon and its name change on your home screen (re-add the shortcut if it disappears). Iris opens as ${g.asApp}. To get back in: ${g.unlockHow.take(1).lowercase() + g.unlockHow.drop(1)}",
                style = MaterialTheme.typography.bodySmall)
        }
        if (on) DiscreetCard()
    }
}

/** A disguise's home-screen icon, drawn like the launcher icons (res/drawable ic_notes_*, ic_calc_*). */
@Composable
fun DisguiseArt(g: Disguise, size: androidx.compose.ui.unit.Dp) {
    val shape = RoundedCornerShape(size * 0.23f)
    Box(Modifier.size(size).clip(shape).then(when (g) {
        Disguise.NOTES -> Modifier.background(Color(0xFFF7F5ED))
        Disguise.CALCULATOR -> Modifier.background(Color(0xFF292B2E))
        Disguise.WEATHER -> Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF3D80D9), Color(0xFF8CC4F2))))
    }), contentAlignment = if (g == Disguise.NOTES) Alignment.TopCenter else Alignment.Center) {
        when (g) {
            Disguise.NOTES -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(size * 0.35f).background(Color(0xFFF5C23B)))
                repeat(3) { i -> Spacer(Modifier.height(size * 0.1f)); Box(Modifier.width(size * (if (i == 2) 0.34f else 0.5f)).height(maxOf(1.dp, size * 0.03f)).background(Color(0xFFC7C7C7))) }
            }
            Disguise.CALCULATOR -> Ico(Ic.CALCULATOR, Color(0xFFF2A33B), size * 0.55f)
            Disguise.WEATHER -> Ico(Ic.SUN, Color(0xFFFFC72E), size * 0.6f)
        }
    }
}

/** 05-profile-export-sheet: range, what goes in, Export. */
@Composable
fun ExportSheet(a: ProfileActions, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var win by remember { mutableStateOf(1) }
    var pdf by remember { mutableStateOf(true) }
    var csv by remember { mutableStateOf(true) }
    var photos by remember { mutableStateOf(true) }
    var notes by remember { mutableStateOf(true) }
    val ranges = listOf("24 h" to 1L, "7 days" to 7L, "30 days" to 30L, "All" to 0L)
    val list = Exporter.entries(if (ranges[win].second == 0L) 0L else System.currentTimeMillis() - ranges[win].second * 86_400_000L)
    Sheet(onClose) {
        SheetTitle("Export report")
        SheetBody("Creates files on this phone. Share them only with people you trust.")
        Segmented(ranges.map { it.first }, win) { win = it }
        RowItem(Ic.DOC, "PDF evidence report", "Summary, timeline, photos, and notes", square = true) { Toggle(pdf, { pdf = it }) }
        Divider()
        RowItem(Ic.DOWNLOAD, "CSV data", "Every detection, for spreadsheets", square = true) { Toggle(csv, { csv = it }) }
        Divider()
        RowItem(Ic.CAMERA, "Include photos", "${list.sumOf { it.photos.size }} photos in this range", square = true) { Toggle(photos, { photos = it }) }
        Divider()
        RowItem(Ic.SHIELD, "Include notes", "Only notes you wrote", square = true) { Toggle(notes, { notes = it }) }
        ActionButton("Export", { a.onExport(Exporter.build(ctx, ranges[win].second, pdf, csv, photos, notes)); onClose() }, Modifier.fillMaxWidth(), Btn.LIGHT,
            Ic.DOWNLOAD, enabled = (pdf || csv) && list.isNotEmpty())
    }
}

// ---- My devices (the Mine list that was on Sweep before Draft 3)
@Composable
private fun MineScreen(onBack: () -> Unit) {
    val known by KnownDevices.list.collectAsStateWithLifecycle()
    val all by AppState.cands.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Known?>(null) }
    editing?.let { k -> EditMineDialog(k, { KnownDevices.rename(k, it) }, { KnownDevices.remove(k) }, { editing = null }) }
    Page {
        Header("Settings", "My devices", onBack = onBack)
        GlassCard(pad = 12) {
            if (known.isEmpty()) {
                Text("Nothing marked yet", style = MaterialTheme.typography.titleMedium)
                Text("On Sweep, hold one of your own devices (your Tile, your AirTag) to mark it as yours.", style = MaterialTheme.typography.bodySmall)
            }
            known.sortedByDescending { it.lastSeen }.forEachIndexed { i, k ->
                if (i > 0) Divider()
                val now = all.firstOrNull { KnownDevices.key(it.mac, it.radio) == KnownDevices.key(k.mac, k.radio) }
                RowItem(if (k.radio == 'W') Ic.WIFI else Ic.BT, k.label,
                    "${k.kind}${if (now != null) " · ${now.rssi} dBm now" else " · not heard"}${if (k.rotates) " · changes address" else ""}",
                    onClick = { editing = k }) { Chevron() }
            }
            if (known.isNotEmpty()) Text("Still heard, just no alerts. Tap one to rename it or put it back.", style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = 6.dp))
        }
    }
}

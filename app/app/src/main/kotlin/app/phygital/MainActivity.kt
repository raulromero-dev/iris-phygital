package app.phygital

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity(), LinkListener {
    private var link: Link? = null
    private lateinit var thermal: HeatDetector
    private lateinit var motion: Motion          // room map: steps + heading (Motion.kt)
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    private var frames = 0
    private var fpsAt = System.currentTimeMillis()
    private val prefs by lazy { getSharedPreferences("phygital", MODE_PRIVATE) }

    private val perms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) afterPerms()
    }
    private var afterPerms: () -> Unit = {}

    // Follow check (Follow.kt): location for stops and, on Android 13+, notifications for the
    // warning. It starts whatever the answers: without location, stops come from the board's
    // Wi-Fi place set; without notifications, the warning is the vibration and the screen.
    private var followPreset = FollowPreset.NORMAL
    private val followPerms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        FollowCheck.start(followPreset)
    }
    private fun startFollow(p: FollowPreset) {
        followPreset = p
        val need = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) +
            (if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList())
        if (need.all { checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }) FollowCheck.start(p)
        else followPerms.launch(need.toTypedArray())
    }

    // Bluetooth scan/connect permissions, then `then` (pairing, or the picker, which scans too)
    private fun withBlePerms(then: () -> Unit) {
        val need = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (need.all { checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }) then()
        else { afterPerms = then; perms.launch(need) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Look v2 (2026-11-30): draw under the system bars like the iPhone, dark status icons on the
        // pale pink top, light navigation icons on the dark green bottom.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        thermal = HeatDetector(this)
        motion = Motion(this)
        Walk.onQuarter = { buzz() }               // a tick every 90° of a room-map turn
        Log.init(this)
        FollowCheck.init(this)
        KnownDevices.init(this)
        Companions.init(this)
        Discreet.init(this)                       // discreet mode: may open on the decoy (Discreet.kt)
        DecoyNotes.init(this)                     // the Notes decoy's own notes (Decoys.kt, Draft 4)
        LiveWeather.init(this)                    // the decoy's live weather setting and cache (Weather.kt)
        Discreet.sendToBoard = { link?.send(it) } // Hide also disguises the board (DISCREET,1); the code turns it back
        Discreet.askLocation = {                  // emergency text's location: asked from its dialog only
            afterPerms = {}; perms.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        ConfirmRun.init(this); ConfirmRun.send = { link?.send(it) }
        // the board's 911 pill (SOS line, 2026-12-05): the phone places the call or text (Sos in Discreet.kt)
        Sos.init(this); Sos.sendToBoard = { link?.send(it) }
        AppState.onSos = { Sos.arrived(it) }
        Prefs.init(this); Prefs.send = { link?.send(it) }    // Draft 3 settings (Sweep.kt)
        SweepRun.init(this)
        AppState.room.value = prefs.getString("room", "This room") ?: "This room"
        var scripted = false
        // for scripted runs: adb shell am start -n app.phygital/.MainActivity --ez debug true --es transport bridge --ez autoconnect true
        intent?.let {
            if (it.action == android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED) { usbAttached(); scripted = true }
            if (it.hasExtra("debug")) { AppState.debug.value = it.getBooleanExtra("debug", false); scripted = true }
            it.getStringExtra("transport")?.let { t -> AppState.transport.value = t; scripted = true }
            it.getStringExtra("bridge")?.let { h -> AppState.bridgeHost.value = h }
            if (it.getBooleanExtra("autoconnect", false)) pair()
            // debug: made-up cellular rounds (Cellular.kt), to check the screens without the receiver
            if (it.getBooleanExtra("cellsim", false) && AppState.debug.value) CellListener.simulate(this)
            if (it.getBooleanExtra("followdemo", false)) FollowCheck.start(FollowPreset.DEMO)
        }
        // the follow record (Follow.kt) carries on where it was when the app was closed
        if (FollowCheck.shouldResume() && !FollowCheck.running.value) FollowCheck.start(FollowPreset.NORMAL)
        setContent {
            PhygitalTheme {
                // discreet mode: the decoy (Notes, Calculator or Weather, Decoys.kt) covers everything,
                // welcome screen included
                val hidden by Discreet.hidden.collectAsStateWithLifecycle()
                // the board's 911 countdown (Discreet.kt) covers everything, the decoy included
                if (hidden) { DecoyView(); SosOverlay(); return@PhygitalTheme }
                var welcomed by remember { mutableStateOf(scripted || prefs.getBoolean("welcomed", false)) }
                if (!welcomed) {
                    WelcomeScreen { prefs.edit().putBoolean("welcomed", true).apply(); welcomed = true }
                    SosOverlay()
                    return@PhygitalTheme
                }
                val debug by AppState.debug.collectAsStateWithLifecycle()
                var tab by remember { mutableIntStateOf(0) }
                var sub by remember { mutableStateOf<String?>(null) }   // a screen opened from Sweep ("locate", "heat", "glint", "entry", ...)
                var toolFrom by remember { mutableStateOf<String?>(null) }   // where Thermal goes back to
                var picked by remember { mutableStateOf<Cand?>(null) }  // the lead shown on "device" (What is this?)
                var entry by remember { mutableStateOf<Entry?>(null) }  // the Log entry shown on "entry"
                var exporting by remember { mutableStateOf(false) }
                val phase by SweepRun.phase.collectAsStateWithLifecycle()
                val found by SweepRun.found.collectAsStateWithLifecycle()
                val tabs = listOf("Sweep" to Ic.SWEEP, "Log" to Ic.LOG, "Help" to Ic.HELP, "Settings" to Ic.PROFILE) +
                    if (debug) listOf("Debug" to Ic.INFO) else emptyList()
                if (tab >= tabs.size) tab = 0
                BackHandler(enabled = sub != null) { sub = if (sub == "heat") toolFrom else null }
                BackHandler(enabled = sub == null && entry != null) { entry = null }
                val actions = remember { ProfileActions(onPair = { pair() }, onForget = { forgetCompanion() }, onSwitch = { switchCompanion() },
                    onSend = { link?.send(it) }, onRoom = ::setRoom, onExport = ::shareFiles, askNotify = ::askNotify) }
                // The tab bar floats over the pages (2026-11-22, like the iOS Liquid Glass bar):
                // pages scroll underneath it and keep TAB_BAR_SPACE free at their end.
                Scaffold(containerColor = Mist) { pad ->
                    // edge to edge (look v2): each page's backdrop runs under the status bar and pads itself
                    Box(Modifier) {
                        val openTool = { t: String, from: String? -> toolFrom = from; sub = t }
                        when (tabs[tab].first) {
                            "Sweep" -> when (sub) {
                                "heat" -> HeatScreen(onBack = { sub = toolFrom }, onPair = { pair() }, onCompanion = { tab = 3; sub = null })
                                "entry" -> entry?.let { e -> EntryScreen(e, onBack = { sub = null }, onPhoto = ::takePhoto, onShare = ::shareEntry) } ?: run { sub = null }
                                "follow" -> FollowScreen(onBack = { sub = null }, onFind = { mac -> link?.send("TARGET,$mac"); sub = "locate" },
                                    onHistory = { sub = "followHistory" }, onCell = { on -> if (on) CellListener.connect(this@MainActivity) else CellListener.stop() })
                                "followHistory" -> FollowHistoryScreen(onBack = { sub = "follow" }, onExport = ::exportFollow)
                                "confirm" -> ConfirmScreen(onBack = { sub = null })
                                "device" -> picked?.let { c -> DeviceScreen(c, onBack = { sub = "locate" },
                                    onLocate = { link?.send("TARGET,${c.mac}"); sub = "locate" },
                                    onConfirm = { ConfirmRun.start(c.mac, c.name); sub = "confirm" }) } ?: run { sub = null }
                                "locate" -> LocateScreen(onBack = { sub = null }, onPair = { pair() }, onCompanion = { tab = 3; sub = null },
                                    onTool = { openTool(it, "locate") }, onInfo = { picked = it; sub = "device" }, onLog = { tab = 1; sub = null },
                                    onPhoto = { e -> takePhoto(e) }, onDone = { sub = null },
                                    motionStart = { motion.start() }, motionStop = { motion.stop() })
                                else -> SweepScreen(onPair = { pair() }, onCompanion = { tab = 3 },
                                    onLocate = { c -> link?.send("TARGET,${c.mac}"); LocateState.reset(); sub = "locate" },
                                    onOpen = { t -> if (t == "heat") openTool(t, null) else sub = t },
                                    onEntry = { e -> entry = e; sub = "entry" }, onFollow = ::startFollow)
                            }
                            "Log" -> entry?.let { e -> EntryScreen(e, onBack = { entry = null }, onPhoto = ::takePhoto, onShare = ::shareEntry) }
                                ?: LogScreen(onExport = { exporting = true }, onEntry = { entry = it })
                            "Help" -> HelpScreen(onDial = ::dial, onText = ::sms, onLink = ::openUrl)
                            "Settings" -> ProfileScreen(actions)   // Draft 4 names the fourth tab Settings
                            "Debug" -> DebugScreen(onConnect = { pair() }, onSend = { link?.send(it) })
                        }
                        if (exporting) ExportSheet(actions) { exporting = false }
                        // Hide (Draft 4 f31, 2026-12-06; was a Hide item at the end of the tab bar since
                        // 2026-11-23): hold the Sweep tab 2 s (a ring fills, "Keep holding…") or double-tap
                        // it. The tab bar floats over every screen, so it still works from anywhere, and a
                        // gesture on a tab someone taps anyway is less of a giveaway than a lock button. It
                        // turns the app into the decoy (Discreet.kt), or asks for a code first if none is set.
                        var setupDiscreet by remember { mutableStateOf(false) }
                        var holding by remember { mutableStateOf(false) }
                        var lastSweepTap by remember { mutableStateOf(0L) }
                        val holdProgress = remember { Animatable(0f) }
                        val scope = rememberCoroutineScope()
                        val hide = { if (Discreet.enabled.value) Discreet.hideAll() else setupDiscreet = true }
                        TabBar(tabs, tab, Modifier.align(Alignment.BottomCenter),
                                badge = if (phase != SweepRun.Phase.IDLE) found.size else 0,
                                onHolding = { on ->
                                    holding = on
                                    scope.launch {
                                        if (on) holdProgress.animateTo(1f, tween(HIDE_HOLD_MS - HIDE_HOLD_SHOW_MS, easing = LinearEasing))
                                        else holdProgress.snapTo(0f)
                                    }
                                },
                                onHeld = { holding = false; scope.launch { holdProgress.snapTo(0f) }; hide() }) { i ->
                                if (i == 0) {
                                    val now = System.currentTimeMillis()
                                    if (now - lastSweepTap < 350) { lastSweepTap = 0L; hide(); return@TabBar }
                                    lastSweepTap = now
                                }
                                tab = i; sub = null; entry = null
                            }
                        if (holding) HideHold(holdProgress.value, tabs.size)
                        if (setupDiscreet) DiscreetCodeDialog(hideAfter = true, digits = Discreet.disguise.value == Disguise.CALCULATOR) { setupDiscreet = false }
                        // pairing (Draft 3 01b-pair-searching): a full screen over everything, as the picker was a dialog
                        val picking by AppState.picking.collectAsStateWithLifecycle()
                        if (picking) {
                            BackHandler { AppState.picking.value = false }
                            Box(Modifier.fillMaxSize().background(Mist)) { PairScreen(onPick = ::choose, onBack = { AppState.picking.value = false }) }
                        }
                        SosOverlay()                  // the board asked for help: last, so it is on top
                    }
                }
            }
        }
    }

    private fun setRoom(r: String) { AppState.room.value = r; prefs.edit().putString("room", r).apply() }

    // Text 911 (Draft 3 help): the messages app with the number filled in; the user writes and sends.
    private fun sms(number: String) { runCatching { startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number"))) } }

    private fun openUrl(url: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }

    /** Files from cache/exports or files/photos, through the share sheet (FileProvider; nothing is uploaded). */
    private fun shareFiles(files: List<java.io.File>) {
        if (files.isEmpty()) return
        val uris = ArrayList(files.map { androidx.core.content.FileProvider.getUriForFile(this, "app.phygital.files", it) })
        val i = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE)
            .setType(if (files.all { it.name.endsWith(".pdf") }) "application/pdf" else "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris[0]) else putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) }
        runCatching { startActivity(Intent.createChooser(i, "Share")) }
    }

    /** One Log entry: what it is, when and where, the notes, and its photos. */
    private fun shareEntry(e: Entry) {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
        val text = "${e.name} (${entryRadio(e)}) · ${e.risk.label} risk\n${f.format(java.util.Date(e.at))} · ${e.room}" +
            (if (e.mac.isNotBlank()) "\n${e.mac}${if (e.rssi != 0) " · ${e.rssi} dBm" else ""}" else "") +
            (foundWord(e.found)?.let { "\n$it" } ?: "") + e.notes.joinToString("") { "\nNote: ${it.text}" } + "\nA lead from Iris, not proof."
        val uris = ArrayList(photoFiles(e).map { androidx.core.content.FileProvider.getUriForFile(this, "app.phygital.files", it) })
        val i = Intent(if (uris.isEmpty()) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType(if (uris.isEmpty()) "text/plain" else "image/jpeg")
            .putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { if (uris.isNotEmpty()) putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) }
        runCatching { startActivity(Intent.createChooser(i, "Share")) }
    }

    // Take photo (entry, "If you find something"): the camera app writes into files/photos/ through
    // FileProvider; the photo is attached to the entry, or becomes its own entry.
    private var photoFor: Entry? = null
    private var photoName: String? = null
    private val photoTaker = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val name = photoName ?: return@registerForActivityResult
        if (ok) { val e = photoFor; if (e != null) Log.update(e) { it.copy(photos = it.photos + name) } else attachPhoto(name, "Photo") }
        else Log.photoFile(name)?.delete()
        photoFor = null; photoName = null
    }
    private fun takePhoto(e: Entry?) {
        val name = "photo-${System.currentTimeMillis()}.jpg"
        val f = Log.photoFile(name) ?: return
        photoFor = e; photoName = name
        runCatching { photoTaker.launch(androidx.core.content.FileProvider.getUriForFile(this, "app.phygital.files", f)) }
    }

    private val notifyPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private fun askNotify() { if (Build.VERSION.SDK_INT >= 33) notifyPerm.launch(Manifest.permission.POST_NOTIFICATIONS) }

    // Opens the dialer with the number filled in; the user still presses call.
    private fun dial(number: String) {
        runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) }
    }

    // Evidence export: the CSV goes to whatever the user picks in the share sheet (mail, notes, files).
    private fun export() {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Iris evidence log")
            .putExtra(Intent.EXTRA_TEXT, Log.csv())
        runCatching { startActivity(Intent.createChooser(i, "Export evidence report")) }
    }

    // The follow record as CSV (stops, tracker spans, cellular uploads), through the share sheet like the log.
    private fun exportFollow() {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Iris follow record")
            .putExtra(Intent.EXTRA_TEXT, FollowCheck.csv())
        runCatching { startActivity(Intent.createChooser(i, "Export follow record")) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED) usbAttached()
    }

    // Something was plugged into USB-C (2026-12-01). Before, that was always the board. Now it can be
    // the cellular receiver: if the user turned the listener on, or the board is already on Bluetooth,
    // the cable goes to the listener (which lets go if the device turns out to be a board). Otherwise
    // the board link takes it as before, and hands it over if it hears the receiver (handOverUsb).
    private fun usbAttached() {
        val bleUp = AppState.transport.value == "ble" && AppState.link.value == LinkState.CONNECTED
        if (CellListener.wanted.value || bleUp) { CellListener.connect(this); return }
        AppState.transport.value = "usb"; pair()
    }

    private val handingOver = java.util.concurrent.atomic.AtomicBoolean(false)
    private fun handOverUsb() {
        if (!handingOver.compareAndSet(false, true)) return
        runOnUiThread {
            stop()                                    // closes the cable on the board side
            AppState.transport.value = "ble"
            CellListener.connect(this)
            if (Companions.chosen.value != null) pair()   // the board itself, back over Bluetooth
            handingOver.set(false)
        }
    }

    private fun pair() {
        stop()
        // a board on the USB-C cable wins over Bluetooth: no pairing, and it powers the board
        if (AppState.transport.value == "ble" && UsbLink.available(this)) AppState.transport.value = "usb"
        if (AppState.transport.value != "ble") { startLink(); return }
        withBlePerms(::pairBle)
    }

    // Bluetooth: reconnect to the companion this phone remembers, or let the user pick one
    // first (2026-11-23; was: the first board heard). The picker needs the scan permission too.
    private fun pairBle() {
        val id = Companions.chosen.value
        if (id != null) startLink(id) else AppState.picking.value = true
    }

    /** From the picker: remember this board and connect to it. */
    private fun choose(addr: String) {
        AppState.picking.value = false
        Companions.choose(addr)
        stop()
        startLink(addr)
    }

    /** Profile → "Forget this companion": drop the link and stop remembering the board, so the next
     *  Pair opens the picker. The pairing keys live in Android and on the board, out of the app's reach. */
    private fun forgetCompanion() { stop(); Companions.forget() }

    /** Profile → "Switch companion": drop the link (so that board advertises again) and open the picker. */
    private fun switchCompanion() {
        stop()
        withBlePerms { AppState.picking.value = true }
    }

    private var current: String? = null          // the board the BLE link is for, to file its name

    private fun startLink(addr: String? = null) {
        AppState.clear()
        current = addr
        link = when (AppState.transport.value) {
            "bridge" -> BridgeLink(AppState.bridgeHost.value, this)
            "usb" -> UsbLink(this, this, onReceiver = ::handOverUsb)
            else -> BleLink(this, this, addr ?: return)
        }
        link?.connect()
    }

    private fun stop() { link?.disconnect(); link = null }

    // Short vibration: the room-map turn's "next quarter" cue, felt without looking at the screen.
    private fun buzz() {
        val v = if (Build.VERSION.SDK_INT >= 31) getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
                else getSystemService(android.os.Vibrator::class.java)
        v?.vibrate(android.os.VibrationEffect.createOneShot(40, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
    }

    // The walk log stays on the phone (it holds other people's addresses); fetch it with
    // adb pull /sdcard/Android/data/app.phygital/files/walks/
    private fun saveWalk(): String? = try {
        val dir = getExternalFilesDir("walks") ?: filesDir
        val f = java.io.File(dir, "walk_${java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())}.json")
        f.writeText(Walk.toJson())
        android.widget.Toast.makeText(this, "saved ${f.name}", android.widget.Toast.LENGTH_SHORT).show()
        f.absolutePath
    } catch (e: Exception) {
        android.widget.Toast.makeText(this, "couldn't save: ${e.message}", android.widget.Toast.LENGTH_LONG).show(); null
    }

    // Draft 3 (2026-12-01): a sweep is a tap of Start (SweepRun), not a connection. On connecting the
    // companion gets this phone's haptics/sound settings; Always on starts a rolling sweep.
    override fun onState(s: LinkState) {
        // Sweep hand-over (Sweep.kt SweepRun.handoff): the board dropped the link on purpose to scan
        // alone. Keep showing "connected" while Link.kt searches for it, and treat its return as
        // the sweep's end, not a new connection. Only a real give-up (OFF) reaches the user.
        if (SweepRun.handoff.value) {
            when (s) {
                LinkState.CONNECTED -> { SweepRun.onLinkBack(); Prefs.applyToBoard(); return }
                LinkState.OFF -> SweepRun.onLinkLost()
                else -> return
            }
        }
        val was = AppState.link.value
        AppState.link.value = s
        if (s == LinkState.CONNECTED && was != LinkState.CONNECTED) {
            Prefs.applyToBoard()
            if (Prefs.alwaysOn.value) SweepRun.start()
        }
        if (s == LinkState.OFF && was == LinkState.CONNECTED) SweepRun.stop()
    }

    override fun onLine(line: String) {
        AppState.onLine(line)
        // the board's name (INFO, after HELLO and after every NAME) is filed under its address,
        // so the picker and Profile can show it while the board is away
        if (line.startsWith("INFO,")) current?.let { a -> AppState.device.value?.let { Companions.setName(a, it.name) } }
    }

    // Each frame: show it, run the detectors off the UI thread, answer the board with DET.
    override fun onFrame(frame: FloatArray) {
        AppState.frame.value = frame
        if (++frames >= 10) {
            val now = System.currentTimeMillis()
            AppState.fps.value = frames * 1000f / (now - fpsAt); frames = 0; fpsAt = now
        }
        if (!Prefs.thermal.value) return               // Sweep settings: Thermal off, the frames are only shown
        if (!busy.compareAndSet(false, true)) return   // still on the previous frame: skip
        worker.execute {
            try {
                val d = thermal.process(System.currentTimeMillis(), frame, AppState.debug.value && AppState.runSpire.value)
                AppState.det.value = d
                Log.noteHeat(d, AppState.room.value)
                link?.send(d.line())
            } catch (_: Exception) {
            } finally { busy.set(false) }
        }
    }

    // Discreet mode: back to the weather decoy whenever the app leaves the screen. onStop, not
    // onPause: permission dialogs and the Bluetooth pairing prompt pause the activity too, and
    // hiding then would throw the user out mid-pairing.
    override fun onStop() { Discreet.hide(); Sos.onScreen = false; super.onStop() }
    // the 911 countdown only runs, and an SOS only skips its notification, while Iris is on screen
    override fun onStart() { super.onStart(); Sos.onScreen = true }

    override fun onDestroy() { stop(); worker.shutdown(); super.onDestroy() }
}

// Room the pages leave free at their end for the floating tab bar.
val TAB_BAR_SPACE = 104.dp

// Bottom tab bar: a floating dark capsule over the pages, like the iPhone's Liquid Glass bar (look
// v2, 2026-11-30; Compose has no backdrop blur without a library, so it is a dark tint instead of
// frosted glass). White icons, the selected one in a faint pill, label under it.
@Composable
fun TabBar(tabs: List<Pair<String, Ic>>, selected: Int, modifier: Modifier = Modifier, badge: Int = 0,
           onHolding: (Boolean) -> Unit = {}, onHeld: () -> Unit = {}, onSelect: (Int) -> Unit) {
    val scope = rememberCoroutineScope()
    val holdingCb by rememberUpdatedState(onHolding)
    val heldCb by rememberUpdatedState(onHeld)
    val selectCb by rememberUpdatedState(onSelect)
    // the Sweep tab's hide gesture (Draft 4): a press shows the ring after HIDE_HOLD_SHOW_MS (so a tap
    // doesn't flash it) and hides at HIDE_HOLD_MS; a release before that is an ordinary tap.
    val sweepPress = Modifier.pointerInput(Unit) {
        var held = false
        detectTapGestures(
            onPress = {
                held = false
                val job = scope.launch {
                    delay(HIDE_HOLD_SHOW_MS.toLong()); holdingCb(true)
                    delay((HIDE_HOLD_MS - HIDE_HOLD_SHOW_MS).toLong()); held = true; heldCb()
                }
                tryAwaitRelease()
                job.cancel()
                if (!held) holdingCb(false)
            },
            onTap = { if (!held) selectCb(0) })
    }
    Row(
        modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()
            .shadow(12.dp, Pill, clip = false)
            .background(Color(0xFF141917).copy(alpha = 0.86f), Pill).border(1.dp, Color.White.copy(alpha = 0.12f), Pill)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        tabs.forEachIndexed { i, (name, ic) ->
            val on = i == selected
            Column(Modifier.weight(1f).then(if (i == 0) sweepPress else Modifier.clickable { onSelect(i) }), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.background(if (on) Color.White.copy(alpha = 0.12f) else Color.Transparent, Pill).padding(horizontal = 18.dp, vertical = 5.dp)) {
                    Ico(ic, if (on) TextHi else TextMid, 22.dp)
                    // Draft 3: the number of devices this sweep found, on the Sweep tab
                    if (i == 0 && badge > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 14.dp, y = (-8).dp).size(20.dp).background(Accent, CircleShape),
                        contentAlignment = Alignment.Center) { Text("$badge", color = TextHi, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                }
                Text(name, fontSize = 12.sp, color = if (on) TextHi else TextMid, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal)
            }
        }
    }
}

const val HIDE_HOLD_MS = 2000        // hold the Sweep tab this long to hide (Draft 4 f31)
const val HIDE_HOLD_SHOW_MS = 200    // the ring shows only after this, so a plain tap doesn't flash it

/** Draft 4 f31: while the Sweep tab is held, the page dims and a ring fills over 2 s; "Keep holding…"
 *  says what letting it fill does. Draws no touch handling, so the press stays on the tab.
 *  Port of HideHold in PhygitalApp.swift. */
@Composable
fun HideHold(progress: Float, tabs: Int) {
    val on by Discreet.enabled.collectAsStateWithLifecycle()
    val g by Discreet.disguise.collectAsStateWithLifecycle()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))) {
        Column(Modifier.align(Alignment.Center).padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = 6.dp.toPx(); val r = Size(size.width - sw, size.height - sw); val o = Offset(sw / 2, sw / 2)
                    drawArc(Color.White.copy(alpha = 0.15f), 0f, 360f, false, o, r, style = Stroke(sw))
                    drawArc(Accent, -90f, 360f * progress, false, o, r, style = Stroke(sw, cap = StrokeCap.Round))
                }
                Ico(Ic.SHIELD, TextHi, 34.dp)
            }
            Spacer(Modifier.height(14.dp))
            Text("Keep holding…", color = TextHi, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            Text(if (on) "Iris will lock and look like ${g.asApp}. Logs stay hidden until you unlock."
                 else "Then choose a code: Iris will look like ${g.asApp} until you type it.",
                color = TextHi, fontSize = 15.sp, textAlign = TextAlign.Center)
        }
        // the hint and a ring around the Sweep tab, where the finger is
        val w = (maxWidth - 36.dp) / maxOf(tabs, 1)
        Column(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 12.dp).offset(y = 2.dp)) {
            Text("Hold Sweep 2 s, or double-tap", color = TextHi, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.background(Accent, CircleShape).padding(horizontal = 12.dp, vertical = 7.dp))
            Spacer(Modifier.height(10.dp))
            Box(Modifier.padding(start = 18.dp + w / 2 - 42.dp).size(84.dp).border(2.dp, Accent, CircleShape))
        }
    }
}

package app.phygital

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.net.TrafficStats
import android.os.Build
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

// The cellular receiver on the phone's USB-C port (2026-12-01): the experimental second XIAO running
// experiments/cellular_test, listened to in parallel with the follow check so its readings go into the
// same record, stamped with the user's stop. The detector and its rules are in CellDetect.kt.
//
// The sketch is GPL-3 and stays a separate program: this file only sends it its documented serial
// commands and reads its text lines, exactly as experiments/cellular_test/dash.py does. It drives the
// same scan: for each slice `f <MHz>` then `w <s>`, and the sketch ends each short walk with one
// `L,<ms>,<MHz>,<captures>,<busy>,<wide>,<load %>,<mean floor dB>` line. So the board needs no new
// firmware. One full scan (18 slices x 4 s) takes about 75 s.
//
// The main board stays on Bluetooth while this one holds the cable. If the device on the cable turns
// out to be a Phygital board (it answers `i` with INFO,phygital), the listener lets go of it.
//
// The phone running the app is right next to the antenna, so its own uploads would look like a device
// sending. Android counts the phone's mobile bytes (TrafficStats, no permission): a slice measured
// while the phone itself sent more than CellDetector.ownTxLimit is marked OWN and not judged. Best:
// airplane mode with Bluetooth and location on (GPS works in airplane mode).

object UsbClaims {
    @Volatile var cell: String? = null      // UsbDevice.deviceName held by the cellular listener
    @Volatile var board: String? = null     // ... and by UsbLink (the Phygital board on a cable)
}

object CellListener {
    const val DWELL_S = 4                   // seconds per slice, as dash.py

    enum class Phase { OFF, CONNECTING, LISTENING, NOT_RECEIVER, NO_DEVICE, DENIED }
    val phase = MutableStateFlow(Phase.OFF)
    val wanted = MutableStateFlow(false)                         // the user turned the listener on
    val slices = MutableStateFlow<List<CellSliceStatus>>(emptyList())
    val live = MutableStateFlow<List<CellEpisode>>(emptyList())  // open episodes this minute
    val rounds = MutableStateFlow(0)
    val current = MutableStateFlow<Int?>(null)                   // slice being measured
    val ownSending = MutableStateFlow(false)                     // the phone itself sent during the last round
    val firmware = MutableStateFlow("")

    private val detector = CellDetector()
    private var port: UsbSerialPort? = null
    @Volatile private var running = false
    @Volatile private var sim = false
    private val q = LinkedBlockingQueue<String>()
    private var receiver: BroadcastReceiver? = null
    private val lock = Any()
    private var app: Context? = null                             // for FollowService.update

    fun detectorReset() = synchronized(lock) { detector.reset(); slices.value = emptyList() }

    fun connect(ctx: Context) {
        wanted.value = true
        app = ctx.applicationContext
        FollowService.update(ctx)                    // keep listening with the screen off
        if (running) return
        val m = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
        val driver = UsbSerialProber.getDefaultProber().findAllDrivers(m).firstOrNull { it.device.deviceName != UsbClaims.board }
        if (driver == null) { phase.value = Phase.NO_DEVICE; return }
        UsbClaims.cell = driver.device.deviceName    // claimed now, so the board link won't grab it meanwhile
        phase.value = Phase.CONNECTING
        if (m.hasPermission(driver.device)) { open(ctx, m, driver); return }
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                runCatching { ctx.applicationContext.unregisterReceiver(this) }; receiver = null
                if (i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) open(ctx, m, driver)
                else { UsbClaims.cell = null; phase.value = Phase.DENIED }
            }
        }
        receiver = r
        val action = "app.phygital.CELL_USB_PERMISSION"
        val filter = IntentFilter(action)
        val app = ctx.applicationContext
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, filter, Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(r, filter)
        m.requestPermission(driver.device, PendingIntent.getBroadcast(app, 1, Intent(action).setPackage(app.packageName),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    private fun open(ctx: Context, m: UsbManager, driver: UsbSerialDriver) {
        val conn = m.openDevice(driver.device) ?: run { UsbClaims.cell = null; phase.value = Phase.NO_DEVICE; return }
        val p = driver.ports[0]
        try {
            p.open(conn)
            p.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            p.dtr = true; p.rts = true                   // as UsbLink: no reset of the ESP32
        } catch (e: Exception) { UsbClaims.cell = null; phase.value = Phase.NO_DEVICE; return }
        port = p; running = true; q.clear()
        val app = ctx.applicationContext
        Thread { readLoop(p) }.start()
        Thread { scanLoop(app) }.start()
    }

    private fun readLoop(p: UsbSerialPort) {
        val buf = ByteArray(2048); val line = StringBuilder()
        try {
            while (running) {
                val n = p.read(buf, 200)
                for (i in 0 until n) {
                    val ch = buf[i].toInt().toChar()
                    if (ch == '\n') { q.offer(line.toString().trimEnd('\r')); line.setLength(0) } else if (line.length < 2000) line.append(ch)
                }
            }
        } catch (_: Exception) {}
        running = false
    }

    private fun send(s: String) { runCatching { port?.write((s + "\n").toByteArray(), 300) } }

    /** Waits for a line starting with one of `prefixes`; returns it, or null on timeout. Collects L lines on the way. */
    private fun waitFor(timeoutMs: Long, vararg prefixes: String, seen: (String) -> Unit = {}): String? {
        val end = System.currentTimeMillis() + timeoutMs
        while (running) {
            val left = end - System.currentTimeMillis()
            if (left <= 0) return null
            val l = q.poll(left, TimeUnit.MILLISECONDS) ?: return null
            seen(l)
            if (prefixes.any { l.startsWith(it) }) return l
        }
        return null
    }

    private fun scanLoop(ctx: Context) {
        // which device is this? `i` -> "INFO cellular_test ..." ; a Phygital board says INFO,phygital
        send(""); Thread.sleep(300); q.clear()        // a stray newline stops a walk left running by dash.py
        send("i")
        val info = waitFor(3000, "INFO")
        if (info == null || info.startsWith("INFO,phygital")) {
            phase.value = if (info == null) Phase.NO_DEVICE else Phase.NOT_RECEIVER
            close(); return
        }
        firmware.value = info.removePrefix("INFO ").take(60)
        phase.value = Phase.LISTENING
        while (running) {
            for (s in CellBands.SLICES) {
                if (!running) break
                current.value = s.mhz
                send("f ${s.mhz}")
                if (waitFor(3000, "OK freq", "ERR") == null && !running) break
                val tx0 = ownTx()
                var last: String? = null
                send("w $DWELL_S")
                waitFor((DWELL_S + 8) * 1000L, "WALK end") { if (it.startsWith("L,")) last = it }
                val tx1 = ownTx()
                last?.let { parseL(it, if (tx0 >= 0 && tx1 >= 0) tx1 - tx0 else -1) }
            }
            if (running) endRound()
        }
        close()
    }

    private fun ownTx(): Long = TrafficStats.getMobileTxBytes().let { if (it == TrafficStats.UNSUPPORTED.toLong()) -1 else it }

    // L,<ms>,<MHz>,<captures>,<busy>,<wide>,<load %>,<mean floor dB>
    private fun parseL(l: String, own: Long) {
        val f = l.split(',')
        if (f.size < 8) return
        val r = CellReading(System.currentTimeMillis() / 1000.0, f[2].toIntOrNull() ?: return, f[3].toIntOrNull() ?: 0,
            f[4].toIntOrNull() ?: 0, f[5].toIntOrNull() ?: 0, f[7].toFloatOrNull() ?: 0f, own, FollowCheck.stopNow())
        synchronized(lock) { detector.add(r) }
        FollowCheck.onCellReading(r)
    }

    private fun endRound() {
        val st: List<CellSliceStatus>
        val ended: List<CellEpisode>
        synchronized(lock) {
            st = detector.endRound()
            ended = detector.closed.toList(); detector.closed.clear()
            live.value = detector.open().filter { it.highlighted }
        }
        slices.value = st
        ownSending.value = st.any { it.state == CellState.OWN }
        rounds.value = rounds.value + 1
        for (e in ended) if (e.highlighted) FollowCheck.onCellEpisode(e)
    }

    fun stop() {
        wanted.value = false
        running = false; sim = false
        send("")                                      // any byte stops a walk in progress
        close()
        phase.value = Phase.OFF
        app?.let { FollowService.update(it) }
    }

    private fun close() {
        running = false
        synchronized(lock) {
            detector.flush()
            for (e in detector.closed) if (e.highlighted) FollowCheck.onCellEpisode(e)
            detector.closed.clear()
        }
        live.value = emptyList(); current.value = null
        runCatching { port?.close() }; port = null
        UsbClaims.cell = null
        if (phase.value == Phase.LISTENING || phase.value == Phase.CONNECTING) phase.value = Phase.OFF
    }

    /** Debug only (MainActivity extra `cellsim`): made-up rounds, fast, so the screens and the record can be
     *  checked on the emulator without the receiver. Slice 2616 "uploads" in rounds 4-11 of every 16. */
    fun simulate(ctx: Context) {
        if (running) return
        app = ctx.applicationContext
        wanted.value = true; running = true; sim = true; phase.value = Phase.LISTENING; firmware.value = "simulated"
        Thread {
            val rnd = java.util.Random(7)
            var k = 0
            while (running && sim) {
                for (s in CellBands.SLICES) {
                    current.value = s.mhz
                    val up = s.mhz == 2616 && k % 16 in 4..11
                    val busy = (if (up) 28 else 12) + rnd.nextInt(6)
                    val r = CellReading(System.currentTimeMillis() / 1000.0, s.mhz, 40, busy, 0, 30f + rnd.nextFloat(), 0, FollowCheck.stopNow())
                    synchronized(lock) { detector.add(r) }
                    FollowCheck.onCellReading(r)
                    Thread.sleep(150)
                }
                endRound(); k++
            }
        }.start()
    }
}

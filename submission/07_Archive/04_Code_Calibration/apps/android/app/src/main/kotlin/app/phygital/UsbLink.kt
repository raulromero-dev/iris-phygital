package app.phygital

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Build
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber

// USB-C cable from the phone to the board: the phone is the USB host, powers the
// board and reads the same serial lines the laptop does (FRAME included), so no
// Bluetooth and no battery are needed. Driver: usb-serial-for-android (CDC-ACM).
// 2026-12-01: the cellular receiver (Cellular.kt) can be on the cable too. Devices it holds are
// skipped, and if the device opened here answers like the receiver (its "ERR command (f r c ..."
// reply to HELLO, or its banner), `onReceiver` hands the cable over to the listener.
class UsbLink(private val ctx: Context, private val l: LinkListener, private val onReceiver: () -> Unit = {}) : Link {
    private val manager = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
    private var port: UsbSerialPort? = null
    @Volatile private var running = false
    private var receiver: BroadcastReceiver? = null

    companion object {
        private const val ACTION_PERMISSION = "app.phygital.USB_PERMISSION"
        fun available(ctx: Context): Boolean {
            val m = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
            return UsbSerialProber.getDefaultProber().findAllDrivers(m).any { it.device.deviceName != UsbClaims.cell }
        }
    }

    override fun connect() {
        l.onState(LinkState.SEARCHING)
        val driver = UsbSerialProber.getDefaultProber().findAllDrivers(manager).firstOrNull { it.device.deviceName != UsbClaims.cell }
        if (driver == null) { l.onState(LinkState.OFF); return }
        if (manager.hasPermission(driver.device)) { open(driver); return }
        // ask once; open when the user says yes
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                ctx.unregisterReceiver(this); receiver = null
                if (i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) open(driver) else l.onState(LinkState.OFF)
            }
        }
        receiver = r
        val filter = IntentFilter(ACTION_PERMISSION)
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(r, filter, Context.RECEIVER_NOT_EXPORTED) else ctx.registerReceiver(r, filter)
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent(ACTION_PERMISSION).setPackage(ctx.packageName),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.requestPermission(driver.device, pi)
    }

    private fun open(driver: UsbSerialDriver) {
        val conn = manager.openDevice(driver.device) ?: run { l.onState(LinkState.OFF); return }
        val p = driver.ports[0]
        try {
            p.open(conn)
            p.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            p.dtr = true; p.rts = true   // the idle state pyserial leaves the ESP32 USB-serial in; no reset
        } catch (e: Exception) { l.onState(LinkState.OFF); return }
        port = p
        UsbClaims.board = driver.device.deviceName
        running = true
        l.onState(LinkState.CONNECTED)
        Thread {
            val buf = ByteArray(4096)
            val text = StringBuilder()
            send("HELLO")
            try {
                while (running) {
                    val n = p.read(buf, 200)
                    for (i in 0 until n) {
                        val ch = buf[i].toInt().toChar()
                        if (ch == '\n') { handle(text.toString().trimEnd('\r')); text.setLength(0) }
                        else if (text.length < 6000) text.append(ch)
                    }
                }
            } catch (_: Exception) {
            }
            running = false
            try { p.close() } catch (_: Exception) {}
            l.onState(LinkState.OFF)
        }.start()
    }

    private fun handle(line: String) {
        if (line.startsWith("ERR command (f r c") || line.startsWith("cellular_test:") || line.startsWith("INFO cellular_test")) {
            onReceiver(); return                          // not a Phygital board: the cellular receiver
        }
        if (line.startsWith("FRAME,")) {
            val v = line.substring(6).split(',')
            if (v.size == 768) l.onFrame(FloatArray(768) { v[it].toFloatOrNull() ?: 0f })
        } else if (line.isNotBlank()) l.onLine(line)
    }

    override fun disconnect() {
        running = false
        receiver?.let { try { ctx.unregisterReceiver(it) } catch (_: Exception) {} ; receiver = null }
        try { port?.close() } catch (_: Exception) {}
        port = null
        UsbClaims.board = null
        l.onState(LinkState.OFF)
    }

    override fun send(line: String) {
        val p = port ?: return
        Thread { try { p.write((line + "\n").toByteArray(), 200) } catch (_: Exception) {} }.start()
    }
}

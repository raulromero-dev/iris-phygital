package app.phygital

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue

// One link to the board. Lines in both directions; thermal frames in.
interface Link {
    fun connect()
    fun disconnect()
    fun send(line: String)
}

interface LinkListener {
    fun onState(s: LinkState)
    fun onLine(line: String)
    fun onFrame(frame: FloatArray)
}

// ---------------------------------------------------------------- BLE
// Nordic-UART style service on the board (Phygital.ino: startLink()).
val NUS_SERVICE: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
val NUS_RX: UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
val NUS_TX: UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
val THERM: UUID = UUID.fromString("6E400004-B5A3-F393-E0A9-E50E24DCCA9E")
val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

// ---------------------------------------------------------------- which companion (2026-11-23)
// Several boards can be in range (the team has more than one), and they all advertise the
// same generic "Phygital": a board's own name (NAME) is deliberately not broadcast. So the
// user picks one once from a list (CompanionPicker in Screens.kt), and the phone remembers
// its Bluetooth address, plus the name it reported (INFO) after pairing, to show in the list
// and on Sweep/Profile while it is away. Stays on the phone. Same as Link.swift.
object Companions {
    private var prefs: android.content.SharedPreferences? = null
    val chosen = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val names = kotlinx.coroutines.flow.MutableStateFlow<Map<String, String>>(emptyMap())

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("phygital", Context.MODE_PRIVATE)
        chosen.value = prefs?.getString("companion", null)
        names.value = prefs?.getString("companionNames", null)?.let { t ->
            runCatching { org.json.JSONObject(t).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrNull()
        } ?: emptyMap()
    }

    fun choose(addr: String) { chosen.value = addr; prefs?.edit()?.putString("companion", addr)?.apply() }
    fun forget() { chosen.value = null; prefs?.edit()?.remove("companion")?.apply() }

    fun name(addr: String?): String? = addr?.let { names.value[it] }?.takeIf { it.isNotBlank() }

    fun setName(addr: String, n: String) {
        names.value = names.value + (addr to n)
        prefs?.edit()?.putString("companionNames", org.json.JSONObject(names.value).toString())?.apply()
    }
}

/** Lists the companions advertising nearby, for the picker: started when it opens, stopped when
 *  it closes (BleLink is stopped first, so a board this phone was connected to advertises again). */
@SuppressLint("MissingPermission")
class BoardScanner(ctx: Context) {
    data class Found(val addr: String, val rssi: Int, val first: Long)
    val found = kotlinx.coroutines.flow.MutableStateFlow<List<Found>>(emptyList())
    private val adapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val cb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            val a = r.device.address
            val old = found.value.firstOrNull { it.addr == a }
            // smoothed so the order doesn't jump with every advertisement
            found.value = if (old == null) found.value + Found(a, r.rssi, System.currentTimeMillis())
                else found.value.map { if (it.addr == a) it.copy(rssi = (it.rssi * 3 + r.rssi) / 4) else it }
        }
    }

    fun start() {
        found.value = emptyList()
        if (adapter == null || !adapter.isEnabled) return
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(NUS_SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        runCatching { adapter.bluetoothLeScanner?.startScan(listOf(filter), settings, cb) }
    }

    fun stop() { runCatching { adapter?.bluetoothLeScanner?.stopScan(cb) } }
}

@SuppressLint("MissingPermission")
class BleLink(private val ctx: Context, private val l: LinkListener,
              private val target: String) : Link {      // the companion the user picked (Companions.chosen)
    private val adapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private val text = StringBuilder()
    private val pixels = FloatArray(768)
    private var seq = -1
    private var filled = 0
    private var hadFull = false   // one complete thermal frame seen on this link
    private val writes = ArrayBlockingQueue<ByteArray>(32)
    private var writing = false
    // Auto-reconnect (2026-11-23): a dropped link (board rebooted, walked out of range) searches
    // for the same board again instead of going to "Not paired". Only when the user didn't stop
    // it, and not after 3 tries in a row that never got as far as the text lines (a failed or
    // cancelled pairing would otherwise reconnect and ask for a code forever). Same as Link.swift.
    @Volatile private var wanted = false
    private var announced = false
    private var misses = 0

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            // only the chosen board: another companion in range is someone else's (was: the first one heard)
            if (r.device.address != target || gatt != null) return
            adapter.bluetoothLeScanner?.stopScan(this)
            open(r.device)
        }
    }

    override fun connect() {
        if (adapter == null || !adapter.isEnabled) { l.onState(LinkState.OFF); return }
        wanted = true; misses = 0
        scan()
    }

    private fun scan() {
        l.onState(LinkState.SEARCHING)
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(NUS_SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        adapter.bluetoothLeScanner?.startScan(listOf(filter), settings, scanCb)
    }

    private fun open(dev: BluetoothDevice) {
        gatt = dev.connectGatt(ctx, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    override fun disconnect() {
        wanted = false
        adapter?.bluetoothLeScanner?.stopScan(scanCb)
        gatt?.disconnect(); gatt?.close(); gatt = null; rx = null
        writes.clear(); writing = false
        l.onState(LinkState.OFF)
    }

    override fun send(line: String) {
        writes.offer((line + "\n").toByteArray())
        pump()
    }

    @Synchronized
    private fun pump() {
        val g = gatt ?: return
        val c = rx ?: return
        if (writing) return
        val data = writes.poll() ?: return
        writing = true
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, data, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
        } else {
            @Suppress("DEPRECATION")
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            @Suppress("DEPRECATION")
            c.value = data
            @Suppress("DEPRECATION")
            g.writeCharacteristic(c)
        }
    }

    private fun enableNotify(g: BluetoothGatt, uuid: UUID) {
        val c = g.getService(NUS_SERVICE)?.getCharacteristic(uuid) ?: return
        g.setCharacteristicNotification(c, true)
        val d = c.getDescriptor(CCCD) ?: return
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        } else {
            @Suppress("DEPRECATION")
            d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(d)
        }
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) g.requestMtu(517)
            else {
                g.close(); gatt = null; rx = null; writes.clear(); writing = false
                misses = if (announced) 0 else misses + 1
                announced = false
                if (wanted && misses < 3 && adapter?.isEnabled == true) scan()
                else { wanted = false; l.onState(LinkState.OFF) }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { g.discoverServices() }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            rx = g.getService(NUS_SERVICE)?.getCharacteristic(NUS_RX)
            enableNotify(g, NUS_TX)   // THERM after this descriptor write completes
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            if (d.characteristic.uuid == NUS_TX) enableNotify(g, THERM)
            else { announced = true; l.onState(LinkState.CONNECTED); send("HELLO"); send("THERM,1") }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            writing = false; pump()
        }

        @Deprecated("pre-33 path")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) handle(c.uuid, c.value)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            handle(c.uuid, value)
        }
    }

    private fun handle(uuid: UUID, v: ByteArray) {
        if (uuid == NUS_TX) {
            for (b in v) {
                val ch = b.toInt().toChar()
                if (ch == '\n') { l.onLine(text.toString().trimEnd('\r')); text.setLength(0) }
                else if (text.length < 400) text.append(ch)
            }
        } else if (uuid == THERM && v.size >= 5) {
            // [seq][offset lo][offset hi][int16 LE centi-degrees ...]
            val s = v[0].toInt() and 0xFF
            val off = (v[1].toInt() and 0xFF) or ((v[2].toInt() and 0xFF) shl 8)
            if (s != seq) { seq = s; filled = 0 }
            val n = (v.size - 3) / 2
            for (i in 0 until n) {
                val p = off + i
                if (p < 768) pixels[p] = ((v[3 + 2 * i].toInt() and 0xFF) or (v[4 + 2 * i].toInt() shl 8)).toShort() / 100f
            }
            filled += n
            // A dropped chunk used to lose the whole frame (and every frame, when the link
            // dropped one each time: 2026-12-04, Alpha + iPhone at MTU 517). Now the frame's
            // last chunk shows it if at least 3/4 arrived; the missing rows keep the previous
            // frame's values. Only after one complete frame, so a gap is never drawn as 0 °C.
            val last = off + n >= 768
            if (filled >= 768 || (last && hadFull && filled >= 576)) {
                if (filled >= 768) hadFull = true
                l.onFrame(pixels.copyOf()); filled = 0
            }
        }
    }
}

// ---------------------------------------------------------------- bridge
// Debug path: tools/bridge.py relays the board's USB serial over TCP, so the
// app in the emulator (which has no Bluetooth) sees the real board. The same
// text lines arrive; thermal comes as the serial FRAME line.
class BridgeLink(private val hostPort: String, private val l: LinkListener) : Link {
    private var socket: Socket? = null
    private var out: PrintWriter? = null
    @Volatile private var running = false

    override fun connect() {
        running = true
        l.onState(LinkState.SEARCHING)
        Thread {
            try {
                val (h, p) = hostPort.split(':').let { it[0] to (it.getOrNull(1)?.toIntOrNull() ?: 8766) }
                val s = Socket(h, p)
                socket = s
                out = PrintWriter(s.getOutputStream(), true)
                l.onState(LinkState.CONNECTED)
                send("HELLO")
                val r = BufferedReader(InputStreamReader(s.getInputStream()))
                while (running) {
                    val line = r.readLine() ?: break
                    if (line.startsWith("FRAME,")) {
                        val v = line.substring(6).split(',')
                        if (v.size == 768) l.onFrame(FloatArray(768) { v[it].toFloatOrNull() ?: 0f })
                    } else if (line.isNotBlank()) l.onLine(line)
                }
            } catch (_: Exception) {
            }
            l.onState(LinkState.OFF)
        }.start()
    }

    override fun disconnect() {
        running = false
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        l.onState(LinkState.OFF)
    }

    override fun send(line: String) { Thread { out?.println(line) }.start() }
}

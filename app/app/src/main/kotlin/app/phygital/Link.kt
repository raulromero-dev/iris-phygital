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

@SuppressLint("MissingPermission")
class BleLink(private val ctx: Context, private val l: LinkListener) : Link {
    private val adapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private val text = StringBuilder()
    private val pixels = FloatArray(768)
    private var seq = -1
    private var filled = 0
    private val writes = ArrayBlockingQueue<ByteArray>(32)
    private var writing = false

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            adapter.bluetoothLeScanner?.stopScan(this)
            open(r.device)
        }
    }

    override fun connect() {
        if (adapter == null || !adapter.isEnabled) { l.onState(LinkState.OFF); return }
        l.onState(LinkState.SEARCHING)
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(NUS_SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        adapter.bluetoothLeScanner?.startScan(listOf(filter), settings, scanCb)
    }

    private fun open(dev: BluetoothDevice) {
        gatt = dev.connectGatt(ctx, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    override fun disconnect() {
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
            else { l.onState(LinkState.OFF); g.close(); gatt = null; rx = null }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { g.discoverServices() }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            rx = g.getService(NUS_SERVICE)?.getCharacteristic(NUS_RX)
            enableNotify(g, NUS_TX)   // THERM after this descriptor write completes
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            if (d.characteristic.uuid == NUS_TX) enableNotify(g, THERM)
            else { l.onState(LinkState.CONNECTED); send("HELLO"); send("THERM,1") }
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
            if (filled >= 768) { l.onFrame(pixels.copyOf()); filled = 0 }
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

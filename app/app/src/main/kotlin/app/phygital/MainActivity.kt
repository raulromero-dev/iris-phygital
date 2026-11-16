package app.phygital

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity(), LinkListener {
    private var link: Link? = null
    private lateinit var thermal: HeatDetector
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    private var frames = 0
    private var fpsAt = System.currentTimeMillis()

    private val perms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) startLink()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        thermal = HeatDetector(this)
        // for scripted runs: adb shell am start -n app.phygital/.MainActivity --ez debug true --es transport bridge --ez autoconnect true
        intent?.let {
            if (it.action == android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED) { AppState.transport.value = "usb"; pair() }
            if (it.hasExtra("debug")) AppState.debug.value = it.getBooleanExtra("debug", false)
            it.getStringExtra("transport")?.let { t -> AppState.transport.value = t }
            it.getStringExtra("bridge")?.let { h -> AppState.bridgeHost.value = h }
            if (it.getBooleanExtra("autoconnect", false)) pair()
        }
        setContent {
            PhygitalTheme {
                val debug by AppState.debug.collectAsStateWithLifecycle()
                var tab by remember { mutableIntStateOf(0) }
                val tabs = listOf("home", "around", "locate", "heat") + if (debug) listOf("debug") else emptyList()
                if (tab >= tabs.size) tab = 0
                Scaffold(containerColor = Paper, bottomBar = {
                    NavigationBar(containerColor = Paper) {
                        tabs.forEachIndexed { i, name ->
                            NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = {},
                                label = { Text(name) }, alwaysShowLabel = true,
                                colors = NavigationBarItemDefaults.colors(selectedTextColor = Ink, indicatorColor = Line, unselectedTextColor = Faint))
                        }
                    }
                }) { pad ->
                    androidx.compose.foundation.layout.Box(Modifier.padding(pad)) {
                        when (tabs[tab]) {
                            "home" -> HomeScreen(onPair = { pair() }, onStop = { stop() })
                            "around" -> DevicesScreen(onPick = { c ->
                                link?.send(if (c == null) "TARGET,AUTO" else "TARGET,${c.mac}")
                                if (c != null) tab = 2
                            })
                            "locate" -> LocateScreen(onSound = { link?.send("SOUND,${if (it) 1 else 0}") })
                            "heat" -> HeatScreen()
                            "debug" -> DebugScreen(onConnect = { pair() }, onSend = { link?.send(it) })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.action == android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED) { AppState.transport.value = "usb"; pair() }
    }

    private fun pair() {
        stop()
        // a board on the USB-C cable wins over Bluetooth: no pairing, and it powers the board
        if (AppState.transport.value == "ble" && UsbLink.available(this)) AppState.transport.value = "usb"
        if (AppState.transport.value != "ble") { startLink(); return }
        val need = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (need.all { checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }) startLink()
        else perms.launch(need)
    }

    private fun startLink() {
        AppState.clear()
        link = when (AppState.transport.value) {
            "bridge" -> BridgeLink(AppState.bridgeHost.value, this)
            "usb" -> UsbLink(this, this)
            else -> BleLink(this, this)
        }
        link?.connect()
    }

    private fun stop() { link?.disconnect(); link = null }

    override fun onState(s: LinkState) { AppState.link.value = s }

    override fun onLine(line: String) { AppState.onLine(line) }

    // Each frame: show it, run the detectors off the UI thread, answer the board with DET.
    override fun onFrame(frame: FloatArray) {
        AppState.frame.value = frame
        if (++frames >= 10) {
            val now = System.currentTimeMillis()
            AppState.fps.value = frames * 1000f / (now - fpsAt); frames = 0; fpsAt = now
        }
        if (!busy.compareAndSet(false, true)) return   // still on the previous frame: skip
        worker.execute {
            try {
                val d = thermal.process(System.currentTimeMillis(), frame, AppState.debug.value && AppState.runSpire.value)
                AppState.det.value = d
                link?.send(d.line())
            } catch (_: Exception) {
            } finally { busy.set(false) }
        }
    }

    override fun onDestroy() { stop(); worker.shutdown(); super.onDestroy() }
}

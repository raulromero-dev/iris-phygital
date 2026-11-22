package app.phygital

import kotlinx.coroutines.flow.MutableStateFlow

// What the board tells us (docs/PROTOCOL.md, "Phone link").
data class Cand(val mac: String, val radio: Char, val rssi: Int, val weight: Int, val age: Int, val name: String)
data class Loc(val mac: String, val wifi: Int?, val ble: Int?, val fused: Int?, val label: String)
data class Status(
    val page: Int, val sound: Boolean, val thermal: Boolean, val wifiAlert: Boolean, val tagAlert: Boolean,
    val devTotal: Int, val cands: Int, val mode: String, val mac: String, val name: String,
)
// heat: the one thermal verdict (0 nothing, 1 lead = one method holds a spot, 2 strong = two or more agree); r/a/s are its internals
data class Det(val r: Boolean, val a: Boolean, val s: Boolean?, val x: Int, val y: Int, val dc: Float, val at: Long, val heat: Int)
// INFO,phygital,<fw>,<thermal>,<mtu>: the companion's answer to HELLO
data class Info(val fw: String, val thermal: Boolean, val mtu: Int)

enum class LinkState { OFF, SEARCHING, CONNECTED }

object AppState {
    val link = MutableStateFlow(LinkState.OFF)
    val transport = MutableStateFlow("ble")           // "ble", "usb" or "bridge"
    val bridgeHost = MutableStateFlow("10.0.2.2:8766") // emulator -> laptop
    val debug = MutableStateFlow(false)
    val runSpire = MutableStateFlow(false)            // debug only: SPIRE has no license
    val cands = MutableStateFlow<List<Cand>>(emptyList())
    val loc = MutableStateFlow<Loc?>(null)
    val status = MutableStateFlow<Status?>(null)
    val frame = MutableStateFlow<FloatArray?>(null)
    val det = MutableStateFlow<Det?>(null)
    val lines = MutableStateFlow<List<String>>(emptyList())
    val info = MutableStateFlow("")
    val device = MutableStateFlow<Info?>(null)
    val fps = MutableStateFlow(0f)
    val lastLineAt = MutableStateFlow(0L)             // when the companion last said anything ("synced 2 s ago")
    val room = MutableStateFlow("This room")          // the user's name for where they are; goes into the log
    val sweepStep = MutableStateFlow(0)               // sweep guide position (manual: tap "next")

    private val pending = ArrayList<Cand>()
    private var lastBatch = 0L

    fun onLine(line: String) {
        lines.value = (lines.value + line).takeLast(60)
        lastLineAt.value = System.currentTimeMillis()
        val f = line.split(',')
        when (f[0]) {
            "DEV" -> if (f.size >= 7) {
                pending += Cand(f[1], f[2].firstOrNull() ?: '?', f[3].toIntOrNull() ?: -100,
                    f[4].toIntOrNull() ?: 0, f[5].toIntOrNull() ?: 0, f.drop(6).joinToString(","))
            }
            "STATUS" -> if (f.size >= 11) {
                // DEV lines come in a batch every 5 s, STATUS every 1 s: publish a batch
                // when one has arrived, and drop the list if the board stops sending them
                val now = System.currentTimeMillis()
                if (pending.isNotEmpty()) {
                    cands.value = pending.toList()
                    Walk.onDevBatch(pending)          // room map: coarse readings during a turn (Walk.kt)
                    KnownDevices.onBatch(pending)     // "My devices": keep lastSeen fresh (Known.kt)
                    Log.note(cands.value, room.value) // detection history (Log.kt)
                    pending.clear(); lastBatch = now
                }
                else if (now - lastBatch > 15000) cands.value = emptyList()
                status.value = Status(f[1].toInt(), f[2] == "1", f[3] == "1", f[4] == "1", f[5] == "1",
                    f[6].toInt(), f[7].toInt(), f[8], f[9], f.drop(10).joinToString(","))
            }
            "LOC" -> if (f.size >= 6) {
                val l = Loc(f[1], f[2].toIntOrNull(), f[3].toIntOrNull(), f[4].toIntOrNull(), f[5])
                loc.value = l
                // every LOC line, even one equal to the last (the StateFlow above drops repeats):
                // the room-map turn needs each reading with the phone's heading at that moment
                Walk.onLoc(System.currentTimeMillis(), l)
            }
            "INFO" -> { info.value = line; if (f.size >= 5) device.value = Info(f[2], f[3] == "1", f[4].toIntOrNull() ?: 0) }
        }
    }

    fun clear() {
        cands.value = emptyList(); loc.value = null; status.value = null; frame.value = null; det.value = null; device.value = null
        pending.clear()
    }
}

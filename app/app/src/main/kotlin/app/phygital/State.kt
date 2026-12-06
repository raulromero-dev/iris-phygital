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
// INFO,phygital,<fw>,<thermal>,<mtu>,<link>,<name>: the companion's answer to HELLO.
// link "paired" (code required) or "dev" (open); name = the board's own name (NAME
// command), may be empty. Both added 2026-11-22; older firmware sends neither.
data class Info(val fw: String, val thermal: Boolean, val mtu: Int, val link: String = "", val name: String = "")

// What the board accepts as a name (setBoardName() in Phygital.ino): printable ASCII,
// no commas, 24 characters. Curly quotes from phone keyboards become straight ones.
fun boardNameOf(v: String): String = v.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u201C', '"').replace('\u201D', '"')
    .filter { it in ' '..'~' && it != ',' }.trim().take(24)

// FEAT,<mac>,<ch>,<rssi>,<frames>,<bytes>,<nulls>,<big>,<dwells>,<windowMs>,<acks>,<bas> (2026-11-22):
// raw upload traffic of one busy transmitter in the board's last 5 s report window.
// Measurement only: the phone's place to compute traffic features (docs/FUSION.md,
// Task 2) instead of the board. Rates are per second of listening on that channel,
// because a hopping board hears any one channel only a fraction of the time.
data class Feat(val mac: String, val ch: Int, val rssi: Int, val frames: Int, val bytes: Int, val nulls: Int,
                val big: Int, val dwells: Int, val windowMs: Int,
                val acks: Int = 0, val bas: Int = 0) {   // receipts addressed to it (its uploads, even Wi-Fi 6 ones)
    val receipts get() = acks + bas
    val listenS get() = dwells * DWELL_S                      // seconds actually spent on ch
    fun perS(n: Int) = if (listenS > 0) n / listenS else 0f
    companion object { const val DWELL_S = 0.12f }           // DWELL_MS in Phygital.ino
}

// SOS,<source> (2026-12-05): the person asked for help on the board (the 911 pill on its touch
// screen, after the board's own Cancel / Call sheet). The board has no cellular radio, so the
// phone places the call or text (Sos in Discreet.kt). source = "touch" today; kept so a button
// press or another trigger can be told apart later.
data class SosAsk(val source: String, val at: Long)

/** The number the board's 911 pill reaches: the setting's own number if one is set, else the
 *  trusted contact's (Discreet). Only digits and +; "" when it has fewer than 3 digits, which the
 *  app shows as "no number set". Never a built-in emergency number: Aaron tests with an ordinary
 *  contact, and someone who wants 911 types it in (2026-12-05). */
fun sosNumberOf(own: String, contact: String): String =
    own.ifBlank { contact }.filter { it.isDigit() || it == '+' }.let { n -> if (n.count { it.isDigit() } >= 3) n else "" }

enum class LinkState { OFF, SEARCHING, CONNECTED }

object AppState {
    val link = MutableStateFlow(LinkState.OFF)
    val transport = MutableStateFlow("ble")           // "ble", "usb" or "bridge"
    val bridgeHost = MutableStateFlow("10.0.2.2:8766") // emulator -> laptop
    val debug = MutableStateFlow(false)
    val runSpire = MutableStateFlow(false)            // debug only: SPIRE has no license
    val cands = MutableStateFlow<List<Cand>>(emptyList())
    val feats = MutableStateFlow<List<Feat>>(emptyList())   // last FEAT batch (Debug only for now)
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
    val picking = MutableStateFlow(false)             // the companion picker is open (MainActivity.pair / switchCompanion)
    val sos = MutableStateFlow<SosAsk?>(null)         // the board asked for help; the countdown is up until call/text/cancel
    /** Set by MainActivity: a new SOS arrived (reply to the board, notify if the app is away). */
    var onSos: ((SosAsk) -> Unit)? = null

    private val pending = ArrayList<Cand>()
    private val pendingFeat = ArrayList<Feat>()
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
            "FEAT" -> if (f.size >= 10) runCatching {
                pendingFeat += Feat(f[1], f[2].toInt(), f[3].toInt(), f[4].toInt(), f[5].toInt(), f[6].toInt(), f[7].toInt(), f[8].toInt(), f[9].toInt(),
                    f.getOrNull(10)?.toIntOrNull() ?: 0, f.getOrNull(11)?.toIntOrNull() ?: 0)
            }
            "STATUS" -> if (f.size >= 11) {
                // FEAT lines come with the 5 s report, before this STATUS: publish them as one batch
                if (pendingFeat.isNotEmpty()) { feats.value = pendingFeat.toList(); pendingFeat.clear() }
                // DEV lines come in a batch every 5 s, STATUS every 1 s: publish a batch
                // when one has arrived, and drop the list if the board stops sending them
                val now = System.currentTimeMillis()
                if (pending.isNotEmpty()) {
                    cands.value = pending.toList()
                    Walk.onDevBatch(pending)          // room map: coarse readings during a turn (Walk.kt)
                    KnownDevices.onBatch(pending)     // "My devices": keep lastSeen fresh (Known.kt)
                    Log.note(cands.value, room.value) // detection history (Log.kt)
                    SweepRun.onBatch(pending)         // this sweep's devices (Sweep.kt, Draft 3)
                    pending.clear(); lastBatch = now
                }
                else if (now - lastBatch > 15000) cands.value = emptyList()
                status.value = Status(f[1].toInt(), f[2] == "1", f[3] == "1", f[4] == "1", f[5] == "1",
                    f[6].toInt(), f[7].toInt(), f[8], f[9], f.drop(10).joinToString(","))
                FollowCheck.onBatch()                 // follow check: stop + sightings + rule, once a second
                SweepRun.tick()                       // the sweep's progress (Draft 3)
            }
            "LOC" -> if (f.size >= 6) {
                val l = Loc(f[1], f[2].toIntOrNull(), f[3].toIntOrNull(), f[4].toIntOrNull(), f[5])
                loc.value = l
                // every LOC line, even one equal to the last (the StateFlow above drops repeats):
                // the room-map turn needs each reading with the phone's heading at that moment
                Walk.onLoc(System.currentTimeMillis(), l)
            }
            // follow check (Follow.kt, 2026-11-30 port of the iOS one): SEEN,<mac>,B,<kind>,<rssi>,<name>
            "SEEN" -> if (f.size >= 6) FollowCheck.onSeen(f[1], f[3], f[4].toIntOrNull() ?: -100, f.drop(5).joinToString(","))
            "PLACE" -> FollowCheck.onPlace(f.drop(1))
            "SWEEP" -> if (f.getOrNull(1) == "DONE") SweepRun.onBoardDone()   // sweep hand-over (Sweep.kt)
            "CONFIRM" -> ConfirmRun.onConfirm(f)                // "Confirm this camera" (Confirm.kt)
            "WATCH" -> ConfirmRun.onWatch(f)
            // SOS,<source>: one ask at a time. A repeat while the countdown is up is ignored, so a
            // second tap on the board can't restart (and so delay) a countdown already running.
            "SOS" -> if (sos.value == null) {
                val a = SosAsk(f.getOrElse(1) { "" }.ifEmpty { "?" }, System.currentTimeMillis())
                sos.value = a; onSos?.invoke(a)
            }
            "INFO" -> { info.value = line; if (f.size >= 5) device.value = Info(f[2], f[3] == "1", f[4].toIntOrNull() ?: 0,
                f.getOrElse(5) { "" }, f.drop(6).joinToString(",")) }
        }
    }

    fun clear() {
        cands.value = emptyList(); loc.value = null; status.value = null; frame.value = null; det.value = null; device.value = null
        pending.clear(); pendingFeat.clear(); feats.value = emptyList()
    }
}

package app.phygital

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

// A sweep (Draft 3, 2026-12-01; docs/design/draft3-2026-12-02/IMPLEMENTATION.md): the user taps the
// flower's Start, the companion listens for SWEEP_S seconds, the flower fills, then shows the result
// and the devices found in this room. Before Draft 3 the app showed whatever the board heard,
// continuously; "Always on" in Sweep settings keeps that behaviour (a rolling sweep that never ends).
// What counts as a lead is unchanged: the board's weights, the user's own devices (Known.kt) left
// out. Port: Sweep.swift.

object Prefs {
    // Sweep settings
    val alwaysOn = MutableStateFlow(false)        // Sweep mode: On demand (false) / Always on
    val thermal = MutableStateFlow(true)          // run the heat detector on the companion's frames
    val haptics = MutableStateFlow(true)          // the companion's vibration motors (HAPTIC,0|1)
    val quiet = MutableStateFlow(false)           // Quiet mode: no companion sound (SOUND,0), notifications vibrate only
    // Notifications
    val notify = MutableStateFlow(true)
    val notifySweep = MutableStateFlow(true)      // sweep finished
    val notifySeenAgain = MutableStateFlow(true)  // a device marked as a threat shows up again

    private var prefs: android.content.SharedPreferences? = null
    var send: (String) -> Unit = {}

    private val all get() = listOf("alwaysOn" to alwaysOn, "thermal" to thermal, "haptics" to haptics,
        "quiet" to quiet, "notify" to notify, "notifySweep" to notifySweep, "notifySeenAgain" to notifySeenAgain)

    fun init(c: Context) {
        prefs = c.getSharedPreferences("phygital", Context.MODE_PRIVATE)
        for ((k, f) in all) prefs?.let { if (it.contains("pref_$k")) f.value = it.getBoolean("pref_$k", f.value) }
    }

    fun set(f: MutableStateFlow<Boolean>, v: Boolean) {
        f.value = v
        all.firstOrNull { it.second === f }?.let { (k, _) -> prefs?.edit()?.putBoolean("pref_$k", v)?.apply() }
        if (f === haptics) send("HAPTIC,${if (v) 1 else 0}")
        if (f === quiet) send("SOUND,${if (v) 0 else 1}")
    }

    /** The companion's own settings, sent when it connects (it forgets nothing it saved, but a
     *  different phone may have changed them). */
    fun applyToBoard() { send("HAPTIC,${if (haptics.value) 1 else 0}"); if (quiet.value) send("SOUND,0") }
}

object SweepRun {
    const val SWEEP_S = 90                         // UNCALIBRATED: Block A heard idle cameras only in their first minute

    enum class Phase { IDLE, SCANNING, DONE }
    data class Toast(val text: String, val threat: Boolean, val entry: Entry?)
    data class Last(val at: Long, val found: List<Cand>)

    val phase = MutableStateFlow(Phase.IDLE)
    val progress = MutableStateFlow(0f)
    val found = MutableStateFlow<List<Cand>>(emptyList())     // this sweep: leads, highest weight first
    val doneAt = MutableStateFlow(0L)
    val last = MutableStateFlow<Last?>(null)                  // the previous finished sweep ("Your last sweep")
    val toast = MutableStateFlow<Toast?>(null)
    // Sweep hand-over (2026-12-05, Phygital.ino sweepUntil): the board's tracker scan crashes its
    // Bluetooth controller while a phone is linked, so for an on-demand sweep the app sends
    // SWEEP,<s>, the board drops the link, scans alone and comes back. `handoff` is true from the
    // request until the board is back (or gave up): MainActivity keeps showing "connected" and
    // Link.kt doesn't count the drop as a failed try, so the user only sees the sweep running.
    val handoff = MutableStateFlow(false)
    val lost = MutableStateFlow(false)                        // the board didn't come back after a sweep
    private const val BACK_S = 30                             // how long after the sweep to wait for it
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val timer = object : Runnable {                   // progress runs on its own: no STATUS lines while dropped
        override fun run() { if (phase.value == Phase.SCANNING && !Prefs.alwaysOn.value) { advance(); ui.postDelayed(this, 500) } }
    }
    private var startedAt = 0L
    private val dismissed = HashSet<String>()
    private val seen = HashMap<String, Long>()                // always-on: when each lead was last heard
    private val warned = HashSet<String>()
    private var ctx: Context? = null
    private const val CHANNEL = "sweep"
    private const val QUIET = "sweep-quiet"

    fun init(c: Context) {
        ctx = c.applicationContext
        c.getSystemService(NotificationManager::class.java)?.apply {
            createNotificationChannel(NotificationChannel(CHANNEL, "Sweeps", NotificationManager.IMPORTANCE_DEFAULT))
            // Quiet mode / Haptics only: a channel without sound (a channel's sound can't change per notification)
            createNotificationChannel(NotificationChannel(QUIET, "Sweeps, quiet", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null); enableVibration(true) })
        }
        last.value = c.getSharedPreferences("phygital", Context.MODE_PRIVATE).getString("lastSweep", null)?.let { t ->
            runCatching {
                val o = JSONObject(t); val a = o.getJSONArray("found")
                Last(o.getLong("at"), (0 until a.length()).map { i -> a.getJSONObject(i).let {
                    Cand(it.getString("mac"), it.getString("radio").first(), it.getInt("rssi"), it.getInt("weight"), 0, it.getString("name")) } })
            }.getOrNull()
        }
    }

    fun start() {
        startedAt = System.currentTimeMillis()
        found.value = emptyList(); dismissed.clear(); seen.clear(); progress.value = 0f
        phase.value = Phase.SCANNING
        Log.startSweep()                           // the Log's sessions are sweeps now (was: every connection)
        lost.value = false; boardDoneAt = 0
        if (!Prefs.alwaysOn.value) {
            handoff.value = true
            Prefs.send("SWEEP,$SWEEP_S")           // over USB or the bridge the board scans without dropping anything
            ui.removeCallbacks(timer); ui.post(timer)
        }
    }

    /** The link came back (MainActivity): the hand-over is over; the next DEV batch ends the sweep. */
    fun onLinkBack() { handoff.value = false }

    /** The link gave up for real (3 failed tries): end the hand-over and say so. */
    fun onLinkLost() { if (handoff.value) { handoff.value = false; lost.value = true; finish() } }

    /** The link dropped or the user left: a sweep in progress ends with what it heard. */
    fun stop() { if (phase.value == Phase.SCANNING && !handoff.value) finish() }

    /** Every DEV batch (5 s) from State.kt. */
    fun onBatch(cands: List<Cand>) {
        if (phase.value != Phase.SCANNING) return
        val now = System.currentTimeMillis()
        val leads = cands.filter { it.weight >= Log.SUSPECT && !KnownDevices.isKnown(it) && (it.mac + it.radio) !in dismissed }
        val byKey = LinkedHashMap<String, Cand>()
        for (c in found.value) byKey[c.mac + c.radio] = c
        for (c in leads) { byKey[c.mac + c.radio] = c; seen[c.mac + c.radio] = now; seenAgain(c) }
        // always on: a rolling list of what was heard in the last 2 minutes
        if (Prefs.alwaysOn.value) byKey.keys.removeAll { (seen[it] ?: 0) < now - 120_000 }
        found.value = byKey.values.sortedWith(compareByDescending<Cand> { it.weight }.thenByDescending { it.rssi })
        // the first batch after the board is back carries what it heard alone (trackers stay listed
        // 60 s on the board, TAG_TIMEOUT), so the sweep can end with it
        if (!handoff.value && !Prefs.alwaysOn.value && now - startedAt >= SWEEP_S * 1000L) finish()
    }

    /** Every STATUS line (1 s). */
    fun tick() {
        if (phase.value != Phase.SCANNING) return
        if (Prefs.alwaysOn.value) { progress.value = 1f; return }
        advance()
    }

    private fun advance() {
        val p = (System.currentTimeMillis() - startedAt) / (SWEEP_S * 1000f)
        progress.value = p.coerceIn(0f, 1f)
        if (p < 1f) return
        // done listening: wait for the board to come back with its results (onBatch ends it),
        // unless it never dropped (USB/bridge) or is BACK_S late
        // (a room with no leads sends no DEV batch: SWEEP,DONE plus one report window ends it then)
        val now = System.currentTimeMillis()
        if (!handoff.value && boardDoneAt > 0 && now - boardDoneAt >= 6000) finish()
        else if (p * SWEEP_S >= SWEEP_S + BACK_S) { if (handoff.value) onLinkLost() else finish() }
    }

    private var boardDoneAt = 0L
    /** SWEEP,DONE from the board (State.kt): it has finished scanning and is talking to us again. */
    fun onBoardDone() { if (phase.value == Phase.SCANNING) { boardDoneAt = System.currentTimeMillis(); handoff.value = false } }

    private fun finish() {
        if (phase.value != Phase.SCANNING) return
        ui.removeCallbacks(timer)
        phase.value = Phase.DONE; doneAt.value = System.currentTimeMillis(); progress.value = 1f
        val l = Last(doneAt.value, found.value)
        last.value = l
        val a = JSONArray(l.found.map { JSONObject().put("mac", it.mac).put("radio", it.radio.toString()).put("rssi", it.rssi)
            .put("weight", it.weight).put("name", it.name) })
        ctx?.getSharedPreferences("phygital", Context.MODE_PRIVATE)?.edit()?.putString("lastSweep", JSONObject().put("at", l.at).put("found", a).toString())?.apply()
        if (Prefs.notifySweep.value) notify("Sweep finished",
            if (l.found.isEmpty()) "Nothing to look at in this room." else "${l.found.size} device${if (l.found.size == 1) "" else "s"} to look at. Open Iris to see them.")
    }

    /** Swipe to dismiss: off this sweep's list, and on the Log as dismissed by the user. */
    fun dismiss(c: Cand) {
        dismissed += c.mac + c.radio
        found.value = found.value.filterNot { it.mac == c.mac && it.radio == c.radio }
        val e = Log.markFound(c.mac, c.radio, c.name, c.weight, c.rssi, AppState.room.value, "dismissed")
        toast.value = Toast("Dismissed signal · saved to your Log", false, e)
    }

    /** "Mark as threat" from Locate. */
    fun markThreat(c: Cand, rssi: Int) {
        val e = Log.markFound(c.mac, c.radio, c.name, c.weight, rssi, AppState.room.value, "threat")
        toast.value = Toast("Located threat · saved to your Log", true, e)
    }

    /** A device the user marked as a threat earlier is heard again (Notifications: Device seen again). */
    private fun seenAgain(c: Cand) {
        if (!Prefs.notifySeenAgain.value || !warned.add(c.mac)) return
        if (Log.entries.value.none { it.mac.equals(c.mac, true) && it.found == "threat" }) { warned.remove(c.mac); return }
        notify("A device you flagged is near you", "${c.name} · ${signalWord(c.rssi)}. Open Iris to find it.")
    }

    /** Worded as a lead; in discreet mode it reads like the decoy's weather. Quiet mode: no sound. */
    fun notify(title: String, body: String) {
        val c = ctx ?: return
        if (!Prefs.notify.value) return
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val discreet = Discreet.enabled.value
        val open = PendingIntent.getActivity(c, 2, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, if (Prefs.quiet.value) QUIET else CHANNEL).setSmallIcon(if (discreet) android.R.drawable.ic_menu_day else android.R.drawable.ic_dialog_info)
            // worded as the disguise picked in Display (2026-12-06)
            .setContentTitle(if (discreet) Discreet.disguise.value.quiet.first else title)
            .setContentText(if (discreet) Discreet.disguise.value.quiet.second else body)
            .setStyle(Notification.BigTextStyle().bigText(if (discreet) Discreet.disguise.value.quiet.second else body))
            .setContentIntent(open).setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java)?.notify((title + body).hashCode(), n)
    }
}

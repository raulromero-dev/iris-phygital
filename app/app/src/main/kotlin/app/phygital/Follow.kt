package app.phygital

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.flow.MutableStateFlow

// Follow check (docs/FUSION.md §5b, decisions 2026-11-22), Android port of Follow.swift
// (2026-11-30, same rules, numbers and wording): has an unknown tracker been with the user at
// several separate stops, for long enough, recently? The board hears trackers (SEEN lines, every
// 5 s) and nearby access points (PLACE); the phone adds where the user is (GPS, or the PLACE set
// indoors), remembers, and applies the rule.
//
// Two kinds, two thresholds (all within the window, gaps up to 60 s bridged):
//   "away": a tag that reports its owner is absent (AirTag, Find My item, SmartTag, Find Hub)
//           -> warning (vibration, notification, Find it)
//   "tag":  trackers without that signal (Tile, Chipolo, Pebblebee, UNKNOWN state)
//           -> quiet note only, stricter numbers
// Tags NEAR their owner never arrive (the board leaves them out), so a friend's or a bus
// passenger's tag doesn't count. Devices in "Mine" (Known.kt) are skipped.
// Places are stops: the user stayed within a radius for a dwell time. Riding a bus adds
// time with a device but only the stops where the user got on and off.
//
// Like the iPhone version it runs while the app is open (no foreground service yet): keep the
// screen on during a check.

data class FollowPreset(
    val name: String, val stopDwellS: Double, val stopRadiusM: Double, val windowS: Double,
    val awayTimeS: Double, val awayStops: Int,     // warning
    val tagTimeS: Double, val tagStops: Int,       // note
) {
    companion object {
        val NORMAL = FollowPreset("Normal", 180.0, 100.0, 3 * 3600.0, 30 * 60.0, 3, 60 * 60.0, 4)
        val DEMO = FollowPreset("Demo", 20.0, 15.0, 600.0, 120.0, 3, 120.0, 3)
    }
}

enum class FollowLevel { NONE, NOTE, WARNING }

data class FollowHit(val t: Double, val stop: Int?)

data class FollowTrack(
    val mac: String, val kind: String, val name: String, val rssi: Int, val hits: List<FollowHit>,
    // filled by evaluate()
    val timeWithS: Double = 0.0, val stops: Int = 0, val level: FollowLevel = FollowLevel.NONE,
)

private data class Stop(val loc: Location?, val set: Set<String>, val id: Int)
private data class Pending(val mac: String, val kind: String, val rssi: Int, val name: String)

object FollowCheck {
    private const val GAP_S = 60.0                  // sightings closer than this count as continuous
    private const val CHANNEL = "follow"

    val running = MutableStateFlow(false)
    val preset = MutableStateFlow(FollowPreset.NORMAL)
    val tracks = MutableStateFlow<List<FollowTrack>>(emptyList())   // warnings first, then most time with you
    val stopCount = MutableStateFlow(0)
    val atStop = MutableStateFlow<Int?>(null)       // current stop id, null while moving
    val locationDenied = MutableStateFlow(false)

    private var ctx: Context? = null
    private var lastFix: Location? = null
    private var anchor: Location? = null            // where the current dwell started
    private var anchorSet = emptySet<String>()      // PLACE set at that moment (indoors)
    private var anchorAt = 0.0
    private val stopsSeen = ArrayList<Stop>()
    private var place = emptySet<String>()          // latest PLACE set
    private val pending = ArrayList<Pending>()
    private val warned = HashSet<String>()          // notified already this check
    private var list = ArrayList<FollowTrack>()

    private val listener = LocationListener { lastFix = it }

    fun init(c: Context) {
        ctx = c.applicationContext
        val nm = c.getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(NotificationChannel(CHANNEL, "Follow check", NotificationManager.IMPORTANCE_HIGH))
    }

    /** The caller has asked for location (and on Android 13+ notifications) first; either may be refused. */
    @SuppressLint("MissingPermission")
    fun start(p: FollowPreset) {
        preset.value = p; running.value = true
        list = ArrayList(); tracks.value = emptyList(); stopCount.value = 0; atStop.value = null
        anchor = null; anchorSet = emptySet(); stopsSeen.clear(); warned.clear(); lastFix = null
        val c = ctx ?: return
        val granted = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        locationDenied.value = !granted
        if (!granted) return                         // indoors-style stops from the PLACE set only
        val lm = c.getSystemService(LocationManager::class.java) ?: return
        for (prov in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER))
            if (lm.isProviderEnabled(prov)) runCatching { lm.requestLocationUpdates(prov, 2000L, 0f, listener, Looper.getMainLooper()) }
    }

    fun stop() {
        running.value = false
        ctx?.getSystemService(LocationManager::class.java)?.removeUpdates(listener)
    }

    // ---- lines from the board (State.kt) ----
    fun onSeen(mac: String, kind: String, rssi: Int, name: String) { if (running.value) pending += Pending(mac, kind, rssi, name) }
    fun onPlace(bssids: List<String>) { place = bssids.toSet() }

    /** Once per board report (STATUS, every second): update the stop, log sightings, apply the rule. */
    fun onBatch() {
        if (!running.value) { pending.clear(); return }
        val now = System.currentTimeMillis() / 1000.0
        updateStop(now)
        for (s in pending) {
            if (KnownDevices.isKnown(Cand(s.mac, 'B', s.rssi, 0, 0, s.name))) continue
            val i = list.indexOfFirst { it.mac == s.mac }
            val hit = FollowHit(now, atStop.value)
            if (i >= 0) list[i] = list[i].copy(hits = list[i].hits + hit, rssi = s.rssi, name = s.name)
            else list += FollowTrack(s.mac, s.kind, s.name, s.rssi, listOf(hit))
        }
        pending.clear()
        evaluate(now)
    }

    // A stop starts once the user has stayed within stopRadiusM for stopDwellS: by GPS when the
    // fix is good (accuracy <= 50 m, under 30 s old), else by the board's PLACE set (Jaccard >= 0.3).
    private fun updateStop(now: Double) {
        val p = preset.value
        val fix = lastFix?.takeIf { it.hasAccuracy() && it.accuracy <= 50f && now - it.time / 1000.0 < 30 }
        val a = anchor
        val stayed = when {
            fix != null && a != null -> fix.distanceTo(a) <= p.stopRadiusM
            fix == null && place.isNotEmpty() && anchorSet.isNotEmpty() -> jaccard(place, anchorSet) >= 0.3
            else -> false
        }
        if (!stayed) {                                // moved (or first sample): new dwell candidate
            anchor = fix; anchorSet = place; anchorAt = now; atStop.value = null
            return
        }
        if (atStop.value != null || now - anchorAt < p.stopDwellS) return
        // a new stop, or back at one we already made
        val again = stopsSeen.firstOrNull { s ->
            val l = s.loc
            if (anchor != null && l != null) anchor!!.distanceTo(l) <= p.stopRadiusM
            else s.set.isNotEmpty() && jaccard(anchorSet, s.set) >= 0.3
        }
        if (again != null) atStop.value = again.id
        else {
            stopCount.value += 1; atStop.value = stopCount.value
            stopsSeen += Stop(anchor, anchorSet, stopCount.value)
        }
    }

    private fun evaluate(now: Double) {
        val p = preset.value
        val from = now - p.windowS
        list = ArrayList(list.mapNotNull { t ->
            val h = t.hits.filter { it.t >= from }
            if (h.isEmpty()) return@mapNotNull null
            var time = 0.0
            for (k in 1 until h.size) { val d = h[k].t - h[k - 1].t; if (d <= GAP_S) time += d }
            val stops = h.mapNotNull { it.stop }.toSet().size
            val away = t.kind == "away"
            val needT = if (away) p.awayTimeS else p.tagTimeS
            val needS = if (away) p.awayStops else p.tagStops
            val level = if (time >= needT && stops >= needS) (if (away) FollowLevel.WARNING else FollowLevel.NOTE) else FollowLevel.NONE
            t.copy(hits = h, timeWithS = time, stops = stops, level = level)
        })
        for (t in list) if (t.level == FollowLevel.WARNING && warned.add(t.mac)) warn(t)
        list.sortWith(compareByDescending<FollowTrack> { it.level.ordinal }.thenByDescending { it.timeWithS })
        tracks.value = list.toList()
    }

    // Worded as a lead, not a verdict (CLAUDE.md rules). Discreet mode: a weather alert instead.
    private fun warn(t: FollowTrack) {
        val c = ctx ?: return
        val v = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
                else c.getSystemService(Vibrator::class.java)
        v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 120, 80, 120), -1))
        if (Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val discreet = Discreet.enabled.value
        val title = if (discreet) "Weather alert" else "An unknown tracker may be following you"
        val body = if (discreet) "Conditions are changing near you. Open the app for details."
                   else "${t.name} has been with you at ${t.stops} places over ${(t.timeWithS / 60).toInt()} min. Open Iris to find it."
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title).setContentText(body).setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java)?.notify(("follow-" + t.mac).hashCode(), n)
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        val u = (a union b).size
        return if (u == 0) 0.0 else (a intersect b).size.toDouble() / u
    }
}

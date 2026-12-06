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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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
// The record (2026-12-01, Raul: "not just a demo, build the record"): the Normal check is now a
// running record on the phone, the FUSION.md §5b plan's sighting log. It
//   - saves stops, visits and each tracker's spans (FollowBook.kt) in files/follow/, 60 days (14 until 2026-12-06),
//   - continues where it left off when the app is reopened (stops keep their numbers, so coming back
//     to yesterday's café is the same stop), and resumes by itself if it was running,
//   - runs with the screen off: a foreground service (FollowService.kt) keeps the process, the
//     Bluetooth link and location alive while the app is in the background,
//   - also logs the experimental cellular receiver (Cellular.kt): each slice reading gets the stop
//     the user was at, and uploads heard at several stops read as "something with you is sending",
//   - exports everything as CSV. Nothing leaves the phone unless the user exports it.
// The rule and its numbers are unchanged; the record only adds history (days seen, totals). Demo
// stays in memory only, as before: it's for showing the idea, not for keeping.

private data class Stop(val id: Int, val at: Double, val loc: Location?, val set: Set<String>)
private data class Pending(val mac: String, val kind: String, val rssi: Int, val name: String)

data class FollowVisit(val stop: Int, val start: Double, val end: Double)
data class FollowStopInfo(val id: Int, val firstAt: Double, val lat: Double?, val lon: Double?, val aps: Int,
                          val visits: Int, val minutes: Int, val lastAt: Double)

object FollowCheck {
    private const val GAP_S = 60.0                  // sightings closer than this count as continuous
    private const val KEEP_S = 60 * 86400.0         // the record keeps 60 days (Aaron, 2026-12-06: was 14; the Log's 30 days and All need more)
    private const val CHANNEL = "follow"

    val running = MutableStateFlow(false)
    val preset = MutableStateFlow(FollowPreset.NORMAL)
    val tracks = MutableStateFlow<List<FollowTrack>>(emptyList())   // in the window: warnings first, then most time with you
    val history = MutableStateFlow<List<FollowTrack>>(emptyList())  // the whole record, most time first
    val stopCount = MutableStateFlow(0)             // stops in the rule's window
    val atStop = MutableStateFlow<Int?>(null)       // current stop id, null while moving
    val locationDenied = MutableStateFlow(false)
    val stopsInfo = MutableStateFlow<List<FollowStopInfo>>(emptyList())
    val since = MutableStateFlow(0.0)               // oldest thing in the record
    val cellEpisodes = MutableStateFlow<List<CellEpisode>>(emptyList())  // highlighted uploads in the record

    private var ctx: Context? = null
    private var dir: File? = null
    private var prefs: android.content.SharedPreferences? = null
    private var lastFix: Location? = null
    private var anchor: Location? = null            // where the current dwell started
    private var anchorSet = emptySet<String>()      // PLACE set at that moment (indoors)
    private var anchorAt = 0.0
    private val stopsSeen = ArrayList<Stop>()
    private var maxStopId = 0
    private val visits = ArrayList<FollowVisit>()
    private var visitStart = 0.0
    private var place = emptySet<String>()          // latest PLACE set
    private val pending = ArrayList<Pending>()
    private val warned = HashSet<String>()          // notified already this check
    private var book = FollowBook(GAP_S)
    private var lastSave = 0.0
    private val persist get() = preset.value == FollowPreset.NORMAL

    private val listener = LocationListener { lastFix = it }

    fun init(c: Context) {
        ctx = c.applicationContext
        dir = File(c.filesDir, "follow").apply { mkdirs() }
        prefs = c.getSharedPreferences("phygital", Context.MODE_PRIVATE)
        val nm = c.getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(NotificationChannel(CHANNEL, "Follow check", NotificationManager.IMPORTANCE_HIGH))
        loadRecord()                                 // History shows the record even before a check starts
    }

    /** True if a Normal check was running when the app was last closed: MainActivity restarts it. */
    fun shouldResume(): Boolean = prefs?.getBoolean("followRunning", false) == true

    /** The caller has asked for location (and on Android 13+ notifications) first; either may be refused. */
    @SuppressLint("MissingPermission")
    fun start(p: FollowPreset) {
        if (running.value) stop()
        preset.value = p; running.value = true
        tracks.value = emptyList(); atStop.value = null
        anchor = null; anchorSet = emptySet(); warned.clear(); lastFix = null; visitStart = 0.0
        if (persist) loadRecord() else { book = FollowBook(GAP_S); stopsSeen.clear(); maxStopId = 0; visits.clear() }
        prefs?.edit()?.putBoolean("followRunning", persist)?.apply()
        CellListener.detectorReset()                 // baselines from another place mean nothing here
        stopCount.value = 0
        val c = ctx ?: return
        FollowService.update(c)
        val granted = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        locationDenied.value = !granted
        if (!granted) return                         // indoors-style stops from the PLACE set only
        val lm = c.getSystemService(LocationManager::class.java) ?: return
        for (prov in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER))
            if (lm.isProviderEnabled(prov)) runCatching { lm.requestLocationUpdates(prov, 2000L, 0f, listener, Looper.getMainLooper()) }
    }

    fun stop() {
        if (!running.value) return
        val now = System.currentTimeMillis() / 1000.0
        closeVisit(now)
        save(now)
        running.value = false
        prefs?.edit()?.putBoolean("followRunning", false)?.apply()
        ctx?.getSystemService(LocationManager::class.java)?.removeUpdates(listener)
        ctx?.let { FollowService.update(it) }
        // a Demo lived in memory only: put the saved record back on History
        if (!persist) { preset.value = FollowPreset.NORMAL; loadRecord() }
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
            book.hit(s.mac, s.kind, s.name, s.rssi, now, atStop.value)?.let { closedSpan -> appendSpan(s.mac, s.kind, s.name, s.rssi, closedSpan) }
        }
        pending.clear()
        evaluate(now)
        if (now - lastSave >= 30) save(now)          // a crash or a swipe-away loses 30 s at most
    }

    /** A slice reading from the cellular receiver (Cellular.kt): stamped with where the user is. */
    fun stopNow(): Int? = if (running.value) atStop.value else null

    fun onCellReading(r: CellReading) {
        if (running.value && persist) append("cell.jsonl", JSONObject().put("t", r.t).put("mhz", r.mhz).put("caps", r.caps)
            .put("busy", r.busy).put("wide", r.wide).put("floor", r.floorDb.toDouble()).put("own", r.ownTxBytes)
            .apply { r.stop?.let { put("stop", it) } })
    }

    /** A finished upload episode that passed the "worth highlighting" rule. Kept with the record when one
     *  is running; shown for this session either way. */
    fun onCellEpisode(e: CellEpisode) {
        cellEpisodes.value = (cellEpisodes.value + e).sortedByDescending { it.start }
        if (running.value && persist) append("cellep.jsonl", JSONObject().put("mhz", e.mhz).put("s", e.start).put("e", e.end)
            .put("rounds", e.rounds).put("rise", e.peakRise.toDouble()).put("stops", JSONArray(e.stops.toList())))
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
            closeVisit(now)
            anchor = fix; anchorSet = place; anchorAt = now; atStop.value = null
            return
        }
        if (atStop.value != null || now - anchorAt < p.stopDwellS) return
        // a new stop, or back at one we already made (in the record: on any earlier day too)
        val again = stopsSeen.firstOrNull { s ->
            val l = s.loc
            if (anchor != null && l != null) anchor!!.distanceTo(l) <= p.stopRadiusM
            else s.set.isNotEmpty() && jaccard(anchorSet, s.set) >= 0.3
        }
        if (again != null) atStop.value = again.id
        else {
            maxStopId += 1
            val s = Stop(maxStopId, now, anchor, anchorSet)
            stopsSeen += s; atStop.value = s.id
            if (persist) append("stops.jsonl", JSONObject().put("id", s.id).put("at", now).put("set", JSONArray(s.set.toList()))
                .apply { s.loc?.let { put("lat", it.latitude).put("lon", it.longitude) } })
        }
        visitStart = anchorAt                         // the visit began when the user stopped moving
    }

    private fun closeVisit(now: Double) {
        val id = atStop.value ?: return
        if (visitStart <= 0) return
        val v = FollowVisit(id, visitStart, now)
        visits += v; visitStart = 0.0
        if (persist) append("visits.jsonl", JSONObject().put("stop", v.stop).put("s", v.start).put("e", v.end))
    }

    private fun evaluate(now: Double) {
        val p = preset.value
        val from = now - p.windowS
        val all = book.evaluate(now, p, ::dayOf)
        val list = all.filter { it.lastSeen >= from }
            .sortedWith(compareByDescending<FollowTrack> { it.level.ordinal }.thenByDescending { it.timeWithS })
        for (t in list) if (t.level == FollowLevel.WARNING && warned.add(t.mac)) warn(t)
        tracks.value = list
        history.value = all.sortedByDescending { it.totalS }
        // the stops the rule sees: visited inside the window, or the one the user is at now
        stopCount.value = (visits.filter { it.end >= from }.map { it.stop } + listOfNotNull(atStop.value)).toSet().size
    }

    // ---- the record on disk (files/follow/, JSON lines; Normal only) ----

    private fun dayOf(t: Double): Long {
        val c = Calendar.getInstance().apply { timeInMillis = (t * 1000).toLong() }
        return c.get(Calendar.YEAR) * 1000L + c.get(Calendar.DAY_OF_YEAR)
    }

    private fun append(file: String, o: JSONObject) { runCatching { dir?.let { File(it, file).appendText(o.toString() + "\n") } } }

    private fun appendSpan(mac: String, kind: String, name: String, rssi: Int, s: FollowSpan) {
        if (persist) append("spans.jsonl", spanJson(mac, kind, name, rssi, s))
    }

    private fun spanJson(mac: String, kind: String, name: String, rssi: Int, s: FollowSpan) = JSONObject()
        .put("mac", mac).put("kind", kind).put("name", name).put("rssi", rssi).put("s", s.start).put("e", s.end)
        .apply { s.stop?.let { put("stop", it) } }

    /** Saves the open spans and the current visit (rewritten each time; closed ones are appended as they close). */
    private fun save(now: Double) {
        lastSave = now
        if (!persist) return
        val arr = JSONArray()
        for ((mac, s) in book.openSpans()) { val e = book.entries[mac] ?: continue; arr.put(spanJson(mac, e.kind, e.name, e.rssi, s)) }
        val o = JSONObject().put("spans", arr)
        atStop.value?.let { if (visitStart > 0) o.put("visit", JSONObject().put("stop", it).put("s", visitStart).put("e", now)) }
        runCatching { dir?.let { File(it, "open.json").writeText(o.toString()) } }
        refreshHistory(now)
    }

    private fun lines(file: String): List<JSONObject> =
        dir?.let { File(it, file) }?.takeIf { it.exists() }?.readLines()?.mapNotNull { runCatching { JSONObject(it) }.getOrNull() } ?: emptyList()

    private fun spanOf(o: JSONObject) = FollowSpan(o.getDouble("s"), o.getDouble("e"), if (o.has("stop")) o.getInt("stop") else null)

    /** Reads the record and drops anything older than KEEP_S (60 days) (files are rewritten when they shrink). */
    private fun loadRecord() {
        val now = System.currentTimeMillis() / 1000.0
        val from = now - KEEP_S
        book = FollowBook(GAP_S); stopsSeen.clear(); visits.clear(); maxStopId = 0
        for (o in lines("stops.jsonl")) runCatching {
            val set = o.optJSONArray("set")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
            val loc = if (o.has("lat")) Location("record").apply { latitude = o.getDouble("lat"); longitude = o.getDouble("lon") } else null
            val id = o.getInt("id"); maxStopId = maxOf(maxStopId, id)
            stopsSeen += Stop(id, o.getDouble("at"), loc, set)
        }
        for (o in lines("visits.jsonl")) runCatching { visits += FollowVisit(o.getInt("stop"), o.getDouble("s"), o.getDouble("e")) }
        for (o in lines("spans.jsonl")) runCatching { book.load(o.getString("mac"), o.getString("kind"), o.optString("name"), o.optInt("rssi", -100), spanOf(o)) }
        dir?.let { File(it, "open.json") }?.takeIf { it.exists() }?.let { f ->
            runCatching {
                val o = JSONObject(f.readText())
                o.optJSONArray("spans")?.let { a -> for (i in 0 until a.length()) { val s = a.getJSONObject(i)
                    book.load(s.getString("mac"), s.getString("kind"), s.optString("name"), s.optInt("rssi", -100), spanOf(s)) } }
                // the visit that was open when the app closed is over: file it once, and drop it from open.json
                // so the next load (start() loads again) doesn't count it twice
                o.optJSONObject("visit")?.let { v ->
                    visits += FollowVisit(v.getInt("stop"), v.getDouble("s"), v.getDouble("e"))
                    append("visits.jsonl", JSONObject().put("stop", v.getInt("stop")).put("s", v.getDouble("s")).put("e", v.getDouble("e")))
                    o.remove("visit"); f.writeText(o.toString())
                }
            }
        }
        val eps = lines("cellep.jsonl").mapNotNull { o -> runCatching {
            val st = o.optJSONArray("stops")?.let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() } ?: emptySet()
            CellEpisode(o.getInt("mhz"), o.getDouble("s"), o.getDouble("e"), o.getInt("rounds"), o.getDouble("rise").toFloat(), st, true)
        }.getOrNull() }
        // KEEP_S: prune in memory, then rewrite the files that held older rows
        book.prune(from)
        visits.removeAll { it.end < from }
        val keptEps = eps.filter { it.end >= from }
        cellEpisodes.value = keptEps.sortedByDescending { it.start }
        if (lines("spans.jsonl").any { it.optDouble("e", now) < from }) rewriteSpans()
        if (lines("visits.jsonl").any { it.optDouble("e", now) < from })
            rewrite("visits.jsonl", visits.map { JSONObject().put("stop", it.stop).put("s", it.start).put("e", it.end) })
        if (keptEps.size != eps.size) rewrite("cellep.jsonl", lines("cellep.jsonl").filter { it.optDouble("e", now) >= from })
        if (lines("cell.jsonl").firstOrNull()?.optDouble("t", now)?.let { it < from } == true)
            rewrite("cell.jsonl", lines("cell.jsonl").filter { it.optDouble("t", now) >= from })
        // stops are kept while any visit or span still refers to them (so ids stay stable)
        refreshHistory(now)
    }

    private fun rewrite(file: String, rows: List<JSONObject>) {
        runCatching { dir?.let { File(it, file).writeText(rows.joinToString("") { r -> r.toString() + "\n" }) } }
    }

    private fun rewriteSpans() {
        val rows = ArrayList<JSONObject>()
        for ((mac, e) in book.entries) for (s in e.spans.dropLast(1)) rows += spanJson(mac, e.kind, e.name, e.rssi, s)
        rewrite("spans.jsonl", rows)                  // the last span of each lives in open.json
        save(System.currentTimeMillis() / 1000.0)
    }

    private fun refreshHistory(now: Double) {
        history.value = book.evaluate(now, preset.value, ::dayOf).sortedByDescending { it.totalS }
        val byStop = visits.groupBy { it.stop }
        stopsInfo.value = stopsSeen.map { s ->
            val v = byStop[s.id] ?: emptyList()
            FollowStopInfo(s.id, s.at, s.loc?.latitude, s.loc?.longitude, s.set.size, v.size,
                (v.sumOf { it.end - it.start } / 60).toInt(), v.maxOfOrNull { it.end } ?: s.at)
        }.sortedByDescending { it.lastAt }
        since.value = listOfNotNull(stopsSeen.minOfOrNull { it.at },
            book.entries.values.flatMap { it.spans }.minOfOrNull { it.start }).minOrNull() ?: 0.0
    }

    /** Deletes the whole record (History's "Clear record"). */
    fun clearRecord() {
        val wasRunning = running.value && persist
        if (wasRunning) stop()
        dir?.listFiles()?.forEach { it.delete() }
        book = FollowBook(GAP_S); stopsSeen.clear(); visits.clear(); maxStopId = 0
        tracks.value = emptyList(); history.value = emptyList(); stopsInfo.value = emptyList(); cellEpisodes.value = emptyList()
        since.value = 0.0; stopCount.value = 0
    }

    // Evidence export: three sections in one CSV (stops, trackers per span, cellular uploads), oldest first.
    fun csv(): String {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        fun ts(t: Double) = f.format(Date((t * 1000).toLong()))
        val sb = StringBuilder()
        sb.append("# stops\nstop,first_time,lat,lon,access_points,visits,minutes\n")
        for (s in stopsInfo.value.sortedBy { it.id })
            sb.append(s.id).append(',').append(ts(s.firstAt)).append(',').append(s.lat ?: "").append(',').append(s.lon ?: "").append(',')
                .append(s.aps).append(',').append(s.visits).append(',').append(s.minutes).append('\n')
        sb.append("\n# trackers (one row per span: seen continuously, at one stop or moving)\nstart,end,minutes,address,kind,name,last_rssi_dbm,stop\n")
        val rows = book.entries.flatMap { (mac, e) -> e.spans.map { Triple(mac, e, it) } }.sortedBy { it.third.start }
        for ((mac, e, s) in rows)
            sb.append(ts(s.start)).append(',').append(ts(s.end)).append(',').append("%.1f".format(Locale.US, (s.end - s.start) / 60)).append(',')
                .append(mac).append(',').append(e.kind).append(',').append(q(e.name)).append(',').append(e.rssi).append(',').append(s.stop ?: "moving").append('\n')
        sb.append("\n# cellular uploads (experimental receiver; highlighted episodes only)\nstart,end,mhz,band,block,carriers,rounds,peak_rise_points,stops\n")
        for (e in cellEpisodes.value.sortedBy { it.start }) {
            val b = CellBands.of(e.mhz)
            sb.append(ts(e.start)).append(',').append(ts(e.end)).append(',').append(e.mhz).append(',').append(q(b.band)).append(',')
                .append(b.block).append(',').append(q(b.carriers)).append(',').append(e.rounds).append(',')
                .append("%.0f".format(Locale.US, e.peakRise)).append(',').append(q(e.stops.sorted().joinToString(" "))).append('\n')
        }
        return sb.toString()
    }

    private fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

    // Worded as a lead, not a verdict (CLAUDE.md rules). Discreet mode: a weather alert instead.
    private fun warn(t: FollowTrack) {
        val c = ctx ?: return
        val v = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
                else c.getSystemService(Vibrator::class.java)
        v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 120, 80, 120), -1))
        if (Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val discreet = Discreet.enabled.value
        // worded as the disguise picked in Display (2026-12-06: Notes, Calculator or Weather)
        val title = if (discreet) Discreet.disguise.value.alert.first else "An unknown tracker may be following you"
        val body = if (discreet) Discreet.disguise.value.alert.second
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

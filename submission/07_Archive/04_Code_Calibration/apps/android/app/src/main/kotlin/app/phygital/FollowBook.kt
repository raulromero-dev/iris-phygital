package app.phygital

// The follow check's memory (2026-12-01), kept free of Android classes so it runs in JVM unit tests
// (app/src/test). Follow.kt feeds it sightings and saves what it holds.
//
// Before, every 5 s sighting was a "hit" kept in memory, and time with you was the sum of the gaps
// between consecutive hits of 60 s or less. A day of hits is far too much to keep on disk, so a
// tracker's sightings are now folded into spans: a span grows while sightings keep coming within 60 s
// at the same stop, and a new one starts when the gap is longer or the stop changes. A stop change
// within 60 s starts the new span where the old one ended, so no time is lost. Time with you is the
// sum of span lengths, stops are the distinct stop ids of its spans: the same numbers the hit list
// gave (tested in FollowBookTest), from a few rows per tracker per place.

data class FollowSpan(val start: Double, val end: Double, val stop: Int?)

enum class FollowLevel { NONE, NOTE, WARNING }

data class FollowPreset(
    val name: String, val stopDwellS: Double, val stopRadiusM: Double, val windowS: Double,
    val awayTimeS: Double, val awayStops: Int,     // warning
    val tagTimeS: Double, val tagStops: Int,       // note
) {
    companion object {
        // Numbers unchanged from Aaron's decisions (docs/FUSION.md §5b, 2026-11-22).
        val NORMAL = FollowPreset("Normal", 180.0, 100.0, 3 * 3600.0, 30 * 60.0, 3, 60 * 60.0, 4)
        val DEMO = FollowPreset("Demo", 20.0, 15.0, 600.0, 120.0, 3, 120.0, 3)
    }
}

data class FollowTrack(
    val mac: String, val kind: String, val name: String, val rssi: Int, val lastSeen: Double,
    // inside the preset's window: what the rule looks at
    val timeWithS: Double = 0.0, val stops: Int = 0, val level: FollowLevel = FollowLevel.NONE,
    // over the whole record (Normal only keeps one): shown in History, not part of the rule
    val totalS: Double = 0.0, val totalStops: Int = 0, val days: Int = 0,
    // the record's spans, oldest first (the Log's per-window views, 2026-12-06), as FollowTrack.swift
    val spans: List<FollowSpan> = emptyList(),
)

class FollowBook(private val gapS: Double = 60.0) {
    class Entry(var kind: String, var name: String, var rssi: Int, var lastSeen: Double, val spans: ArrayList<FollowSpan> = ArrayList())

    val entries = LinkedHashMap<String, Entry>()

    /** One sighting. Returns the span that this sighting closed, if any, so the caller can save it. */
    fun hit(mac: String, kind: String, name: String, rssi: Int, t: Double, stop: Int?): FollowSpan? {
        val e = entries.getOrPut(mac) { Entry(kind, name, rssi, t) }
        e.kind = kind; e.name = name; e.rssi = rssi; e.lastSeen = t
        val last = e.spans.lastOrNull()
        if (last == null) { e.spans += FollowSpan(t, t, stop); return null }
        val gap = t - last.end
        return when {
            gap <= gapS && last.stop == stop -> { e.spans[e.spans.size - 1] = last.copy(end = t); null }
            gap <= gapS -> { e.spans += FollowSpan(last.end, t, stop); last }   // contiguous: keep the time
            else -> { e.spans += FollowSpan(t, t, stop); last }
        }
    }

    /** Loads a saved span (closed or the last open one). Overlapping copies of the same span, which a
     *  crash between appending a closed span and rewriting the open ones can leave, merge by start. */
    fun load(mac: String, kind: String, name: String, rssi: Int, s: FollowSpan) {
        val e = entries.getOrPut(mac) { Entry(kind, name, rssi, s.end) }
        if (s.end >= e.lastSeen) { e.kind = kind; e.name = name; e.rssi = rssi; e.lastSeen = s.end }
        val i = e.spans.indexOfFirst { it.start == s.start }
        if (i >= 0) { if (s.end > e.spans[i].end) e.spans[i] = s } else e.spans += s
        e.spans.sortBy { it.start }
    }

    /** The open (latest) span of every tracker, for the periodic save. */
    fun openSpans(): List<Pair<String, FollowSpan>> = entries.mapNotNull { (m, e) -> e.spans.lastOrNull()?.let { m to it } }

    /** Drops everything that ended before `from` (the record keeps 60 days since 2026-12-06). */
    fun prune(from: Double) {
        val it = entries.entries.iterator()
        while (it.hasNext()) { val e = it.next().value; e.spans.removeAll { s -> s.end < from }; if (e.spans.isEmpty()) it.remove() }
    }

    /** Applies the rule in the window [now - windowS, now]. `day` maps a time to a calendar day id
     *  (local time zone, from the caller), so the record can say "seen on 3 days". */
    fun evaluate(now: Double, p: FollowPreset, day: (Double) -> Long = { (it / 86400).toLong() }): List<FollowTrack> {
        val from = now - p.windowS
        return entries.mapNotNull { (mac, e) ->
            if (e.spans.isEmpty()) return@mapNotNull null
            var time = 0.0; val stops = HashSet<Int>()
            var total = 0.0; val allStops = HashSet<Int>(); val days = HashSet<Long>()
            for (s in e.spans) {
                total += s.end - s.start; s.stop?.let { allStops += it }; days += day(s.start); days += day(s.end)
                if (s.end < from) continue
                time += s.end - maxOf(s.start, from); s.stop?.let { stops += it }
            }
            val away = e.kind == "away"
            val needT = if (away) p.awayTimeS else p.tagTimeS
            val needS = if (away) p.awayStops else p.tagStops
            val level = if (time >= needT && stops.size >= needS) (if (away) FollowLevel.WARNING else FollowLevel.NOTE) else FollowLevel.NONE
            FollowTrack(mac, e.kind, e.name, e.rssi, e.lastSeen, time, stops.size, level, total, allStops.size, days.size, e.spans.toList())
        }
    }
}

package app.phygital

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

// The span book must give the same time-with-you and stops as the hit list it replaced
// (Follow.kt before 2026-12-01: time = sum of gaps <= 60 s between consecutive hits, stops = distinct
// stop ids of hits in the window).
class FollowBookTest {
    private data class Hit(val t: Double, val stop: Int?)

    private fun oldRule(hits: List<Hit>, from: Double): Pair<Double, Int> {
        val h = hits.filter { it.t >= from }
        var time = 0.0
        for (k in 1 until h.size) { val d = h[k].t - h[k - 1].t; if (d <= 60.0) time += d }
        return time to h.mapNotNull { it.stop }.toSet().size
    }

    @Test fun spansMatchHitsOverRandomWalks() {
        val rnd = Random(42)
        repeat(200) {
            val hits = ArrayList<Hit>()
            var t = 1000.0; var stop: Int? = null
            repeat(400) {
                t += if (rnd.nextInt(20) == 0) rnd.nextDouble(61.0, 600.0) else 5.0   // mostly every 5 s, sometimes lost
                if (rnd.nextInt(30) == 0) stop = if (rnd.nextBoolean()) null else rnd.nextInt(1, 6)
                hits += Hit(t, stop)
            }
            val book = FollowBook()
            for (h in hits) book.hit("aa", "away", "AirTag", -60, h.t, h.stop)
            val p = FollowPreset.NORMAL.copy(windowS = 1e9)       // whole history: no window clipping
            val tr = book.evaluate(t, p).single()
            val (time, stops) = oldRule(hits, 0.0)
            assertEquals(time, tr.timeWithS, 1e-6)
            assertEquals(stops, tr.stops)
        }
    }

    @Test fun windowClipsWithinOneGap() {
        val book = FollowBook()
        for (i in 0..720) book.hit("aa", "away", "AirTag", -60, i * 5.0, if (i < 360) 1 else 2)   // 1 h, two stops
        val p = FollowPreset.NORMAL.copy(windowS = 1800.0)
        val tr = book.evaluate(3600.0, p).single()
        assertEquals(1800.0, tr.timeWithS, 5.0)
        assertEquals(1, tr.stops)                                  // only stop 2 in the last 30 min
        assertEquals(3600.0, tr.totalS, 1e-6)
        assertEquals(2, tr.totalStops)
    }

    @Test fun warningNeedsTimeAndStops() {
        val book = FollowBook()
        var t = 0.0
        for (stop in 1..3) repeat(150) { t += 5; book.hit("aa", "away", "AirTag", -60, t, stop) }   // 3 x 12.5 min
        assertEquals(FollowLevel.WARNING, book.evaluate(t, FollowPreset.NORMAL).single().level)
        val tile = FollowBook()
        t = 0.0
        for (stop in 1..3) repeat(150) { t += 5; tile.hit("bb", "tag", "Tile", -60, t, stop) }
        assertEquals(FollowLevel.NONE, tile.evaluate(t, FollowPreset.NORMAL).single().level)     // Tile needs 60 min + 4 stops
    }

    @Test fun reloadedSpansMergeAndCountDays() {
        val book = FollowBook()
        book.load("aa", "away", "AirTag", -60, FollowSpan(100.0, 200.0, 1))
        book.load("aa", "away", "AirTag", -60, FollowSpan(100.0, 260.0, 1))   // same span saved twice (crash), longer copy wins
        book.load("aa", "away", "AirTag", -60, FollowSpan(86400.0 + 100, 86400.0 + 400, 2))
        val tr = book.evaluate(86400.0 + 400, FollowPreset.NORMAL.copy(windowS = 1e9)).single()
        assertEquals(160.0 + 300.0, tr.totalS, 1e-6)
        assertEquals(2, tr.days)
        book.prune(1000.0)
        assertEquals(1, book.entries["aa"]!!.spans.size)
    }
}

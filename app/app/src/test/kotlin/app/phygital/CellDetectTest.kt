package app.phygital

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

// The "worth highlighting" rule (CellDetect.kt) on made-up scans shaped like the 2026-11-20 desk test:
// idle slices 20-35 % busy, a phone uploading raises 2-3 neighbouring n41 slices by 25-40 points.
class CellDetectTest {
    private val rnd = Random(1)

    /** One scan of all slices; `busyOf` gives each slice's busy share in %. */
    private fun round(d: CellDetector, t: Double, stop: Int? = null, own: Set<Int> = emptySet(), busyOf: (Int) -> Int): List<CellSliceStatus> {
        for (s in CellBands.SLICES) {
            val b = busyOf(s.mhz).coerceIn(0, 100)
            d.add(CellReading(t, s.mhz, 40, b * 40 / 100, 0, 30f + rnd.nextFloat(), if (s.mhz in own) 100_000 else 0, stop))
        }
        return d.endRound()
    }

    private fun idle(m: Int) = 22 + rnd.nextInt(12)

    @Test fun sustainedLocalUploadIsHighlighted() {
        val d = CellDetector()
        var t = 0.0
        repeat(4) { round(d, t, busyOf = ::idle); t += 75 }
        val up = setOf(2616, 2632, 2648)
        val r1 = round(d, t, busyOf = { if (it in up) 65 + rnd.nextInt(8) else idle(it) }); t += 75
        assertTrue(r1.filter { it.mhz in up }.all { it.state == CellState.BUSY && !it.highlighted })   // one round: not yet
        val r2 = round(d, t, busyOf = { if (it in up) 65 + rnd.nextInt(8) else idle(it) }); t += 75
        assertTrue(r2.filter { it.mhz in up }.all { it.highlighted })
        assertTrue(r2.filter { it.mhz !in up }.none { it.highlighted })
        assertEquals(3, d.open().count { it.highlighted })
        // it stops: two quiet rounds close the episodes
        repeat(2) { round(d, t, busyOf = ::idle); t += 75 }
        assertEquals(3, d.closed.count { it.highlighted })
    }

    @Test fun oneBusyRoundIsNoise() {
        val d = CellDetector()
        var t = 0.0
        repeat(4) { round(d, t, busyOf = ::idle); t += 75 }
        round(d, t, busyOf = { if (it == 2600) 80 else idle(it) }); t += 75
        repeat(3) { round(d, t, busyOf = ::idle); t += 75 }
        assertTrue(d.closed.none { it.highlighted })
        assertTrue(d.open().isEmpty())
    }

    @Test fun bandWideRiseIsLeakageNotUpload() {
        val d = CellDetector()
        var t = 0.0
        repeat(4) { round(d, t, busyOf = ::idle); t += 75 }
        // 2.4 GHz traffic leaking in: every n41 slice up 40 points for minutes
        repeat(4) { val r = round(d, t, busyOf = { if (it in 2504..2648) 70 else idle(it) }); t += 75
            assertFalse(r.any { it.highlighted }) }
    }

    @Test fun ownPhoneSlicesAreSkipped() {
        val d = CellDetector()
        var t = 0.0
        repeat(4) { round(d, t, busyOf = ::idle); t += 75 }
        repeat(3) { val r = round(d, t, own = setOf(2616), busyOf = { if (it == 2616) 90 else idle(it) }); t += 75
            assertEquals(CellState.OWN, r.first { it.mhz == 2616 }.state) }
        assertTrue(d.open().isEmpty())
    }

    @Test fun uploadAcrossStopsCountsThem() {
        val d = CellDetector()
        var t = 0.0
        repeat(4) { round(d, t, busyOf = ::idle); t += 75 }
        for (stop in listOf(1, 1, 2, 2, 3)) { round(d, t, stop = stop, busyOf = { if (it == 1906) 70 else idle(it) }); t += 75 }
        val e = d.open().single()
        assertEquals(setOf(1, 2, 3), e.stops)
        assertTrue(CellWords.kind(e.stops.size).startsWith("Kept sending at 3"))
    }

    // The real 2026-11-20 desk test (README "First guided result"): mean busy share per slice, phone in
    // airplane mode vs uploading next to the antenna. The team read the phone at 2616-2648 by hand.
    @Test fun replayOf20261120DeskTest() {
        val rows = mapOf(1858 to (52f to 56f), 1874 to (29f to 36f), 1890 to (33f to 44f), 1906 to (25f to 33f), 2426 to (93f to 92f),
            2504 to (46f to 51f), 2520 to (44f to 42f), 2536 to (25f to 20f), 2552 to (29f to 29f), 2568 to (19f to 20f),
            2584 to (39f to 54f), 2600 to (49f to 64f), 2616 to (30f to 70f), 2632 to (23f to 50f), 2648 to (35f to 60f))
        val d = CellDetector()
        var t = 0.0
        repeat(4) { round(d, t, busyOf = { (rows[it]!!.first + rnd.nextInt(-4, 5)).toInt() }); t += 75 }
        var last = emptyList<CellSliceStatus>()
        repeat(2) { last = round(d, t, busyOf = { (rows[it]!!.second + rnd.nextInt(-4, 5)).toInt() }); t += 75 }
        val hl = last.filter { it.highlighted }.map { it.mhz }.toSet()
        assertTrue("2616 and 2632 must be highlighted, got $hl", hl.containsAll(setOf(2616, 2632)))
        assertTrue("only the top of n41, got $hl", hl.all { it >= 2616 })
    }

    @Test fun bandTable() {
        assertEquals("T-Mobile (incl. Mint, Google Fi, Metro)", CellBands.of(2616).carriers)
        assertEquals("A/D", CellBands.pcsBlocks(1858 - 8, 1858 + 8))
        assertEquals("C/G", CellBands.pcsBlocks(1906 - 8, 1906 + 8))
        assertTrue(CellBands.of(1874).carriers.contains("AT&T"))
        assertEquals("AT&T", CellBands.of(1874, mapOf(1874 to "AT&T")).carriers)
    }
}

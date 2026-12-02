package app.phygital

// Cellular uplink activity from the experimental receiver (experiments/cellular_test, a second XIAO
// ESP32-S3 used as a crude SDR; GPL-3, so it stays a separate program: the app only reads its text
// lines over USB, see CellListener in Cellular.kt). Written 2026-12-01. No Android classes here, so
// it runs in JVM unit tests (app/src/test/.../CellDetectTest.kt).
//
// What the receiver can and can't say (experiments/cellular_test/README.md):
// - It hears only the uplink (phones and trackers transmitting), only in two US ranges: PCS 1850-1915
//   (LTE B2/B25, 5G n25) and the low part of 2.5 GHz n41 (2496-2650, T-Mobile). AT&T and Verizon's
//   700/850/1700 MHz uplinks and C-band are out of its reach.
// - No identity: it measures how often a 16 MHz slice is busy. Streaming video to a phone is downlink
//   and invisible; a phone or camera *sending* (video call, uploading a recording, a live stream) shows
//   as a localized rise in a few slices (2026-11-20: 30 % -> 70 % busy at 2616 MHz during an upload).
//
// So "worth highlighting" (Raul, 2026-12-01: real uploading, not noise) means all of:
//   1. a slice's busy share rises RISE_BUSY points over its own baseline (or cell-data load RISE_LOAD
//      points, or the noise floor FLOOR_RISE_DB), and
//   2. the rise is local: the quietest third of its band stays under half of that (2.4 GHz Wi-Fi
//      leaking through the unfiltered front end raises every slice at once; a real upload raises a
//      few, and on 2026-11-20 lifted its neighbours by ~15 points, so a band median was too strict), and
//   3. it lasts SUSTAIN_ROUNDS full scans (~2.5 min) in a row, and
//   4. the phone running the app wasn't sending itself during that slice's dwell (Android counts the
//      phone's own mobile bytes; that phone sits next to the antenna and would otherwise dominate).
// A single busy round is logged but never highlighted.
//
// ALL NUMBERS UNCALIBRATED. RISE_BUSY / RISE_LOAD / SUSTAIN_ROUNDS = 2 are the team's existing guided-
// test numbers (dash.py); the locality rule, FLOOR_RISE_DB, the baseline percentile and the own-phone
// limit are new proposals and need the team's OK (CLAUDE.md: ask before changing thresholds).

data class CellSlice(val mhz: Int, val group: String)   // group: "PCS", "n41" or "ref"

/** What is known about who uses a slice. Carrier per PCS block depends on the market, so it's "learned"
 *  from a test with a phone of known carrier (dash.py's guided test) rather than guessed. */
data class CellBand(val band: String, val block: String, val carriers: String, val sure: Boolean)

object CellBands {
    // Same slices as dash.py: B2/B25 1850-1915 in four 16 MHz steps, n41 2504-2648 in ten, 2426 as a
    // 2.4 GHz reference (Wi-Fi/Bluetooth leakage, not cellular).
    val SLICES: List<CellSlice> =
        listOf(1858, 1874, 1890, 1906).map { CellSlice(it, "PCS") } +
        (2504..2648 step 16).map { CellSlice(it, "n41") } +
        CellSlice(2426, "ref")

    // FCC PCS uplink blocks (47 CFR 24.229; G block added 2012). Which carrier holds each block
    // differs per market: we don't know Boston's, so the default says so.
    private val PCS_BLOCKS = listOf(1850 to "A", 1865 to "D", 1870 to "B", 1885 to "E", 1890 to "F", 1895 to "C", 1910 to "G")

    fun pcsBlocks(lo: Int, hi: Int): String {
        val out = ArrayList<String>()
        for ((i, b) in PCS_BLOCKS.withIndex()) {
            val start = b.first; val end = PCS_BLOCKS.getOrNull(i + 1)?.first ?: 1915
            if (start < hi && end > lo) out += b.second
        }
        return out.joinToString("/")
    }

    fun of(mhz: Int, learned: Map<Int, String> = emptyMap()): CellBand = when {
        mhz in 1842..1922 -> {
            val blocks = pcsBlocks(mhz - 8, mhz + 8)
            learned[mhz]?.let { CellBand("PCS 1900 (LTE B2/B25, 5G n25)", blocks, it, true) }
                ?: CellBand("PCS 1900 (LTE B2/B25, 5G n25)", blocks, "AT&T, T-Mobile or Verizon (block $blocks: depends on the area)", false)
        }
        mhz in 2496..2690 -> CellBand("2.5 GHz (5G n41 / LTE B41)", "", learned[mhz] ?: "T-Mobile (incl. Mint, Google Fi, Metro)", true)
        else -> CellBand("2.4 GHz reference", "", "Wi-Fi / Bluetooth leakage, not cellular", true)
    }
}

/** One slice measurement: the receiver's L line at the end of a short walk (`f <MHz>`, `w <s>`).
 *  ownTxBytes = what the measuring phone itself sent over mobile data during the dwell (-1 unknown). */
data class CellReading(val t: Double, val mhz: Int, val caps: Int, val busy: Int, val wide: Int, val floorDb: Float,
                       val ownTxBytes: Long = -1, val stop: Int? = null) {
    val busyPct get() = if (caps > 0) 100f * busy / caps else 0f
    val loadPct get() = if (caps > 0) 100f * wide / caps else 0f
}

enum class CellState { LEARNING, QUIET, BUSY, OWN, REF }

/** A slice's verdict for one round. */
data class CellSliceStatus(val mhz: Int, val state: CellState, val busyPct: Float, val baseBusy: Float, val rise: Float,
                           val floorRise: Float, val run: Int, val highlighted: Boolean)

/** A stretch of sustained upload on one slice. `stops` = the follow check's stops it was heard at. */
data class CellEpisode(val mhz: Int, val start: Double, val end: Double, val rounds: Int, val peakRise: Float,
                       val stops: Set<Int>, val highlighted: Boolean)

class CellDetector(
    val riseBusy: Float = 25f,          // points of busy share (dash.py RISE_BUSY)            UNCALIBRATED
    val riseLoad: Float = 15f,          // points of cell-data load (dash.py RISE_LOAD)        UNCALIBRATED
    val floorRiseDb: Float = 6f,        // dB of noise floor (FUSION.md §5c "falls by >= 6")    UNCALIBRATED, new
    val sustainRounds: Int = 2,         // full scans in a row (dash.py guided test: 2 rounds)  UNCALIBRATED
    val minBaseline: Int = 3,           // rounds before a slice is judged                       new
    val historyRounds: Int = 30,        // baseline memory (~36 min at 4 s dwells)               new
    val pinRounds: Int = 30,            // after this long busy, accept it as the new normal     new
    val ownTxLimit: Long = 16_000,      // own phone sent more than this in a dwell -> skip it   new
    val gapRounds: Int = 1,             // quiet rounds an episode survives (walking blips)     new
) {
    private class Hist(val busy: ArrayDeque<Float> = ArrayDeque(), val load: ArrayDeque<Float> = ArrayDeque(),
                       val floor: ArrayDeque<Float> = ArrayDeque(), var run: Int = 0, var quiet: Int = 0,
                       var ep: CellEpisode? = null)

    private val hist = HashMap<Int, Hist>()
    private val round = ArrayList<CellReading>()
    val closed = ArrayList<CellEpisode>()           // finished episodes (caller saves the highlighted ones)
    var last: List<CellSliceStatus> = emptyList(); private set

    fun add(r: CellReading) { round += r }

    /** Open episodes, for the live view. */
    fun open(): List<CellEpisode> = hist.values.mapNotNull { it.ep }

    private fun pct20(q: Collection<Float>): Float { val s = q.sorted(); return s[((s.size - 1) * 0.2f).toInt()] }

    /** Call after every full scan. Returns each slice's state; episodes that ended go to `closed`. */
    fun endRound(): List<CellSliceStatus> {
        data class Pre(val r: CellReading, val h: Hist, val rise: Float, val loadRise: Float, val floorRise: Float, val armed: Boolean, val own: Boolean)
        val pre = round.filter { it.caps > 0 }.map { r ->
            val h = hist.getOrPut(r.mhz) { Hist() }
            val armed = h.busy.size >= minBaseline
            val own = r.ownTxBytes > ownTxLimit
            Pre(r, h, if (armed) r.busyPct - pct20(h.busy) else 0f, if (armed) r.loadPct - pct20(h.load) else 0f,
                if (armed) r.floorDb - pct20(h.floor) else 0f, armed, own)
        }
        val group = CellBands.SLICES.associate { it.mhz to it.group }
        // rise of the quietest third of each band, from the slices that could be judged this round
        val med = pre.filter { it.armed && !it.own }.groupBy { group[it.r.mhz] ?: "ref" }.mapValues { (_, v) ->
            val s = v.map { it.rise }.sorted(); s[s.size / 3]
        }
        val out = ArrayList<CellSliceStatus>()
        for (p in pre) {
            val g = group[p.r.mhz] ?: "ref"
            val h = p.h
            val state: CellState
            var hot = false
            when {
                g == "ref" -> state = CellState.REF
                p.own -> state = CellState.OWN                 // don't judge, don't learn: the phone itself
                !p.armed -> state = CellState.LEARNING
                else -> {
                    val local = (med[g] ?: 0f) < riseBusy / 2
                    hot = local && (p.rise >= riseBusy || p.loadRise >= riseLoad || p.floorRise >= floorRiseDb)
                    state = if (hot) CellState.BUSY else CellState.QUIET
                }
            }
            if (state == CellState.OWN) {
                out += CellSliceStatus(p.r.mhz, state, p.r.busyPct, 0f, 0f, 0f, h.run, (h.ep?.rounds ?: 0) >= sustainRounds)
                continue
            }
            if (hot) {
                h.run++; h.quiet = 0
                val e = h.ep
                val stops = (e?.stops ?: emptySet()) + listOfNotNull(p.r.stop)
                h.ep = if (e == null) CellEpisode(p.r.mhz, p.r.t, p.r.t, 1, p.rise, stops, false)
                       else e.copy(end = p.r.t, rounds = e.rounds + 1, peakRise = maxOf(e.peakRise, p.rise), stops = stops)
                h.ep = h.ep!!.copy(highlighted = h.ep!!.rounds >= sustainRounds)
            } else {
                h.run = 0
                h.ep?.let { e -> if (++h.quiet > gapRounds) { closed += e; h.ep = null; h.quiet = 0 } }
            }
            // learn the baseline from rounds that weren't busy (or that have been busy so long they're the norm)
            if (state != CellState.BUSY || h.run > pinRounds) {
                h.busy.addLast(p.r.busyPct); h.load.addLast(p.r.loadPct); h.floor.addLast(p.r.floorDb)
                while (h.busy.size > historyRounds) { h.busy.removeFirst(); h.load.removeFirst(); h.floor.removeFirst() }
            }
            out += CellSliceStatus(p.r.mhz, state, p.r.busyPct, if (p.armed) p.r.busyPct - p.rise else 0f, p.rise, p.floorRise,
                h.run, (h.ep?.rounds ?: 0) >= sustainRounds)
        }
        round.clear()
        last = out
        return out
    }

    /** Ends every open episode (listener stopped). */
    fun flush() { for (h in hist.values) h.ep?.let { closed += it; h.ep = null } }

    /** Forget all baselines, e.g. after the listener was off for a while somewhere else. */
    fun reset() { hist.clear(); round.clear(); last = emptyList() }
}

/** Plain words for a highlighted episode: what kind of device could do this, as a lead. */
object CellWords {
    fun kind(stopsWithYou: Int): String =
        if (stopsWithYou >= 2) "Kept sending at $stopsWithYou of your stops: something with you (a phone or camera in a bag, or a companion's phone) is uploading."
        else "Sending a lot of data nearby: a phone on a video call or uploading video, or a camera streaming over cellular."

    fun minutes(e: CellEpisode): Int = ((e.end - e.start) / 60).toInt().coerceAtLeast(1)
}

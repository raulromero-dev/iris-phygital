package app.phygital

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import java.util.TimeZone

// ---------------------------------------------------------------- log (Draft 3, 2026-12-01)
// Frames 03-log-7d and 03b-log-entry-signal-bars (option E1 of three). Everything stays on the phone.
// Port: LogScreens.swift. Draft 4 (2026-12-06, frames f19–f22 in docs/design/draft4-2026-12-05/): each
// window has its own view: 24 h a time-of-day strip, 7 days the day dots, 30 days a tick per day and
// the usual times, All the top tracker's days per week and its stops. The follow record (Follow.kt,
// 60 days since 2026-12-06) feeds them, merged with the sweep finds as on the iPhone.

private val WINDOWS = listOf("24 h" to 1L, "7 days" to 7L, "30 days" to 30L, "All" to 0L)
private val TIME = SimpleDateFormat("h:mm a", Locale.US)
private val DAY = SimpleDateFormat("EEE, MMM d", Locale.US)

fun entryIcon(e: Entry): Ic = when (e.kind) {
    "wifi" -> if (DeviceGuide.of(Cand(e.mac, 'W', e.rssi, e.weight, 0, e.name))?.camera == true || e.weight >= 70) Ic.CAMERA else Ic.WIFI
    "ble" -> Ic.BT; "heat" -> Ic.THERMO; "glint", "photo" -> Ic.GLINT; "check" -> Ic.SHIELD; else -> Ic.DEVICE
}
fun entryRadio(e: Entry) = when (e.kind) { "wifi" -> "Wi-Fi"; "ble" -> "BLE"; "heat" -> "Thermal"; "glint" -> "IR glint"; "check" -> "Manual check"; else -> "Photo" }
fun foundWord(f: String?) = when (f) { "threat" -> "Marked as threat"; "dismissed" -> "Dismissed"; "found", "locate", "hand" -> "Found by you"; else -> null }
private fun mask(mac: String) = if (mac.length >= 17) mac.take(5) + ":••:" + mac.takeLast(5) else mac
private fun hm(s: Double): String { val m = (s / 60).toInt(); return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m" }

private fun nameOf(s: String) = s.ifBlank { "Unnamed device" }

/** Draft 4 (2026-12-06): the numbers behind the Log's per-window views (frames f19–f22), from the
 *  follow record's spans only. No Android classes, so LogStatsTest runs it on the JVM. Same rules as
 *  LogStats in LogScreens.swift. Each piece that summarises a habit or a trend is shown only when there
 *  is enough data for it to mean something; otherwise the view leaves it out rather than guess. */
object LogStats {
    fun clip(spans: List<FollowSpan>, from: Double, to: Double) =
        spans.filter { it.end >= from && it.start <= to }.map { FollowSpan(maxOf(it.start, from), minOf(it.end, to), it.stop) }

    private fun cal(t: Double, tz: TimeZone) = Calendar.getInstance(tz, Locale.US).apply { timeInMillis = (t * 1000).toLong() }
    private fun Calendar.secs() = timeInMillis / 1000.0
    fun startOfDay(t: Double, tz: TimeZone = TimeZone.getDefault()) =
        cal(t, tz).apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.secs()
    fun addDays(t: Double, n: Int, tz: TimeZone = TimeZone.getDefault()) = cal(t, tz).apply { add(Calendar.DAY_OF_YEAR, n) }.secs()

    /** Local midnights (seconds) of every day a span touches. */
    fun days(spans: List<FollowSpan>, tz: TimeZone = TimeZone.getDefault()): Set<Double> {
        val out = HashSet<Double>()
        for (s in spans) { var d = startOfDay(s.start, tz); while (d <= s.end) { out += d; d = addDays(d, 1, tz) } }
        return out
    }

    /** "Usually weekdays, 8–9 AM and 5–7 PM" (f21). Simple counting, no model:
     *  - at least 5 days seen, else nothing (two or three days are a coincidence, not a habit);
     *  - "weekdays" / "weekends" when 80 % or more of those days fall on them;
     *  - an hour counts as usual when the tracker was near in it on at least half of the days seen
     *    (and on 3 or more); consecutive usual hours merge into ranges. More than two ranges, or more
     *    than 8 hours in all, is no pattern, so the hours are left out. */
    fun usual(spans: List<FollowSpan>, tz: TimeZone = TimeZone.getDefault()): String? {
        val seen = days(spans, tz)
        if (seen.size < 5) return null
        val wk = seen.count { cal(it, tz).get(Calendar.DAY_OF_WEEK) !in setOf(Calendar.SATURDAY, Calendar.SUNDAY) }.toDouble() / seen.size
        val whenDays = if (wk >= 0.8) "weekdays" else if (wk <= 0.2) "weekends" else null
        val hourDays = List(24) { HashSet<Double>() }
        for (s in spans) {
            var t = s.start
            do {
                val c = cal(t, tz)
                hourDays[c.get(Calendar.HOUR_OF_DAY)] += startOfDay(t, tz)
                c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0); c.add(Calendar.HOUR_OF_DAY, 1)
                t = c.secs()
            } while (t < s.end)
        }
        val need = maxOf(3, (seen.size + 1) / 2)
        val ranges = ArrayList<IntArray>()
        for (h in 0 until 24) if (hourDays[h].size >= need) {
            val l = ranges.lastOrNull()
            if (l != null && l[1] == h) l[1] = h + 1 else ranges += intArrayOf(h, h + 1)
        }
        val width = ranges.sumOf { it[1] - it[0] }
        val hours = if (ranges.isEmpty() || ranges.size > 2 || width > 8) null else ranges.joinToString(" and ") { hourRange(it[0], it[1]) }
        val parts = listOfNotNull(whenDays, hours)
        return if (parts.isEmpty()) null else "Usually " + parts.joinToString(", ")
    }

    /** 8, 9 -> "8–9 AM"; 11, 13 -> "11 AM–1 PM". */
    fun hourRange(a: Int, b: Int): String {
        fun h12(h: Int) = if (h % 12 == 0) 12 else h % 12
        fun ap(h: Int) = if (h % 24 < 12) "AM" else "PM"
        return if (ap(a) == ap(b)) "${h12(a)}–${h12(b)} ${ap(a)}" else "${h12(a)} ${ap(a)}–${h12(b)} ${ap(b)}"
    }

    /** Days seen in each week (local calendar weeks), oldest first, from the week of the first sighting
     *  to this week; the last `n` of them (8 bars fit the card). */
    fun weeks(spans: List<FollowSpan>, now: Double, n: Int = 8, tz: TimeZone = TimeZone.getDefault(),
              firstDay: Int = Calendar.getInstance().firstDayOfWeek): List<Pair<Double, Int>> {
        val seen = days(spans, tz)
        val first = seen.minOrNull() ?: return emptyList()
        fun wk(t: Double): Double { var d = startOfDay(t, tz); while (cal(d, tz).get(Calendar.DAY_OF_WEEK) != firstDay) d = addDays(d, -1, tz); return d }
        val out = ArrayList<Pair<Double, Int>>()
        var w = wk(first); val last = wk(now)
        while (w <= last) { val next = addDays(w, 7, tz); out += w to seen.count { it >= w && it < next }; w = next }
        return out.takeLast(n)
    }

    /** "4× more often" (f22): the mean days per week of the later half of the full weeks against the
     *  earlier half. Callers pass full weeks only (not the first week, which the record or the 60-day
     *  limit cuts short, nor this week). Needs 4 full weeks and a nonzero earlier half, and only says
     *  something when it is at least double. Caveat: weeks when the follow check was off count as
     *  unseen, so the card keeps its "a lead, not proof" line. */
    fun moreOften(full: List<Int>): Int? {
        if (full.size < 4) return null
        val h = full.size / 2
        val early = full.take(h).sum().toDouble() / h
        val late = full.drop(h).sum().toDouble() / (full.size - h)
        if (early <= 0 || late / early < 2) return null
        return (late / early).toInt()
    }

    /** Days seen at each stop, most first (f22's "Home 7 · Car 5"; stops have numbers, not names). */
    fun stopDays(spans: List<FollowSpan>, tz: TimeZone = TimeZone.getDefault()): List<Pair<Int, Int>> =
        spans.filter { it.stop != null }.groupBy { it.stop!! }.map { (st, l) -> st to days(l, tz).size }
            .sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { it.first })

    /** How long between two times, in words: "5 days", "over 3 weeks", "almost 6 weeks". */
    fun duration(s: Double): String {
        val d = s / 86400
        if (d < 13.5) { val n = maxOf(1, Math.round(d).toInt()); return "$n day${if (n == 1) "" else "s"}" }
        val w = d / 7; val whole = w.toInt(); val frac = w - whole
        return if (frac >= 0.7) "almost ${whole + 1} weeks" else if (frac >= 0.3) "over $whole weeks" else "$whole weeks"
    }
}

/** A follow-record tracker inside the Log's window [from, to] (seconds): its spans clipped to it, as
 *  FollowInWindow in LogScreens.swift. `days` are the local midnights it touched. */
class FollowInWindow(val t: FollowTrack, all: List<FollowSpan>, from: Double, to: Double) {
    val spans = LogStats.clip(all, from, to)
    val timeS = spans.sumOf { it.end - it.start }
    val stops = spans.mapNotNull { it.stop }.toSet().size
    val days = LogStats.days(spans)
}

@Composable
fun LogScreen(onExport: () -> Unit, onEntry: (Entry) -> Unit) {
    val all by Log.entries.collectAsStateWithLifecycle()
    val history by FollowCheck.history.collectAsStateWithLifecycle()
    val known by KnownDevices.list.collectAsStateWithLifecycle()
    var win by remember { mutableStateOf(1) }
    var expanded by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val days = WINDOWS[win].second
    val since = if (days == 0L) 0L else now - days * 86_400_000L
    val entries = all.filter { it.at >= since }.sortedByDescending { it.at }
    // the follow record's trackers in this window (not the user's own devices)
    val follow = history.filter { t -> known.none { KnownDevices.key(it.mac, it.radio) == KnownDevices.key(t.mac, 'B') } }
        .map { FollowInWindow(it, it.spans, since / 1000.0, now / 1000.0) }
        .filter { it.timeS > 0 }
    val top = oftenPick(follow, win)

    Page {
        Header("Detection history", "Log")
        Segmented(WINDOWS.map { it.first }, win) { win = it }

        // Draft 4 (2026-12-06): each window has its own view (f19–f22). 24 h: when it was near through
        // the day; 7 days: a dot per day (as before); 30 days: a tick per day and the usual times;
        // All: the top tracker's whole record, week by week, and where.
        top?.let { OftenSeen(it, win) }
        val rows = seenRows(seenGroups(entries), follow)
        when (win) {
            0 -> if (rows.isNotEmpty()) NearToday(rows, now / 1000.0)
            1 -> if (rows.isNotEmpty()) SeenWithYou(rows)
            2 -> if (rows.isNotEmpty()) SeenMonth(rows)
            else -> top?.let { WeeksCard(it, now / 1000.0) }
        }

        if (entries.isEmpty()) GlassCard {
            Text(if (all.isEmpty()) "No sweeps yet" else "Nothing in this window", style = MaterialTheme.typography.titleMedium)
            Text("Anything flagged is listed here, on this phone only.", style = MaterialTheme.typography.bodySmall)
        } else GlassCard(fill = Dark, pad = 16) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // the frames' names for the windows ("Today", "This month", "Full record")
                Eyebrow("${listOf("Today", "This week", "This month", "Full record")[win]} (${entries.size}) · ${DAY.format(Date(entries.first().at))}", TextHi)
                Spacer(Modifier.weight(1f))
                if (entries.size > 5) Box(Modifier.size(30.dp).background(Color.White.copy(alpha = 0.15f), CircleShape).clickable { expanded = !expanded },
                    contentAlignment = Alignment.Center) { Ico(if (expanded) Ic.X else Ic.PLUS, TextHi, 14.dp) }
            }
            (if (expanded) entries else entries.take(5)).forEachIndexed { i, e ->
                if (i > 0) Divider()
                EntryRow(e) { onEntry(e) }
            }
        }
        ActionButton(if (win == 1) "Export weekly report" else "Export report", onExport, Modifier.fillMaxWidth(), Btn.DARK, Ic.DOWNLOAD, enabled = all.isNotEmpty())
    }
}

/** "Seen with you" (03-log-7d): the devices in this window, most notable first. */
private fun seenGroups(entries: List<Entry>) =
    entries.filter { it.mac.isNotBlank() }.groupBy { it.mac }.values.sortedByDescending { l -> l.maxOf { it.weight } * 1000 + l.size }

/** "Often seen with you": the follow record's tracker seen on the most days and at the most places in
 *  the window. Only when it is more than one day or one place: a single sighting is what Sweep already
 *  shows. In 24 h, days mean nothing, so it needs two places. */
private fun oftenPick(follow: List<FollowInWindow>, win: Int): FollowInWindow? =
    follow.filter { if (win == 0) it.stops >= 2 else it.days.size >= 2 || it.stops >= 2 }
        .maxWithOrNull(compareBy<FollowInWindow> { it.days.size * 100 + it.stops }.thenBy { it.timeS })

/** The top card. 24 h / 7 / 30 days: how many days and places (f19–f21), and in 30 days the usual
 *  times when there is a pattern (LogStats.usual). All (f22): since when, for how long, how many days
 *  and places. Worded as a lead (CLAUDE.md rules): "seen", "near you", never "followed". */
@Composable
private fun OftenSeen(f: FollowInWindow, win: Int) {
    fun s(n: Int, w: String) = "$n $w${if (n == 1) "" else "s"}"
    val places = if (f.stops == 0) "" else " in ${s(f.stops, "place")}"
    val first = f.spans.firstOrNull()?.start ?: 0.0; val last = f.spans.lastOrNull()?.end ?: 0.0
    val head = when (win) {
        0 -> "Seen$places today"
        1 -> "Seen ${f.days.size} of 7 days$places"
        2 -> "Seen ${f.days.size} of 30 days$places"
        else -> "Near you on and off for ${LogStats.duration(last - first)}"
    }
    val sub = if (win == 3) "${nameOf(f.t.name)} · ID ${mask(f.t.mac)} · ${s(f.days.size, "day")} · ${s(f.stops, "place")}"
        else "${nameOf(f.t.name)} · ID ${mask(f.t.mac)} · ${hm(f.timeS)} with you"
    GlassCard(fill = Dark, pad = 18) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(Accent, CircleShape), contentAlignment = Alignment.Center) { Ico(Ic.PIN, TextHi, 18.dp) }
            Spacer(Modifier.width(12.dp))
            Eyebrow(if (win == 3) "Seen with you since ${SimpleDateFormat("MMM d", Locale.US).format(Date((first * 1000).toLong()))}" else "Often seen with you", AccentText)
        }
        Spacer(Modifier.height(12.dp))
        Text(head, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(2.dp))
        Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 2)
        if (win == 2) LogStats.usual(f.spans)?.let { u ->
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ClockGlyph(TextHi, Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(u, color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("A lead, not proof: find it and look before you decide.", style = MaterialTheme.typography.bodySmall)
    }
}

/** f21's clock (Icons.kt has none; drawn here so the icon sheet stays as it is). */
@Composable
private fun ClockGlyph(color: Color, modifier: Modifier) = Canvas(modifier) {
    val s = size.minDimension; val c = center; val w = 1.6.dp.toPx()
    drawCircle(color, s * 0.42f, c, style = Stroke(w))
    drawLine(color, c, Offset(c.x, c.y - s * 0.26f), w, StrokeCap.Round)
    drawLine(color, c, Offset(c.x + s * 0.2f, c.y + s * 0.1f), w, StrokeCap.Round)
}

/** One "Seen with you" row: a sweep find, a follow-record tracker, or both (same address). It carries
 *  the times themselves (sweep finds as instants, follow spans clipped to the window) so each window
 *  can draw them its own way. */
class SeenItem(val id: String, val name: String, val icon: Ic, val hot: Boolean,
               val times: List<Double>, val spans: List<FollowSpan>, val nearby: String, val score: Int) {
    /** Near at any time in [a, b) (seconds)? */
    fun seen(a: Double, b: Double) = times.any { it >= a && it < b } || spans.any { it.end >= a && it.start < b }
}

/** The sweep finds and the follow record, merged by address; most notable first, five at most.
 *  (2026-12-06: Android now merges the follow record in like the iPhone; before, its rows were sweep
 *  finds only.) */
private fun seenRows(groups: List<List<Entry>>, follow: List<FollowInWindow>): List<SeenItem> {
    val byMac = follow.associateBy { it.t.mac.uppercase() }
    val items = groups.map { l ->
        val e = l.maxBy { it.weight }
        val f = byMac[e.mac.uppercase()]
        val rooms = l.map { it.room }.toSet().size
        SeenItem(e.mac.uppercase(), e.name, entryIcon(e), e.risk == Risk.HIGH || f?.t?.level == FollowLevel.WARNING,
            l.map { it.at / 1000.0 }, f?.spans.orEmpty(),
            f?.let { hm(it.timeS) } ?: if (rooms <= 1) "Fixed" else "$rooms rooms",
            l.maxOf { it.weight } * 1000 + l.size)
    }.toMutableList()
    val have = items.map { it.id }.toSet()
    for (f in follow) if (f.t.mac.uppercase() !in have) {
        // a tag away from its owner on several days or at several places is what "Often seen with you"
        // points at: it ranks and shows as high (the same test as that card); others as medium or low
        val often = f.t.kind == "away" && (f.days.size >= 2 || f.stops >= 2)
        val hot = f.t.level == FollowLevel.WARNING || often
        val w = if (hot) 95 else if (f.t.kind == "away") 80 else 50
        items += SeenItem(f.t.mac.uppercase(), f.t.name, Ic.BT, hot, emptyList(), f.spans, hm(f.timeS), w * 1000 + f.days.size * 10 + f.stops)
    }
    return items.sortedByDescending { it.score }.take(5)
}

@Composable
private fun SeenName(r: SeenItem) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(30.dp).background(if (r.hot) Accent else Color.White.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) { Ico(r.icon, TextHi, 16.dp) }
    Spacer(Modifier.width(10.dp))
    Text(nameOf(r.name), style = MaterialTheme.typography.titleMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Nearby(r: SeenItem) = Text(r.nearby, color = if (r.hot) AccentText else TextHi, fontSize = 17.sp, fontWeight = FontWeight.Medium,
    maxLines = 1, modifier = Modifier.width(92.dp).padding(start = 8.dp), textAlign = TextAlign.End)

/** 7 days (f19): a dot per day of the last week for each device, and how long it was nearby. The name
 *  has its own line, as on the iPhone (beside the dots two AirTags both read "AirTag…"). */
@Composable
private fun SeenWithYou(rows: List<SeenItem>) = GlassCard(fill = Dark, pad = 16) {
    Eyebrow("Seen with you", TextHi)
    Spacer(Modifier.height(12.dp))
    val today = LogStats.startOfDay(System.currentTimeMillis() / 1000.0)
    val dayStarts = (6 downTo 0).map { LogStats.addDays(today, -it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        dayStarts.forEachIndexed { i, d -> Text(SimpleDateFormat("EEEEE", Locale.US).format(Date((d * 1000).toLong())), modifier = Modifier.width(22.dp),
            color = if (i == 6) TextHi else TextLo, fontSize = 13.sp, fontWeight = if (i == 6) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center) }
        Text("Time nearby", style = MaterialTheme.typography.bodySmall, color = TextMid, maxLines = 1, modifier = Modifier.width(92.dp).padding(start = 8.dp), textAlign = TextAlign.End)
    }
    rows.forEach { r ->
        Divider()
        Column(Modifier.padding(vertical = 8.dp)) {
            SeenName(r)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                dayStarts.forEach { d ->
                    val seen = r.seen(d, LogStats.addDays(d, 1))
                    Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(if (seen) 14.dp else 4.dp).background(if (!seen) TextLo else if (r.hot) Accent else TextHi, CircleShape))
                    }
                }
                Nearby(r)
            }
        }
    }
}

/** A strip's marks as fractions of its width: a tick (one day) or a bar from a to b (a span; a sweep
 *  find is a = b and shows as a dot). */
private class Mark(val a: Double, val b: Double)

/** The strip cards (f20, f21): axis labels over a dotted line per device, marks where it was near,
 *  time nearby on the right. Labels sit at their fraction of the strip, kept inside its edges. */
@Composable
private fun StripCard(title: String, rows: List<SeenItem>, labels: List<Pair<Double, String>>, ticks: Boolean, marks: (SeenItem) -> List<Mark>) =
    GlassCard(fill = Dark, pad = 16) {
        Eyebrow(title, TextHi)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(end = 8.dp)) {
                labels.forEachIndexed { i, (f, text) ->
                    val lastOne = i == labels.size - 1
                    Text(text, color = if (lastOne) TextHi else TextLo, fontSize = 13.sp, maxLines = 1, softWrap = false,
                        fontWeight = if (lastOne) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.layout { m, c ->
                            val p = m.measure(Constraints())
                            val w = c.maxWidth
                            val cx = (f * w).toFloat().coerceIn(p.width / 2f, maxOf(p.width / 2f, w - p.width / 2f))
                            layout(w, p.height) { p.place((cx - p.width / 2f).toInt(), 0) }
                        })
                }
            }
            Text("Time nearby", style = MaterialTheme.typography.bodySmall, color = TextMid, maxLines = 1, modifier = Modifier.width(92.dp).padding(start = 8.dp), textAlign = TextAlign.End)
        }
        rows.forEach { r ->
            Divider()
            Column(Modifier.padding(vertical = 8.dp)) {
                SeenName(r)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Strip(marks(r), ticks, if (r.hot) Accent else TextHi, Modifier.weight(1f).height(20.dp).padding(end = 8.dp))
                    Nearby(r)
                }
            }
        }
    }

@Composable
private fun Strip(marks: List<Mark>, ticks: Boolean, color: Color, modifier: Modifier) = Canvas(modifier) {
    val w = size.width; val h = size.height
    drawLine(TextLo, Offset(0f, h / 2), Offset(w, h / 2), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx())))
    for (m in marks) {
        if (ticks) {
            val tw = 3.dp.toPx(); val th = 18.dp.toPx()
            drawRoundRect(color, Offset((m.a * w).toFloat() - tw / 2, h / 2 - th / 2), Size(tw, th), CornerRadius(tw / 2))
        } else {
            val len = maxOf(10.dp.toPx(), ((m.b - m.a) * w).toFloat()); val bh = 10.dp.toPx()
            val cx = ((m.a + m.b) / 2 * w).toFloat().coerceIn(len / 2, maxOf(len / 2, w - len / 2))
            drawRoundRect(color, Offset(cx - len / 2, h / 2 - bh / 2), Size(len, bh), CornerRadius(bh / 2))
        }
    }
}

/** 24 h (f20): when each device was near over the last 24 hours. Labels at the midnight and noon
 *  inside the window (the frame's "10 PM / 10 AM" are its mock clock), then "Now". */
@Composable
private fun NearToday(rows: List<SeenItem>, now: Double) {
    val from = now - 86400
    fun f(t: Double) = (t - from) / 86400
    val start = LogStats.startOfDay(from)
    val labels = listOf(start + 43200, start + 86400, start + 129600).filter { f(it) in 0.1..0.82 }
        .map { f(it) to SimpleDateFormat("h a", Locale.US).format(Date((it * 1000).toLong())) } + (1.0 to "Now")
    StripCard("Near you today", rows, labels, ticks = false) { r ->
        r.spans.map { Mark(f(it.start), f(it.end)) } + r.times.map { Mark(f(it), f(it)) }
    }
}

/** 30 days (f21): a tick for each day a device was near, day 1 on the left, today on the right. */
@Composable
private fun SeenMonth(rows: List<SeenItem>) {
    val today = LogStats.startOfDay(System.currentTimeMillis() / 1000.0)
    val dayStarts = (29 downTo 0).map { LogStats.addDays(today, -it) }
    fun x(i: Int) = (i + 0.5) / 30
    val labels = listOf(0, 14, 29).map { x(it) to SimpleDateFormat("MMM d", Locale.US).format(Date((dayStarts[it] * 1000).toLong())) }
    StripCard("Seen with you", rows, labels, ticks = true) { r ->
        dayStarts.indices.filter { i -> r.seen(dayStarts[i], if (i == 29) Double.MAX_VALUE else dayStarts[i + 1]) }.map { Mark(x(it), x(it)) }
    }
}

/** All (f22): days seen per week for the top tracker, a "× more often" pill when the trend is clear
 *  (LogStats.moreOften), and the stops it was seen at. */
@Composable
private fun WeeksCard(f: FollowInWindow, now: Double) {
    val weeks = LogStats.weeks(f.spans, now)
    val more = if (weeks.size >= 3) LogStats.moreOften(weeks.drop(1).dropLast(1).map { it.second }) else null
    val top = maxOf(weeks.maxOfOrNull { it.second } ?: 1, 1)
    val places = LogStats.stopDays(f.spans)
    GlassCard(fill = Dark, pad = 16) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Eyebrow("Days seen per week", TextHi)
            Spacer(Modifier.weight(1f))
            if (more != null) Text("$more× more often", color = AccentText, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.background(Accent.copy(alpha = 0.22f), RoundedCornerShape(999.dp)).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            weeks.forEachIndexed { i, (start, n) ->
                val current = i == weeks.size - 1
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$n", color = TextMid, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    val shape = RoundedCornerShape(6.dp)
                    Box(Modifier.fillMaxWidth().height(maxOf(6f, 84f * n / top).dp)
                        .background(if (current) Accent.copy(alpha = 0.18f) else if (n == 0) Color.White.copy(alpha = 0.12f) else Accent, shape)
                        .then(if (current) Modifier.drawBehind {
                            drawRoundRect(Accent, cornerRadius = CornerRadius(6.dp.toPx()),
                                style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
                        } else Modifier))
                    Spacer(Modifier.height(6.dp))
                    Text(if (current) "This wk" else SimpleDateFormat("MMM d", Locale.US).format(Date((start * 1000).toLong())),
                        color = TextMid, fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
            }
        }
        if (places.isNotEmpty()) {
            Spacer(Modifier.height(14.dp)); Divider(); Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(Color.White.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) { Ico(Ic.PIN, TextHi, 16.dp) }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Seen in ${places.size} place${if (places.size == 1) "" else "s"}", style = MaterialTheme.typography.titleMedium)
                    // stops are numbered, not named (Follow.kt); "Stop 2" is the same stop as in History
                    Text(places.take(4).joinToString(" · ") { "Stop ${it.first}: ${it.second}" } +
                        " day${if (places.size == 1 && places[0].second == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun EntryRow(e: Entry, onClick: () -> Unit) {
    val hot = e.risk == Risk.HIGH && e.found != "dismissed"
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(52.dp).background(if (hot) Accent else Color.White.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
            Ico(entryIcon(e), TextHi, 24.dp)
        }
        Column(Modifier.weight(1f)) {
            Text("${e.name} · ${entryRadio(e)}", style = MaterialTheme.typography.titleMedium, fontSize = 18.sp, maxLines = 1)
            Text(listOfNotNull(foundWord(e.found), e.room, TIME.format(Date(e.at))).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        }
        if (e.kind == "wifi" || e.kind == "ble") SignalBars(e.rssi)
    }
}

// ---------------------------------------------------------------- one entry (03b, option E1)
@Composable
fun EntryScreen(start: Entry, onBack: () -> Unit, onPhoto: (Entry) -> Unit, onShare: (Entry) -> Unit) {
    val all by Log.entries.collectAsStateWithLifecycle()
    val e = all.firstOrNull { it.id == start.id } ?: start              // live: notes and photos added here show at once
    val guide = if (e.mac.isNotBlank()) DeviceGuide.of(Cand(e.mac, if (e.kind == "wifi") 'W' else 'B', e.rssi, e.weight, 0, e.name)) else null
    val title = when {
        e.kind == "heat" -> "Warm spot"; e.kind == "glint" || e.kind == "photo" -> "Possible lens"; e.kind == "check" -> "Manual check"
        guide?.camera == true -> "Likely a camera"; e.kind == "ble" -> "Likely a tracker"; else -> "Unknown device"
    }
    var page by remember(e.id) { mutableStateOf(0) }
    var draft by remember { mutableStateOf("") }
    val files = photoFiles(e)

    Page(e.risk == Risk.HIGH && e.found != "dismissed") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).background(Solid, CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) { Ico(Ic.BACK_CHEV, TextHi, 22.dp, stroke = 2.2f) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Eyebrow("${DAY.format(Date(e.at))} · ${TIME.format(Date(e.at))}", HeadInkSoft)
                Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
            }
            Box(Modifier.size(52.dp).background(Solid, CircleShape).clickable { onShare(e) }, contentAlignment = Alignment.Center) { Ico(Ic.SHARE, TextHi, 22.dp) }
        }
        if (files.isNotEmpty()) {
            val f = files[page.coerceIn(0, files.size - 1)]
            val bmp = remember(f.path) { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap() }
            Box(Modifier.fillMaxWidth().aspectRatio(1.5f).clip(CardShape).background(Solid)) {
                if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Row(Modifier.padding(12.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(999.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Ico(Ic.CAMERA, TextHi, 14.dp); Spacer(Modifier.width(6.dp)); Text("Your photo · ${TIME.format(Date(f.lastModified()))}", color = TextHi, fontSize = 14.sp)
                }
                Text("${page + 1} / ${files.size}", color = TextHi, fontSize = 15.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(999.dp)).padding(horizontal = 12.dp, vertical = 5.dp))
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            files.forEachIndexed { i, f ->
                val b = remember(f.path) { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap() }
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).border(if (i == page) 2.dp else 0.dp, TextHi, RoundedCornerShape(12.dp)).clickable { page = i }) {
                    if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
            Box(Modifier.size(64.dp).border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp)).clickable { onPhoto(e) }, contentAlignment = Alignment.Center) {
                Ico(Ic.PLUS, TextHi, 20.dp)
            }
            Column(Modifier.padding(start = 6.dp)) {
                Text(if (files.isEmpty()) "No photos yet" else "${files.size} photo${if (files.size == 1) "" else "s"}", style = MaterialTheme.typography.titleMedium)
                Text("Stored only on this phone", style = MaterialTheme.typography.bodySmall)
            }
        }

        // what it is (the network/maker match, from DeviceGuide), and how close it was
        GlassCard(pad = 18) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.background(e.risk.bg, RoundedCornerShape(999.dp)).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(e.risk.fg, 7); Spacer(Modifier.width(6.dp)); Text(e.risk.label.uppercase(), color = e.risk.fg, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = TIGHT)
                }
                if (e.rssi != 0) { Spacer(Modifier.width(10.dp)); Text(signalWord(e.rssi), style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.weight(1f))
                if (e.rssi != 0) SignalBars(e.rssi)
            }
            Spacer(Modifier.height(10.dp))
            Text(guide?.let { "${it.kind} (${if (e.kind == "wifi") "network match" else "maker match"})" } ?: e.name, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(guide?.basis ?: when (e.kind) {
                "heat" -> "The device's thermal camera saw a small warm spot here."
                "glint", "photo" -> "A bright pinpoint that stayed put under the flash. Lenses reflect light straight back; so do some shiny things."
                "check" -> "You went through the manual check."
                else -> "${e.name} · ${e.mac}"
            }, style = MaterialTheme.typography.bodyMedium, color = TextMid)
            val sweeps = if (e.mac.isNotBlank()) Log.sweepsFor(e.mac).takeLast(3) else emptyList()
            if (sweeps.size >= 2) {
                Spacer(Modifier.height(14.dp)); Divider(); Spacer(Modifier.height(14.dp))
                Eyebrow("Signal over sweeps", TextHi)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val first = Log.sweepsFor(e.mac).size - sweeps.size
                    sweeps.forEachIndexed { i, s ->
                        val best = s.rssi == sweeps.maxOf { it.rssi } && i == sweeps.size - 1
                        Column(Modifier.weight(1f).background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp)).padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            SignalBars(s.rssi, if (best) Accent else TextHi, 24)
                            Spacer(Modifier.height(8.dp))
                            Text(when { s.rssi > -60 -> "Very close"; s.rssi > -75 -> "Close"; else -> "Weak" }, color = if (best) AccentText else TextHi, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text("Sweep ${first + i + 1} · ${TIME.format(Date(s.at))}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        GlassCard(fill = Dark, pad = 18) {
            Eyebrow("Details", TextHi)
            Spacer(Modifier.height(10.dp))
            Detail("Detected", "${DAY.format(Date(e.at))} · ${TIME.format(Date(e.at))}")
            Detail("Room", e.room)
            foundWord(e.found)?.let { Detail("Status", it) }
            if (e.mac.isNotBlank()) Detail("Address", e.mac)
        }
        GlassCard(fill = Dark, pad = 18) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Your notes", TextHi); Spacer(Modifier.weight(1f))
                Ico(Ic.LOCK, TextMid, 14.dp); Spacer(Modifier.width(6.dp)); Text("Only on this phone", style = MaterialTheme.typography.bodySmall)
            }
            e.notes.forEach { n ->
                Spacer(Modifier.height(12.dp))
                Column(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(16.dp)).padding(16.dp)) {
                    Text(n.text, color = TextHi, fontSize = 17.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("${DAY.format(Date(n.at))} · ${TIME.format(Date(n.at))}", style = MaterialTheme.typography.bodySmall, color = TextLo)
                }
            }
            Spacer(Modifier.height(12.dp))
            val save = { if (draft.isNotBlank()) { Log.update(e) { it.copy(notes = it.notes + Note(System.currentTimeMillis(), draft.trim())) }; draft = "" } }
            OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(), placeholder = { Text("Add a note…", color = TextLo) },
                shape = RoundedCornerShape(18.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextHi, unfocusedTextColor = TextHi, focusedBorderColor = Color.White.copy(alpha = 0.4f),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.15f), cursorColor = Accent),
                trailingIcon = {
                    Row {
                        if (draft.isNotBlank()) Box(Modifier.size(40.dp).clickable { save() }, contentAlignment = Alignment.Center) { Ico(Ic.CHECK, TextHi, 20.dp) }
                        Box(Modifier.size(40.dp).clickable { onPhoto(e) }, contentAlignment = Alignment.Center) { Ico(Ic.CAMERA, TextHi, 20.dp) }
                    }
                })
        }
        GlassCard(fill = Dark, pad = 14) {
            RowItem(Ic.SHIELD, "Include in evidence report", "Adds photos, notes, and signal data to your export", square = true) {
                Toggle(e.include, { v -> Log.update(e) { it.copy(include = v) } })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionButton(if (e.found == "found" || e.found == "threat") "Found" else "Mark as found", { Log.update(e) { it.copy(found = "found") } }, Modifier.weight(1f), Btn.LIGHT, Ic.CHECK)
            ActionButton(if (e.found == "dismissed") "Not a threat ✓" else "Not a threat", { Log.update(e) { it.copy(found = "dismissed") } }, Modifier.weight(1f), Btn.GHOST)
        }
    }
}

@Composable
private fun Detail(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(k, style = MaterialTheme.typography.bodyMedium, color = TextMid)
        Spacer(Modifier.weight(1f))
        Text(v, color = TextHi, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    }
}

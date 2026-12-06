package app.phygital

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

// The Log's per-window numbers (Draft 4, 2026-12-06, LogScreens.kt LogStats; LogScreens.swift has the
// same rules). UTC so the day and hour boundaries are fixed.
class LogStatsTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val mon = 1793577600.0          // Mon 2 Nov 2026 00:00 UTC
    private val h = 3600.0
    private val d = 86400.0

    @Test fun clipKeepsOnlyTheWindow() {
        val s = LogStats.clip(listOf(FollowSpan(0.0, 100.0, 1), FollowSpan(200.0, 300.0, null), FollowSpan(400.0, 500.0, 2)), 50.0, 250.0)
        assertEquals(listOf(FollowSpan(50.0, 100.0, 1), FollowSpan(200.0, 250.0, null)), s)
    }

    @Test fun aSpanOverMidnightTouchesBothDays() {
        assertEquals(setOf(mon, mon + d), LogStats.days(listOf(FollowSpan(mon + 23 * h, mon + d + h, null)), utc))
    }

    @Test fun usualNeedsFiveDays() {
        val four = (0 until 4).map { FollowSpan(mon + it * d + 8 * h, mon + it * d + 9 * h, 1) }
        assertNull(LogStats.usual(four, utc))
    }

    @Test fun usualWeekdayCommute() {
        // two working weeks: 8:10–8:50 and 17:00–18:50, Monday to Friday
        val days = (0 until 5).map { mon + it * d } + (7 until 12).map { mon + it * d }
        val spans = days.flatMap { listOf(FollowSpan(it + 8 * h + 600, it + 8 * h + 3000, 1), FollowSpan(it + 17 * h, it + 18 * h + 3000, 2)) }
        assertEquals("Usually weekdays, 8–9 AM and 5–7 PM", LogStats.usual(spans, utc))
    }

    @Test fun usualLeavesOutHoursWithNoPattern() {
        // every day of a week, a different hour each day: no hour reaches half the days
        val spans = (0 until 7).map { FollowSpan(mon + it * d + (8 + it * 2) * h, mon + it * d + (8 + it * 2) * h + 1200, null) }
        assertNull(LogStats.usual(spans, utc))
    }

    @Test fun hourRanges() {
        assertEquals("8–9 AM", LogStats.hourRange(8, 9))
        assertEquals("5–7 PM", LogStats.hourRange(17, 19))
        assertEquals("11 AM–1 PM", LogStats.hourRange(11, 13))
    }

    @Test fun weeksCountDaysPerWeek() {
        // week 1: Mon, Tue; week 2: nothing; week 3: Wed (and now is in week 3)
        val spans = listOf(FollowSpan(mon + h, mon + 2 * h, 1), FollowSpan(mon + d + h, mon + d + 2 * h, 1), FollowSpan(mon + 16 * d + h, mon + 16 * d + 2 * h, 2))
        val w = LogStats.weeks(spans, now = mon + 17 * d, tz = utc, firstDay = Calendar.MONDAY)
        assertEquals(listOf(mon to 2, mon + 7 * d to 0, mon + 14 * d to 1), w)
    }

    @Test fun moreOftenOnlyWithAClearRise() {
        assertEquals(2, LogStats.moreOften(listOf(1, 1, 2, 2)))
        assertEquals(2, LogStats.moreOften(listOf(1, 2, 2, 3, 3, 4)))
        assertNull(LogStats.moreOften(listOf(2, 2, 2)))          // too few weeks
        assertNull(LogStats.moreOften(listOf(0, 0, 1, 1)))       // nothing to compare against
        assertNull(LogStats.moreOften(listOf(2, 2, 3, 3)))       // under double
    }

    @Test fun stopDaysMostFirst() {
        val spans = listOf(FollowSpan(mon, mon + h, 2), FollowSpan(mon + d, mon + d + h, 2), FollowSpan(mon + 2 * d, mon + 2 * d + h, 1), FollowSpan(mon, mon + h, null))
        assertEquals(listOf(2 to 2, 1 to 1), LogStats.stopDays(spans, utc))
    }

    @Test fun durationInWords() {
        assertEquals("1 day", LogStats.duration(3 * h))
        assertEquals("5 days", LogStats.duration(5 * d))
        assertEquals("over 3 weeks", LogStats.duration(24 * d))
        assertEquals("almost 6 weeks", LogStats.duration(40 * d))
        assertEquals("2 weeks", LogStats.duration(14 * d))
    }
}

package com.suriya.wellness.data.usage

import com.suriya.wellness.data.usage.UsageEventTypes.ACTIVITY_PAUSED
import com.suriya.wellness.data.usage.UsageEventTypes.ACTIVITY_RESUMED
import com.suriya.wellness.data.usage.UsageEventTypes.ACTIVITY_STOPPED
import com.suriya.wellness.data.usage.UsageEventTypes.DEVICE_SHUTDOWN
import com.suriya.wellness.data.usage.UsageEventTypes.KEYGUARD_HIDDEN
import com.suriya.wellness.data.usage.UsageEventTypes.SCREEN_NON_INTERACTIVE
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class UsageCalculatorTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 12, 10)
    private val nextDay = day.plusDays(1)
    private val dayStart = at(day, 0, 0)
    private val dayEnd = at(nextDay, 0, 0)

    private fun at(date: LocalDate, h: Int, m: Int, s: Int = 0) =
        LocalDateTime.of(date, java.time.LocalTime.of(h, m, s)).atZone(zone).toInstant().toEpochMilli()

    private fun t(h: Int, m: Int, s: Int = 0) = at(day, h, m, s)
    private fun ev(pkg: String, type: Int, time: Long, cls: String = "$pkg.Main") = UsageEvent(pkg, cls, type, time)
    private fun min(n: Long) = n * 60_000

    private fun compute(events: List<UsageEvent>, from: Long = dayStart, to: Long = dayEnd, now: Long = to, excluded: Set<String> = emptySet()) =
        UsageCalculator.compute(events, from, to, now, zone, excluded)

    @Test
    fun `single resume-pause interval`() {
        val r = compute(listOf(ev("a", ACTIVITY_RESUMED, t(10, 0)), ev("a", ACTIVITY_PAUSED, t(10, 15))))
        val a = r.getValue(day).apps.getValue("a")
        assertEquals(min(15), a.foregroundMs)
        assertEquals(1, a.launches)
        assertEquals(t(10, 0), a.firstUsedAt)
        assertEquals(t(10, 15), a.lastUsedAt)
    }

    @Test
    fun `interval crossing midnight is split between the two days`() {
        val events = listOf(ev("a", ACTIVITY_RESUMED, t(23, 50)), ev("a", ACTIVITY_PAUSED, at(nextDay, 0, 20)))
        val r = compute(events, from = dayStart, to = at(nextDay.plusDays(1), 0, 0))
        assertEquals(min(10), r.getValue(day).apps.getValue("a").foregroundMs)
        assertEquals(min(20), r.getValue(nextDay).apps.getValue("a").foregroundMs)
        assertEquals(mapOf(0 to min(20)), r.getValue(nextDay).apps.getValue("a").hourlyMs)
        // The launch belongs to the day it happened on.
        assertEquals(1, r.getValue(day).apps.getValue("a").launches)
        assertEquals(0, r.getValue(nextDay).apps.getValue("a").launches)
    }

    @Test
    fun `app already open before the query start is clipped to it via the lookback`() {
        val events = listOf(ev("a", ACTIVITY_RESUMED, at(day.minusDays(1), 23, 30)), ev("a", ACTIVITY_PAUSED, t(0, 30)))
        val r = compute(events)
        assertEquals(min(30), r.getValue(day).apps.getValue("a").foregroundMs)
        assertEquals(1, r.size)
    }

    @Test
    fun `hourly buckets split at hour boundaries`() {
        val r = compute(listOf(ev("a", ACTIVITY_RESUMED, t(9, 50)), ev("a", ACTIVITY_PAUSED, t(11, 5))))
        assertEquals(mapOf(9 to min(10), 10 to min(60), 11 to min(5)), r.getValue(day).apps.getValue("a").hourlyMs)
    }

    @Test
    fun `screen off closes every open interval`() {
        val r = compute(
            listOf(
                ev("a", ACTIVITY_RESUMED, t(8, 0)),
                ev("x", SCREEN_NON_INTERACTIVE, t(8, 5), cls = ""),
                ev("a", ACTIVITY_PAUSED, t(9, 0)),
            ),
        )
        assertEquals(min(5), r.getValue(day).apps.getValue("a").foregroundMs)
    }

    @Test
    fun `device shutdown closes open intervals`() {
        val r = compute(listOf(ev("a", ACTIVITY_RESUMED, t(8, 0)), ev("android", DEVICE_SHUTDOWN, t(8, 7), cls = "")))
        assertEquals(min(7), r.getValue(day).apps.getValue("a").foregroundMs)
    }

    @Test
    fun `open interval of the foreground app counts up to now`() {
        val now = t(12, 30)
        val r = compute(listOf(ev("a", ACTIVITY_RESUMED, t(12, 0))), now = now)
        assertEquals(min(30), r.getValue(day).apps.getValue("a").foregroundMs)
    }

    @Test
    fun `open interval without pause is closed when another app takes the foreground`() {
        val now = t(13, 0)
        val r = compute(listOf(ev("a", ACTIVITY_RESUMED, t(12, 0)), ev("b", ACTIVITY_RESUMED, t(12, 10))), now = now)
        assertEquals(min(10), r.getValue(day).apps.getValue("a").foregroundMs)
        assertEquals(min(50), r.getValue(day).apps.getValue("b").foregroundMs)
    }

    @Test
    fun `activity change inside one app is one interval and one launch`() {
        val r = compute(
            listOf(
                ev("a", ACTIVITY_RESUMED, t(10, 0), cls = "a.Main"),
                ev("a", ACTIVITY_RESUMED, t(10, 5), cls = "a.Player"),
                ev("a", ACTIVITY_PAUSED, t(10, 5), cls = "a.Main"),
                ev("a", ACTIVITY_STOPPED, t(10, 6), cls = "a.Main"),
                ev("a", ACTIVITY_PAUSED, t(10, 20), cls = "a.Player"),
            ),
        )
        val a = r.getValue(day).apps.getValue("a")
        assertEquals(min(20), a.foregroundMs)
        assertEquals(1, a.launches)
    }

    @Test
    fun `leaving through the launcher and coming back is a second launch`() {
        val r = compute(
            listOf(
                ev("a", ACTIVITY_RESUMED, t(10, 0)), ev("a", ACTIVITY_PAUSED, t(10, 1)),
                ev("home", ACTIVITY_RESUMED, t(10, 1)), ev("home", ACTIVITY_PAUSED, t(10, 2)),
                ev("a", ACTIVITY_RESUMED, t(10, 2)), ev("a", ACTIVITY_PAUSED, t(10, 3)),
            ),
            excluded = setOf("home"),
        )
        val apps = r.getValue(day).apps
        assertEquals(2, apps.getValue("a").launches)
        assertEquals(min(2), apps.getValue("a").foregroundMs)
        assertFalse("home" in apps)
    }

    @Test
    fun `screen off and back on in the same app is not a new launch`() {
        val r = compute(
            listOf(
                ev("a", ACTIVITY_RESUMED, t(10, 0)),
                ev("x", SCREEN_NON_INTERACTIVE, t(10, 10), cls = ""),
                ev("a", ACTIVITY_PAUSED, t(10, 10)),
                ev("a", ACTIVITY_RESUMED, t(10, 30)),
                ev("a", ACTIVITY_PAUSED, t(10, 40)),
            ),
        )
        val a = r.getValue(day).apps.getValue("a")
        assertEquals(1, a.launches)
        assertEquals(min(20), a.foregroundMs)
    }

    @Test
    fun `unlocks are counted per day inside the range`() {
        val r = compute(
            listOf(
                ev("x", KEYGUARD_HIDDEN, at(day.minusDays(1), 23, 0), cls = ""),
                ev("x", KEYGUARD_HIDDEN, t(7, 0), cls = ""),
                ev("x", KEYGUARD_HIDDEN, t(12, 0), cls = ""),
            ),
        )
        assertEquals(2, r.getValue(day).unlocks)
    }

    @Test
    fun `days without use are present and empty`() {
        val r = compute(emptyList(), from = dayStart, to = at(nextDay.plusDays(1), 0, 0))
        assertEquals(listOf(day, nextDay), r.keys.toList())
        assertEquals(0L, r.getValue(nextDay).totalMs)
    }

    @Test
    fun `future part of today is not counted`() {
        val r = compute(listOf(ev("a", ACTIVITY_RESUMED, t(9, 0)), ev("a", ACTIVITY_PAUSED, t(9, 30))), now = t(9, 10))
        assertEquals(min(10), r.getValue(day).apps.getValue("a").foregroundMs)
    }

    @Test
    fun `excluded package launches and time are dropped`() {
        val r = compute(listOf(ev("me", ACTIVITY_RESUMED, t(9, 0)), ev("me", ACTIVITY_PAUSED, t(9, 30))), excluded = setOf("me"))
        assertNull(r.getValue(day).apps["me"])
    }
}

package com.suriya.wellness.engine

import com.suriya.wellness.core.Clock
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class WatchStopwatchTest {
    private class TestClock : Clock {
        var elapsed = 1_000L
        var wall = LocalDateTime.of(2026, 12, 16, 23, 50).toInstant(ZoneOffset.UTC).toEpochMilli()
        fun advance(ms: Long) { elapsed += ms; wall += ms }
        override fun nowMillis() = wall
        override fun elapsedRealtime() = elapsed
        override fun zone(): ZoneId = ZoneOffset.UTC
    }

    private val min = 60_000L
    private val clock = TestClock()
    private val watch = WatchStopwatch(clock)

    @Test
    fun `ticks only between start and stop`() {
        clock.advance(min)
        assertEquals(0L, watch.usedTodayMs())
        watch.start()
        assertTrue(watch.running)
        clock.advance(2 * min)
        watch.start() // A second feed opening doesn't restart or double it.
        clock.advance(min)
        watch.stop()
        clock.advance(min)
        assertFalse(watch.running)
        assertEquals(3 * min, watch.usedTodayMs())
        watch.start()
        clock.advance(min)
        assertEquals(4 * min, watch.usedTodayMs())
    }

    @Test
    fun `midnight starts a new day, also mid-feed`() {
        watch.load("2026-12-16", 5 * min)
        watch.start()
        clock.advance(9 * min)
        assertEquals(14 * min, watch.usedTodayMs())
        clock.advance(2 * min)
        assertEquals(0L, watch.usedTodayMs())
        clock.advance(min)
        assertEquals(1 * min, watch.usedTodayMs())
        assertEquals(LocalDate.of(2026, 12, 17), watch.today())
    }

    @Test
    fun `time stored for another day is not loaded`() {
        watch.load("2026-12-15", 5 * min)
        assertEquals(0L, watch.usedTodayMs())
    }

    @Test
    fun `changing the wall clock within the day does not change the time used`() {
        watch.start()
        clock.wall -= 60 * min
        clock.advance(min)
        assertEquals(min, watch.usedTodayMs())
    }
}

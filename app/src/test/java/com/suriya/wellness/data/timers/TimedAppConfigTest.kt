package com.suriya.wellness.data.timers

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class TimedAppConfigTest {
    private val monday10 = LocalDateTime.of(2026, 12, 14, 10, 0)

    @Test
    fun `active days use Monday as bit 0`() {
        assertTrue(TimedAppConfig("a", activeDaysMask = 0b000_0001).isActiveAt(monday10))
        assertFalse(TimedAppConfig("a", activeDaysMask = 0b100_0000).isActiveAt(monday10))
    }

    @Test
    fun `time windows include the start, exclude the end, and may wrap past midnight`() {
        val day = TimedAppConfig("a", windowStart = 10 * 60, windowEnd = 12 * 60)
        assertTrue(day.isActiveAt(monday10))
        assertFalse(day.isActiveAt(monday10.withHour(12)))
        val night = TimedAppConfig("a", windowStart = 22 * 60, windowEnd = 6 * 60)
        assertTrue(night.isActiveAt(monday10.withHour(23)))
        assertTrue(night.isActiveAt(monday10.withHour(5)))
        assertFalse(night.isActiveAt(monday10))
    }
}

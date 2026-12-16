package com.suriya.wellness.ui.format

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate

class FormatTest {
    @Test
    fun `durations split into whole hours and minutes, rounding down`() {
        assertEquals(HoursMinutes(2, 14), splitDuration((2 * 60 + 14) * 60_000L + 59_000))
        assertEquals(HoursMinutes(0, 0), splitDuration(59_999))
        assertEquals(HoursMinutes(0, 0), splitDuration(-5))
        assertEquals(HoursMinutes(25, 0), splitDuration(25 * 3_600_000L))
    }

    @Test
    fun `week start respects the setting`() {
        val sunday = LocalDate.of(2026, 12, 13)
        assertEquals(LocalDate.of(2026, 12, 7), weekStartOf(sunday, DayOfWeek.MONDAY))
        assertEquals(sunday, weekStartOf(sunday, DayOfWeek.SUNDAY))
        val monday = LocalDate.of(2026, 12, 7)
        assertEquals(monday, weekStartOf(monday, DayOfWeek.MONDAY))
    }
}

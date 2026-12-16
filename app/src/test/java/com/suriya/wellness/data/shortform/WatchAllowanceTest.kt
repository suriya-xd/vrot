package com.suriya.wellness.data.shortform

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate

class WatchAllowanceTest {
    private val today = LocalDate.of(2026, 12, 16)
    private val tomorrow = today.plusDays(1)

    @Test
    fun `off until set, and the first choice applies at once even under strict mode`() {
        assertEquals(0, WatchAllowance().limitMinOn(today))
        val set = WatchAllowance().edit(20, today, strict = true)
        assertEquals(20, set.limitMinOn(today))
        assertNull(set.pendingAfter(today))
    }

    @Test
    fun `strict mode delays more time but not less`() {
        val set = WatchAllowance(limitMin = 20)
        val more = set.edit(60, today, strict = true)
        assertEquals(20, more.limitMinOn(today))
        assertEquals(60 to tomorrow, more.pendingAfter(today))
        assertEquals(60, more.limitMinOn(tomorrow))
        assertNull(more.pendingAfter(tomorrow))

        assertEquals(5, more.edit(5, today, strict = true).limitMinOn(tomorrow)) // Also drops the queued raise.
        assertEquals(60, set.edit(60, today, strict = false).limitMinOn(today))
    }

    @Test
    fun `turning it off and on again cannot skip the wait`() {
        val again = WatchAllowance(limitMin = 20).edit(0, today, strict = true).edit(20, today, strict = true)
        assertEquals(0, again.limitMinOn(today))
        assertEquals(20, again.limitMinOn(tomorrow))
    }

    @Test
    fun `time used counts for its own day only`() {
        val w = WatchAllowance(limitMin = 10, usedDate = today.toString(), usedMs = 4 * 60_000)
        assertEquals(6 * 60_000L, w.remainingMsOn(today))
        assertEquals(10 * 60_000L, w.remainingMsOn(tomorrow))
        assertEquals(0L, w.copy(usedMs = 11 * 60_000).remainingMsOn(today))
    }
}

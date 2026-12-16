package com.suriya.wellness.data.timers

import com.suriya.wellness.data.db.TimerStateEntity
import com.suriya.wellness.data.model.TimerState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TimerStatusTest {
    private val config = TimedAppConfig("ig", sessionMin = 15, cooldownMin = 60, resetGapMin = 60)
    private val min = 60_000L
    private fun state(s: TimerState, remaining: Long = 0, until: Long? = null) =
        TimerStateEntity("ig", s, remaining, lastTransitionElapsed = 1_000, lastTransitionWall = 10_000_000, lockedUntilElapsed = until?.let { 1_000 + it }, lockedUntilWall = until?.let { 10_000_000 + it }, bootCount = 1)

    @Test
    fun `locked until its end, then nothing`() {
        val locked = state(TimerState.LOCKED, until = 60 * min)
        assertEquals(TimerStatus.Locked(10_000_000 + 60 * min), TimerStatus.of(locked, config, 10_000_000, 1_000 + 59 * min, 1))
        assertEquals(TimerStatus.None, TimerStatus.of(locked, config, 10_000_000, 1_000 + 60 * min, 1))
        // After a reboot, wall time decides.
        assertEquals(TimerStatus.None, TimerStatus.of(locked, config, 10_000_000 + 61 * min, 5, 2))
    }

    @Test
    fun `paused shows what is left until the reset gap passes`() {
        val paused = state(TimerState.PAUSED, remaining = 4 * min)
        assertEquals(TimerStatus.InSession(4 * min, running = false), TimerStatus.of(paused, config, 0, 1_000 + 59 * min, 1))
        assertEquals(TimerStatus.None, TimerStatus.of(paused, config, 0, 1_000 + 60 * min, 1))
    }

    @Test
    fun `running counts down`() {
        val running = state(TimerState.RUNNING, remaining = 4 * min)
        assertEquals(TimerStatus.InSession(3 * min, running = true), TimerStatus.of(running, config, 0, 1_000 + min, 1))
    }
}

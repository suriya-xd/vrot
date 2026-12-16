package com.suriya.wellness.engine

import com.suriya.wellness.core.Clock
import com.suriya.wellness.data.db.TimerStateEntity
import com.suriya.wellness.data.model.TimerState
import com.suriya.wellness.data.timers.TimedAppConfig
import com.suriya.wellness.engine.SessionTimerEngine.Effect
import com.suriya.wellness.engine.SessionTimerEngine.ExitKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class SessionTimerEngineTest {
    private val ig = "com.instagram.android"
    private val home = "launcher"
    private val sec = 1_000L
    private val min = 60_000L

    /** Wall and elapsed move together unless a test changes one. Starts on a Monday at 10:00 UTC. */
    private class TestClock : Clock {
        var elapsed = 5_000_000L
        var wall = LocalDateTime.of(2026, 12, 14, 10, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        fun advance(ms: Long) { elapsed += ms; wall += ms }
        override fun nowMillis() = wall
        override fun elapsedRealtime() = elapsed
        override fun zone(): ZoneId = ZoneOffset.UTC
    }

    private val clock = TestClock()
    private var boot = 1
    private val engine = SessionTimerEngine(clock) { boot }

    // The spec's acceptance setup: 1-min session, 5-min cooldown.
    private val config = TimedAppConfig(ig, sessionMin = 1, cooldownMin = 5, resetGapMin = 5, warnMin = 0)

    init {
        engine.setConfigs(listOf(config))
    }

    /** Ticks once a second for [ms], collecting effects. */
    private fun run(ms: Long): List<Effect> = buildList {
        var left = ms
        while (left > 0) {
            val step = minOf(sec, left)
            clock.advance(step)
            left -= step
            addAll(engine.tick())
        }
    }

    private fun stateOf() = engine.state(ig)?.state

    @Test
    fun `idle to running on open`() {
        val effects = engine.onForeground(ig)
        assertEquals(TimerState.RUNNING, stateOf())
        assertTrue(effects.contains(Effect.Running(ig, 1 * min, 1 * min)))
        assertTrue(engine.hasRunning)
    }

    @Test
    fun `untimed apps are ignored`() {
        assertEquals(emptyList<Effect>(), engine.onForeground("com.whatsapp"))
        assertNull(engine.state("com.whatsapp"))
    }

    @Test
    fun `acceptance - closes at 60 s of foreground time, locked for 5 min, then opens normally`() {
        engine.onForeground(ig)
        assertTrue(run(59 * sec).none { it is Effect.Exit })
        val atZero = run(1 * sec)
        val exit = atZero.filterIsInstance<Effect.Exit>().single()
        assertEquals(ExitKind.TIME_UP, exit.kind)
        assertEquals(clock.wall + 5 * min, exit.untilWall)
        assertTrue(atZero.any { it is Effect.ScheduleUnlock })
        assertTrue(atZero.contains(Effect.Running(null)))
        assertEquals(TimerState.LOCKED, stateOf())

        engine.onForeground(home)
        clock.advance(4 * min)
        assertEquals(ExitKind.LOCKED, engine.onForeground(ig).filterIsInstance<Effect.Exit>().single().kind)
        engine.onForeground(home)

        clock.advance(1 * min)
        engine.onForeground(ig)
        assertEquals(TimerState.RUNNING, stateOf())
    }

    @Test
    fun `acceptance - switching away for 30 s mid-session keeps the remaining time`() {
        engine.onForeground(ig)
        run(20 * sec)
        val paused = engine.onForeground(home)
        assertTrue(paused.contains(Effect.Running(null)))
        assertEquals(TimerState.PAUSED, stateOf())
        clock.advance(30 * sec)
        val resumed = engine.onForeground(ig)
        assertTrue(resumed.contains(Effect.Running(ig, 40 * sec, 1 * min)))
        assertTrue(run(39 * sec).none { it is Effect.Exit })
        assertTrue(run(1 * sec).any { it is Effect.Exit })
    }

    @Test
    fun `paused becomes idle after the reset gap, giving a full session`() {
        engine.onForeground(ig)
        run(50 * sec)
        engine.onForeground(home)
        clock.advance(5 * min)
        val effects = engine.onForeground(ig)
        assertTrue(effects.contains(Effect.Running(ig, 1 * min, 1 * min)))
    }

    @Test
    fun `screen off pauses like leaving`() {
        engine.onForeground(ig)
        run(10 * sec)
        engine.onForeground(null)
        assertEquals(TimerState.PAUSED, stateOf())
        assertFalse(engine.hasRunning)
    }

    @Test
    fun `a locked app is sent home on any of its events`() {
        engine.onForeground(ig)
        run(60 * sec)
        assertEquals(ExitKind.LOCKED, engine.onAppEvent(ig)?.kind)
        clock.advance(5 * min)
        assertNull(engine.onAppEvent(ig))
    }

    @Test
    fun `warning fires once at the threshold`() {
        engine.setConfigs(listOf(config.copy(sessionMin = 5, warnMin = 1)))
        engine.onForeground(ig)
        assertTrue(run(3 * min + 59 * sec).none { it is Effect.Warn })
        val warn = run(1 * sec).filterIsInstance<Effect.Warn>()
        assertEquals(listOf(Effect.Warn(ig, 1 * min)), warn)
        assertTrue(run(30 * sec).none { it is Effect.Warn })
    }

    @Test
    fun `no new session outside active days, one inside the time window`() {
        engine.setConfigs(listOf(config.copy(activeDaysMask = 0b100_0000))) // Sundays only; today is Monday.
        engine.onForeground(ig)
        assertFalse(engine.hasRunning)
        engine.onForeground(home)
        engine.setConfigs(listOf(config.copy(windowStart = 9 * 60, windowEnd = 11 * 60))) // 09:00–11:00, now 10:00.
        engine.onForeground(ig)
        assertEquals(TimerState.RUNNING, stateOf())
    }

    @Test
    fun `changing the wall clock cannot shorten a running session`() {
        engine.onForeground(ig)
        run(30 * sec)
        clock.wall += 60 * min // The owner moves the clock forward.
        assertTrue(run(29 * sec).none { it is Effect.Exit })
        assertTrue(run(1 * sec).any { it is Effect.Exit })
    }

    @Test
    fun `running timer is checkpointed every 30 s`() {
        engine.onForeground(ig)
        val persisted = run(31 * sec).filterIsInstance<Effect.Persist>()
        assertEquals(1, persisted.size)
        assertEquals(30 * sec, persisted.single().state.remainingMs)
    }

    @Test
    fun `disabling a timed app ends its session but not its lock`() {
        engine.onForeground(ig)
        run(10 * sec)
        val effects = engine.setConfigs(listOf(config.copy(enabled = false)))
        assertTrue(effects.contains(Effect.Running(null)))
        assertEquals(TimerState.IDLE, stateOf())

        engine.setConfigs(listOf(config))
        engine.onForeground(home)
        engine.onForeground(ig)
        run(60 * sec)
        engine.setConfigs(emptyList())
        assertEquals(TimerState.LOCKED, stateOf())
    }

    @Test
    fun `a shorter session applies to the running one`() {
        engine.setConfigs(listOf(config.copy(sessionMin = 10)))
        engine.onForeground(ig)
        run(1 * min)
        engine.setConfigs(listOf(config.copy(sessionMin = 5)))
        assertTrue(run(5 * min - sec).none { it is Effect.Exit })
        assertTrue(run(sec).any { it is Effect.Exit })
    }

    @Test
    fun `acceptance - rebooting during a lockout keeps the app locked`() {
        engine.onForeground(ig)
        run(60 * sec)
        val locked = engine.state(ig)!!

        // Reboot 2 minutes later: elapsed restarts, the boot count changes.
        boot = 2
        clock.elapsed = 10_000
        clock.wall += 2 * min
        val restarted = SessionTimerEngine(clock) { boot }
        restarted.setConfigs(listOf(config))
        val effects = restarted.load(listOf(locked))
        val unlock = effects.filterIsInstance<Effect.ScheduleUnlock>().single()
        assertEquals(10_000 + 3 * min, unlock.atElapsed)
        assertEquals(ExitKind.LOCKED, restarted.onForeground(ig).filterIsInstance<Effect.Exit>().single().kind)
    }

    @Test
    fun `winding the clock back after a reboot extends the lock by the difference`() {
        engine.onForeground(ig)
        run(60 * sec)
        val locked = engine.state(ig)!!
        val restored = TimerRestore.normalize(locked, config, nowElapsed = 1_000, nowWall = locked.lastTransitionWall - 60 * min, bootCount = 2)
        assertEquals(TimerState.LOCKED, restored.state)
        // Spec, literally: keep the lock until lockedUntilWall (already 65 min away on the wound-back
        // clock) and extend it by the 60 min difference.
        assertEquals(locked.lockedUntilWall!! + 60 * min, restored.lockedUntilWall)
        assertEquals(1_000 + 125 * min, restored.lockedUntilElapsed)
    }

    @Test
    fun `restore turns a stale running timer into paused`() {
        val running = TimerStateEntity(ig, TimerState.RUNNING, 40 * sec, clock.elapsed, clock.wall, null, null, 1)
        assertEquals(TimerState.PAUSED, TimerRestore.normalize(running, config, clock.elapsed + 5 * sec, clock.wall + 5 * sec, 1).state)
        // After a reboot, a pause longer than the reset gap is a fresh start.
        assertEquals(TimerState.IDLE, TimerRestore.normalize(running, config, 1_000, clock.wall + 6 * min, 2).state)
    }
}

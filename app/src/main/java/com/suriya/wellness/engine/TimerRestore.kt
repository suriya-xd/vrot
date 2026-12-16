package com.suriya.wellness.engine

import com.suriya.wellness.data.db.TimerStateEntity
import com.suriya.wellness.data.model.TimerState
import com.suriya.wellness.data.timers.TimedAppConfig

/**
 * Brings a stored timer up to date when the service (re)starts or the phone has rebooted
 * (spec F2: Timing and persistence).
 *
 * - Same boot: elapsed-realtime values are still valid. A timer stored as Running belonged to a
 *   service that died; the app in front is unknown, so it becomes Paused at its last checkpoint.
 * - After a reboot elapsed realtime restarted, so wall time is the fallback. A lock is kept until
 *   its wall-clock end; if the clock now reads earlier than when the lock was set, the lock is
 *   extended by that difference so winding the clock back can't shorten it.
 */
object TimerRestore {
    fun normalize(
        s: TimerStateEntity,
        config: TimedAppConfig?,
        nowElapsed: Long,
        nowWall: Long,
        bootCount: Int,
    ): TimerStateEntity {
        if (s.bootCount == bootCount) {
            return if (s.state == TimerState.RUNNING) s.copy(state = TimerState.PAUSED) else s
        }
        return when (s.state) {
            TimerState.LOCKED -> {
                val until = s.lockedUntilWall ?: return idle(s, nowElapsed, nowWall, bootCount)
                val lockedAt = s.lastTransitionWall
                val wound = (lockedAt - nowWall).coerceAtLeast(0)
                val untilWall = until + wound
                val left = untilWall - nowWall
                if (left <= 0) {
                    idle(s, nowElapsed, nowWall, bootCount)
                } else {
                    s.copy(
                        lockedUntilWall = untilWall,
                        lockedUntilElapsed = nowElapsed + left,
                        lastTransitionElapsed = nowElapsed,
                        // Re-anchor so a later reboot with the clock still back doesn't extend twice.
                        lastTransitionWall = minOf(lockedAt, nowWall),
                        bootCount = bootCount,
                    )
                }
            }
            TimerState.RUNNING, TimerState.PAUSED -> {
                val away = (nowWall - s.lastTransitionWall).coerceAtLeast(0)
                if (config == null || !config.enabled || away >= config.resetGapMs) {
                    idle(s, nowElapsed, nowWall, bootCount)
                } else {
                    s.copy(state = TimerState.PAUSED, lastTransitionElapsed = nowElapsed - away, bootCount = bootCount)
                }
            }
            TimerState.IDLE -> s.copy(bootCount = bootCount)
        }
    }

    fun idle(s: TimerStateEntity, nowElapsed: Long, nowWall: Long, bootCount: Int) = s.copy(
        state = TimerState.IDLE,
        remainingMs = 0,
        lastTransitionElapsed = nowElapsed,
        lastTransitionWall = nowWall,
        lockedUntilElapsed = null,
        lockedUntilWall = null,
        bootCount = bootCount,
    )
}

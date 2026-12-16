package com.suriya.wellness.data.timers

import com.suriya.wellness.data.db.TimerStateEntity
import com.suriya.wellness.data.model.TimerState

/** What the UI says about a timer right now, from its stored state. */
sealed interface TimerStatus {
    data object None : TimerStatus

    /** In a session: [remainingMs] left; [running] while the app is in front. */
    data class InSession(val remainingMs: Long, val running: Boolean) : TimerStatus

    data class Locked(val untilWall: Long) : TimerStatus

    companion object {
        /**
         * Same-boot elapsed values when possible, wall time otherwise. A pause past its reset gap
         * and a lock past its end both read as None, before the engine gets round to writing it.
         */
        fun of(state: TimerStateEntity?, config: TimedAppConfig?, nowWall: Long, nowElapsed: Long, bootCount: Int): TimerStatus {
            state ?: return None
            val sameBoot = state.bootCount == bootCount
            val sinceTransition = if (sameBoot) nowElapsed - state.lastTransitionElapsed else nowWall - state.lastTransitionWall
            return when (state.state) {
                TimerState.LOCKED -> {
                    val until = state.lockedUntilWall ?: return None
                    val over = if (sameBoot) nowElapsed >= (state.lockedUntilElapsed ?: 0) else nowWall >= until
                    if (over) None else Locked(until)
                }
                TimerState.RUNNING -> InSession((state.remainingMs - sinceTransition).coerceAtLeast(0), running = true)
                TimerState.PAUSED -> {
                    val gap = config?.resetGapMs ?: 0
                    if (config == null || !config.enabled || sinceTransition >= gap) None else InSession(state.remainingMs, running = false)
                }
                TimerState.IDLE -> None
            }
        }
    }
}

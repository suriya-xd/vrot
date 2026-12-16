package com.suriya.wellness.data.shortform

import com.suriya.wellness.core.Clock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Active "pause for 5 minutes" windows per surface. Kept in memory on purpose: if the process
 * dies, the pause ends early, which errs on the strict side.
 */
@Singleton
class BypassStore @Inject constructor(private val clock: Clock) {
    private val pausedUntil = ConcurrentHashMap<String, Long>()

    fun pause(ruleId: String, durationMs: Long = PAUSE_MS) {
        pausedUntil[ruleId] = clock.elapsedRealtime() + durationMs
    }

    fun isPaused(ruleId: String): Boolean = remainingMs(ruleId) > 0

    fun remainingMs(ruleId: String): Long =
        ((pausedUntil[ruleId] ?: return 0) - clock.elapsedRealtime()).coerceAtLeast(0)

    companion object {
        const val PAUSE_MS = 5 * 60_000L
    }
}

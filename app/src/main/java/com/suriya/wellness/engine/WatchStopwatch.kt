package com.suriya.wellness.engine

import com.suriya.wellness.core.Clock
import java.time.Instant
import java.time.LocalDate

/**
 * Time spent in blocked short-form feeds today. Runs only while one is on screen; measured in
 * elapsed realtime, so changing the clock within a day doesn't change it. A new day starts at 0.
 */
class WatchStopwatch(private val clock: Clock) {
    private var day: LocalDate? = null
    private var usedMs = 0L
    private var since: Long? = null

    val running: Boolean get() = since != null

    fun today(): LocalDate = Instant.ofEpochMilli(clock.nowMillis()).atZone(clock.zone()).toLocalDate()

    /** Restores what was stored, if it is from today. */
    fun load(date: String?, ms: Long) {
        day = today()
        usedMs = if (date == day.toString()) ms else 0
    }

    fun start() {
        rollDay()
        if (since == null) since = clock.elapsedRealtime()
    }

    fun stop() {
        usedMs = usedTodayMs()
        since = null
    }

    fun usedTodayMs(): Long {
        rollDay()
        return usedMs + (since?.let { clock.elapsedRealtime() - it } ?: 0)
    }

    private fun rollDay() {
        val today = today()
        if (day == today) return
        day = today
        usedMs = 0
        if (since != null) since = clock.elapsedRealtime()
    }
}

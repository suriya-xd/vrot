package com.suriya.wellness.data.shortform

import java.time.LocalDate

/**
 * How long blocked short-form feeds may be watched each day, shared by all of them, and how much
 * of it is used. Everything is read for a given day, so it refills at midnight by itself.
 */
data class WatchAllowance(
    /** Minutes a day; null = never set (acts as 0: feeds are always blocked). */
    val limitMin: Int? = null,
    /** A raise waiting under strict mode, and the first day it applies (`yyyy-MM-dd`). */
    val pendingMin: Int? = null,
    val pendingFrom: String? = null,
    val usedDate: String? = null,
    val usedMs: Long = 0,
) {
    private val pendingDay: LocalDate? get() = pendingFrom?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun limitMinOn(day: LocalDate): Int {
        val from = pendingDay
        return if (pendingMin != null && from != null && day >= from) pendingMin else limitMin ?: 0
    }

    /** The waiting raise and its day, if it still lies ahead. */
    fun pendingAfter(day: LocalDate): Pair<Int, LocalDate>? {
        val from = pendingDay ?: return null
        return if (pendingMin != null && day < from) pendingMin to from else null
    }

    fun remainingMsOn(day: LocalDate): Long {
        val used = if (usedDate == day.toString()) usedMs else 0
        return (limitMinOn(day) * 60_000L - used).coerceAtLeast(0)
    }

    /**
     * Less time applies now. More time waits until tomorrow under [strict] mode, except for the very
     * first choice: like adding a timer, there is nothing to loosen yet.
     */
    fun edit(minutes: Int, today: LocalDate, strict: Boolean): WatchAllowance {
        val current = limitMinOn(today)
        return if (strict && limitMin != null && minutes > current) {
            copy(limitMin = current, pendingMin = minutes, pendingFrom = today.plusDays(1).toString())
        } else {
            copy(limitMin = minutes, pendingMin = null, pendingFrom = null)
        }
    }

    companion object {
        /** Slider stops, in minutes. */
        val STEPS = listOf(0, 1, 5, 10, 15, 20, 30, 45, 60, 90, 120)
    }
}

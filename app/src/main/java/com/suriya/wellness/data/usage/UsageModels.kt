package com.suriya.wellness.data.usage

import java.time.LocalDate

/** One raw event from UsageStatsManager, reduced to what the interval algorithm needs. */
data class UsageEvent(
    val packageName: String,
    val className: String?,
    val type: Int,
    val timeMillis: Long,
)

/**
 * UsageEvents.Event type values. Declared here because several were only named in API 28/29,
 * while the values themselves are stable on every version we support.
 */
object UsageEventTypes {
    const val ACTIVITY_RESUMED = 1 // MOVE_TO_FOREGROUND before API 29
    const val ACTIVITY_PAUSED = 2 // MOVE_TO_BACKGROUND before API 29
    const val SCREEN_NON_INTERACTIVE = 16
    const val KEYGUARD_HIDDEN = 18
    const val ACTIVITY_STOPPED = 23
    const val DEVICE_SHUTDOWN = 26

    val RELEVANT = setOf(
        ACTIVITY_RESUMED, ACTIVITY_PAUSED, ACTIVITY_STOPPED,
        SCREEN_NON_INTERACTIVE, KEYGUARD_HIDDEN, DEVICE_SHUTDOWN,
    )
}

/** One app's use on one local day. */
data class AppDayUsage(
    val foregroundMs: Long,
    val launches: Int,
    val firstUsedAt: Long?,
    val lastUsedAt: Long?,
    /** Local hour (0–23) → foreground ms. Empty when loaded without hourly detail. */
    val hourlyMs: Map<Int, Long> = emptyMap(),
)

/** All apps on one local day. [unlocks] is null when unknown (persisted history does not keep it). */
data class DayUsage(
    val date: LocalDate,
    val apps: Map<String, AppDayUsage>,
    val unlocks: Int?,
) {
    val totalMs: Long get() = apps.values.sumOf { it.foregroundMs }

    /** Apps by time spent, most first. */
    val ranked: List<Pair<String, AppDayUsage>>
        get() = apps.entries.filter { it.value.foregroundMs > 0 }
            .sortedByDescending { it.value.foregroundMs }
            .map { it.key to it.value }

    companion object {
        fun empty(date: LocalDate, unlocks: Int? = null) = DayUsage(date, emptyMap(), unlocks)
    }
}

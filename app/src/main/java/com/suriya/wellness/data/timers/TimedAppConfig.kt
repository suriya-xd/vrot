package com.suriya.wellness.data.timers

import com.suriya.wellness.data.db.TimedAppEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDateTime

/** One timed app's settings (spec F2: Per-app configuration). */
@Serializable
data class TimedAppConfig(
    val packageName: String,
    val enabled: Boolean = true,
    val sessionMin: Int = 15,
    val cooldownMin: Int = 60,
    /** Time away (while paused) after which the next open gets a full session. */
    val resetGapMin: Int = 60,
    /** Warning before close: 0 = off, or 1 / 2 / 5 minutes. */
    val warnMin: Int = 1,
    /** Bit 0 = Monday … bit 6 = Sunday. */
    val activeDaysMask: Int = ALL_DAYS,
    /** Minutes after local midnight; both null = all day. The window may wrap past midnight. */
    val windowStart: Int? = null,
    val windowEnd: Int? = null,
) {
    val sessionMs: Long get() = sessionMin * 60_000L
    val cooldownMs: Long get() = cooldownMin * 60_000L
    val resetGapMs: Long get() = resetGapMin * 60_000L
    val hasWindow: Boolean get() = windowStart != null && windowEnd != null

    /** Whether anything beyond the two main times differs from its default. */
    val hasAdvanced: Boolean
        get() = hasWindow || activeDaysMask != ALL_DAYS || warnMin != 1 || resetGapMin != cooldownMin

    /** Whether a new session may start at [at] (day and time window). Running sessions aren't cut off. */
    fun isActiveAt(at: LocalDateTime): Boolean {
        if (activeDaysMask and (1 shl (at.dayOfWeek.value - 1)) == 0) return false
        val start = windowStart ?: return true
        val end = windowEnd ?: return true
        val minute = at.hour * 60 + at.minute
        return if (start <= end) minute in start until end else minute >= start || minute < end
    }

    companion object {
        const val ALL_DAYS = 0b111_1111

        /** Slider stops (spec: Timer config). */
        val SESSION_STEPS = listOf(1, 5, 10, 15, 20, 30, 45, 60, 90, 120, 180)
        val COOLDOWN_STEPS = listOf(5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 240, 360, 480, 720, 1440)
        val WARN_STEPS = listOf(0, 1, 2, 5)
    }
}

/** A loosening edit waiting for its day (strict mode). */
@Serializable
data class PendingConfig(
    /** The edited config, or null when the app is being removed. */
    val config: TimedAppConfig?,
    /** `yyyy-MM-dd`: the first day it may apply (and never during a lockout). */
    val effectiveFrom: String,
)

private val json = Json { ignoreUnknownKeys = true }

fun TimedAppEntity.toConfig() = TimedAppConfig(
    packageName, enabled, sessionMin, cooldownMin, resetGapMin, warnMin, activeDaysMask, windowStart, windowEnd,
)

fun TimedAppEntity.pending(): PendingConfig? =
    pendingConfigJson?.let { runCatching { json.decodeFromString(PendingConfig.serializer(), it) }.getOrNull() }

fun TimedAppConfig.toEntity(pending: PendingConfig?) = TimedAppEntity(
    packageName, enabled, sessionMin, cooldownMin, resetGapMin, warnMin, activeDaysMask, windowStart, windowEnd,
    pending?.let { json.encodeToString(PendingConfig.serializer(), it) },
)

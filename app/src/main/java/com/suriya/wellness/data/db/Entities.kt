package com.suriya.wellness.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.suriya.wellness.data.model.EnforcementReason
import com.suriya.wellness.data.model.RuleSource
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.model.TimerState

// Dates are local `yyyy-MM-dd` keys; moments are UTC epoch millis (spec: Data model).

@Entity(tableName = "daily_usage", primaryKeys = ["date", "packageName"])
data class DailyUsageEntity(
    val date: String,
    val packageName: String,
    val foregroundMs: Long,
    val launches: Int,
    val firstUsedAt: Long?,
    val lastUsedAt: Long?,
)

@Entity(tableName = "hourly_usage", primaryKeys = ["date", "hour", "packageName"])
data class HourlyUsageEntity(
    val date: String,
    val hour: Int,
    val packageName: String,
    val foregroundMs: Long,
)

@Entity(tableName = "shortform_rule")
data class ShortformRuleEntity(
    @PrimaryKey val ruleId: String,
    val label: String,
    val packageName: String,
    val matchersJson: String,
    val advanceSignalJson: String?,
    val source: RuleSource,
    val enabled: Boolean,
)

@Entity(tableName = "shortform_surface_setting")
data class ShortformSurfaceSettingEntity(
    @PrimaryKey val ruleId: String,
    val mode: SurfaceMode,
    /** Unused since 0.4 (pauses became the daily watch time); kept so the schema stays the same. */
    val dailyBypassLimit: Int = 0,
    /** Strict mode: a loosening edit waiting for its day (JSON PendingSurface). Added in v2. */
    val pendingJson: String? = null,
)

@Entity(tableName = "shortform_daily", primaryKeys = ["date", "ruleId"])
data class ShortformDailyEntity(
    val date: String,
    val ruleId: String,
    val viewed: Int,
    val blocked: Int,
    val bypassesUsed: Int,
)

@Entity(tableName = "timed_app")
data class TimedAppEntity(
    @PrimaryKey val packageName: String,
    val enabled: Boolean,
    val sessionMin: Int,
    val cooldownMin: Int,
    val resetGapMin: Int,
    val warnMin: Int,
    /** Bit 0 = Monday … bit 6 = Sunday. */
    val activeDaysMask: Int,
    /** Minutes after local midnight; null = all day. */
    val windowStart: Int?,
    val windowEnd: Int?,
    /** Strict mode: loosening edits queued until the lockout ends / next day. */
    val pendingConfigJson: String?,
)

@Entity(tableName = "timer_state")
data class TimerStateEntity(
    @PrimaryKey val packageName: String,
    val state: TimerState,
    val remainingMs: Long,
    val lastTransitionElapsed: Long,
    val lastTransitionWall: Long,
    val lockedUntilElapsed: Long?,
    val lockedUntilWall: Long?,
    val bootCount: Int,
)

@Entity(tableName = "enforcement_log")
data class EnforcementLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val packageName: String,
    val reason: EnforcementReason,
    val ruleId: String?,
)

@Entity(tableName = "protection_gap")
data class ProtectionGapEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long?,
)

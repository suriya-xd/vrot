package com.suriya.wellness.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface UsageDao {
    @Query("SELECT * FROM daily_usage WHERE date BETWEEN :from AND :to")
    suspend fun dailyBetween(from: String, to: String): List<DailyUsageEntity>

    @Query("SELECT * FROM hourly_usage WHERE date = :date")
    suspend fun hourlyFor(date: String): List<HourlyUsageEntity>

    @Query("DELETE FROM daily_usage WHERE date = :date")
    suspend fun deleteDaily(date: String)

    @Query("DELETE FROM hourly_usage WHERE date = :date")
    suspend fun deleteHourly(date: String)

    @Insert
    suspend fun insertDaily(rows: List<DailyUsageEntity>)

    @Insert
    suspend fun insertHourly(rows: List<HourlyUsageEntity>)

    /** Replaces everything stored for [date] in one transaction. */
    @Transaction
    suspend fun replaceDay(date: String, daily: List<DailyUsageEntity>, hourly: List<HourlyUsageEntity>) {
        deleteDaily(date)
        deleteHourly(date)
        insertDaily(daily)
        insertHourly(hourly)
    }
}

@Dao
interface ShortformDao {
    @Query("SELECT * FROM shortform_rule")
    fun observeRules(): Flow<List<ShortformRuleEntity>>

    @Upsert
    suspend fun upsertRules(rules: List<ShortformRuleEntity>)

    @Query("SELECT * FROM shortform_surface_setting")
    fun observeSurfaceSettings(): Flow<List<ShortformSurfaceSettingEntity>>

    @Query("SELECT * FROM shortform_surface_setting")
    suspend fun surfaceSettings(): List<ShortformSurfaceSettingEntity>

    @Upsert
    suspend fun upsertSurfaceSettings(settings: List<ShortformSurfaceSettingEntity>)

    @Query("SELECT * FROM shortform_daily WHERE date = :date")
    fun observeDaily(date: String): Flow<List<ShortformDailyEntity>>

    @Query("SELECT * FROM shortform_rule")
    suspend fun ruleRows(): List<ShortformRuleEntity>

    @Query("DELETE FROM shortform_rule WHERE ruleId = :ruleId")
    suspend fun deleteRule(ruleId: String)

    @Query("SELECT * FROM shortform_surface_setting WHERE ruleId = :ruleId")
    suspend fun surfaceSetting(ruleId: String): ShortformSurfaceSettingEntity?

    @Query("SELECT * FROM shortform_daily WHERE date = :date AND ruleId = :ruleId")
    suspend fun daily(date: String, ruleId: String): ShortformDailyEntity?

    // Two statements instead of SQLite UPSERT, which needs SQLite 3.24 (Android 11); minSdk is 26.
    @Query("INSERT OR IGNORE INTO shortform_daily (date, ruleId, viewed, blocked, bypassesUsed) VALUES (:date, :ruleId, 0, 0, 0)")
    suspend fun ensureDaily(date: String, ruleId: String)

    @Query("UPDATE shortform_daily SET blocked = blocked + 1 WHERE date = :date AND ruleId = :ruleId")
    suspend fun incrementBlocked(date: String, ruleId: String)

    @Query("UPDATE shortform_daily SET viewed = viewed + 1 WHERE date = :date AND ruleId = :ruleId")
    suspend fun incrementViewed(date: String, ruleId: String)

    @Transaction
    suspend fun recordViewed(date: String, ruleId: String) {
        ensureDaily(date, ruleId)
        incrementViewed(date, ruleId)
    }

    @Query("SELECT * FROM shortform_daily WHERE date BETWEEN :from AND :to")
    fun observeDailyBetween(from: String, to: String): Flow<List<ShortformDailyEntity>>

    @Query("SELECT COALESCE(SUM(viewed), 0) AS viewed, COALESCE(SUM(blocked), 0) AS blocked FROM shortform_daily WHERE date = :date")
    suspend fun totals(date: String): ShortformTotals

    /** Returns 1 if a pause was granted, 0 if today's limit is used up. */
    @Query("UPDATE shortform_daily SET bypassesUsed = bypassesUsed + 1 WHERE date = :date AND ruleId = :ruleId AND bypassesUsed < :limit")
    suspend fun useBypass(date: String, ruleId: String, limit: Int): Int

    @Transaction
    suspend fun recordBlocked(date: String, ruleId: String) {
        ensureDaily(date, ruleId)
        incrementBlocked(date, ruleId)
    }

    @Transaction
    suspend fun tryUseBypass(date: String, ruleId: String, limit: Int): Boolean {
        ensureDaily(date, ruleId)
        return useBypass(date, ruleId, limit) == 1
    }
}

@Dao
interface TimerDao {
    @Query("SELECT * FROM timed_app")
    fun observeTimedApps(): Flow<List<TimedAppEntity>>

    @Query("SELECT * FROM timed_app")
    suspend fun timedApps(): List<TimedAppEntity>

    @Query("SELECT * FROM timed_app WHERE packageName = :packageName")
    suspend fun timedApp(packageName: String): TimedAppEntity?

    @Upsert
    suspend fun upsertTimedApp(app: TimedAppEntity)

    @Query("DELETE FROM timed_app WHERE packageName = :packageName")
    suspend fun deleteTimedApp(packageName: String)

    @Query("SELECT * FROM timer_state")
    suspend fun allStates(): List<TimerStateEntity>

    @Query("SELECT * FROM timer_state")
    fun observeStates(): Flow<List<TimerStateEntity>>

    @Query("SELECT * FROM timer_state WHERE packageName = :packageName")
    suspend fun state(packageName: String): TimerStateEntity?

    @Upsert
    suspend fun upsertState(state: TimerStateEntity)
}

@Dao
interface LogDao {
    @Insert
    suspend fun insertEnforcement(entry: EnforcementLogEntity): Long

    @Insert
    suspend fun insertGap(gap: ProtectionGapEntity): Long

    @Query("SELECT * FROM protection_gap WHERE endedAt IS NULL OR endedAt >= :since")
    fun observeGapsSince(since: Long): Flow<List<ProtectionGapEntity>>
}

/** Today's numbers summed over surfaces (spec F3: Storage). */
data class ShortformTotals(val viewed: Int, val blocked: Int)

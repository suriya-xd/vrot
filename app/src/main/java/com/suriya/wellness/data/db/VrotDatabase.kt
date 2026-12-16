package com.suriya.wellness.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        DailyUsageEntity::class,
        HourlyUsageEntity::class,
        ShortformRuleEntity::class,
        ShortformSurfaceSettingEntity::class,
        ShortformDailyEntity::class,
        TimedAppEntity::class,
        TimerStateEntity::class,
        EnforcementLogEntity::class,
        ProtectionGapEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class VrotDatabase : RoomDatabase() {
    abstract fun usageDao(): UsageDao
    abstract fun shortformDao(): ShortformDao
    abstract fun timerDao(): TimerDao
    abstract fun logDao(): LogDao

    companion object {
        const val NAME = "vrot.db"
    }
}

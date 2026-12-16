package com.suriya.wellness.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.suriya.wellness.core.Clock
import com.suriya.wellness.core.DefaultDispatcherProvider
import com.suriya.wellness.core.DispatcherProvider
import com.suriya.wellness.core.SystemClockSource
import com.suriya.wellness.data.db.LogDao
import com.suriya.wellness.data.db.ShortformDao
import com.suriya.wellness.data.db.TimerDao
import com.suriya.wellness.data.db.UsageDao
import com.suriya.wellness.data.db.VrotDatabase
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.usage.AndroidUsageEventSource
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.data.usage.ExcludedPackages
import com.suriya.wellness.data.usage.RollupBookmark
import com.suriya.wellness.data.usage.UsageAccess
import com.suriya.wellness.data.usage.UsageEventSource
import com.suriya.wellness.permissions.PermissionChecker
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Module
@InstallIn(SingletonComponent::class)
abstract class CoreModule {
    @Binds
    abstract fun clock(impl: SystemClockSource): Clock

    @Binds
    abstract fun dispatchers(impl: DefaultDispatcherProvider): DispatcherProvider

    @Binds
    abstract fun usageEventSource(impl: AndroidUsageEventSource): UsageEventSource

    @Binds
    abstract fun rollupBookmark(impl: SettingsRepository): RollupBookmark

    @Binds
    abstract fun bootCount(impl: com.suriya.wellness.core.SystemBootCount): com.suriya.wellness.core.BootCount
}

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): VrotDatabase =
        Room.databaseBuilder(context, VrotDatabase::class.java, VrotDatabase.NAME).build()

    @Provides fun usageDao(db: VrotDatabase): UsageDao = db.usageDao()
    @Provides fun shortformDao(db: VrotDatabase): ShortformDao = db.shortformDao()
    @Provides fun timerDao(db: VrotDatabase): TimerDao = db.timerDao()
    @Provides fun logDao(db: VrotDatabase): LogDao = db.logDao()

    @Provides
    fun excludedPackages(apps: AppInfoProvider) = ExcludedPackages { apps.excludedPackages() }

    @Provides
    fun usageAccess(checker: PermissionChecker) = UsageAccess { checker.hasUsageAccess() }

    @Provides
    @Singleton
    fun settingsStore(@ApplicationContext context: Context): DataStore<Preferences> = context.settingsStore
}

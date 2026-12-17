package com.suriya.wellness.work

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.suriya.wellness.core.Clock
import com.suriya.wellness.data.shortform.ShortformRepository
import com.suriya.wellness.data.timers.TimersRepository
import com.suriya.wellness.data.usage.UsageRepository
import com.suriya.wellness.reports.ReportSyncWorker
import com.suriya.wellness.reports.ReportsStore
import com.suriya.wellness.widget.ShortsWidget
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * After midnight: persists yesterday's screen time (and any days missed while the phone was off).
 * Counters are keyed by date, so nothing needs deleting to "reset" them; the widget is redrawn to show 0.
 */
class DailyRollupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun usageRepository(): UsageRepository
        fun timersRepository(): TimersRepository
        fun shortformRepository(): ShortformRepository
        fun reportsStore(): ReportsStore
    }

    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java)
        deps.usageRepository().rollUp()
        // Strict-mode edits for "tomorrow" (GuardService also does this at midnight while it runs).
        deps.timersRepository().applyDuePending()
        deps.shortformRepository().applyDuePending()
        // Backup for the exact midnight alarm (MidnightAlarm), in case it was deferred.
        ShortsWidget().updateAll(applicationContext)
        // Yesterday is final now: upload its report if GitHub reports are on (Settings).
        if (deps.reportsStore().isEnabled()) ReportSyncWorker.enqueue(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "daily-rollup"
        private const val MINUTES_AFTER_MIDNIGHT = 5L

        /** Daily, first run shortly after the next local midnight. Keeps an existing schedule. */
        fun schedule(context: Context, clock: Clock) {
            val now = Instant.ofEpochMilli(clock.nowMillis()).atZone(clock.zone())
            val nextRun = now.toLocalDate().plusDays(1).atStartOfDay(clock.zone()).plusMinutes(MINUTES_AFTER_MIDNIGHT)
            val delay = Duration.between(now, nextRun).toMillis()
            val request = PeriodicWorkRequestBuilder<DailyRollupWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

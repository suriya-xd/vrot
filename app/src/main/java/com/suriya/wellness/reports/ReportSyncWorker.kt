package com.suriya.wellness.reports

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/** Runs [ReportSyncRunner] when online, retrying with backoff from 30 s. */
class ReportSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun reportSyncRunner(): ReportSyncRunner
    }

    override suspend fun doWork(): Result {
        val runner = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java).reportSyncRunner()
        return when (runner.run()) {
            ReportSyncRunner.Outcome.RETRY -> Result.retry()
            ReportSyncRunner.Outcome.SUCCESS, ReportSyncRunner.Outcome.PAUSED -> Result.success()
        }
    }

    companion object {
        private const val NAME = "vrot-report-sync"

        /** Queues an upload. [now] replaces a queued one (Sync now) instead of waiting behind it. */
        fun enqueue(context: Context, now: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<ReportSyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            val policy = if (now) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, policy, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}

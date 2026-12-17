package com.suriya.wellness

import android.app.Application
import com.suriya.wellness.core.Clock
import com.suriya.wellness.reports.ReportSyncWorker
import com.suriya.wellness.reports.ReportsStore
import com.suriya.wellness.work.DailyRollupWorker
import dagger.hilt.android.HiltAndroidApp
import dev.suriya.synccore.SyncCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class VrotApplication : Application() {
    @Inject lateinit var clock: Clock
    @Inject lateinit var reports: ReportsStore

    override fun onCreate() {
        super.onCreate()
        DailyRollupWorker.schedule(this, clock)
        com.suriya.wellness.widget.MidnightAlarm.schedule(this)
        SyncCore.userAgent = "Vrot"
        SyncCore.appName = "Vrot"
        // Optional GitHub reports: catch up on launch, only if the owner turned them on.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            if (reports.isEnabled()) ReportSyncWorker.enqueue(this@VrotApplication)
        }
    }
}

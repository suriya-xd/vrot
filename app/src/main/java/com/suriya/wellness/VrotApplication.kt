package com.suriya.wellness

import android.app.Application
import com.suriya.wellness.core.Clock
import com.suriya.wellness.work.DailyRollupWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class VrotApplication : Application() {
    @Inject lateinit var clock: Clock

    override fun onCreate() {
        super.onCreate()
        DailyRollupWorker.schedule(this, clock)
        com.suriya.wellness.widget.MidnightAlarm.schedule(this)
    }
}

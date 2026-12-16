package com.suriya.wellness.timers

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TimerNotifierTest {
    /** Updating from 0.5.0 must also remove the "available again" category from system settings. */
    @Test
    fun `only running and warning channels remain after an update`() {
        val context: Context = RuntimeEnvironment.getApplication()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("timer_available", "old", NotificationManager.IMPORTANCE_LOW))

        TimerNotifier(context)

        assertEquals(setOf("timer_running", "timer_warning"), manager.notificationChannels.map { it.id }.toSet())
    }
}

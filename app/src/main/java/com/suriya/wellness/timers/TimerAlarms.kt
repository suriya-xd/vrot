package com.suriya.wellness.timers

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Cooldown-end alarms (spec F2: exact, allowed while idle, on elapsed realtime so clock changes don't matter). */
@Singleton
class TimerAlarms @Inject constructor(@ApplicationContext private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun scheduleUnlock(packageName: String, atElapsed: Long) {
        val intent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, TimerAlarmReceiver::class.java)
                .setAction(TimerAlarmReceiver.ACTION_UNLOCK)
                // One alarm per app: the data URI keeps their PendingIntents apart.
                .setData("vrot://unlock/$packageName".toUri())
                .putExtra(TimerAlarmReceiver.EXTRA_PACKAGE, packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, atElapsed, intent)
        } else {
            // Without exact alarms the "available again" notice may come a few minutes late; the lock itself
            // still ends on time because the engine checks the time on every open.
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, atElapsed, intent)
        }
    }
}

package com.suriya.wellness.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.glance.appwidget.updateAll
import com.suriya.wellness.data.shortform.ShortformRepository
import com.suriya.wellness.data.timers.TimersRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject

/**
 * Just after each local midnight: the widget goes back to 0 without the app being opened
 * (spec F3), and strict-mode edits for "tomorrow" apply. The daily worker runs later and isn't exact.
 */
object MidnightAlarm {
    fun schedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val zone = ZoneId.systemDefault()
        val next = ZonedDateTime.now(zone).toLocalDate().plusDays(1).atStartOfDay(zone).plusSeconds(1).toInstant().toEpochMilli()
        val intent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, MidnightReceiver::class.java).setAction(MidnightReceiver.ACTION_MIDNIGHT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, intent)
        }
    }
}

/** Midnight, and clock or time-zone changes (which move midnight). */
@AndroidEntryPoint
class MidnightReceiver : BroadcastReceiver() {
    @Inject lateinit var timers: TimersRepository
    @Inject lateinit var shortform: ShortformRepository

    override fun onReceive(context: Context, intent: Intent) {
        val known = setOf(ACTION_MIDNIGHT, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
        if (intent.action !in known) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                MidnightAlarm.schedule(context)
                timers.applyDuePending()
                shortform.applyDuePending()
                ShortsWidget().updateAll(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_MIDNIGHT = "com.suriya.wellness.action.MIDNIGHT"
    }
}

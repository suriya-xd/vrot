package com.suriya.wellness.timers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.suriya.wellness.data.shortform.ShortformRepository
import com.suriya.wellness.data.timers.TimersRepository
import com.suriya.wellness.data.usage.AppInfoProvider
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A cooldown ended: the app is Idle again; say so quietly and apply edits that waited for the lock. */
@AndroidEntryPoint
class TimerAlarmReceiver : BroadcastReceiver() {
    @Inject lateinit var timers: TimersRepository
    @Inject lateinit var notifier: TimerNotifier
    @Inject lateinit var appInfo: AppInfoProvider

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_UNLOCK) return
        val packageName = intent.getStringExtra(EXTRA_PACKAGE) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (timers.unlockIfDue(packageName)) notifier.available(packageName, appInfo.label(packageName))
                timers.applyDuePending()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_UNLOCK = "com.suriya.wellness.action.UNLOCK"
        const val EXTRA_PACKAGE = "package"
    }
}

/** After a reboot or an app update: bring timers to the new boot and re-arm cooldown alarms (spec F2). */
@AndroidEntryPoint
class TimerBootReceiver : BroadcastReceiver() {
    @Inject lateinit var timers: TimersRepository
    @Inject lateinit var shortform: ShortformRepository
    @Inject lateinit var alarms: TimerAlarms

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                timers.restoreAfterBoot().forEach { locked ->
                    locked.lockedUntilElapsed?.let { alarms.scheduleUnlock(locked.packageName, it) }
                }
                timers.applyDuePending()
                shortform.applyDuePending()
                com.suriya.wellness.widget.MidnightAlarm.schedule(context)
            } finally {
                pending.finish()
            }
        }
    }
}

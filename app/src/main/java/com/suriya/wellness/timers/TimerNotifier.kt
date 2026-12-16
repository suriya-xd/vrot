package com.suriya.wellness.timers

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.suriya.wellness.MainActivity
import com.suriya.wellness.R
import com.suriya.wellness.ui.format.shortTime
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

/** Timer notifications (spec F2: Visibility while running). */
@Singleton
class TimerNotifier @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_RUNNING, context.getString(R.string.channel_timer_running), NotificationManager.IMPORTANCE_LOW).apply {
                    description = context.getString(R.string.channel_timer_running_body)
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_WARNING, context.getString(R.string.channel_timer_warning), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = context.getString(R.string.channel_timer_warning_body)
                    setSound(null, null)
                    enableVibration(false) // We vibrate ourselves, briefly.
                },
                NotificationChannel(CHANNEL_AVAILABLE, context.getString(R.string.channel_timer_available), NotificationManager.IMPORTANCE_LOW).apply {
                    description = context.getString(R.string.channel_timer_available_body)
                },
            ),
        )
    }

    /** Ongoing, silent; a countdown chronometer keeps it current without reposting. */
    fun showRunning(label: String, remainingMs: Long, nowWall: Long) = post(
        ID_RUNNING,
        countdown(
            context.getString(R.string.notif_running_title, label),
            context.getString(R.string.notif_running_body, (nowWall + remainingMs).shortTime(java.time.ZoneId.systemDefault())),
            nowWall + remainingMs,
        ),
    )

    private fun countdown(title: String, body: String, endsAtWall: Long) =
        NotificationCompat.Builder(context, CHANNEL_RUNNING)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(title)
            .setContentText(body)
            .setWhen(endsAtWall)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(openApp())
            .build()

    fun cancelRunning() = manager.cancel(ID_RUNNING)

    /** Like [showRunning], for the daily watch time while a short-form feed is open. */
    fun showWatching(remainingMs: Long, nowWall: Long) = post(
        ID_WATCHING,
        countdown(
            context.getString(R.string.notif_watching_title),
            context.getString(R.string.notif_watching_body),
            nowWall + remainingMs,
        ),
    )

    fun cancelWatching() = manager.cancel(ID_WATCHING)

    /** One minute of watch time left. */
    fun warnWatching(remainingMs: Long) {
        post(
            ID_WATCH_WARNING,
            NotificationCompat.Builder(context, CHANNEL_WARNING)
                .setSmallIcon(R.drawable.ic_stat_timer)
                .setContentTitle(context.getString(R.string.notif_watch_warning_title))
                .setContentText(context.getString(R.string.notif_watch_warning_body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setTimeoutAfter(remainingMs)
                .setContentIntent(openApp())
                .build(),
        )
        vibrate()
    }

    /** Heads-up plus a short vibration at the warning threshold. */
    fun warn(label: String, remainingMs: Long) {
        val minutes = ceil(remainingMs / 60_000.0).toInt().coerceAtLeast(1)
        post(
            ID_WARNING,
            NotificationCompat.Builder(context, CHANNEL_WARNING)
                .setSmallIcon(R.drawable.ic_stat_timer)
                .setContentTitle(context.resources.getQuantityString(R.plurals.notif_warning_title, minutes, label, minutes))
                .setContentText(context.getString(R.string.notif_warning_body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setTimeoutAfter(remainingMs)
                .setContentIntent(openApp())
                .build(),
        )
        vibrate()
    }

    fun available(packageName: String, label: String) {
        post(
            ID_AVAILABLE_BASE + (packageName.hashCode() and 0xFFFF),
            NotificationCompat.Builder(context, CHANNEL_AVAILABLE)
                .setSmallIcon(R.drawable.ic_stat_timer)
                .setContentTitle(context.getString(R.string.notif_available_title, label))
                .setSilent(true)
                .setAutoCancel(true)
                .setContentIntent(context.packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
                    PendingIntent.getActivity(context, packageName.hashCode(), launch, PendingIntent.FLAG_IMMUTABLE)
                })
                .build(),
        )
    }

    private fun post(id: Int, notification: android.app.Notification) {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) manager.notify(id, notification)
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun vibrate() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(VibrationEffect.createOneShot(VIBRATE_MS, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private companion object {
        const val CHANNEL_RUNNING = "timer_running"
        const val CHANNEL_WARNING = "timer_warning"
        const val CHANNEL_AVAILABLE = "timer_available"
        const val ID_RUNNING = 1001
        const val ID_WARNING = 1002
        const val ID_WATCHING = 1003
        const val ID_WATCH_WARNING = 1004
        const val ID_AVAILABLE_BASE = 0x20000
        const val VIBRATE_MS = 250L
    }
}

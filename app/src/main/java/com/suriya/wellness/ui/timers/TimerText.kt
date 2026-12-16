package com.suriya.wellness.ui.timers

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.suriya.wellness.R
import com.suriya.wellness.data.timers.PendingConfig
import com.suriya.wellness.data.timers.TimedAppConfig
import com.suriya.wellness.ui.format.DurationText
import com.suriya.wellness.ui.format.durationText
import com.suriya.wellness.ui.format.shortDayName
import java.time.LocalDate

@Composable
fun minutesText(minutes: Int): DurationText = durationText(minutes * 60_000L)

/** "15m session · 1h cooldown", shown and spoken. */
@Composable
fun timerSummary(config: TimedAppConfig): DurationText {
    val session = minutesText(config.sessionMin)
    val cooldown = minutesText(config.cooldownMin)
    return DurationText(
        stringResource(R.string.timer_summary, session.visual, cooldown.visual),
        stringResource(R.string.timer_summary, session.spoken, cooldown.spoken),
    )
}

/** "Turns off on Tue", "Removed on Tue" or "Changes on Tue". */
@Composable
fun pendingText(pending: PendingConfig): String {
    val day = runCatching { LocalDate.parse(pending.effectiveFrom).shortDayName() }.getOrDefault(pending.effectiveFrom)
    val config = pending.config
    return when {
        config == null -> stringResource(R.string.timer_pending_remove, day)
        !config.enabled -> stringResource(R.string.timer_pending_off, day)
        else -> stringResource(R.string.timer_pending_change, day)
    }
}

/** "4m left" for a session in progress. */
@Composable
fun leftText(ms: Long): DurationText {
    val d = durationText(ms)
    return DurationText(stringResource(R.string.timer_left, d.visual), stringResource(R.string.timer_left, d.spoken))
}

@Composable
fun warnLabel(minutes: Int): String =
    if (minutes == 0) stringResource(R.string.timer_warn_off) else pluralStringResource(R.plurals.timer_warn_minutes, minutes, minutes)

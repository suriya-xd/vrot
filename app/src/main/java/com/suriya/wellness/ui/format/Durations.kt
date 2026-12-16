package com.suriya.wellness.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.suriya.wellness.R

data class HoursMinutes(val hours: Int, val minutes: Int)

/** Whole hours and minutes, rounded down. */
fun splitDuration(ms: Long): HoursMinutes {
    val totalMinutes = (ms.coerceAtLeast(0) / 60_000).toInt()
    return HoursMinutes(totalMinutes / 60, totalMinutes % 60)
}

/** A duration as shown ("2h 14m") and as spoken by TalkBack ("2 hours 14 minutes"). */
data class DurationText(val visual: String, val spoken: String)

@Composable
fun durationText(ms: Long): DurationText {
    val (h, m) = splitDuration(ms)
    if (h == 0 && m == 0) {
        return if (ms > 0) {
            DurationText(stringResource(R.string.duration_under_minute), stringResource(R.string.duration_under_minute_spoken))
        } else {
            DurationText(stringResource(R.string.duration_minutes, 0), pluralStringResource(R.plurals.minutes_spoken, 0, 0))
        }
    }
    val hours = pluralStringResource(R.plurals.hours_spoken, h, h)
    val minutes = pluralStringResource(R.plurals.minutes_spoken, m, m)
    return when {
        h == 0 -> DurationText(stringResource(R.string.duration_minutes, m), minutes)
        m == 0 -> DurationText(stringResource(R.string.duration_hours, h), hours)
        else -> DurationText(stringResource(R.string.duration_hours_minutes, h, m), stringResource(R.string.duration_spoken_join, hours, minutes))
    }
}

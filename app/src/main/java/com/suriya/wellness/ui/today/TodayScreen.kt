package com.suriya.wellness.ui.today

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.data.timers.TimerStatus
import com.suriya.wellness.permissions.PermissionStatus
import com.suriya.wellness.ui.components.EmptyStateCard
import com.suriya.wellness.ui.components.GroupList
import com.suriya.wellness.ui.components.GroupItem
import com.suriya.wellness.ui.components.MissingPermissionsCard
import com.suriya.wellness.ui.components.RefreshWhileResumed
import com.suriya.wellness.ui.components.TabScaffold
import com.suriya.wellness.ui.format.DurationText
import com.suriya.wellness.ui.format.shortTime
import com.suriya.wellness.ui.timers.leftText
import com.suriya.wellness.ui.usage.AppIcon
import com.suriya.wellness.ui.usage.AppUsageList
import com.suriya.wellness.ui.usage.SectionTitle
import com.suriya.wellness.ui.usage.UsageHeroCard
import java.time.ZoneId

private const val TOP_APPS = 5

/** Where today's links lead. */
class TodayActions(
    val onOpenSettings: () -> Unit,
    val onOpenApp: (String) -> Unit,
    val onOpenShorts: () -> Unit,
    val onOpenTimers: () -> Unit,
    val onOpenAllApps: () -> Unit,
)

@Composable
fun TodayScreen(status: PermissionStatus, actions: TodayActions, viewModel: TodayViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val timers by viewModel.activeTimers.collectAsStateWithLifecycle()
    val shorts by viewModel.shorts.collectAsStateWithLifecycle()
    RefreshWhileResumed(status.usageAccess) { if (status.usageAccess) viewModel.refresh() }
    TodayContent(status, state, shorts, timers, actions)
}

/** The day at a glance; nothing is configured here, each card leads to the tab that does. */
@Composable
internal fun TodayContent(
    status: PermissionStatus,
    state: DayUiState?,
    shorts: ShortsToday?,
    timers: List<ActiveTimer>,
    actions: TodayActions,
) {
    TabScaffold(title = stringResource(R.string.tab_today), onOpenSettings = actions.onOpenSettings) {
        if (!status.allRequiredGranted) {
            item(key = "warning") { MissingPermissionsCard(status.missingRequired) }
        }
        val current = state?.takeIf { status.usageAccess }
        if (current != null) {
            item(key = "hero") {
                UsageHeroCard(
                    caption = stringResource(R.string.today_caption),
                    totalMs = current.day.totalMs,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    secondary = current.day.unlocks?.let { n -> { Text(pluralStringResource(R.plurals.unlocks, n, n)) } },
                )
            }
        }
        if (shorts != null || timers.isNotEmpty()) {
            item(key = "limits") {
                GroupList {
                    shorts?.let { ShortsRow(it, actions.onOpenShorts) }
                    if (timers.isEmpty()) {
                        GroupItem(
                            headline = stringResource(R.string.today_timers),
                            onClick = actions.onOpenTimers,
                            leading = { Icon(Icons.Outlined.Timer, contentDescription = null) },
                            trailing = { Chevron() },
                            supporting = { Text(stringResource(R.string.today_timers_none)) },
                        )
                    } else {
                        timers.forEach { TimerRow(it, actions.onOpenApp) }
                    }
                }
            }
        }
        if (current == null) return@TabScaffold
        if (current.rows.isEmpty()) {
            item(key = "empty") {
                EmptyStateCard(
                    icon = Icons.Outlined.HourglassEmpty,
                    title = stringResource(R.string.today_empty_title),
                    body = stringResource(R.string.today_empty_body),
                )
            }
        } else {
            item(key = "apps_title") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle(stringResource(R.string.today_most_used))
                    Spacer(Modifier.weight(1f))
                    if (current.rows.size > TOP_APPS) {
                        TextButton(onClick = actions.onOpenAllApps, modifier = Modifier.padding(top = 12.dp)) { Text(stringResource(R.string.today_see_all, current.rows.size)) }
                    }
                }
            }
            item(key = "apps") { AppUsageList(current.rows.take(TOP_APPS), onClick = { actions.onOpenApp(it.packageName) }) }
        }
    }
}

/** Watch time left when there is some to spend; otherwise just today's counts. */
@Composable
private fun ShortsRow(shorts: ShortsToday, onClick: () -> Unit) {
    val counts = stringResource(
        R.string.shorts_feed_counts,
        pluralStringResource(R.plurals.shortform_viewed, shorts.viewed, shorts.viewed),
        pluralStringResource(R.plurals.widget_blocked_small, shorts.blocked, shorts.blocked),
    )
    val left = when (val ms = shorts.watchLeftMs) {
        null -> null
        0L -> stringResource(R.string.watch_time_used_up).let { DurationText(it, it) }
        else -> leftText(ms)
    }
    GroupItem(
        headline = stringResource(R.string.shorts_title),
        onClick = onClick,
        leading = { Icon(Icons.Outlined.SmartDisplay, contentDescription = null) },
        trailing = {
            if (left == null) {
                Chevron()
            } else {
                Text(
                    left.visual,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { contentDescription = left.spoken },
                )
            }
        },
        supporting = { Text(counts) },
    )
}

/** An app in a session or locked. */
@Composable
private fun TimerRow(timer: ActiveTimer, onOpenApp: (String) -> Unit) {
    val text = when (val s = timer.status) {
        is TimerStatus.Locked -> stringResource(R.string.timer_locked_until, s.untilWall.shortTime(ZoneId.systemDefault())).let { DurationText(it, it) }
        is TimerStatus.InSession -> leftText(s.remainingMs)
        TimerStatus.None -> return
    }
    GroupItem(
        headline = timer.label,
        onClick = { onOpenApp(timer.packageName) },
        leading = { AppIcon(timer.packageName, size = 24.dp) },
        trailing = {
            Icon(
                if (timer.status is TimerStatus.Locked) Icons.Outlined.Lock else Icons.Outlined.Timer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        supporting = { Text(text.visual, Modifier.semantics { contentDescription = text.spoken }) },
    )
}

@Composable
private fun Chevron() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)

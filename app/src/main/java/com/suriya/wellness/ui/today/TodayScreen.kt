package com.suriya.wellness.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.permissions.PermissionStatus
import com.suriya.wellness.ui.components.EmptyStateCard
import com.suriya.wellness.ui.components.RefreshWhileResumed
import com.suriya.wellness.ui.components.TabScaffold
import com.suriya.wellness.ui.permissions.titleRes
import com.suriya.wellness.ui.usage.AppUsageList
import com.suriya.wellness.ui.usage.SectionTitle
import com.suriya.wellness.ui.usage.UsageHeroCard
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.SuggestionChip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import com.suriya.wellness.data.timers.TimerStatus
import com.suriya.wellness.ui.format.shortTime
import com.suriya.wellness.ui.timers.leftText
import com.suriya.wellness.ui.usage.AppIcon
import com.suriya.wellness.ui.shortform.ShortsTodayCard
import java.time.ZoneId

@Composable
fun TodayScreen(
    status: PermissionStatus,
    onOpenSettings: () -> Unit,
    onOpenApp: (String) -> Unit,
    onOpenShortform: () -> Unit,
    viewModel: TodayViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val timers by viewModel.activeTimers.collectAsStateWithLifecycle()
    val shorts by viewModel.shorts.collectAsStateWithLifecycle()
    RefreshWhileResumed(status.usageAccess) { if (status.usageAccess) viewModel.refresh() }

    TabScaffold(title = stringResource(R.string.tab_today), onOpenSettings = onOpenSettings) {
        if (!status.allRequiredGranted) {
            item(key = "warning") { MissingPermissionsCard(status, onFix = onOpenSettings) }
        }
        val current = state
        if (status.usageAccess && current != null) {
            item(key = "hero") {
                UsageHeroCard(
                    caption = stringResource(R.string.today_caption),
                    totalMs = current.day.totalMs,
                    secondary = current.day.unlocks?.let { n -> { Text(pluralStringResource(R.plurals.unlocks, n, n)) } },
                )
            }
        }
        shorts?.let { s ->
            item(key = "shorts") { ShortsTodayCard(s.viewed, s.blocked, s.goal, onClick = onOpenShortform) }
        }
        if (timers.isNotEmpty()) {
            item(key = "timers_title") { SectionTitle(stringResource(R.string.today_active_timers)) }
            item(key = "timers") { ActiveTimerChips(timers, onOpenApp) }
        }
        if (!status.usageAccess || current == null) return@TabScaffold
        if (current.rows.isEmpty()) {
            item(key = "empty") {
                EmptyStateCard(
                    icon = Icons.Outlined.HourglassEmpty,
                    title = stringResource(R.string.today_empty_title),
                    body = stringResource(R.string.today_empty_body),
                )
            }
        } else {
            item(key = "apps_title") { SectionTitle(stringResource(R.string.section_apps)) }
            item(key = "apps") { AppUsageList(current.rows, onClick = { onOpenApp(it.packageName) }) }
        }
    }
}

@Composable
private fun MissingPermissionsCard(status: PermissionStatus, onFix: () -> Unit) {
    val missing = status.missingRequired.map { stringResource(it.titleRes) }.joinToString()
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Outlined.Warning, contentDescription = null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.today_warning_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.today_warning_body, missing), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onFix, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.today_warning_action))
                }
            }
        }
    }
}

/** "Active timers": app icon + time left, or a lock + "until 21:40" (spec: Screens 2). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveTimerChips(timers: List<ActiveTimer>, onOpenApp: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        timers.forEach { timer ->
            val (text, spoken) = when (val s = timer.status) {
                is TimerStatus.Locked -> {
                    val t = stringResource(R.string.timer_until, s.untilWall.shortTime(ZoneId.systemDefault()))
                    t to stringResource(R.string.timer_chip_locked, timer.label, t)
                }
                is TimerStatus.InSession -> {
                    val left = leftText(s.remainingMs)
                    left.visual to stringResource(R.string.timer_chip_left, timer.label, left.spoken)
                }
                TimerStatus.None -> return@forEach
            }
            SuggestionChip(
                onClick = { onOpenApp(timer.packageName) },
                label = { Text(text) },
                icon = {
                    if (timer.status is TimerStatus.Locked) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    } else {
                        AppIcon(timer.packageName, size = 18.dp)
                    }
                },
                modifier = Modifier.clearAndSetSemantics {
                    contentDescription = spoken
                    role = Role.Button
                },
            )
        }
    }
}

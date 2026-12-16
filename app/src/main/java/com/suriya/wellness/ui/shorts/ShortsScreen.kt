package com.suriya.wellness.ui.shorts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.shortform.WatchAllowance
import com.suriya.wellness.permissions.PermissionKind
import com.suriya.wellness.permissions.PermissionStatus
import com.suriya.wellness.ui.components.GroupCard
import com.suriya.wellness.ui.components.GroupList
import com.suriya.wellness.ui.components.GroupItem
import com.suriya.wellness.ui.components.MissingPermissionsCard
import com.suriya.wellness.ui.components.StrictModeNote
import com.suriya.wellness.ui.components.SupportingLines
import com.suriya.wellness.ui.components.TabScaffold
import com.suriya.wellness.ui.format.fullDayName
import com.suriya.wellness.ui.timers.StepSlider
import com.suriya.wellness.ui.timers.leftText
import com.suriya.wellness.ui.timers.minutesText
import com.suriya.wellness.ui.usage.AppIcon
import com.suriya.wellness.ui.usage.SectionTitle
import java.time.LocalDate

val SurfaceMode.labelRes: Int
    get() = when (this) {
        SurfaceMode.BLOCK -> R.string.surface_mode_block
        SurfaceMode.COUNT -> R.string.surface_mode_count
        SurfaceMode.OFF -> R.string.surface_mode_off
    }

private val SurfaceMode.bodyRes: Int
    get() = when (this) {
        SurfaceMode.BLOCK -> R.string.surface_mode_block_body
        SurfaceMode.COUNT -> R.string.surface_mode_count_body
        SurfaceMode.OFF -> R.string.surface_mode_off_body
    }

/** Everything that controls short videos: daily watch time, what each feed does, today's count and goal. */
@Composable
fun ShortsScreen(status: PermissionStatus, onOpenSettings: () -> Unit, viewModel: ShortsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.queued.collect { (feed, mode) ->
            val result = snackbar.showSnackbar(
                message = resources.getString(R.string.strict_queued_mode, feed.label, resources.getString(mode.labelRes)),
                actionLabel = resources.getString(R.string.action_undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.keepMode(feed)
        }
    }
    ShortsContent(
        status = status,
        state = state,
        snackbar = snackbar,
        onOpenSettings = onOpenSettings,
        onMode = viewModel::setMode,
        onWatchLimit = viewModel::setWatchLimit,
        onGoal = viewModel::setGoal,
    )
}

@Composable
internal fun ShortsContent(
    status: PermissionStatus,
    state: ShortsState?,
    snackbar: SnackbarHostState,
    onOpenSettings: () -> Unit,
    onMode: (FeedRow, SurfaceMode) -> Unit,
    onWatchLimit: (Int) -> Unit,
    onGoal: (Int) -> Unit,
) {
    var editingWatch by rememberSaveable { mutableStateOf(false) }
    var editingFeed by rememberSaveable { mutableStateOf<String?>(null) }

    TabScaffold(title = stringResource(R.string.shorts_title), onOpenSettings = onOpenSettings, snackbar = snackbar) {
        if (!status.accessibility) {
            item(key = "warning") { MissingPermissionsCard(listOf(PermissionKind.ACCESSIBILITY)) }
        }
        val s = state ?: return@TabScaffold
        item(key = "watch") {
            WatchTimeCard(s.watch, anyBlocked = s.feeds.any { it.mode == SurfaceMode.BLOCK }, onChange = { editingWatch = true })
        }
        val (installed, missing) = s.feeds.partition { it.installed }
        item(key = "feeds_title") { SectionTitle(stringResource(R.string.shorts_feeds)) }
        item(key = "feeds") {
            GroupList {
                // With none of the apps installed the full list is still useful for setting up ahead.
                installed.ifEmpty { s.feeds }.forEach { feed -> FeedItem(feed, onClick = { editingFeed = feed.ruleId }) }
            }
        }
        if (installed.isNotEmpty() && missing.isNotEmpty()) {
            item(key = "missing") {
                Text(
                    stringResource(R.string.shorts_not_installed, missing.joinToString { it.label }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        item(key = "today_title") { SectionTitle(stringResource(R.string.shorts_count_title)) }
        item(key = "today") { CountCard(s, onGoal) }
        if (s.watch.strict) item(key = "strict") { StrictModeNote(onOpenSettings) }
    }

    val s = state ?: return
    if (editingWatch) {
        WatchTimeDialog(
            s.watch,
            onDismiss = { editingWatch = false },
            onSave = {
                onWatchLimit(it)
                editingWatch = false
            },
        )
    }
    s.feeds.firstOrNull { it.ruleId == editingFeed }?.let { feed ->
        FeedModeSheet(
            feed,
            strict = s.watch.strict,
            onDismiss = { editingFeed = null },
            onPick = {
                onMode(feed, it)
                editingFeed = null
            },
        )
    }
}

/** The screen's main fact: how much watching is left today, or that there is none. */
@Composable
private fun WatchTimeCard(watch: WatchTimeState, anyBlocked: Boolean, onChange: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val on = watch.limitMin > 0
    val usedUp = on && watch.remainingMs <= 0
    GroupCard(containerColor = colors.primaryContainer) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.watch_time_title), style = MaterialTheme.typography.titleMedium, color = colors.onPrimaryContainer)
            val limit = minutesText(watch.limitMin)
            val left = leftText(watch.remainingMs)
            val headline = when {
                !on -> stringResource(R.string.watch_time_none_set)
                usedUp -> stringResource(R.string.watch_time_used_up)
                else -> left.visual
            }
            Text(
                headline,
                style = if (on && !usedUp) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium,
                color = colors.onPrimaryContainer,
                modifier = if (on && !usedUp) Modifier.semantics { contentDescription = left.spoken } else Modifier,
            )
            if (on) {
                LinearProgressIndicator(
                    progress = { (watch.remainingMs / (watch.limitMin * 60_000f)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    color = colors.primary,
                    trackColor = colors.onPrimaryContainer.copy(alpha = 0.16f),
                    drawStopIndicator = {},
                )
            }
            Text(
                when {
                    !anyBlocked -> stringResource(R.string.watch_time_no_blocked)
                    !on -> stringResource(R.string.watch_time_none_body)
                    usedUp -> stringResource(R.string.watch_time_used_up_body)
                    else -> stringResource(R.string.watch_time_body, limit.visual)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onPrimaryContainer,
            )
            watch.pending?.let { (minutes, day) ->
                Text(
                    stringResource(R.string.watch_time_pending, minutesText(minutes).visual, day.fullDayName()),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onPrimaryContainer,
                )
            }
            Button(onClick = onChange, modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(if (on) R.string.watch_time_change else R.string.watch_time_set))
            }
        }
    }
}

@Composable
private fun FeedItem(feed: FeedRow, onClick: () -> Unit) {
    val queued = feed.pending?.let { p ->
        val day = runCatching { LocalDate.parse(p.effectiveFrom).fullDayName() }.getOrDefault(p.effectiveFrom)
        stringResource(R.string.shorts_feed_queued, stringResource(p.mode.labelRes), day)
    }
    GroupItem(
        headline = feed.label,
        onClick = onClick,
        leading = { AppIcon(feed.packageName) },
        trailing = {
            Text(
                stringResource(feed.mode.labelRes),
                style = MaterialTheme.typography.labelLarge,
                color = if (feed.mode == SurfaceMode.BLOCK) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        supporting = {
            SupportingLines(
                stringResource(
                    R.string.shorts_feed_counts,
                    pluralStringResource(R.plurals.shortform_viewed, feed.viewed, feed.viewed),
                    pluralStringResource(R.plurals.widget_blocked_small, feed.blocked, feed.blocked),
                ),
                queued,
            )
        },
    )
}

/** What a feed does, with each choice explained. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedModeSheet(feed: FeedRow, strict: Boolean, onDismiss: () -> Unit, onPick: (SurfaceMode) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        FeedModeOptions(feed, strict, onPick)
    }
}

@Composable
internal fun FeedModeOptions(feed: FeedRow, strict: Boolean, onPick: (SurfaceMode) -> Unit) {
    Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
        Text(feed.label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        Column(Modifier.selectableGroup()) {
            listOf(SurfaceMode.BLOCK, SurfaceMode.COUNT, SurfaceMode.OFF).forEach { mode ->
                val selected = feed.mode == mode
                val notes = listOfNotNull(
                    stringResource(mode.bodyRes),
                    when {
                        feed.pending?.mode == mode -> stringResource(R.string.shorts_mode_starts_tomorrow)
                        selected && feed.pending != null -> stringResource(R.string.shorts_mode_keep)
                        strict && mode.ordinalLooserThan(feed.mode) -> stringResource(R.string.shorts_mode_would_wait)
                        else -> null
                    },
                )
                GroupItem(
                    headline = stringResource(mode.labelRes),
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .selectable(selected = selected, role = Role.RadioButton, onClick = { onPick(mode) }),
                    leading = { RadioButton(selected = selected, onClick = null) },
                    supporting = { SupportingLines(*notes.toTypedArray()) },
                )
            }
        }
    }
}

/** Block is stricter than Count, which is stricter than Off. */
private fun SurfaceMode.ordinalLooserThan(other: SurfaceMode): Boolean {
    fun rank(m: SurfaceMode) = when (m) {
        SurfaceMode.BLOCK -> 2
        SurfaceMode.COUNT -> 1
        SurfaceMode.OFF -> 0
    }
    return rank(this) < rank(other)
}

/** Today's count against the goal, with the goal right there to change. */
@Composable
private fun CountCard(s: ShortsState, onGoal: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val over = s.viewed > s.goal
    GroupCard {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val spoken = listOf(
                pluralStringResource(R.plurals.widget_viewed_spoken, s.viewed, s.viewed),
                pluralStringResource(R.plurals.widget_blocked_spoken, s.blocked, s.blocked),
            ).joinToString()
            Row(
                Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
                horizontalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                Figure(s.viewed, stringResource(R.string.widget_viewed), if (over) colors.error else colors.onSurface)
                Figure(s.blocked, stringResource(R.string.widget_blocked), colors.onSurface)
            }
            LinearProgressIndicator(
                progress = { (s.viewed.toFloat() / s.goal).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = if (over) colors.error else colors.primary,
                trackColor = colors.surfaceContainerHighest,
                drawStopIndicator = {},
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.shortform_goal), style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (over) stringResource(R.string.widget_over_goal, s.goal) else stringResource(R.string.shortform_goal_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (over) colors.error else colors.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onGoal(s.goal - ShortsViewModel.GOAL_STEP) }, enabled = s.goal > ShortsViewModel.MIN_GOAL) {
                    Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.action_decrease))
                }
                val goalSpoken = pluralStringResource(R.plurals.shortform_goal_spoken, s.goal, s.goal)
                Text(s.goal.toString(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { stateDescription = goalSpoken })
                IconButton(onClick = { onGoal(s.goal + ShortsViewModel.GOAL_STEP) }, enabled = s.goal < ShortsViewModel.MAX_GOAL) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_increase))
                }
            }
        }
    }
}

@Composable
private fun Figure(value: Int, label: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(value.toString(), style = MaterialTheme.typography.displaySmall, color = color)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WatchTimeDialog(state: WatchTimeState, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var minutes by rememberSaveable { mutableIntStateOf(state.pending?.first ?: state.limitMin) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.watch_time_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.watch_time_help))
                StepSlider(stringResource(R.string.watch_time_per_day), WatchAllowance.STEPS, minutes) { minutes = it }
                val note = when {
                    minutes == 0 -> R.string.watch_time_zero
                    state.strict && state.everSet && minutes > state.limitMin -> R.string.watch_time_strict
                    state.strict && !state.everSet -> R.string.watch_time_first
                    else -> null
                }
                note?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(minutes) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

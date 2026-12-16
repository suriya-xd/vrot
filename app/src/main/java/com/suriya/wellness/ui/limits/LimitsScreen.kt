package com.suriya.wellness.ui.limits

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.shortform.SurfaceModes
import com.suriya.wellness.ui.components.EmptyStateCard
import com.suriya.wellness.ui.components.TabScaffold
import com.suriya.wellness.ui.usage.SectionTitle
import com.suriya.wellness.data.shortform.PendingSurface
import com.suriya.wellness.data.timers.TimerStatus
import com.suriya.wellness.ui.format.shortDayName
import com.suriya.wellness.ui.format.shortTime
import com.suriya.wellness.ui.timers.TimerConfigSheet
import com.suriya.wellness.ui.timers.leftText
import com.suriya.wellness.ui.timers.pendingText
import com.suriya.wellness.ui.timers.timerSummary
import com.suriya.wellness.ui.usage.AppIcon
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun LimitsScreen(onOpenSettings: () -> Unit, onAddApp: () -> Unit, viewModel: LimitsViewModel = hiltViewModel()) {
    val surfaces by viewModel.surfaces.collectAsStateWithLifecycle()
    val timed by viewModel.timed.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var editingTimer by rememberSaveable { mutableStateOf<String?>(null) }

    TabScaffold(
        title = stringResource(R.string.tab_limits),
        onOpenSettings = onOpenSettings,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddApp,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.limits_add_app)) },
            )
        },
    ) {
        item(key = "timed_title") { SectionTitle(stringResource(R.string.limits_timed_apps)) }
        val timedRows = timed
        if (timedRows != null && timedRows.isEmpty()) {
            item(key = "timed_empty") {
                EmptyStateCard(
                    icon = Icons.Outlined.Timer,
                    title = stringResource(R.string.limits_empty_title),
                    body = stringResource(R.string.limits_empty_body),
                )
            }
        } else if (timedRows != null) {
            item(key = "timed") {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    timedRows.forEachIndexed { i, row ->
                        if (i > 0) HorizontalDivider()
                        TimedItem(
                            row,
                            onClick = { editingTimer = row.app.config.packageName },
                            onEnabled = { viewModel.setEnabled(row.app.config.packageName, it) },
                        )
                    }
                }
            }
        }
        item(key = "shortform_title") { SectionTitle(stringResource(R.string.limits_shortform)) }
        val rows = surfaces ?: return@TabScaffold
        item(key = "shortform") {
            OutlinedCard(Modifier.fillMaxWidth()) {
                rows.forEachIndexed { i, row ->
                    if (i > 0) HorizontalDivider()
                    SurfaceItem(row, onMode = { viewModel.setMode(row.rule.id, it) }, onEditPauses = { editing = row.rule.id })
                }
            }
        }
    }

    editingTimer?.let { pkg -> TimerConfigSheet(pkg, onDismiss = { editingTimer = null }) }

    run {
        val row = surfaces?.firstOrNull { it.rule.id == editing } ?: return@run
        BypassLimitDialog(
            label = row.rule.label,
            initial = row.setting.dailyBypassLimit,
            onDismiss = { editing = null },
            onSave = {
                viewModel.setBypassLimit(row, it)
                editing = null
            },
        )
    }
}

@Composable
private fun TimedItem(row: TimedRow, onClick: () -> Unit, onEnabled: (Boolean) -> Unit) {
    val config = row.app.config
    val pending = row.app.pending
    val summary = timerSummary(config)
    val status = when (val s = row.status) {
        is TimerStatus.Locked -> stringResource(R.string.timer_locked_until, s.untilWall.shortTime(ZoneId.systemDefault()))
        is TimerStatus.InSession -> leftText(s.remainingMs).visual
        TimerStatus.None -> null
    }
    val lines = listOfNotNull(
        if (config.enabled) null else stringResource(R.string.timer_off),
        status,
        pending?.let { pendingText(it) },
    )
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { AppIcon(config.packageName) },
        supportingContent = {
            Column {
                Text(summary.visual, modifier = Modifier.semantics { contentDescription = summary.spoken })
                if (lines.isNotEmpty()) Text(lines.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        trailingContent = {
            // Shows where the switch is heading: a deferred "off" reads as off, and turning it back on cancels it.
            Switch(
                checked = (pending?.config ?: config).enabled,
                onCheckedChange = onEnabled,
                modifier = Modifier.semantics { contentDescription = row.label },
            )
        },
    ) { Text(row.label) }
}

@Composable
private fun SurfaceItem(row: SurfaceRow, onMode: (SurfaceMode) -> Unit, onEditPauses: () -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(row.rule.label, style = MaterialTheme.typography.titleMedium)
        val details = buildList {
            if (!row.installed) add(stringResource(R.string.limits_not_installed))
            if (row.setting.mode == SurfaceMode.BLOCK) add(pluralStringResource(R.plurals.limits_blocked_today, row.blockedToday, row.blockedToday))
            row.pending?.let { add(surfacePendingText(it)) }
        }
        if (details.isNotEmpty()) {
            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val options = listOf(
            SurfaceMode.BLOCK to R.string.surface_mode_block,
            SurfaceMode.COUNT to R.string.surface_mode_count,
            SurfaceMode.OFF to R.string.surface_mode_off,
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, (mode, label) ->
                SegmentedButton(
                    selected = row.setting.mode == mode,
                    onClick = { onMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(stringResource(label)) }
            }
        }
        if (row.setting.mode == SurfaceMode.BLOCK) {
            val limit = row.setting.dailyBypassLimit
            TextButton(onClick = onEditPauses) {
                Text(
                    if (limit == 0) stringResource(R.string.limits_pauses_none)
                    else pluralStringResource(R.plurals.limits_pauses, limit, limit),
                )
            }
        }
    }
}

@Composable
private fun surfacePendingText(pending: PendingSurface): String {
    val day = runCatching { LocalDate.parse(pending.effectiveFrom).shortDayName() }.getOrDefault(pending.effectiveFrom)
    val mode = stringResource(
        when (pending.mode) {
            SurfaceMode.BLOCK -> R.string.surface_mode_block
            SurfaceMode.COUNT -> R.string.surface_mode_count
            SurfaceMode.OFF -> R.string.surface_mode_off
        },
    )
    val pauses = if (pending.dailyBypassLimit == 0) stringResource(R.string.limits_pauses_none)
    else pluralStringResource(R.plurals.limits_pauses, pending.dailyBypassLimit, pending.dailyBypassLimit)
    return stringResource(R.string.limits_surface_pending, mode, pauses, day)
}

@Composable
private fun BypassLimitDialog(label: String, initial: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var value by rememberSaveable { mutableIntStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.limits_pauses_title, label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.limits_pauses_body))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    IconButton(onClick = { value-- }, enabled = value > 0) {
                        Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.action_decrease))
                    }
                    val perDay = pluralStringResource(R.plurals.limits_pauses_per_day, value, value)
                    Text(
                        value.toString(),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { stateDescription = perDay },
                    )
                    IconButton(onClick = { value++ }, enabled = value < SurfaceModes.MAX_BYPASSES_PER_DAY) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_increase))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

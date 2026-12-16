package com.suriya.wellness.ui.timers

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.data.strict.EditResult
import com.suriya.wellness.data.timers.TimedAppConfig
import com.suriya.wellness.ui.format.shortTime
import com.suriya.wellness.ui.usage.AppIcon
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import kotlin.math.roundToInt

/**
 * Timer config (spec: Screens 5): session, cooldown and reset gap sliders that snap to useful
 * values, warning, active days and an optional time window. [onDone] gets the save result.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerConfigSheet(
    packageName: String,
    onDismiss: () -> Unit,
    onDone: (EditResult) -> Unit = { onDismiss() },
) {
    val viewModel: TimerConfigViewModel = hiltViewModel(key = "timer-$packageName")
    LaunchedEffect(packageName) { viewModel.load(packageName) }
    val ui by viewModel.ui.collectAsStateWithLifecycle()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val current = ui?.takeIf { it.packageName == packageName } ?: return@ModalBottomSheet
        TimerConfigContent(
            ui = current,
            onEdit = viewModel::edit,
            onCooldown = viewModel::setCooldown,
            onCancelPending = viewModel::cancelPending,
            onSave = { viewModel.save(onDone) },
            onRemove = { viewModel.remove(onDone) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimerConfigContent(
    ui: TimerConfigUi,
    onEdit: ((TimedAppConfig) -> TimedAppConfig) -> Unit,
    onCooldown: (Int) -> Unit,
    onCancelPending: () -> Unit,
    onSave: () -> Unit,
    onRemove: () -> Unit,
) {
    val c = ui.draft
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { AppIcon(ui.packageName) },
            supportingContent = { Text(stringResource(if (ui.isNew) R.string.timer_new else R.string.timer_edit)) },
        ) { Text(ui.label, style = MaterialTheme.typography.titleLarge) }

        ui.lockedUntilWall?.let { until ->
            Note(Icons.Outlined.Lock, stringResource(R.string.timer_locked_note, until.shortTime(ZoneId.systemDefault())))
        }
        ui.pending?.let { pending ->
            Note(Icons.Outlined.Info, pendingText(pending)) {
                TextButton(onClick = onCancelPending) { Text(stringResource(R.string.timer_pending_cancel)) }
            }
        }

        if (!ui.isNew) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.timer_enabled), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(checked = c.enabled, onCheckedChange = { on -> onEdit { it.copy(enabled = on) } })
            }
        }

        StepSlider(stringResource(R.string.timer_session), TimedAppConfig.SESSION_STEPS, c.sessionMin) { m -> onEdit { it.copy(sessionMin = m) } }
        StepSlider(stringResource(R.string.timer_cooldown), TimedAppConfig.COOLDOWN_STEPS, c.cooldownMin, onChange = onCooldown)
        // The two times are the whole idea; everything else has a sensible default.
        // Open already when one of those was changed, so it isn't hidden.
        var more by rememberSaveable { mutableStateOf(c.hasAdvanced) }
        TextButton(onClick = { more = !more }) {
            Icon(if (more) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
            Text(stringResource(if (more) R.string.timer_less else R.string.timer_more), Modifier.padding(start = 8.dp))
        }
        if (more) {
            StepSlider(
                stringResource(R.string.timer_reset_gap),
                TimedAppConfig.COOLDOWN_STEPS,
                c.resetGapMin,
                help = stringResource(R.string.timer_reset_gap_help),
            ) { m -> onEdit { it.copy(resetGapMin = m) } }

            Text(stringResource(R.string.timer_warn), style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TimedAppConfig.WARN_STEPS.forEachIndexed { i, minutes ->
                    SegmentedButton(
                        selected = c.warnMin == minutes,
                        onClick = { onEdit { it.copy(warnMin = minutes) } },
                        shape = SegmentedButtonDefaults.itemShape(i, TimedAppConfig.WARN_STEPS.size),
                    ) { Text(warnLabel(minutes), maxLines = 1) }
                }
            }

            Text(stringResource(R.string.timer_days), style = MaterialTheme.typography.titleMedium)
            val locale = LocalConfiguration.current.locales[0]
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DayOfWeek.entries.forEach { day ->
                    val bit = 1 shl (day.value - 1)
                    val on = c.activeDaysMask and bit != 0
                    FilterChip(
                        selected = on,
                        // At least one day stays on: a timer active on no day would just be off.
                        onClick = { onEdit { if (on && it.activeDaysMask == bit) it else it.copy(activeDaysMask = it.activeDaysMask xor bit) } },
                        label = { Text(day.getDisplayName(TextStyle.SHORT, locale)) },
                        modifier = Modifier.semantics { contentDescription = day.getDisplayName(TextStyle.FULL, locale) },
                    )
                }
            }

            TimeWindow(c, onEdit)
        }

        if (ui.defers) Note(Icons.Outlined.Info, stringResource(R.string.timer_strict_note))

        Button(onClick = onSave, enabled = ui.isNew || ui.changed, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (ui.isNew) R.string.timer_add else R.string.action_save))
        }
        val removalWaiting = ui.pending != null && ui.pending.config == null
        if (!ui.isNew && !removalWaiting) {
            OutlinedButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.timer_remove))
            }
        }
    }
}

/** A slider over [steps] (minutes) that snaps to each one. */
@Composable
internal fun StepSlider(title: String, steps: List<Int>, minutes: Int, help: String? = null, onChange: (Int) -> Unit) {
    // A stored value between stops (e.g. from an older build) shows at the nearest stop.
    val index = steps.indices.minBy { kotlin.math.abs(steps[it] - minutes) }
    val value = minutesText(minutes)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(value.visual, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clearAndSetSemantics { })
        }
        help?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Slider(
            value = index.toFloat(),
            onValueChange = { onChange(steps[it.roundToInt().coerceIn(steps.indices)]) },
            valueRange = 0f..steps.lastIndex.toFloat(),
            steps = steps.size - 2,
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = value.spoken
            },
        )
    }
}

@Composable
private fun TimeWindow(c: TimedAppConfig, onEdit: ((TimedAppConfig) -> TimedAppConfig) -> Unit) {
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val formatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    fun label(minute: Int) = LocalTime.of(minute / 60, minute % 60).format(formatter)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.timer_window), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.timer_window_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = c.hasWindow,
            onCheckedChange = { on ->
                onEdit { if (on) it.copy(windowStart = DEFAULT_START, windowEnd = DEFAULT_END) else it.copy(windowStart = null, windowEnd = null) }
            },
        )
    }
    val start = c.windowStart
    val end = c.windowEnd
    if (start != null && end != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picking = "start" }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.timer_window_from, label(start)))
            }
            OutlinedButton(onClick = { picking = "end" }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.timer_window_to, label(end)))
            }
        }
        picking?.let { which ->
            TimeDialog(
                initial = if (which == "start") start else end,
                onDismiss = { picking = null },
                onPick = { minute ->
                    onEdit { if (which == "start") it.copy(windowStart = minute) else it.copy(windowEnd = minute) }
                    picking = null
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val state = rememberTimePickerState(initial / 60, initial % 60, is24Hour = DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun Note(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, action: (@Composable () -> Unit)? = null) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null)
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            action?.invoke()
        }
    }
}

private const val DEFAULT_START = 9 * 60
private const val DEFAULT_END = 17 * 60

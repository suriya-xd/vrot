package com.suriya.wellness.ui.appdetail

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import com.suriya.wellness.ui.timers.TimerConfigSheet
import com.suriya.wellness.ui.timers.pendingText
import com.suriya.wellness.ui.timers.timerSummary
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.data.timers.TimedApp
import com.suriya.wellness.ui.components.DetailScaffold
import com.suriya.wellness.ui.components.GroupList
import com.suriya.wellness.ui.components.GroupItem
import com.suriya.wellness.ui.format.durationText
import com.suriya.wellness.ui.format.mediumDate
import com.suriya.wellness.ui.format.shortDayName
import com.suriya.wellness.ui.format.shortTime
import com.suriya.wellness.ui.usage.BarChart
import com.suriya.wellness.ui.usage.ChartBar
import com.suriya.wellness.ui.usage.LabeledDuration
import com.suriya.wellness.ui.usage.UsageHeroCard
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun AppDetailScreen(onBack: () -> Unit, viewModel: AppDetailViewModel = hiltViewModel()) {
    val label by viewModel.label.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    var editingTimer by rememberSaveable { mutableStateOf(false) }

    if (editingTimer) TimerConfigSheet(viewModel.packageName, onDismiss = { editingTimer = false })

    AppDetailContent(
        label = label,
        state = state,
        timer = timer,
        canTime = viewModel.canTime,
        dayLabel = if (viewModel.isToday) stringResource(R.string.period_today) else viewModel.date.mediumDate(),
        onBack = onBack,
        onPeriod = viewModel::select,
        onEditTimer = { editingTimer = true },
    )
}

@Composable
internal fun AppDetailContent(
    label: String,
    state: AppDetailState?,
    timer: TimedApp?,
    canTime: Boolean,
    dayLabel: String,
    onBack: () -> Unit,
    onPeriod: (AppDetailPeriod) -> Unit,
    onEditTimer: () -> Unit,
) {
    DetailScaffold(title = label, onBack = onBack) {
        val current = state ?: return@DetailScaffold
        item(key = "period") {
            val options = listOf(
                AppDetailPeriod.DAY to dayLabel,
                AppDetailPeriod.WEEK to stringResource(R.string.period_7_days),
                AppDetailPeriod.MONTH to stringResource(R.string.period_30_days),
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { i, (period, text) ->
                    SegmentedButton(
                        selected = current.period == period,
                        onClick = { onPeriod(period) },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    ) { Text(text, maxLines = 1) }
                }
            }
        }
        item(key = "hero") {
            UsageHeroCard(
                caption = stringResource(R.string.detail_total),
                totalMs = current.totalMs,
                secondary = current.dailyAverageMs?.let { avg -> { LabeledDuration(stringResource(R.string.daily_average), avg) } },
                content = {
                    if (current.period == AppDetailPeriod.DAY) HourlyChart(current.hourly) else DailyChart(current.daily)
                },
            )
        }
        if (canTime) {
            item(key = "timer") {
                val saved = timer
                if (saved == null) {
                    FilledTonalButton(onClick = onEditTimer, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Timer, contentDescription = null)
                        Text(stringResource(R.string.detail_add_timer), Modifier.padding(start = 8.dp))
                    }
                } else {
                    val summary = timerSummary(saved.config)
                    GroupList {
                        GroupItem(
                            headline = stringResource(R.string.detail_timer),
                            onClick = onEditTimer,
                            leading = { Icon(Icons.Outlined.Timer, contentDescription = null) },
                            supporting = {
                                Text(
                                    listOfNotNull(
                                        summary.visual,
                                        if (saved.config.enabled) null else stringResource(R.string.timer_off),
                                        saved.pending?.let { pendingText(it) },
                                    ).joinToString(" · "),
                                )
                            },
                            trailing = { Text(stringResource(R.string.detail_edit_timer), color = MaterialTheme.colorScheme.primary) },
                        )
                    }
                }
            }
        }
        item(key = "stats") {
            val zone = ZoneId.systemDefault()
            val value: @Composable (String) -> Unit = { Text(it, style = MaterialTheme.typography.titleMedium) }
            GroupList {
                GroupItem(stringResource(R.string.detail_launches), trailing = { value(current.launches.toString()) })
                current.firstUsedAt?.let { t -> GroupItem(stringResource(R.string.detail_first_used), trailing = { value(t.shortTime(zone)) }) }
                current.lastUsedAt?.let { t -> GroupItem(stringResource(R.string.detail_last_used), trailing = { value(t.shortTime(zone)) }) }
            }
        }
    }
}

@Composable
private fun HourlyChart(hourly: List<Long>) {
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    val bars = hourly.mapIndexed { hour, ms ->
        val time = LocalTime.of(hour, 0).format(timeFormat)
        ChartBar(
            value = ms.toFloat(),
            label = if (hour % 6 == 0) time else null,
            description = stringResource(R.string.chart_bar, time, durationText(ms).spoken),
        )
    }
    val readout = selected?.let { h ->
        stringResource(R.string.chart_readout, LocalTime.of(h, 0).format(timeFormat), durationText(hourly[h]).visual)
    } ?: stringResource(R.string.chart_hourly_hint)
    Text(readout, style = MaterialTheme.typography.labelLarge)
    BarChart(
        bars = bars,
        maxLabel = durationText(hourly.maxOrNull() ?: 0).visual,
        selected = selected,
        onBarClick = { selected = if (selected == it) null else it },
    )
}

@Composable
private fun DailyChart(daily: List<Pair<java.time.LocalDate, Long>>) {
    val week = daily.size <= 7
    val bars = daily.mapIndexed { i, (date, ms) ->
        ChartBar(
            value = ms.toFloat(),
            label = when {
                week -> date.shortDayName()
                (daily.lastIndex - i) % 7 == 0 -> date.dayOfMonth.toString()
                else -> null
            },
            description = stringResource(R.string.chart_bar, date.mediumDate(), durationText(ms).spoken),
        )
    }
    BarChart(bars = bars, maxLabel = durationText(daily.maxOfOrNull { it.second } ?: 0).visual)
}

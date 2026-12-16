package com.suriya.wellness.ui.stats

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.permissions.PermissionStatus
import com.suriya.wellness.ui.components.EmptyStateCard
import com.suriya.wellness.ui.components.RefreshWhileResumed
import com.suriya.wellness.ui.components.TabScaffold
import com.suriya.wellness.ui.format.durationText
import com.suriya.wellness.ui.format.fullDate
import com.suriya.wellness.ui.format.mediumDate
import com.suriya.wellness.ui.format.shortDayName
import com.suriya.wellness.ui.usage.AppUsageList
import com.suriya.wellness.ui.usage.BarChart
import com.suriya.wellness.ui.usage.ChartBar
import com.suriya.wellness.ui.usage.LabeledDuration
import com.suriya.wellness.ui.usage.SectionTitle
import com.suriya.wellness.ui.usage.UsageHeroCard
import java.time.LocalDate

@Composable
fun StatsScreen(
    status: PermissionStatus,
    onOpenSettings: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenApp: (String, LocalDate, StatsMode) -> Unit,
    onOpenShortform: () -> Unit,
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    RefreshWhileResumed(status.usageAccess) { if (status.usageAccess) viewModel.load() }

    TabScaffold(title = stringResource(R.string.tab_stats), onOpenSettings = onOpenSettings) {
        item(key = "shortform") {
            androidx.compose.material3.OutlinedCard(onClick = onOpenShortform, modifier = Modifier.fillMaxWidth()) {
                androidx.compose.material3.ListItem(
                    leadingContent = { Icon(Icons.Outlined.BarChart, contentDescription = null) },
                    supportingContent = { Text(stringResource(R.string.stats_shortform_body)) },
                ) { Text(stringResource(R.string.shortform_title)) }
            }
        }
        if (!status.usageAccess) {
            item(key = "no_access") {
                EmptyStateCard(
                    icon = Icons.Outlined.BarChart,
                    title = stringResource(R.string.stats_no_access_title),
                    body = stringResource(R.string.stats_no_access_body),
                )
            }
            return@TabScaffold
        }
        val current = state ?: return@TabScaffold
        item(key = "mode") {
            val options = listOf(StatsMode.WEEK to R.string.stats_week, StatsMode.MONTH to R.string.stats_month)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { i, (mode, text) ->
                    SegmentedButton(
                        selected = current.mode == mode,
                        onClick = { viewModel.setMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    ) { Text(stringResource(text)) }
                }
            }
        }
        item(key = "range") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (current.mode == StatsMode.WEEK) {
                    IconButton(onClick = { viewModel.shiftWeek(-1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.stats_prev_week))
                    }
                }
                Text(
                    stringResource(R.string.stats_range, current.from.mediumDate(), current.to.mediumDate()),
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                if (current.mode == StatsMode.WEEK) {
                    IconButton(onClick = { viewModel.shiftWeek(1) }, enabled = current.weekOffset < 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.stats_next_week))
                    }
                }
            }
        }
        item(key = "chart") {
            UsageHeroCard(
                caption = stringResource(R.string.stats_total),
                totalMs = current.totalMs,
                secondary = { LabeledDuration(stringResource(R.string.daily_average), current.dailyAverageMs) },
                content = {
                    val week = current.mode == StatsMode.WEEK
                    val bars = current.days.mapIndexed { i, day ->
                        ChartBar(
                            value = day.totalMs.toFloat(),
                            label = when {
                                week -> day.date.shortDayName()
                                (current.days.lastIndex - i) % 7 == 0 -> day.date.dayOfMonth.toString()
                                else -> null
                            },
                            description = stringResource(R.string.chart_bar_open_day, day.date.fullDate(), durationText(day.totalMs).spoken),
                        )
                    }
                    Text(stringResource(R.string.stats_tap_hint), style = MaterialTheme.typography.labelLarge)
                    BarChart(
                        bars = bars,
                        maxLabel = durationText(current.days.maxOfOrNull { it.totalMs } ?: 0).visual,
                        onBarClick = { i ->
                            val date = current.days[i].date
                            if (!date.isAfter(current.today)) onOpenDay(date)
                        },
                    )
                },
            )
        }
        if (current.topApps.isNotEmpty()) {
            item(key = "top_title") { SectionTitle(stringResource(R.string.stats_top_apps)) }
            item(key = "top") {
                val end = minOf(current.to, current.today)
                AppUsageList(current.topApps, onClick = { onOpenApp(it.packageName, end, current.mode) })
            }
        }
    }
}

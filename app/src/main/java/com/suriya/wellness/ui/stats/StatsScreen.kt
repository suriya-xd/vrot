package com.suriya.wellness.ui.stats

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.permissions.PermissionKind
import com.suriya.wellness.permissions.PermissionStatus
import com.suriya.wellness.ui.components.MissingPermissionsCard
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

enum class StatsSection(val title: Int) { SCREEN_TIME(R.string.stats_screen_time), SHORTS(R.string.tab_shorts) }

class StatsActions(
    val onOpenSettings: () -> Unit,
    val onOpenDay: (LocalDate) -> Unit,
    val onOpenApp: (String, LocalDate, StatsMode) -> Unit,
)

/** History only: screen time and short videos, each behind its own tab. */
@Composable
fun StatsScreen(
    status: PermissionStatus,
    actions: StatsActions,
    viewModel: StatsViewModel = hiltViewModel(),
    shortsViewModel: ShortsHistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val shorts by shortsViewModel.history.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf(StatsSection.SCREEN_TIME) }
    RefreshWhileResumed(status.usageAccess) { if (status.usageAccess) viewModel.load() }
    StatsContent(status, section, { section = it }, state, shorts, actions, viewModel::setMode, viewModel::shiftWeek)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatsContent(
    status: PermissionStatus,
    section: StatsSection,
    onSection: (StatsSection) -> Unit,
    state: StatsState?,
    shorts: ShortsHistory?,
    actions: StatsActions,
    onMode: (StatsMode) -> Unit,
    onShiftWeek: (Int) -> Unit,
) {
    TabScaffold(
        title = stringResource(R.string.tab_stats),
        onOpenSettings = actions.onOpenSettings,
        header = {
            PrimaryTabRow(selectedTabIndex = section.ordinal) {
                StatsSection.entries.forEach { s ->
                    Tab(
                        selected = section == s,
                        onClick = { onSection(s) },
                        text = { Text(stringResource(s.title)) },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        },
    ) {
        when (section) {
            StatsSection.SHORTS -> shorts?.let { shortsHistory(it) }
            StatsSection.SCREEN_TIME ->
                if (!status.usageAccess) {
                    item(key = "no_access") { MissingPermissionsCard(listOf(PermissionKind.USAGE_ACCESS)) }
                } else {
                    state?.let { screenTime(it, actions, onMode, onShiftWeek) }
                }
        }
    }
}

private fun LazyListScope.screenTime(current: StatsState, actions: StatsActions, onMode: (StatsMode) -> Unit, onShiftWeek: (Int) -> Unit) {
    item(key = "mode") {
        val options = listOf(StatsMode.WEEK to R.string.stats_week, StatsMode.MONTH to R.string.period_30_days)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, (mode, text) ->
                SegmentedButton(
                    selected = current.mode == mode,
                    onClick = { onMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(stringResource(text)) }
            }
        }
    }
    item(key = "range") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (current.mode == StatsMode.WEEK) {
                IconButton(onClick = { onShiftWeek(-1) }) {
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
                IconButton(onClick = { onShiftWeek(1) }, enabled = current.weekOffset < 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.stats_next_week))
                }
            }
        }
    }
    item(key = "chart") {
        UsageHeroCard(
            // The average is the comparable number: a total depends on how much of the week has passed.
            caption = stringResource(R.string.daily_average),
            totalMs = current.dailyAverageMs,
            secondary = { LabeledDuration(stringResource(R.string.stats_total), current.totalMs) },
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
                BarChart(
                    bars = bars,
                    maxLabel = durationText(current.days.maxOfOrNull { it.totalMs } ?: 0).visual,
                    onBarClick = { i ->
                        val date = current.days[i].date
                        if (!date.isAfter(current.today)) actions.onOpenDay(date)
                    },
                )
                Text(
                    stringResource(R.string.stats_tap_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
    }
    if (current.topApps.isNotEmpty()) {
        item(key = "top_title") { SectionTitle(stringResource(R.string.today_most_used)) }
        item(key = "top") {
            val end = minOf(current.to, current.today)
            AppUsageList(current.topApps, onClick = { actions.onOpenApp(it.packageName, end, current.mode) })
        }
    }
}

package com.suriya.wellness.ui.shortform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.ui.components.DetailScaffold
import com.suriya.wellness.ui.format.fullDayName
import com.suriya.wellness.ui.format.shortDayName
import com.suriya.wellness.ui.usage.BarChart
import com.suriya.wellness.ui.usage.ChartBar
import com.suriya.wellness.ui.usage.SectionTitle

/** Short-form stats (spec: Screens 8): today per surface, 7-day Viewed chart, daily goal. */
@Composable
fun ShortformStatsScreen(onBack: () -> Unit, viewModel: ShortformStatsViewModel = hiltViewModel()) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()

    DetailScaffold(title = stringResource(R.string.shortform_title), onBack = onBack) {
        val s = stats ?: return@DetailScaffold
        item(key = "today") { ShortsTodayCard(s.viewedToday, s.blockedToday, s.goal) }
        item(key = "week_title") { SectionTitle(stringResource(R.string.shortform_week)) }
        item(key = "week") {
            var selected by rememberSaveable { mutableStateOf<Int?>(null) }
            val bars = s.week.map { (date, viewed) ->
                ChartBar(
                    value = viewed.toFloat(),
                    label = date.shortDayName(),
                    description = pluralStringResource(R.plurals.shortform_day_spoken, viewed, date.fullDayName(), viewed),
                )
            }
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val shown = selected?.let { s.week.getOrNull(it) }
                    Text(
                        if (shown != null) pluralStringResource(R.plurals.shortform_day_spoken, shown.second, shown.first.fullDayName(), shown.second)
                        else pluralStringResource(R.plurals.shortform_week_total, s.week.sumOf { it.second }, s.week.sumOf { it.second }),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    BarChart(
                        bars = bars,
                        maxLabel = s.week.maxOf { it.second }.takeIf { it > 0 }?.toString(),
                        selected = selected,
                        onBarClick = { selected = if (selected == it) null else it },
                    )
                }
            }
        }
        if (s.surfaces.isNotEmpty()) {
            item(key = "surfaces_title") { SectionTitle(stringResource(R.string.shortform_by_surface)) }
            item(key = "surfaces") {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    s.surfaces.forEachIndexed { i, surface ->
                        if (i > 0) HorizontalDivider()
                        ListItem(
                            supportingContent = {
                                Text(
                                    stringResource(
                                        when (surface.mode) {
                                            SurfaceMode.BLOCK -> R.string.surface_mode_block
                                            SurfaceMode.COUNT -> R.string.surface_mode_count
                                            SurfaceMode.OFF -> R.string.surface_mode_off
                                        },
                                    ),
                                )
                            },
                            trailingContent = {
                                Text(
                                    pluralStringResource(R.plurals.shortform_viewed, surface.viewed, surface.viewed) + " · " +
                                        pluralStringResource(R.plurals.widget_blocked_small, surface.blocked, surface.blocked),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            },
                        ) { Text(surface.label) }
                    }
                }
            }
        }
        item(key = "goal") { GoalCard(s.goal, onChange = viewModel::setGoal) }
    }
}

@Composable
private fun GoalCard(goal: Int, onChange: (Int) -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.shortform_goal), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.shortform_goal_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val step = ShortformStatsViewModel.GOAL_STEP
            IconButton(onClick = { onChange(goal - step) }, enabled = goal > ShortformStatsViewModel.MIN_GOAL) {
                Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.action_decrease))
            }
            val spoken = pluralStringResource(R.plurals.shortform_goal_spoken, goal, goal)
            Text(
                goal.toString(),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { stateDescription = spoken },
            )
            IconButton(onClick = { onChange(goal + step) }, enabled = goal < ShortformStatsViewModel.MAX_GOAL) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_increase))
            }
        }
    }
}

/** Viewed with progress toward the goal, and Blocked (also used on Today). */
@Composable
fun ShortsTodayCard(viewed: Int, blocked: Int, goal: Int, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val over = viewed > goal
    val content: @Composable () -> Unit = {
        val spoken = listOf(
            pluralStringResource(R.plurals.widget_viewed_spoken, viewed, viewed),
            pluralStringResource(R.plurals.widget_blocked_spoken, blocked, blocked),
            if (over) stringResource(R.string.widget_over_goal, goal) else stringResource(R.string.shortform_goal_of, goal),
        ).joinToString(", ")
        Column(
            Modifier.padding(16.dp).clearAndSetSemantics { contentDescription = spoken },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.shortform_today_caption), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column {
                    Text(
                        viewed.toString(),
                        style = MaterialTheme.typography.displaySmall,
                        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                    Text(stringResource(R.string.widget_viewed), style = MaterialTheme.typography.bodyMedium)
                }
                Column {
                    Text(blocked.toString(), style = MaterialTheme.typography.displaySmall)
                    Text(stringResource(R.string.widget_blocked), style = MaterialTheme.typography.bodyMedium)
                }
            }
            androidx.compose.material3.LinearProgressIndicator(
                progress = { (viewed.toFloat() / goal).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            Text(
                if (over) stringResource(R.string.widget_over_goal, goal) else stringResource(R.string.shortform_goal_of, goal),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (onClick != null) {
        androidx.compose.material3.ElevatedCard(onClick = onClick, modifier = modifier.fillMaxWidth()) { content() }
    } else {
        androidx.compose.material3.ElevatedCard(modifier = modifier.fillMaxWidth()) { content() }
    }
}

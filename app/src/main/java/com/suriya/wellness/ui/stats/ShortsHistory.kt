package com.suriya.wellness.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.R
import com.suriya.wellness.data.shortform.ShortformRepository
import com.suriya.wellness.ui.components.EmptyStateCard
import com.suriya.wellness.ui.components.GroupCard
import com.suriya.wellness.ui.components.GroupList
import com.suriya.wellness.ui.components.GroupItem
import com.suriya.wellness.ui.format.fullDayName
import com.suriya.wellness.ui.format.shortDayName
import com.suriya.wellness.ui.usage.AppIcon
import com.suriya.wellness.ui.usage.BarChart
import com.suriya.wellness.ui.usage.ChartBar
import com.suriya.wellness.ui.usage.SectionTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class FeedTotal(val label: String, val packageName: String, val viewed: Int, val blocked: Int)

data class ShortsHistory(
    /** Last 7 days, oldest first, with Viewed summed over feeds. */
    val week: List<Pair<LocalDate, Int>>,
    /** The same 7 days per feed, most viewed first; feeds with nothing are left out. */
    val feeds: List<FeedTotal>,
)

@HiltViewModel
class ShortsHistoryViewModel @Inject constructor(shortform: ShortformRepository) : ViewModel() {
    private val today = shortform.today()

    val history: StateFlow<ShortsHistory?> = combine(shortform.surfaces, shortform.observeDays(today.minusDays(6), today)) { surfaces, rows ->
        val byDate = rows.groupBy { it.date }.mapValues { (_, list) -> list.sumOf { it.viewed } }
        val byRule = rows.groupBy { it.ruleId }
        ShortsHistory(
            week = (6 downTo 0).map { back -> today.minusDays(back.toLong()).let { it to (byDate[it.toString()] ?: 0) } },
            feeds = surfaces.mapNotNull { (rule, _) ->
                val list = byRule[rule.id].orEmpty()
                FeedTotal(rule.label, rule.packageName, list.sumOf { it.viewed }, list.sumOf { it.blocked }).takeIf { it.viewed + it.blocked > 0 }
            }.sortedByDescending { it.viewed },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

internal fun LazyListScope.shortsHistory(history: ShortsHistory) {
    if (history.feeds.isEmpty()) {
        item(key = "shorts_empty") {
            EmptyStateCard(
                icon = Icons.Outlined.SmartDisplay,
                title = stringResource(R.string.stats_shorts_empty_title),
                body = stringResource(R.string.stats_shorts_empty_body),
            )
        }
        return
    }
    item(key = "shorts_week") {
        var selected by rememberSaveable { mutableStateOf<Int?>(null) }
        val total = history.week.sumOf { it.second }
        val shown = selected?.let { history.week.getOrNull(it) }
        GroupCard {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    shown?.first?.fullDayName() ?: stringResource(R.string.period_last_7_days),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val count = shown?.second ?: total
                Text(pluralStringResource(R.plurals.shortform_viewed, count, count), style = MaterialTheme.typography.displaySmall)
                BarChart(
                    bars = history.week.map { (date, viewed) ->
                        ChartBar(
                            value = viewed.toFloat(),
                            label = date.shortDayName(),
                            description = pluralStringResource(R.plurals.shortform_day_spoken, viewed, date.fullDayName(), viewed),
                        )
                    },
                    modifier = Modifier.padding(top = 16.dp),
                    maxLabel = history.week.maxOf { it.second }.takeIf { it > 0 }?.toString(),
                    selected = selected,
                    onBarClick = { selected = if (selected == it) null else it },
                )
            }
        }
    }
    item(key = "shorts_feeds_title") { SectionTitle(stringResource(R.string.stats_by_feed)) }
    item(key = "shorts_feeds") {
        GroupList {
            history.feeds.forEach { feed ->
                GroupItem(
                    headline = feed.label,
                    leading = { AppIcon(feed.packageName) },
                    supporting = { Text(pluralStringResource(R.plurals.widget_blocked_small, feed.blocked, feed.blocked)) },
                    trailing = {
                        Text(pluralStringResource(R.plurals.shortform_viewed, feed.viewed, feed.viewed), style = MaterialTheme.typography.labelLarge)
                    },
                )
            }
        }
    }
}

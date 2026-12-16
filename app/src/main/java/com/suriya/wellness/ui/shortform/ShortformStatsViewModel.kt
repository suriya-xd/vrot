package com.suriya.wellness.ui.shortform

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.shortform.ShortformRepository
import com.suriya.wellness.widget.WidgetRefresher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class SurfaceToday(val label: String, val mode: SurfaceMode, val viewed: Int, val blocked: Int)

data class ShortformStats(
    val viewedToday: Int,
    val blockedToday: Int,
    val goal: Int,
    val surfaces: List<SurfaceToday>,
    /** Last 7 days, oldest first, with Viewed summed over surfaces. */
    val week: List<Pair<LocalDate, Int>>,
)

@HiltViewModel
class ShortformStatsViewModel @Inject constructor(
    private val shortform: ShortformRepository,
    private val settings: SettingsRepository,
    private val widget: WidgetRefresher,
) : ViewModel() {
    private val today = shortform.today()

    val stats: StateFlow<ShortformStats?> = combine(
        shortform.surfaces,
        shortform.observeDays(today.minusDays(6), today),
        settings.settings.map { it.dailyShortformGoal },
    ) { surfaces, rows, goal ->
        val todayRows = rows.filter { it.date == today.toString() }.associateBy { it.ruleId }
        val perSurface = surfaces.mapNotNull { (rule, setting) ->
            val row = todayRows[rule.id]
            // Surfaces that are off and had nothing today would only be noise.
            if (setting.mode == SurfaceMode.OFF && row == null) null
            else SurfaceToday(rule.label, setting.mode, row?.viewed ?: 0, row?.blocked ?: 0)
        }
        val byDate = rows.groupBy { it.date }.mapValues { (_, list) -> list.sumOf { it.viewed } }
        ShortformStats(
            viewedToday = todayRows.values.sumOf { it.viewed },
            blockedToday = todayRows.values.sumOf { it.blocked },
            goal = goal,
            surfaces = perSurface,
            week = (6 downTo 0).map { back -> today.minusDays(back.toLong()).let { it to (byDate[it.toString()] ?: 0) } },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setGoal(goal: Int) {
        viewModelScope.launch {
            settings.setDailyShortformGoal(goal.coerceIn(MIN_GOAL, MAX_GOAL))
            widget.request()
        }
    }

    companion object {
        const val MIN_GOAL = 5
        const val MAX_GOAL = 200
        const val GOAL_STEP = 5
    }
}

package com.suriya.wellness.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.core.DispatcherProvider
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.data.usage.DayUsage
import com.suriya.wellness.data.usage.UsageRepository
import com.suriya.wellness.ui.format.weekStartOf
import com.suriya.wellness.ui.usage.AppRow
import com.suriya.wellness.ui.usage.toRangeRows
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

enum class StatsMode { WEEK, MONTH }

data class StatsState(
    val mode: StatsMode,
    val weekOffset: Int,
    val from: LocalDate,
    val to: LocalDate,
    val today: LocalDate,
    val days: List<DayUsage>,
    val topApps: List<AppRow>,
) {
    val totalMs: Long get() = days.sumOf { it.totalMs }

    /** Averaged over the days that have happened, so a half-done week isn't diluted. */
    val dailyAverageMs: Long get() = totalMs / days.count { !it.date.isAfter(today) }.coerceAtLeast(1)
}

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val repo: UsageRepository,
    private val settings: SettingsRepository,
    private val appInfo: AppInfoProvider,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow<StatsState?>(null)
    val state: StateFlow<StatsState?> = _state.asStateFlow()

    private var mode = StatsMode.WEEK
    private var weekOffset = 0
    private var loading: Job? = null

    fun setMode(newMode: StatsMode) {
        mode = newMode
        load()
    }

    fun shiftWeek(by: Int) {
        weekOffset = (weekOffset + by).coerceAtMost(0)
        load()
    }

    fun load() {
        loading?.cancel()
        loading = viewModelScope.launch {
            val today = repo.today()
            val (from, to) = when (mode) {
                StatsMode.WEEK -> {
                    val start = weekStartOf(today, settings.settings.first().weekStart).plusWeeks(weekOffset.toLong())
                    start to start.plusDays(6)
                }
                StatsMode.MONTH -> today.minusDays(29) to today
            }
            val days = repo.days(from, to)
            val top = withContext(dispatchers.io) { days.toRangeRows(appInfo).take(TOP_APPS) }
            _state.value = StatsState(mode, weekOffset, from, to, today, days, top)
        }
    }

    private companion object {
        const val TOP_APPS = 10
    }
}

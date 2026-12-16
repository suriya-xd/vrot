package com.suriya.wellness.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.core.DispatcherProvider
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.data.usage.DayUsage
import com.suriya.wellness.data.usage.UsageRepository
import com.suriya.wellness.ui.usage.AppRow
import com.suriya.wellness.ui.usage.toRows
import com.suriya.wellness.core.BootCount
import com.suriya.wellness.core.Clock
import com.suriya.wellness.data.timers.TimerStatus
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.shortform.ShortformRepository
import com.suriya.wellness.data.timers.TimersRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class DayUiState(val day: DayUsage, val rows: List<AppRow>)

/** [watchLeftMs] is null when no daily watch time is set. */
data class ShortsToday(val viewed: Int, val blocked: Int, val goal: Int, val watchLeftMs: Long?)

data class ActiveTimer(val packageName: String, val label: String, val status: TimerStatus)

@HiltViewModel
class TodayViewModel @Inject constructor(
    private val repo: UsageRepository,
    private val appInfo: AppInfoProvider,
    private val dispatchers: DispatcherProvider,
    timers: TimersRepository,
    clock: Clock,
    bootCount: BootCount,
    shortform: ShortformRepository,
    settings: SettingsRepository,
) : ViewModel() {
    /** Today's Viewed / Blocked and the goal, for the Shorts card. */
    val shorts: StateFlow<ShortsToday?> = combine(shortform.observeDaily(shortform.today()), settings.settings) { rows, s ->
        val today = shortform.today()
        val watchLeft = if (s.watch.limitMinOn(today) == 0) null else s.watch.remainingMsOn(today)
        ShortsToday(rows.sumOf { it.viewed }, rows.sumOf { it.blocked }, s.dailyShortformGoal, watchLeft)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Timed apps in a session or locked, for the "Active timers" chips. */
    val activeTimers: StateFlow<List<ActiveTimer>> = combine(timers.apps, timers.states) { apps, states ->
        val byPackage = states.associateBy { it.packageName }
        apps.mapNotNull { app ->
            val pkg = app.config.packageName
            val status = TimerStatus.of(byPackage[pkg], app.config, clock.nowMillis(), clock.elapsedRealtime(), bootCount.current())
            if (status == TimerStatus.None) null else ActiveTimer(pkg, appInfo.label(pkg), status)
        }.sortedBy { it.status !is TimerStatus.Locked }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _state = MutableStateFlow<DayUiState?>(null)
    val state: StateFlow<DayUiState?> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            val day = repo.day(repo.today())
            _state.value = DayUiState(day, withContext(dispatchers.io) { day.toRows(appInfo) })
        }
    }
}

package com.suriya.wellness.ui.appdetail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.suriya.wellness.core.DispatcherProvider
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.data.usage.UsageRepository
import com.suriya.wellness.ui.nav.AppDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import com.suriya.wellness.data.timers.TimedApp
import com.suriya.wellness.data.timers.TimersRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

enum class AppDetailPeriod(val days: Long) { DAY(1), WEEK(7), MONTH(30) }

data class AppDetailState(
    val period: AppDetailPeriod,
    val totalMs: Long,
    val launches: Int,
    /** Average over the days of the period that have happened; null for a single day. */
    val dailyAverageMs: Long?,
    val firstUsedAt: Long?,
    val lastUsedAt: Long?,
    /** DAY: foreground ms per local hour 0–23. */
    val hourly: List<Long>,
    /** WEEK / MONTH: foreground ms per day, oldest first. */
    val daily: List<Pair<LocalDate, Long>>,
)

@HiltViewModel
class AppDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: UsageRepository,
    appInfo: AppInfoProvider,
    private val dispatchers: DispatcherProvider,
    timers: TimersRepository,
) : ViewModel() {

    private val route = savedState.toRoute<AppDetailRoute>()
    val packageName: String = route.packageName
    /** This app's timer, if any; null while loading or when it can never be timed. */
    val canTime: Boolean = route.packageName !in appInfo.neverTimed()
    val timer: StateFlow<TimedApp?> = timers.apps.map { list -> list.firstOrNull { it.config.packageName == route.packageName } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val date: LocalDate = LocalDate.parse(route.date)
    val isToday: Boolean get() = date == repo.today()

    private val _label = MutableStateFlow(packageName)
    val label: StateFlow<String> = _label.asStateFlow()

    private val _state = MutableStateFlow<AppDetailState?>(null)
    val state: StateFlow<AppDetailState?> = _state.asStateFlow()
    private var loading: Job? = null

    private val initialPeriod = AppDetailPeriod.entries.firstOrNull { it.name == route.period } ?: AppDetailPeriod.DAY

    init {
        viewModelScope.launch { _label.value = withContext(dispatchers.io) { appInfo.label(packageName) } }
        select(initialPeriod)
    }

    fun select(period: AppDetailPeriod) {
        loading?.cancel()
        loading = viewModelScope.launch {
            _state.value = if (period == AppDetailPeriod.DAY) loadDay() else loadRange(period)
        }
    }

    private suspend fun loadDay(): AppDetailState {
        val app = repo.day(date).apps[packageName]
        return AppDetailState(
            period = AppDetailPeriod.DAY,
            totalMs = app?.foregroundMs ?: 0,
            launches = app?.launches ?: 0,
            dailyAverageMs = null,
            firstUsedAt = app?.firstUsedAt,
            lastUsedAt = app?.lastUsedAt,
            hourly = (0..23).map { app?.hourlyMs?.get(it) ?: 0L },
            daily = emptyList(),
        )
    }

    private suspend fun loadRange(period: AppDetailPeriod): AppDetailState {
        val days = repo.days(date.minusDays(period.days - 1), date)
        val daily = days.map { it.date to (it.apps[packageName]?.foregroundMs ?: 0L) }
        val total = daily.sumOf { it.second }
        val elapsed = days.count { !it.date.isAfter(repo.today()) }.coerceAtLeast(1)
        return AppDetailState(
            period = period,
            totalMs = total,
            launches = days.sumOf { it.apps[packageName]?.launches ?: 0 },
            dailyAverageMs = total / elapsed,
            firstUsedAt = null,
            lastUsedAt = null,
            hourly = emptyList(),
            daily = daily,
        )
    }
}

package com.suriya.wellness.ui.limits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.core.BootCount
import com.suriya.wellness.core.Clock
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.shortform.PendingSurface
import com.suriya.wellness.data.shortform.ShortformRepository
import com.suriya.wellness.data.shortform.SurfaceSetting
import com.suriya.wellness.data.timers.TimedApp
import com.suriya.wellness.data.timers.TimerStatus
import com.suriya.wellness.data.timers.TimersRepository
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.rules.ShortformRule
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Collator
import javax.inject.Inject

data class SurfaceRow(
    val rule: ShortformRule,
    val setting: SurfaceSetting,
    val blockedToday: Int,
    val installed: Boolean,
    val pending: PendingSurface? = null,
)

data class TimedRow(val app: TimedApp, val label: String, val status: TimerStatus)

@HiltViewModel
class LimitsViewModel @Inject constructor(
    private val shortform: ShortformRepository,
    private val timers: TimersRepository,
    private val appInfo: AppInfoProvider,
    private val clock: Clock,
    private val bootCount: BootCount,
) : ViewModel() {
    init {
        // Strict-mode edits whose day has come show as applied even if the service is off.
        viewModelScope.launch {
            timers.applyDuePending()
            shortform.applyDuePending()
        }
    }

    val surfaces: StateFlow<List<SurfaceRow>?> =
        combine(shortform.surfaces, shortform.observeDaily(shortform.today()), shortform.pending) { list, daily, pending ->
            val blocked = daily.associate { it.ruleId to it.blocked }
            list.map { (rule, setting) ->
                SurfaceRow(rule, setting, blocked[rule.id] ?: 0, appInfo.isInstalled(rule.packageName), pending[rule.id])
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val timed: StateFlow<List<TimedRow>?> =
        combine(timers.apps, timers.states) { apps, states ->
            val byPackage = states.associateBy { it.packageName }
            val collator = Collator.getInstance()
            apps.map { app ->
                val status = TimerStatus.of(byPackage[app.config.packageName], app.config, clock.nowMillis(), clock.elapsedRealtime(), bootCount.current())
                TimedRow(app, appInfo.label(app.config.packageName), status)
            }.sortedWith { a, b -> collator.compare(a.label, b.label) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setMode(ruleId: String, mode: SurfaceMode) {
        viewModelScope.launch { shortform.setMode(ruleId, mode) }
    }

    fun setBypassLimit(row: SurfaceRow, limit: Int) {
        viewModelScope.launch { shortform.setBypassLimit(row.rule.id, limit) }
    }

    fun setEnabled(packageName: String, enabled: Boolean) {
        viewModelScope.launch { timers.setEnabled(packageName, enabled) }
    }
}

package com.suriya.wellness.ui.timers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.core.BootCount
import com.suriya.wellness.core.Clock
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.strict.EditResult
import com.suriya.wellness.data.strict.StrictPolicy
import com.suriya.wellness.data.timers.PendingConfig
import com.suriya.wellness.data.timers.TimedAppConfig
import com.suriya.wellness.data.timers.TimerStatus
import com.suriya.wellness.data.timers.TimersRepository
import com.suriya.wellness.data.usage.AppInfoProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TimerConfigUi(
    val packageName: String,
    val label: String,
    /** What applies now; null for an app that has no timer yet. */
    val saved: TimedAppConfig?,
    val pending: PendingConfig?,
    val draft: TimedAppConfig,
    val strict: Boolean,
    val lockedUntilWall: Long?,
) {
    val isNew: Boolean get() = saved == null

    /** Saving now would queue part of the edit for tomorrow. */
    val defers: Boolean get() = strict && saved != null && StrictPolicy.isLoosening(saved, draft)
    val changed: Boolean get() = draft != (pending?.config ?: saved)
}

/** One timed app's config sheet (spec: Timer config). */
@HiltViewModel
class TimerConfigViewModel @Inject constructor(
    private val timers: TimersRepository,
    private val settings: SettingsRepository,
    private val appInfo: AppInfoProvider,
    private val clock: Clock,
    private val bootCount: BootCount,
) : ViewModel() {
    private val _ui = MutableStateFlow<TimerConfigUi?>(null)
    val ui: StateFlow<TimerConfigUi?> = _ui.asStateFlow()

    fun load(packageName: String) {
        if (_ui.value?.packageName == packageName) return
        viewModelScope.launch {
            val app = timers.app(packageName)
            val state = timers.allStates().firstOrNull { it.packageName == packageName }
            val status = TimerStatus.of(state, app?.config, clock.nowMillis(), clock.elapsedRealtime(), bootCount.current())
            _ui.value = TimerConfigUi(
                packageName = packageName,
                label = appInfo.label(packageName),
                saved = app?.config,
                pending = app?.pending,
                // Editing starts from a waiting change, if there is one.
                draft = app?.pending?.config ?: app?.config ?: TimedAppConfig(packageName),
                strict = settings.strictOn(timers.today()),
                lockedUntilWall = (status as? TimerStatus.Locked)?.untilWall,
            )
        }
    }

    fun edit(change: (TimedAppConfig) -> TimedAppConfig) = _ui.update { it?.copy(draft = change(it.draft)) }

    /** The reset gap follows the cooldown while they are equal (spec default: equal to cooldown). */
    fun setCooldown(minutes: Int) = edit { c -> c.copy(cooldownMin = minutes, resetGapMin = if (c.resetGapMin == c.cooldownMin) minutes else c.resetGapMin) }

    fun save(onDone: (EditResult) -> Unit) {
        val ui = _ui.value ?: return
        viewModelScope.launch { onDone(timers.save(ui.draft)) }
    }

    fun remove(onDone: (EditResult) -> Unit) {
        val ui = _ui.value ?: return
        viewModelScope.launch { onDone(timers.remove(ui.packageName)) }
    }

    fun cancelPending() {
        val ui = _ui.value ?: return
        viewModelScope.launch {
            timers.cancelPending(ui.packageName)
            _ui.value = ui.copy(pending = null, draft = ui.saved ?: ui.draft)
        }
    }
}

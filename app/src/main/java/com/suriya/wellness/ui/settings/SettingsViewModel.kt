package com.suriya.wellness.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.data.model.ThemeMode
import com.suriya.wellness.data.settings.AppSettings
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.permissions.PermissionChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.suriya.wellness.core.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    permissionChecker: PermissionChecker,
    private val repo: SettingsRepository,
    private val clock: Clock,
) : ViewModel() {
    val status = permissionChecker.status
    val settings: StateFlow<AppSettings> =
        repo.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { repo.setTheme(mode) }
    fun setDynamicColor(on: Boolean) = viewModelScope.launch { repo.setDynamicColor(on) }
    fun setStrictMode(on: Boolean) = viewModelScope.launch { repo.setStrictMode(on, today()) }
    fun setOverlayChip(on: Boolean) = viewModelScope.launch { repo.setOverlayChip(on) }
    fun setOverlayOnlyNearEnd(on: Boolean) = viewModelScope.launch { repo.setOverlayOnlyNearEnd(on) }

    fun today(): LocalDate = Instant.ofEpochMilli(clock.nowMillis()).atZone(clock.zone()).toLocalDate()
    fun unlockInspector() = viewModelScope.launch { repo.setInspectorUnlocked(true) }
}

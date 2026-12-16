package com.suriya.wellness.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.data.shortform.ShortformRepository
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.permissions.PermissionChecker
import com.suriya.wellness.rules.DefaultSurfaces
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    permissionChecker: PermissionChecker,
    private val settings: SettingsRepository,
    private val surfaces: ShortformRepository,
) : ViewModel() {
    val status = permissionChecker.status
    val steps = OnboardingStep.stepsFor(permissionChecker.needsRestrictedSettingsStep)

    /** Quick setup: which surfaces are blocked (on) or off. */
    val blocked = mutableStateMapOf<String, Boolean>().apply {
        DefaultSurfaces.all.forEach { put(it.ruleId, it.defaultMode == SurfaceMode.BLOCK) }
    }

    /** Strict mode, on unless switched off here. */
    var strict by mutableStateOf(true)

    fun setBlocked(ruleId: String, on: Boolean) {
        blocked[ruleId] = on
    }

    fun finish() {
        viewModelScope.launch {
            surfaces.setModes(blocked.mapValues { (_, on) -> if (on) SurfaceMode.BLOCK else SurfaceMode.OFF })
            settings.chooseStrictMode(strict)
            settings.setOnboardingDone(true)
        }
    }
}

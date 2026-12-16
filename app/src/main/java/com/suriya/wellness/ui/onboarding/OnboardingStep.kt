package com.suriya.wellness.ui.onboarding

import com.suriya.wellness.permissions.PermissionStatus

enum class OnboardingStep {
    WELCOME,
    RESTRICTED_SETTINGS,
    USAGE_ACCESS,
    ACCESSIBILITY,
    EXTRAS,
    QUICK_SETUP,
    ;

    /** The flow is gated: a permission step can only be left once its required permissions are granted. */
    fun canAdvance(status: PermissionStatus): Boolean = when (this) {
        WELCOME, RESTRICTED_SETTINGS, QUICK_SETUP -> true
        USAGE_ACCESS -> status.usageAccess
        ACCESSIBILITY -> status.accessibility
        EXTRAS -> status.notifications && status.exactAlarms
    }

    companion object {
        fun stepsFor(needsRestrictedSettings: Boolean): List<OnboardingStep> =
            entries.filter { it != RESTRICTED_SETTINGS || needsRestrictedSettings }
    }
}

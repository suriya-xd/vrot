package com.suriya.wellness.ui.onboarding

import com.suriya.wellness.permissions.PermissionStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OnboardingStepTest {
    @Test
    fun `restricted settings step only when needed`() {
        assertTrue(OnboardingStep.RESTRICTED_SETTINGS in OnboardingStep.stepsFor(needsRestrictedSettings = true))
        val without = OnboardingStep.stepsFor(needsRestrictedSettings = false)
        assertFalse(OnboardingStep.RESTRICTED_SETTINGS in without)
        assertEquals(OnboardingStep.WELCOME, without.first())
        assertEquals(OnboardingStep.QUICK_SETUP, without.last())
    }

    @Test
    fun `permission steps are gated on their permissions`() {
        val none = PermissionStatus()
        assertFalse(OnboardingStep.USAGE_ACCESS.canAdvance(none))
        assertFalse(OnboardingStep.ACCESSIBILITY.canAdvance(none))
        assertFalse(OnboardingStep.EXTRAS.canAdvance(none))
        assertTrue(OnboardingStep.WELCOME.canAdvance(none))
        assertTrue(OnboardingStep.RESTRICTED_SETTINGS.canAdvance(none))

        assertTrue(OnboardingStep.USAGE_ACCESS.canAdvance(none.copy(usageAccess = true)))
        assertTrue(OnboardingStep.ACCESSIBILITY.canAdvance(none.copy(accessibility = true)))
        assertFalse(OnboardingStep.EXTRAS.canAdvance(none.copy(notifications = true)))
        // Battery optimisation is recommended, not required.
        assertTrue(OnboardingStep.EXTRAS.canAdvance(none.copy(notifications = true, exactAlarms = true)))
    }
}

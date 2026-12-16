package com.suriya.wellness.data.settings

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.suriya.wellness.data.model.ThemeMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.DayOfWeek

class AppSettingsTest {
    @Test
    fun `defaults match the spec`() {
        val s = AppSettings.from(emptyPreferences())
        assertEquals(false, s.onboardingDone)
        assertEquals(20, s.dailyShortformGoal)
        assertEquals(true, s.strictMode)
        assertEquals(false, s.overlayChipEnabled)
        assertEquals(true, s.overlayOnlyNearEnd)
        assertEquals(ThemeMode.SYSTEM, s.theme)
        assertEquals(true, s.dynamicColor)
        assertEquals(DayOfWeek.MONDAY, s.weekStart)
        assertEquals(false, s.inspectorUnlocked)
    }

    @Test
    fun `stored values are read back`() {
        val prefs = mutablePreferencesOf(
            AppSettings.Keys.ONBOARDING_DONE to true,
            AppSettings.Keys.THEME to "DARK",
            AppSettings.Keys.DAILY_SHORTFORM_GOAL to 5,
        )
        val s = AppSettings.from(prefs)
        assertEquals(true, s.onboardingDone)
        assertEquals(ThemeMode.DARK, s.theme)
        assertEquals(5, s.dailyShortformGoal)
    }

    @Test
    fun `unknown enum names fall back to defaults`() {
        val prefs = mutablePreferencesOf(AppSettings.Keys.THEME to "NEON", AppSettings.Keys.WEEK_START to "")
        val s = AppSettings.from(prefs)
        assertEquals(ThemeMode.SYSTEM, s.theme)
        assertEquals(DayOfWeek.MONDAY, s.weekStart)
    }

    @Test
    fun `switching strict mode off waits until the day it was set for`() {
        val today = java.time.LocalDate.of(2026, 12, 14)
        val turningOff = AppSettings(strictMode = true, strictOffFrom = "2026-12-15")
        org.junit.jupiter.api.Assertions.assertTrue(turningOff.strictOn(today))
        org.junit.jupiter.api.Assertions.assertTrue(turningOff.strictTurningOff(today))
        org.junit.jupiter.api.Assertions.assertFalse(turningOff.strictOn(today.plusDays(1)))
        org.junit.jupiter.api.Assertions.assertFalse(AppSettings(strictMode = false).strictOn(today))
    }
}

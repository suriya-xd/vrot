package com.suriya.wellness.data.settings

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.suriya.wellness.data.model.ThemeMode
import com.suriya.wellness.data.shortform.WatchAllowance
import java.time.DayOfWeek
import java.time.LocalDate

/** Small settings kept in DataStore; defaults are the spec's. */
data class AppSettings(
    val onboardingDone: Boolean = false,
    val dailyShortformGoal: Int = 20,
    val strictMode: Boolean = true,
    val overlayChipEnabled: Boolean = false,
    val overlayOnlyNearEnd: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val weekStart: DayOfWeek = DayOfWeek.MONDAY,
    val inspectorUnlocked: Boolean = false,
    /** `yyyy-MM-dd`: strict mode was switched off and stops applying on this day. */
    val strictOffFrom: String? = null,
    /** Daily watch time for blocked short-form feeds. */
    val watch: WatchAllowance = WatchAllowance(),
) {
    /** Strict mode as it applies [today]: switching it off is itself a loosening and waits a day. */
    fun strictOn(today: LocalDate): Boolean =
        strictMode && strictOffFrom?.let { runCatching { today < LocalDate.parse(it) }.getOrNull() } ?: strictMode

    /** Strict mode is on but will be off from this day. */
    fun strictTurningOff(today: LocalDate): Boolean = strictOn(today) && strictOffFrom != null

    companion object {
        fun from(prefs: Preferences): AppSettings {
            val d = AppSettings()
            return AppSettings(
                onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: d.onboardingDone,
                dailyShortformGoal = prefs[Keys.DAILY_SHORTFORM_GOAL] ?: d.dailyShortformGoal,
                strictMode = prefs[Keys.STRICT_MODE] ?: d.strictMode,
                overlayChipEnabled = prefs[Keys.OVERLAY_CHIP_ENABLED] ?: d.overlayChipEnabled,
                overlayOnlyNearEnd = prefs[Keys.OVERLAY_ONLY_NEAR_END] ?: d.overlayOnlyNearEnd,
                theme = prefs[Keys.THEME].toEnumOr(d.theme),
                dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: d.dynamicColor,
                weekStart = prefs[Keys.WEEK_START].toEnumOr(d.weekStart),
                inspectorUnlocked = prefs[Keys.INSPECTOR_UNLOCKED] ?: d.inspectorUnlocked,
                strictOffFrom = prefs[Keys.STRICT_OFF_FROM],
                watch = WatchAllowance(
                    limitMin = prefs[Keys.WATCH_LIMIT],
                    pendingMin = prefs[Keys.WATCH_PENDING],
                    pendingFrom = prefs[Keys.WATCH_PENDING_FROM],
                    usedDate = prefs[Keys.WATCH_USED_DATE],
                    usedMs = prefs[Keys.WATCH_USED_MS] ?: 0,
                ),
            )
        }

        private inline fun <reified E : Enum<E>> String?.toEnumOr(fallback: E): E =
            this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: fallback
    }

    object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboardingDone")
        val DAILY_SHORTFORM_GOAL = intPreferencesKey("dailyShortformGoal")
        val STRICT_MODE = booleanPreferencesKey("strictMode")
        val OVERLAY_CHIP_ENABLED = booleanPreferencesKey("overlayChipEnabled")
        val OVERLAY_ONLY_NEAR_END = booleanPreferencesKey("overlayOnlyNearEnd")
        val THEME = stringPreferencesKey("theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamicColor")
        val WEEK_START = stringPreferencesKey("weekStart")
        val INSPECTOR_UNLOCKED = booleanPreferencesKey("inspectorUnlocked")
        val STRICT_OFF_FROM = stringPreferencesKey("strictModeOffFrom")
        val WATCH_LIMIT = intPreferencesKey("watchLimitMin")
        val WATCH_PENDING = intPreferencesKey("watchPendingMin")
        val WATCH_PENDING_FROM = stringPreferencesKey("watchPendingFrom")
        val WATCH_USED_DATE = stringPreferencesKey("watchUsedDate")
        val WATCH_USED_MS = longPreferencesKey("watchUsedMs")
    }
}

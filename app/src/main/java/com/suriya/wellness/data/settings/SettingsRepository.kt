package com.suriya.wellness.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.suriya.wellness.data.model.ThemeMode
import com.suriya.wellness.data.usage.RollupBookmark
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(
    private val store: DataStore<Preferences>,
) : RollupBookmark {
    val settings: Flow<AppSettings> = store.data.map(AppSettings::from)

    suspend fun setOnboardingDone(done: Boolean) = set(AppSettings.Keys.ONBOARDING_DONE, done)
    /** First choice during setup: applies at once, as nothing is limited yet. */
    suspend fun chooseStrictMode(on: Boolean) = set(AppSettings.Keys.STRICT_MODE, on)

    /** Switching strict mode on applies now; switching it off applies from tomorrow (spec F2: Anti-cheat). */
    suspend fun setStrictMode(on: Boolean, today: LocalDate) {
        store.edit { prefs ->
            val current = AppSettings.from(prefs)
            when {
                on -> {
                    prefs[AppSettings.Keys.STRICT_MODE] = true
                    prefs.remove(AppSettings.Keys.STRICT_OFF_FROM)
                }
                !current.strictOn(today) -> prefs[AppSettings.Keys.STRICT_MODE] = false
                current.strictOffFrom == null -> prefs[AppSettings.Keys.STRICT_OFF_FROM] = today.plusDays(1).toString()
            }
        }
    }

    suspend fun strictOn(today: LocalDate): Boolean = settings.first().strictOn(today)
    suspend fun setOverlayChip(on: Boolean) = set(AppSettings.Keys.OVERLAY_CHIP_ENABLED, on)
    suspend fun setOverlayOnlyNearEnd(on: Boolean) = set(AppSettings.Keys.OVERLAY_ONLY_NEAR_END, on)
    suspend fun setTheme(mode: ThemeMode) = set(AppSettings.Keys.THEME, mode.name)
    suspend fun setDynamicColor(on: Boolean) = set(AppSettings.Keys.DYNAMIC_COLOR, on)
    suspend fun setInspectorUnlocked(on: Boolean) = set(AppSettings.Keys.INSPECTOR_UNLOCKED, on)
    suspend fun setDailyShortformGoal(goal: Int) = set(AppSettings.Keys.DAILY_SHORTFORM_GOAL, goal)

    /** Sets the daily watch time for blocked feeds; strict mode may delay a raise (WatchAllowance.edit). */
    suspend fun setWatchLimit(minutes: Int, today: LocalDate) {
        store.edit { prefs ->
            val current = AppSettings.from(prefs)
            val next = current.watch.edit(minutes, today, current.strictOn(today))
            prefs[AppSettings.Keys.WATCH_LIMIT] = next.limitMin ?: 0
            if (next.pendingMin != null && next.pendingFrom != null) {
                prefs[AppSettings.Keys.WATCH_PENDING] = next.pendingMin
                prefs[AppSettings.Keys.WATCH_PENDING_FROM] = next.pendingFrom
            } else {
                prefs.remove(AppSettings.Keys.WATCH_PENDING)
                prefs.remove(AppSettings.Keys.WATCH_PENDING_FROM)
            }
        }
    }

    suspend fun setWatchUsed(date: LocalDate, ms: Long) {
        store.edit { prefs ->
            prefs[AppSettings.Keys.WATCH_USED_DATE] = date.toString()
            prefs[AppSettings.Keys.WATCH_USED_MS] = ms
        }
    }

    /** Last day whose screen time is persisted in Room (internal bookkeeping, not a user setting). */
    override suspend fun rolledUpThrough(): LocalDate? =
        store.data.first()[ROLLED_UP_THROUGH]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    override suspend fun setRolledUpThrough(date: LocalDate) = set(ROLLED_UP_THROUGH, date.toString())

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        store.edit { it[key] = value }
    }

    private companion object {
        val ROLLED_UP_THROUGH = stringPreferencesKey("usageRolledUpThrough")
    }
}

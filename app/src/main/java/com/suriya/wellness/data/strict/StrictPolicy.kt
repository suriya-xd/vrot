package com.suriya.wellness.data.strict

import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.shortform.SurfaceSetting
import com.suriya.wellness.data.timers.TimedAppConfig

/**
 * Strict mode (spec F2: Anti-cheat): tightening applies at once, loosening waits until the next
 * day (and, for a locked app, until its lockout ends). An edit that does both is split: the
 * stricter value of each field applies now, the full edit is queued.
 */
object StrictPolicy {

    /** Field-by-field stricter of two configs: what may apply immediately. */
    fun stricterOf(old: TimedAppConfig, new: TimedAppConfig): TimedAppConfig = new.copy(
        enabled = old.enabled || new.enabled,
        sessionMin = minOf(old.sessionMin, new.sessionMin),
        cooldownMin = maxOf(old.cooldownMin, new.cooldownMin),
        resetGapMin = maxOf(old.resetGapMin, new.resetGapMin),
        activeDaysMask = old.activeDaysMask or new.activeDaysMask,
        // All day is stricter than any window; two different windows fall back to all day.
        windowStart = if (old.hasWindow && new.hasWindow && old.windowStart == new.windowStart && old.windowEnd == new.windowEnd) new.windowStart else null,
        windowEnd = if (old.hasWindow && new.hasWindow && old.windowStart == new.windowStart && old.windowEnd == new.windowEnd) new.windowEnd else null,
    )

    /** True when [new] lets the owner use the app more than [old] in any way. */
    fun isLoosening(old: TimedAppConfig, new: TimedAppConfig): Boolean =
        stricterOf(old, new).copy(warnMin = new.warnMin) != new

    private fun rank(mode: SurfaceMode) = when (mode) {
        SurfaceMode.BLOCK -> 2
        SurfaceMode.COUNT -> 1
        SurfaceMode.OFF -> 0
    }

    fun stricterOf(old: SurfaceSetting, new: SurfaceSetting) = SurfaceSetting(
        mode = if (rank(old.mode) >= rank(new.mode)) old.mode else new.mode,
        dailyBypassLimit = minOf(old.dailyBypassLimit, new.dailyBypassLimit),
    )

    fun isLoosening(old: SurfaceSetting, new: SurfaceSetting) = stricterOf(old, new) != new

    /** What to store for an edit from [old] to [new]: the part that applies now and what waits. */
    data class Plan<T>(val now: T, val pending: T?)

    fun <T> plan(old: T, new: T, strict: Boolean, stricterOf: (T, T) -> T, isLoosening: (T, T) -> Boolean): Plan<T> =
        if (strict && isLoosening(old, new)) Plan(stricterOf(old, new), new) else Plan(new, null)
}

/** Whether an edit applied at once or (partly) waits for tomorrow under strict mode. */
enum class EditResult { APPLIED, DEFERRED }

package com.suriya.wellness.engine

import com.suriya.wellness.data.model.SurfaceMode

/** What to do when a short-form surface is entered (spec F1: Enforcement flow, steps 3–5). */
object ShortformPolicy {
    enum class Action {
        /** Exit, count a blocked attempt. */
        BLOCK,

        /** A Block surface during an active pause: allow, and re-check when the pause ends. */
        ALLOW_PAUSED,

        /** Count-only surface: allow; F3 counts the view (M5). */
        COUNT,

        IGNORE,
    }

    fun onEntered(mode: SurfaceMode?, paused: Boolean): Action = when (mode) {
        SurfaceMode.BLOCK -> if (paused) Action.ALLOW_PAUSED else Action.BLOCK
        SurfaceMode.COUNT -> Action.COUNT
        SurfaceMode.OFF, null -> Action.IGNORE
    }
}

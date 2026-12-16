package com.suriya.wellness.engine

import com.suriya.wellness.data.model.SurfaceMode

/** What to do when a short-form surface is entered (spec F1: Enforcement flow, steps 3–5). */
object ShortformPolicy {
    enum class Action {
        /** Exit, count a blocked attempt. */
        BLOCK,

        /** A Block surface with daily watch time left: allow while it counts down. */
        ALLOW_TIMED,

        /** Count-only surface: allow; F3 counts the view (M5). */
        COUNT,

        IGNORE,
    }

    fun onEntered(mode: SurfaceMode?, watchTimeLeft: Boolean): Action = when (mode) {
        SurfaceMode.BLOCK -> if (watchTimeLeft) Action.ALLOW_TIMED else Action.BLOCK
        SurfaceMode.COUNT -> Action.COUNT
        SurfaceMode.OFF, null -> Action.IGNORE
    }
}

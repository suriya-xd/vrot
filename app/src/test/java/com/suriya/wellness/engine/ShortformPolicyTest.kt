package com.suriya.wellness.engine

import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.engine.ShortformPolicy.Action
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ShortformPolicyTest {
    @Test
    fun `block surfaces exit unless paused`() {
        assertEquals(Action.BLOCK, ShortformPolicy.onEntered(SurfaceMode.BLOCK, paused = false))
        assertEquals(Action.ALLOW_PAUSED, ShortformPolicy.onEntered(SurfaceMode.BLOCK, paused = true))
    }

    @Test
    fun `count and off surfaces never exit`() {
        assertEquals(Action.COUNT, ShortformPolicy.onEntered(SurfaceMode.COUNT, paused = false))
        assertEquals(Action.IGNORE, ShortformPolicy.onEntered(SurfaceMode.OFF, paused = false))
        assertEquals(Action.IGNORE, ShortformPolicy.onEntered(null, paused = false))
    }
}

package com.suriya.wellness.engine

import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.engine.ShortformPolicy.Action
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ShortformPolicyTest {
    @Test
    fun `block surfaces exit unless watch time is left`() {
        assertEquals(Action.BLOCK, ShortformPolicy.onEntered(SurfaceMode.BLOCK, watchTimeLeft = false))
        assertEquals(Action.ALLOW_TIMED, ShortformPolicy.onEntered(SurfaceMode.BLOCK, watchTimeLeft = true))
    }

    @Test
    fun `count and off surfaces never exit`() {
        assertEquals(Action.COUNT, ShortformPolicy.onEntered(SurfaceMode.COUNT, watchTimeLeft = false))
        assertEquals(Action.IGNORE, ShortformPolicy.onEntered(SurfaceMode.OFF, watchTimeLeft = false))
        assertEquals(Action.IGNORE, ShortformPolicy.onEntered(null, watchTimeLeft = false))
    }
}

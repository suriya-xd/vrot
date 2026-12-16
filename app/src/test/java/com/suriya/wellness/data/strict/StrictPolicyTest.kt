package com.suriya.wellness.data.strict

import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.shortform.SurfaceSetting
import com.suriya.wellness.data.timers.TimedAppConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StrictPolicyTest {
    private val base = TimedAppConfig("ig", sessionMin = 15, cooldownMin = 60, resetGapMin = 60)

    @Test
    fun `tightening is not loosening`() {
        assertFalse(StrictPolicy.isLoosening(base, base.copy(sessionMin = 10)))
        assertFalse(StrictPolicy.isLoosening(base, base.copy(cooldownMin = 120, resetGapMin = 120)))
        assertFalse(StrictPolicy.isLoosening(base, base.copy(warnMin = 5))) // Warnings are neutral.
        assertFalse(StrictPolicy.isLoosening(base.copy(windowStart = 600, windowEnd = 720), base))
    }

    @Test
    fun `every kind of loosening is caught`() {
        assertTrue(StrictPolicy.isLoosening(base, base.copy(sessionMin = 20)))
        assertTrue(StrictPolicy.isLoosening(base, base.copy(cooldownMin = 30)))
        assertTrue(StrictPolicy.isLoosening(base, base.copy(resetGapMin = 30)))
        assertTrue(StrictPolicy.isLoosening(base, base.copy(enabled = false)))
        assertTrue(StrictPolicy.isLoosening(base, base.copy(activeDaysMask = 0b001_1111)))
        assertTrue(StrictPolicy.isLoosening(base, base.copy(windowStart = 600, windowEnd = 720)))
    }

    @Test
    fun `a mixed edit applies its stricter half now`() {
        val edit = base.copy(sessionMin = 30, cooldownMin = 120)
        assertEquals(base.copy(cooldownMin = 120), StrictPolicy.stricterOf(base, edit))
    }

    @Test
    fun `surface modes rank block over count over off, and fewer pauses is stricter`() {
        val block = SurfaceSetting(SurfaceMode.BLOCK, 0)
        assertTrue(StrictPolicy.isLoosening(block, SurfaceSetting(SurfaceMode.COUNT, 0)))
        assertTrue(StrictPolicy.isLoosening(block, SurfaceSetting(SurfaceMode.BLOCK, 2)))
        assertFalse(StrictPolicy.isLoosening(SurfaceSetting(SurfaceMode.OFF, 3), SurfaceSetting(SurfaceMode.COUNT, 1)))
        assertEquals(SurfaceSetting(SurfaceMode.BLOCK, 0), StrictPolicy.stricterOf(block, SurfaceSetting(SurfaceMode.OFF, 3)))
    }

    @Test
    fun `plan applies tightening now and queues loosening only under strict mode`() {
        val tighter = base.copy(sessionMin = 10)
        assertEquals(StrictPolicy.Plan(tighter, null), StrictPolicy.plan(base, tighter, true, StrictPolicy::stricterOf, StrictPolicy::isLoosening))
        val looser = base.copy(sessionMin = 30, cooldownMin = 120)
        assertEquals(
            StrictPolicy.Plan(base.copy(cooldownMin = 120), looser),
            StrictPolicy.plan(base, looser, true, StrictPolicy::stricterOf, StrictPolicy::isLoosening),
        )
        assertEquals(StrictPolicy.Plan(looser, null), StrictPolicy.plan(base, looser, false, StrictPolicy::stricterOf, StrictPolicy::isLoosening))
    }
}

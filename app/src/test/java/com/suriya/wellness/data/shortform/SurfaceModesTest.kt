package com.suriya.wellness.data.shortform

import com.suriya.wellness.data.db.ShortformSurfaceSettingEntity
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.engine.EngineTestClock
import com.suriya.wellness.rules.Matcher
import com.suriya.wellness.rules.MatcherType
import com.suriya.wellness.rules.ShortformRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SurfaceModesTest {
    private fun rule(id: String) = ShortformRule(id, id, "pkg.$id", listOf(Matcher(MatcherType.VIEW_ID, "x")))

    @Test
    fun `spec defaults apply until the owner picks a mode`() {
        val resolved = SurfaceModes.resolve(listOf(rule("yt_shorts"), rule("snap_spotlight"), rule("moj")), emptyList())
        assertEquals(SurfaceMode.BLOCK, resolved.getValue("yt_shorts").mode)
        assertEquals(SurfaceMode.OFF, resolved.getValue("snap_spotlight").mode)
        assertEquals(SurfaceMode.OFF, resolved.getValue("moj").mode) // Owner-added rules start off.
        assertEquals(0, resolved.getValue("yt_shorts").dailyBypassLimit) // Spec: no bypass by default.
    }

    @Test
    fun `stored settings win and the pause limit is capped at 5`() {
        val rows = listOf(ShortformSurfaceSettingEntity("yt_shorts", SurfaceMode.COUNT, 9))
        assertEquals(SurfaceSetting(SurfaceMode.COUNT, 5), SurfaceModes.resolve(listOf(rule("yt_shorts")), rows).getValue("yt_shorts"))
    }

    @Test
    fun `a pause lasts five minutes`() {
        val clock = EngineTestClock()
        val store = BypassStore(clock)
        assertFalse(store.isPaused("yt_shorts"))
        store.pause("yt_shorts")
        clock.elapsed += 5 * 60_000 - 1
        assertTrue(store.isPaused("yt_shorts"))
        assertEquals(1L, store.remainingMs("yt_shorts"))
        clock.elapsed += 1
        assertFalse(store.isPaused("yt_shorts"))
        assertFalse(store.isPaused("ig_reels"))
    }
}

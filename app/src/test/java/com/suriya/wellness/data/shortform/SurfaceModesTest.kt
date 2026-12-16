package com.suriya.wellness.data.shortform

import com.suriya.wellness.data.db.ShortformSurfaceSettingEntity
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.rules.Matcher
import com.suriya.wellness.rules.MatcherType
import com.suriya.wellness.rules.ShortformRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SurfaceModesTest {
    private fun rule(id: String) = ShortformRule(id, id, "pkg.$id", listOf(Matcher(MatcherType.VIEW_ID, "x")))

    @Test
    fun `spec defaults apply until the owner picks a mode`() {
        val resolved = SurfaceModes.resolve(listOf(rule("yt_shorts"), rule("snap_spotlight"), rule("moj")), emptyList())
        assertEquals(SurfaceMode.BLOCK, resolved.getValue("yt_shorts").mode)
        assertEquals(SurfaceMode.OFF, resolved.getValue("snap_spotlight").mode)
        assertEquals(SurfaceMode.OFF, resolved.getValue("moj").mode) // Owner-added rules start off.
    }

    @Test
    fun `stored settings win`() {
        val rows = listOf(ShortformSurfaceSettingEntity("yt_shorts", SurfaceMode.COUNT))
        assertEquals(SurfaceSetting(SurfaceMode.COUNT), SurfaceModes.resolve(listOf(rule("yt_shorts")), rows).getValue("yt_shorts"))
    }

    @Test
    fun `edits queued by older builds still read, and a pause-only one counts as none`() {
        fun row(mode: String) = ShortformSurfaceSettingEntity(
            "ig_reels", SurfaceMode.BLOCK, 0, """{"mode":"$mode","dailyBypassLimit":4,"effectiveFrom":"2026-12-17"}""",
        )
        assertEquals(PendingSurface(SurfaceMode.OFF, "2026-12-17"), SurfaceModes.pending(row("OFF")))
        assertNull(SurfaceModes.pending(row("BLOCK")))
    }
}

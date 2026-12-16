package com.suriya.wellness.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EnforcerTest {
    private val clock = EngineTestClock()
    private val calls = mutableListOf<String>()
    private val actions = object : ExitActions {
        override fun back() { calls += "back" }
        override fun home() { calls += "home" }
        override fun showBlockScreen(reason: BlockReason) { calls += "block:${reason.packageName}" }
    }
    private fun reason(pkg: String) = BlockReason(BlockReason.Kind.SHORTFORM, pkg, "Shorts", "yt_shorts")

    @Test
    fun `exit sends home then shows the block screen`() {
        assertTrue(Enforcer(clock, actions).exit(reason("yt")))
        assertEquals(listOf("home", "block:yt"), calls)
    }

    @Test
    fun `back first is optional`() {
        Enforcer(clock, actions, backFirst = true).exit(reason("yt"))
        assertEquals(listOf("back", "home", "block:yt"), calls)
    }

    @Test
    fun `repeat triggers for the same package within 1_5 s are ignored`() {
        val enforcer = Enforcer(clock, actions)
        enforcer.exit(reason("yt"))
        clock.elapsed += 1_499
        assertFalse(enforcer.exit(reason("yt")))
        assertTrue(enforcer.exit(reason("ig"))) // Other packages aren't debounced.
        clock.elapsed += 1
        assertTrue(enforcer.exit(reason("yt")))
        assertEquals(listOf("home", "block:yt", "home", "block:ig", "home", "block:yt"), calls)
    }
}

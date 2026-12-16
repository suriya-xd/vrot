package com.suriya.wellness.engine

import com.suriya.wellness.rules.FakeNode
import com.suriya.wellness.rules.Matcher
import com.suriya.wellness.rules.MatcherType
import com.suriya.wellness.rules.ShortformRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ShortFormDetectorTest {
    private val yt = "com.google.android.youtube"
    private val rule = ShortformRule("yt_shorts", "YouTube Shorts", yt, listOf(Matcher(MatcherType.VIEW_ID, "$yt:id/reel_recycler")))
    private val clock = EngineTestClock()
    private val detector = ShortFormDetector(clock).apply { setRules(listOf(rule)) }

    private val shortsTree = FakeNode(children = listOf(FakeNode(viewId = "$yt:id/reel_recycler")))
    private val homeTree = FakeNode(children = listOf(FakeNode(viewId = "$yt:id/results")))

    private fun events(tree: FakeNode): List<DetectorEvent> =
        assertInstanceOf(ShortFormDetector.Outcome.Evaluated::class.java, detector.evaluate(yt) { listOf(tree) }).events

    @Test
    fun `entering and leaving Shorts is reported once each`() {
        assertEquals(emptyList<DetectorEvent>(), events(homeTree))
        clock.elapsed += 400
        assertEquals(listOf(DetectorEvent.Entered(rule)), events(shortsTree))
        clock.elapsed += 400
        assertEquals(emptyList<DetectorEvent>(), events(shortsTree)) // Still there: no repeat.
        clock.elapsed += 400
        assertEquals(listOf(DetectorEvent.Exited(rule)), events(homeTree))
    }

    @Test
    fun `evaluations within 300 ms are throttled with a retry time and no tree read`() {
        events(homeTree)
        clock.elapsed += 100
        var read = false
        val outcome = detector.evaluate(yt) { read = true; listOf(shortsTree) }
        assertEquals(ShortFormDetector.Outcome.Throttled(clock.elapsed - 100 + 300), outcome)
        assertEquals(false, read)
    }

    @Test
    fun `roots are released after evaluation`() {
        val tree = FakeNode()
        events(tree)
        assertEquals(1, tree.released)
    }

    @Test
    fun `leaving the app exits the surface and resets the throttle`() {
        events(shortsTree)
        assertEquals(DetectorEvent.Exited(rule), detector.onPackageLeft(yt))
        assertNull(detector.onPackageLeft(yt))
        // Coming straight back is evaluated at once.
        assertEquals(listOf(DetectorEvent.Entered(rule)), events(shortsTree))
    }

    @Test
    fun `unwatched packages are ignored`() {
        assertEquals(false, detector.watches("com.whatsapp"))
        assertEquals(ShortFormDetector.Outcome.Evaluated(emptyList()), detector.evaluate("com.whatsapp") { error("must not read") })
    }

    @Test
    fun `whole-app rule enters without reading the tree`() {
        val moj = ShortformRule("moj", "Moj", "in.mohalla.video", listOf(Matcher(MatcherType.PACKAGE_ONLY)))
        detector.setRules(listOf(rule, moj))
        val outcome = detector.evaluate("in.mohalla.video") { error("must not read") }
        assertEquals(ShortFormDetector.Outcome.Evaluated(listOf(DetectorEvent.Entered(moj))), outcome)
    }

    @Test
    fun `clearing active surfaces reports an open feed as entered again`() {
        events(shortsTree)
        detector.clearActive()
        assertEquals(listOf(DetectorEvent.Entered(rule)), events(shortsTree))
    }
}

package com.suriya.wellness.engine

import com.suriya.wellness.rules.AdvanceSignal
import com.suriya.wellness.rules.Matcher
import com.suriya.wellness.rules.MatcherType
import com.suriya.wellness.rules.ShortformRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ViewCounterTest {
    private val pager = "com.instagram.android:id/clips_viewer_view_pager"
    private val reels = ShortformRule(
        "ig_reels", "Reels", "com.instagram.android",
        listOf(Matcher(MatcherType.VIEW_ID, pager)), AdvanceSignal("scroll", pager),
    )
    private val clock = EngineTestClock()
    private val counter = ViewCounter(clock, screenHeightPx = { 2000 })

    private fun settled(index: Int) = ScrollInfo(pager, index, index, null)

    /** Waits past the debounce, then scrolls. */
    private fun swipe(info: ScrollInfo): Boolean {
        clock.elapsed += 1_000
        return counter.onScrolled(reels, info)
    }

    @Test
    fun `acceptance - entering plus nine swipes is ten views`() {
        var views = if (counter.onEntered(reels)) 1 else 0
        swipe(settled(0)) // The first report only sets the starting point.
        for (i in 1..9) {
            if (swipe(ScrollInfo(pager, i - 1, i, null))) views++ // Mid-swipe: ignored.
            if (swipe(settled(i))) views++
        }
        assertEquals(10, views)
    }

    @Test
    fun `swiping back counts again, a swipe let go halfway does not`() {
        counter.onEntered(reels)
        swipe(settled(3))
        assertTrue(swipe(settled(2)))
        assertFalse(swipe(ScrollInfo(pager, 2, 3, null)))
        assertFalse(swipe(settled(2)))
    }

    @Test
    fun `at most one count per 700 ms`() {
        counter.onEntered(reels)
        swipe(settled(0))
        assertTrue(swipe(settled(1)))
        clock.elapsed += 300
        assertFalse(counter.onScrolled(reels, settled(2)))
        clock.elapsed += 400
        assertTrue(counter.onScrolled(reels, settled(3)))
    }

    @Test
    fun `without indices, half a screen of scrolling is one view`() {
        counter.onEntered(reels)
        assertFalse(swipe(ScrollInfo(pager, -1, -1, 600)))
        assertTrue(swipe(ScrollInfo(pager, -1, -1, 500)))
        assertFalse(swipe(ScrollInfo(pager, -1, -1, -900)))
        assertTrue(swipe(ScrollInfo(pager, -1, -1, -200)))
    }

    @Test
    fun `other views, rules without a signal and surfaces not entered never count`() {
        assertFalse(swipe(settled(1))) // Not entered.
        counter.onEntered(reels)
        swipe(settled(0))
        assertFalse(swipe(ScrollInfo("com.instagram.android:id/comments_list", 1, 1, null)))
        val noSignal = reels.copy(id = "moj", advanceSignal = null)
        counter.onEntered(noSignal)
        counter.onScrolled(noSignal, settled(5))
        clock.elapsed += 1_000
        assertFalse(counter.onScrolled(noSignal, settled(6)))
        counter.onExited(reels)
        assertFalse(swipe(settled(1)))
    }
}

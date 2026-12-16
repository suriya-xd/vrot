package com.suriya.wellness.rules

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class RuleMatcherTest {
    private val yt = ShortformRule(
        "yt_shorts", "YouTube Shorts", "com.google.android.youtube",
        listOf(Matcher(MatcherType.VIEW_ID, "com.google.android.youtube:id/reel_recycler")),
    )
    private val byDesc = ShortformRule("d", "D", "pkg.d", listOf(Matcher(MatcherType.CONTENT_DESC, "reel")))
    private val byClass = ShortformRule("c", "C", "pkg.c", listOf(Matcher(MatcherType.CLASS_NAME, "x.ReelPager")))
    private val wholeApp = ShortformRule("moj", "Moj", "in.mohalla.video", listOf(Matcher(MatcherType.PACKAGE_ONLY)))
    private val all = listOf(yt, byDesc, byClass, wholeApp)

    @Test
    fun `viewId found deep in the tree matches`() {
        val root = deepTree(10, FakeNode(viewId = "com.google.android.youtube:id/reel_recycler"))
        assertEquals(yt, RuleMatcher.match(all, "com.google.android.youtube", root))
    }

    @Test
    fun `nothing matches a normal video page`() {
        val root = FakeNode(children = listOf(FakeNode(viewId = "com.google.android.youtube:id/watch_player"), FakeNode(viewId = "com.google.android.youtube:id/results")))
        assertNull(RuleMatcher.match(all, "com.google.android.youtube", root))
    }

    @Test
    fun `rules for other packages never match`() {
        val root = FakeNode(viewId = "com.google.android.youtube:id/reel_recycler")
        assertNull(RuleMatcher.match(all, "com.instagram.android", root))
    }

    @Test
    fun `search stops at the depth limit`() {
        val leaf = FakeNode(viewId = "com.google.android.youtube:id/reel_recycler")
        assertEquals(yt, RuleMatcher.match(all, "com.google.android.youtube", deepTree(RuleMatcher.MAX_DEPTH, leaf)))
        assertNull(RuleMatcher.match(all, "com.google.android.youtube", deepTree(RuleMatcher.MAX_DEPTH + 1, leaf)))
    }

    @Test
    fun `contentDesc is a case-insensitive contains, className is exact`() {
        assertEquals(byDesc, RuleMatcher.match(all, "pkg.d", FakeNode(children = listOf(FakeNode(contentDescription = "Open REELS tab")))))
        assertEquals(byClass, RuleMatcher.match(all, "pkg.c", FakeNode(children = listOf(FakeNode(className = "x.ReelPager")))))
        assertNull(RuleMatcher.match(all, "pkg.c", FakeNode(children = listOf(FakeNode(className = "x.ReelPagerAdapter")))))
    }

    @Test
    fun `whole-app rule matches without a tree`() {
        assertEquals(wholeApp, RuleMatcher.match(all, "in.mohalla.video", null))
    }

    @Test
    fun `every child visited is released exactly once`() {
        val root = FakeNode(children = listOf(FakeNode(children = listOf(FakeNode())), FakeNode()))
        RuleMatcher.match(all, "com.google.android.youtube", root)
        val children = root.all().drop(1)
        assertEquals(List(children.size) { 1 }, children.map { it.released })
        assertEquals(0, root.released) // The caller owns the root.
    }
}

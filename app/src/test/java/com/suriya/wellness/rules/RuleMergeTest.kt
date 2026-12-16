package com.suriya.wellness.rules

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RuleMergeTest {
    private val yt = ShortformRule("yt_shorts", "YouTube Shorts", "yt", listOf(Matcher(MatcherType.VIEW_ID, "yt:id/old")))
    private val ig = ShortformRule("ig_reels", "Instagram Reels", "ig", listOf(Matcher(MatcherType.VIEW_ID, "ig:id/pager")))

    @Test
    fun `user edits replace, disable and add rules`() {
        val edited = yt.copy(matchers = listOf(Matcher(MatcherType.VIEW_ID, "yt:id/new")))
        val moj = ShortformRule("moj", "Moj", "moj", listOf(Matcher(MatcherType.PACKAGE_ONLY)))
        val rows = listOf(RuleMerge.toEntity(edited), RuleMerge.toEntity(ig, enabled = false), RuleMerge.toEntity(moj))
        assertEquals(listOf(edited, moj), RuleMerge.merge(listOf(yt, ig), rows))
    }

    @Test
    fun `no edits keeps the bundled rules`() {
        assertEquals(listOf(yt, ig), RuleMerge.merge(listOf(yt, ig), emptyList()))
    }

    @Test
    fun `editor entries show origin and keep disabled rules`() {
        val edited = yt.copy(label = "Shorts")
        val moj = ShortformRule("moj", "Moj", "moj", listOf(Matcher(MatcherType.PACKAGE_ONLY)))
        val rows = listOf(RuleMerge.toEntity(edited), RuleMerge.toEntity(moj, enabled = false))
        assertEquals(
            listOf(
                RuleEntry(edited, RuleEntry.Origin.EDITED, true),
                RuleEntry(ig, RuleEntry.Origin.BUNDLED, true),
                RuleEntry(moj, RuleEntry.Origin.USER, false),
            ),
            RuleMerge.entries(listOf(yt, ig), rows),
        )
    }
}

package com.suriya.wellness.rules

import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The matcher on real AccessibilityNodeInfo trees, through the Android adapter. */
@RunWith(RobolectricTestRunner::class)
class RuleMatcherRobolectricTest {
    private val reels = ShortformRule(
        "ig_reels", "Instagram Reels", "com.instagram.android",
        listOf(Matcher(MatcherType.VIEW_ID, "com.instagram.android:id/clips_viewer_view_pager")),
    )

    private fun node(viewId: String? = null, desc: String? = null, vararg children: AccessibilityNodeInfo) =
        AccessibilityNodeInfo().apply {
            packageName = "com.instagram.android"
            className = "android.widget.FrameLayout"
            viewIdResourceName = viewId
            contentDescription = desc
            children.forEach { shadowOf(this).addChild(it) }
        }

    @Test
    fun reelsViewerMatches() {
        val root = node(
            "com.instagram.android:id/root",
            null,
            node("com.instagram.android:id/tab_bar"),
            node(null, null, node("com.instagram.android:id/clips_viewer_view_pager")),
        )
        assertEquals(reels, RuleMatcher.match(listOf(reels), "com.instagram.android", AccessibilityNodeView(root)))
    }

    @Test
    fun directMessagesDoNotMatch() {
        val root = node(
            "com.instagram.android:id/root",
            null,
            node("com.instagram.android:id/direct_thread"),
            node(null, "Reels"), // Visible text is never a viewId match.
        )
        assertNull(RuleMatcher.match(listOf(reels), "com.instagram.android", AccessibilityNodeView(root)))
    }
}

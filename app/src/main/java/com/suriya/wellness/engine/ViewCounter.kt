package com.suriya.wellness.engine

import com.suriya.wellness.core.Clock
import com.suriya.wellness.rules.ShortformRule

/** The few fields of a TYPE_VIEW_SCROLLED event the counter needs, copied off the event. */
data class ScrollInfo(
    /** viewIdResourceName of the scrolled view, if it has one. */
    val viewId: String?,
    /** AccessibilityEvent.fromIndex / toIndex; -1 when the view doesn't report them. */
    val fromIndex: Int,
    val toIndex: Int,
    /** AccessibilityEvent.scrollDeltaY (API 28+); null when unknown. */
    val deltaY: Int?,
)

/**
 * Counts short-form views (spec F3: What counts as one view).
 *
 * - Entering a counted surface is one view.
 * - Each move to another video on the rule's advanceSignal view is one more. A pager that
 *   reports indices counts when the settled item (fromIndex == toIndex) changes, so a swipe that
 *   is let go halfway doesn't count; one that reports none counts per half screen of scrolling.
 * - At most one count per [debounceMs] per surface; swiping back counts again.
 */
class ViewCounter(
    private val clock: Clock,
    private val screenHeightPx: () -> Int,
    private val debounceMs: Long = 700,
) {
    private class Surface(var lastCountAt: Long, var settledIndex: Int? = null, var scrolledPx: Int = 0)

    private val surfaces = HashMap<String, Surface>()

    /** Entered a counted surface: one view. */
    fun onEntered(rule: ShortformRule): Boolean {
        surfaces[rule.id] = Surface(lastCountAt = clock.elapsedRealtime())
        return true
    }

    fun onExited(rule: ShortformRule) {
        surfaces.remove(rule.id)
    }

    /** A scroll event while on [rule]'s surface; true when it is a new view. */
    fun onScrolled(rule: ShortformRule, scroll: ScrollInfo): Boolean {
        val signal = rule.advanceSignal ?: return false
        if (scroll.viewId != signal.viewId) return false
        val s = surfaces[rule.id] ?: return false
        val advanced = when {
            scroll.fromIndex >= 0 && scroll.toIndex >= 0 -> {
                if (scroll.fromIndex != scroll.toIndex) return false // Mid-swipe: wait for it to settle.
                val previous = s.settledIndex
                s.settledIndex = scroll.toIndex
                previous != null && previous != scroll.toIndex
            }
            scroll.toIndex >= 0 -> {
                val previous = s.settledIndex
                s.settledIndex = scroll.toIndex
                previous != null && previous != scroll.toIndex
            }
            scroll.deltaY != null -> {
                s.scrolledPx += kotlin.math.abs(scroll.deltaY)
                if (s.scrolledPx * 2 > screenHeightPx()) {
                    s.scrolledPx = 0
                    true
                } else {
                    false
                }
            }
            else -> false
        }
        if (!advanced) return false
        val now = clock.elapsedRealtime()
        if (now - s.lastCountAt < debounceMs) return false
        s.lastCountAt = now
        return true
    }
}

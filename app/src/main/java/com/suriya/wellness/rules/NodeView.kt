package com.suriya.wellness.rules

/**
 * The parts of an accessibility node the matcher reads. An interface so the matcher is
 * testable on fake trees, and so the Android adapter can recycle nodes on older APIs.
 */
interface NodeView {
    val viewId: String?
    val className: String?
    val contentDescription: String?
    val childCount: Int

    /** May return null when the child vanished; the caller must [release] what it gets. */
    fun child(index: Int): NodeView?

    /** Frees the underlying node (AccessibilityNodeInfo.recycle before API 33). */
    fun release() = Unit
}

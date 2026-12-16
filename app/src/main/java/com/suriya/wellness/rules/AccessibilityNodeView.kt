package com.suriya.wellness.rules

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo

/** Adapts a real AccessibilityNodeInfo for [RuleMatcher]. */
class AccessibilityNodeView(private val node: AccessibilityNodeInfo) : NodeView {
    override val viewId: String? get() = node.viewIdResourceName
    override val className: String? get() = node.className?.toString()
    override val contentDescription: String? get() = node.contentDescription?.toString()
    override val childCount: Int get() = node.childCount

    override fun child(index: Int): NodeView? = node.getChild(index)?.let(::AccessibilityNodeView)

    override fun release() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }
}

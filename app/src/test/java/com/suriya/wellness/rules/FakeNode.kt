package com.suriya.wellness.rules

/** In-memory node tree for matcher tests; counts releases to check nothing leaks. */
class FakeNode(
    override val viewId: String? = null,
    override val className: String? = null,
    override val contentDescription: String? = null,
    private val children: List<FakeNode> = emptyList(),
) : NodeView {
    var released = 0
    override val childCount: Int get() = children.size
    override fun child(index: Int): NodeView = children[index]
    override fun release() { released++ }

    fun all(): List<FakeNode> = listOf(this) + children.flatMap { it.all() }
}

/** A chain of [depth] plain nodes with [leaf] at the bottom. */
fun deepTree(depth: Int, leaf: FakeNode): FakeNode =
    (1..depth).fold(leaf) { child, _ -> FakeNode(className = "android.widget.FrameLayout", children = listOf(child)) }

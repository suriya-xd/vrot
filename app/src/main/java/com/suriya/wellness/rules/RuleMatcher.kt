package com.suriya.wellness.rules

/** Finds which rule, if any, the current window of a package matches. */
object RuleMatcher {
    /** Node-tree search stops this deep (spec F1). */
    const val MAX_DEPTH = 25

    /**
     * Returns the first rule for [packageName] that matches [root], or null. Whole-app rules match
     * on the package alone, without touching the tree. [root] stays owned by the caller.
     */
    fun match(rules: List<ShortformRule>, packageName: String, root: NodeView?): ShortformRule? {
        val candidates = rules.filter { it.packageName == packageName }
        candidates.firstOrNull { it.isWholeApp }?.let { return it }
        if (root == null) return null
        return candidates.firstOrNull { rule -> rule.matchers.any { m -> find(root, m, 0) } }
    }

    private fun find(node: NodeView, matcher: Matcher, depth: Int): Boolean {
        if (hits(node, matcher)) return true
        if (depth >= MAX_DEPTH) return false
        for (i in 0 until node.childCount) {
            val child = node.child(i) ?: continue
            try {
                if (find(child, matcher, depth + 1)) return true
            } finally {
                child.release()
            }
        }
        return false
    }

    private fun hits(node: NodeView, matcher: Matcher): Boolean = when (matcher.type) {
        MatcherType.VIEW_ID -> node.viewId == matcher.value
        MatcherType.CONTENT_DESC -> node.contentDescription?.contains(matcher.value, ignoreCase = true) == true
        MatcherType.CLASS_NAME -> node.className == matcher.value
        MatcherType.PACKAGE_ONLY -> true
    }
}

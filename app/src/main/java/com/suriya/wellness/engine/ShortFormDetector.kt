package com.suriya.wellness.engine

import com.suriya.wellness.core.Clock
import com.suriya.wellness.rules.NodeView
import com.suriya.wellness.rules.RuleMatcher
import com.suriya.wellness.rules.ShortformRule

sealed interface DetectorEvent {
    val rule: ShortformRule

    data class Entered(override val rule: ShortformRule) : DetectorEvent
    data class Exited(override val rule: ShortformRule) : DetectorEvent
}

/**
 * Matches watched apps' windows against the rules and reports entering / leaving a short-form
 * surface. Evaluation is throttled to once per [throttleMs] per package (spec F1 step 2); a
 * throttled call tells the caller when to retry so the last change is never missed.
 */
class ShortFormDetector(private val clock: Clock, private val throttleMs: Long = 300) {
    sealed interface Outcome {
        data class Throttled(val retryAtElapsed: Long) : Outcome
        data class Evaluated(val events: List<DetectorEvent>) : Outcome
    }

    private var rulesByPackage: Map<String, List<ShortformRule>> = emptyMap()
    private val lastEvaluated = HashMap<String, Long>()
    private val active = HashMap<String, ShortformRule>()

    val watchedPackages: Set<String> get() = rulesByPackage.keys

    fun setRules(rules: List<ShortformRule>) {
        rulesByPackage = rules.groupBy { it.packageName }
        // Forget surfaces whose rule was removed or changed.
        active.entries.removeAll { (pkg, rule) -> rulesByPackage[pkg]?.contains(rule) != true }
    }

    /** Forgets which surfaces are open, so the next evaluation reports them as entered again. */
    fun clearActive() {
        active.clear()
        lastEvaluated.clear()
    }

    fun watches(packageName: String) = packageName in rulesByPackage

    /** The surface [packageName] is on right now, if any. */
    fun activeRule(packageName: String): ShortformRule? = active[packageName]

    /** [roots] is only called when an evaluation actually runs; this releases what it returns. */
    fun evaluate(packageName: String, roots: () -> List<NodeView>): Outcome {
        val rules = rulesByPackage[packageName] ?: return Outcome.Evaluated(emptyList())
        val now = clock.elapsedRealtime()
        val last = lastEvaluated[packageName]
        if (last != null && now - last < throttleMs) return Outcome.Throttled(last + throttleMs)
        lastEvaluated[packageName] = now

        val matched = if (rules.any { it.isWholeApp }) {
            RuleMatcher.match(rules, packageName, null)
        } else {
            val windows = roots()
            try {
                windows.firstNotNullOfOrNull { RuleMatcher.match(rules, packageName, it) }
            } finally {
                windows.forEach { it.release() }
            }
        }
        return Outcome.Evaluated(transition(packageName, matched))
    }

    /** The package left the foreground: any surface it was on is exited. */
    fun onPackageLeft(packageName: String): DetectorEvent? {
        lastEvaluated.remove(packageName)
        return active.remove(packageName)?.let { DetectorEvent.Exited(it) }
    }

    private fun transition(packageName: String, matched: ShortformRule?): List<DetectorEvent> {
        val previous = active[packageName]
        if (previous == matched) return emptyList()
        if (matched == null) active.remove(packageName) else active[packageName] = matched
        return listOfNotNull(previous?.let { DetectorEvent.Exited(it) }, matched?.let { DetectorEvent.Entered(it) })
    }
}

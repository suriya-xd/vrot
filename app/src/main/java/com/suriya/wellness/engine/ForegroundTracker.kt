package com.suriya.wellness.engine

/**
 * Which app is in front, from window-state events. Overlays that aren't apps (system UI, the
 * keyboard) are ignored so they don't look like the user leaving the app.
 */
class ForegroundTracker(private val ignored: () -> Set<String>) {
    data class Change(val from: String?, val to: String, val at: Long)

    var current: String? = null
        private set
    var since: Long = 0
        private set

    fun onWindowStateChanged(packageName: String, at: Long): Change? {
        if (packageName in ignored() || packageName == current) return null
        val change = Change(current, packageName, at)
        current = packageName
        since = at
        return change
    }
}

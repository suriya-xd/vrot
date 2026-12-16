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

    /**
     * [focused] is the app that really has focus, when the caller knows it: a popup, sidebar or
     * toast of another app also sends this event without the current app having been left.
     */
    fun onWindowStateChanged(packageName: String, at: Long, focused: String? = null): Change? {
        if (packageName in ignored() || packageName == current) return null
        if (focused != null && focused == current) return null
        val change = Change(current, packageName, at)
        current = packageName
        since = at
        return change
    }
}

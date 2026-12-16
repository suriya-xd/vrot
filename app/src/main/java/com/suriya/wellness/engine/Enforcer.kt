package com.suriya.wellness.engine

import com.suriya.wellness.core.Clock

/** The system actions an exit needs; GuardService implements them. */
interface ExitActions {
    fun back()
    fun home()
    fun showBlockScreen(reason: BlockReason)
}

/**
 * The single place that closes an app (spec: Enforcer). Android can't force-stop other apps, so
 * "close" means: optional BACK, then HOME, then the block screen. Repeat triggers for the same
 * package within [debounceMs] are ignored so one detection can't loop.
 */
class Enforcer(
    private val clock: Clock,
    private val actions: ExitActions,
    private val debounceMs: Long = 1_500,
    private val backFirst: Boolean = false,
) {
    private val lastExit = HashMap<String, Long>()

    /** Returns false when debounced. */
    fun exit(reason: BlockReason): Boolean {
        val now = clock.elapsedRealtime()
        val last = lastExit[reason.packageName]
        if (last != null && now - last < debounceMs) return false
        lastExit[reason.packageName] = now
        if (backFirst) actions.back()
        actions.home()
        actions.showBlockScreen(reason)
        return true
    }
}

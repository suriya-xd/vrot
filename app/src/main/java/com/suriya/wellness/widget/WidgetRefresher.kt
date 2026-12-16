package com.suriya.wellness.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.suriya.wellness.core.Clock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Redraws the widget when a count changes, at most once per [MIN_GAP_MS] (spec F3: Updates).
 * The first change after a quiet spell draws at once; changes during the gap are drawn together
 * at its end, so the widget is never more than 2 s behind.
 */
@Singleton
class WidgetRefresher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var dirty = false
    private var job: Job? = null
    private var lastRun = Long.MIN_VALUE / 2

    @Synchronized
    fun request() {
        dirty = true
        if (job != null) return
        job = scope.launch {
            while (true) {
                delay((lastRun + MIN_GAP_MS - clock.elapsedRealtime()).coerceAtLeast(0))
                if (!takeDirty()) break
                lastRun = clock.elapsedRealtime()
                runCatching { ShortsWidget().updateAll(context) }
            }
        }
    }

    /** Clears the flag, or ends the loop when there is nothing to draw. */
    @Synchronized
    private fun takeDirty(): Boolean {
        if (!dirty) {
            job = null
            return false
        }
        dirty = false
        return true
    }

    private companion object {
        const val MIN_GAP_MS = 2_000L
    }
}

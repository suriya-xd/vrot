package com.suriya.wellness.ui.shorts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.settings.AppSettings
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.shortform.PendingSurface
import com.suriya.wellness.data.shortform.ShortformRepository
import com.suriya.wellness.data.strict.EditResult
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.widget.WidgetRefresher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class WatchTimeState(
    val limitMin: Int,
    val remainingMs: Long,
    val pending: Pair<Int, LocalDate>?,
    val strict: Boolean,
    /** False until the owner first chooses a time; that choice applies at once. */
    val everSet: Boolean,
) {
    companion object {
        fun of(s: AppSettings, today: LocalDate) = WatchTimeState(
            limitMin = s.watch.limitMinOn(today),
            remainingMs = s.watch.remainingMsOn(today),
            pending = s.watch.pendingAfter(today),
            strict = s.strictOn(today),
            everSet = s.watch.limitMin != null,
        )
    }
}

data class FeedRow(
    val ruleId: String,
    val label: String,
    val packageName: String,
    val mode: SurfaceMode,
    val pending: PendingSurface?,
    val viewed: Int,
    val blocked: Int,
    val installed: Boolean,
)

data class ShortsState(val watch: WatchTimeState, val feeds: List<FeedRow>, val goal: Int) {
    val viewed: Int get() = feeds.sumOf { it.viewed }
    val blocked: Int get() = feeds.sumOf { it.blocked }
}

/** A looser mode that strict mode queued: offered as a snackbar with Undo. */
data class QueuedMode(val feed: FeedRow, val mode: SurfaceMode)

@HiltViewModel
class ShortsViewModel @Inject constructor(
    private val shortform: ShortformRepository,
    private val settings: SettingsRepository,
    private val appInfo: AppInfoProvider,
    private val widget: WidgetRefresher,
) : ViewModel() {
    init {
        // Strict-mode edits whose day has come show as applied even if the service is off.
        viewModelScope.launch { shortform.applyDuePending() }
    }

    val state: StateFlow<ShortsState?> =
        combine(shortform.surfaces, shortform.observeDaily(shortform.today()), shortform.pending, settings.settings) { surfaces, daily, pending, s ->
            val counts = daily.associateBy { it.ruleId }
            ShortsState(
                watch = WatchTimeState.of(s, shortform.today()),
                feeds = surfaces.map { (rule, setting) ->
                    val row = counts[rule.id]
                    FeedRow(
                        ruleId = rule.id,
                        label = rule.label,
                        packageName = rule.packageName,
                        mode = setting.mode,
                        pending = pending[rule.id],
                        viewed = row?.viewed ?: 0,
                        blocked = row?.blocked ?: 0,
                        installed = appInfo.isInstalled(rule.packageName),
                    )
                },
                goal = s.dailyShortformGoal,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _queued = Channel<QueuedMode>(Channel.CONFLATED)
    val queued: Flow<QueuedMode> = _queued.receiveAsFlow()

    fun setMode(feed: FeedRow, mode: SurfaceMode) {
        viewModelScope.launch {
            if (shortform.setMode(feed.ruleId, mode) == EditResult.DEFERRED) _queued.send(QueuedMode(feed, mode))
        }
    }

    /** Choosing the mode already in force drops the queued one. */
    fun keepMode(feed: FeedRow) {
        viewModelScope.launch { shortform.setMode(feed.ruleId, feed.mode) }
    }

    fun setWatchLimit(minutes: Int) {
        viewModelScope.launch { settings.setWatchLimit(minutes, shortform.today()) }
    }

    fun setGoal(goal: Int) {
        viewModelScope.launch {
            settings.setDailyShortformGoal(goal.coerceIn(MIN_GOAL, MAX_GOAL))
            widget.request()
        }
    }

    companion object {
        const val MIN_GOAL = 5
        const val MAX_GOAL = 200
        const val GOAL_STEP = 5
    }
}

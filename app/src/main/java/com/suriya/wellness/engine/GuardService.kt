package com.suriya.wellness.engine

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.suriya.wellness.core.BootCount
import com.suriya.wellness.core.Clock
import com.suriya.wellness.data.model.EnforcementReason
import com.suriya.wellness.data.model.TimerState
import com.suriya.wellness.data.settings.AppSettings
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.timers.TimedAppConfig
import com.suriya.wellness.data.timers.TimersRepository
import com.suriya.wellness.timers.OverlayChip
import com.suriya.wellness.timers.TimerAlarms
import com.suriya.wellness.timers.TimerNotifier
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.shortform.ShortformRepository
import com.suriya.wellness.data.shortform.SurfaceSetting
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.rules.AccessibilityNodeView
import com.suriya.wellness.rules.NodeView
import com.suriya.wellness.rules.RuleMatcher
import com.suriya.wellness.rules.ShortformRule
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The real-time engine (spec: Architecture). Receives window events from watched apps only,
 * tracks the foreground app and runs the short-form detector. All work happens on one
 * background thread; the main thread only copies the few event fields needed.
 *
 * Entering a surface in Block mode exits the app (spec F1: Enforcement flow); every detection
 * is also reported to [EngineState] for the Rule Inspector.
 */
@AndroidEntryPoint
class GuardService : AccessibilityService() {
    @Inject lateinit var engineState: EngineState
    @Inject lateinit var inspector: InspectorSession
    @Inject lateinit var clock: Clock
    @Inject lateinit var appInfo: AppInfoProvider
    @Inject lateinit var shortform: ShortformRepository
    @Inject lateinit var timers: TimersRepository
    @Inject lateinit var alarms: TimerAlarms
    @Inject lateinit var notifier: TimerNotifier
    @Inject lateinit var bootCount: BootCount
    @Inject lateinit var settingsRepo: SettingsRepository

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val rechecks = HashMap<String, Job>()
    private var launchers: Set<String> = emptySet()
    private var ignored: Set<String> = emptySet()
    private var lastCaptureAt = 0L
    private var lastNoticeAt = 0L
    private var settings: Map<String, SurfaceSetting> = emptyMap()

    /** Packages with a surface whose views are counted; read on the main thread, written on ours. */
    @Volatile private var countedPackages: Set<String> = emptySet()
    private lateinit var viewCounter: ViewCounter
    private var inspectorListening = false
    private var neverTimed: Set<String> = emptySet()
    private var overlayEnabled = false
    private var overlayOnlyNearEnd = true
    private var running: SessionTimerEngine.Effect.Running? = null
    private var ticker: Job? = null
    private var prefs = AppSettings()

    /** Blocked feeds on screen that the daily watch time allows, by rule id. */
    private val watching = LinkedHashMap<String, ShortformRule>()
    private lateinit var stopwatch: WatchStopwatch
    private var watchTicker: Job? = null
    private var lastWatchSave = 0L
    private var watchWarned = false
    private lateinit var timerEngine: SessionTimerEngine
    private lateinit var chip: OverlayChip

    /** Screen off pauses a running timer like leaving the app; unlocking resumes the app still in front. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action
            scope.launch {
                when (action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        applyTimer(timerEngine.onForeground(null))
                        pauseWatch()
                    }
                    // Woken before the lock screen came up: USER_PRESENT isn't sent then.
                    Intent.ACTION_SCREEN_ON -> if (inUse()) {
                        applyTimer(timerEngine.onForeground(tracker.current))
                        resumeWatch()
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        applyTimer(timerEngine.onForeground(tracker.current))
                        resumeWatch()
                    }
                }
            }
        }
    }

    private lateinit var tracker: ForegroundTracker
    private lateinit var detector: ShortFormDetector
    private lateinit var enforcer: Enforcer

    private val actions = object : ExitActions {
        override fun back() { performGlobalAction(GLOBAL_ACTION_BACK) }
        override fun home() { performGlobalAction(GLOBAL_ACTION_HOME) }
        override fun showBlockScreen(reason: BlockReason) {
            startActivity(reason.writeTo(Intent(this@GuardService, BlockActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        tracker = ForegroundTracker { ignored }
        detector = ShortFormDetector(clock)
        enforcer = Enforcer(clock, actions)
        timerEngine = SessionTimerEngine(clock) { bootCount.current() }
        viewCounter = ViewCounter(clock, screenHeightPx = { resources.displayMetrics.heightPixels })
        stopwatch = WatchStopwatch(clock)
        chip = OverlayChip(this)
        scope.launch {
            launchers = appInfo.launchers().toSet()
            ignored = setOf(SYSTEM_UI) + inputMethodPackages()
            neverTimed = appInfo.neverTimed()
            prefs = settingsRepo.settings.first()
            stopwatch.load(prefs.watch.usedDate, prefs.watch.usedMs)
            // Timers first, so a lock is enforced from the first event after a restart.
            applyTimer(timerEngine.setConfigs(timedConfigs(timers.allConfigs())))
            applyTimer(timerEngine.load(timers.allStates()))
            applyPackageFilter()
            launch {
                timers.configs.collect { configs ->
                    applyTimer(timerEngine.setConfigs(timedConfigs(configs)))
                    applyPackageFilter()
                }
            }
            launch {
                settingsRepo.settings.collect {
                    prefs = it
                    overlayEnabled = it.overlayChipEnabled
                    overlayOnlyNearEnd = it.overlayOnlyNearEnd
                    updateChip()
                }
            }
            launch { applyPendingEachDay() }
            shortform.surfaces.combine(inspector.state.map { it.listeningToAll }.distinctUntilChanged()) { s, all -> s to all }
                .collect { (surfaces, listenToAll) ->
                    settings = surfaces.associate { (rule, setting) -> rule.id to setting }
                    // Block surfaces count too, for views within the daily watch time.
                    countedPackages = surfaces.filter { it.second.mode != SurfaceMode.OFF && it.first.advanceSignal != null }
                        .map { it.first.packageName }.toSet()
                    // Off surfaces aren't watched at all, which also keeps their apps out of the event filter.
                    detector.setRules(surfaces.filter { it.second.mode != SurfaceMode.OFF }.map { it.first })
                    // A changed mode applies to a feed that is already open.
                    detector.clearActive()
                    watching.clear()
                    pauseWatch()
                    tracker.current?.let(::evaluate)
                    inspectorListening = listenToAll
                    applyPackageFilter()
                }
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch {
            inspector.testExits.collect {
                val target = tracker.current ?: return@collect
                enforcer.exit(BlockReason(BlockReason.Kind.TEST, target, appInfo.label(target)))
            }
        }
        engineState.setConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        val type = event.eventType
        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED && pkg in countedPackages) {
            // Copy what the counter needs now: the event is recycled after this call returns.
            val scroll = ScrollInfo(
                viewId = event.source?.let { src -> src.viewIdResourceName.also { AccessibilityNodeView(src).release() } },
                fromIndex = event.fromIndex,
                toIndex = event.toIndex,
                deltaY = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) event.scrollDeltaY else null,
            )
            scope.launch { onScrolled(pkg, scroll) }
        }
        if (pkg == packageName) {
            // Vrot itself is never blocked, but coming to the front still pauses a running timer.
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) scope.launch { onForegroundEvent(pkg) }
            return
        }
        scope.launch { handle(pkg, type) }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        engineState.setConnected(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        engineState.setConnected(false)
        runCatching { unregisterReceiver(screenReceiver) }
        if (::chip.isInitialized) chip.hide()
        if (::timerEngine.isInitialized) {
            notifier.cancelRunning()
            notifier.cancelWatching()
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun handle(pkg: String, type: Int) {
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) onForegroundEvent(pkg)
        noticeTimedApp(pkg)
        // A locked app showing anywhere (also split screen or picture-in-picture) goes home again.
        timerEngine.onAppEvent(pkg)?.let { exit -> if (isVisible(pkg)) applyTimer(listOf(exit)) }
        if (inspector.recording) capture()
        if (detector.watches(pkg)) evaluate(pkg)
    }

    private fun onForegroundEvent(pkg: String) {
        // While something counts down, only believe the event if focus moved; the ticker catches a late move.
        val focused = if (running != null || stopwatch.running) focusedApp() else null
        tracker.onWindowStateChanged(pkg, clock.elapsedRealtime(), focused)?.let(::onForegroundChanged)
    }

    private fun onForegroundChanged(change: ForegroundTracker.Change) {
        engineState.setForeground(change.to)
        change.from?.let { left -> detector.onPackageLeft(left)?.let(::report) }
        applyTimer(timerEngine.onForeground(change.to))
    }

    /**
     * A timed app is sending events but its timer isn't running: the window event was missed (the
     * service restarted, a popup came and went, the screen blinked off). Start it if it has focus.
     */
    private fun noticeTimedApp(pkg: String) {
        if (timerEngine.foreground == pkg || pkg !in timerEngine.watchedPackages) return
        val now = clock.elapsedRealtime()
        if (now - lastNoticeAt < TICK_MS) return
        lastNoticeAt = now
        if (!inUse() || focusedApp() != pkg) return
        tracker.onWindowStateChanged(pkg, now)?.let(::onForegroundChanged)
        applyTimer(timerEngine.onForeground(pkg)) // No-op when the line above already did it.
    }

    /** The reverse: the timer runs but another app has focus now. */
    private fun noticeLeft() {
        val focused = focusedApp() ?: return
        tracker.onWindowStateChanged(focused, clock.elapsedRealtime())?.let(::onForegroundChanged)
    }

    /** Keeps sending a locked app away until it is really gone, even if it sends no events. */
    private fun confirmExit(pkg: String) {
        val key = "exit:$pkg"
        if (rechecks[key]?.isActive == true) return
        rechecks[key] = scope.launch {
            while (true) {
                delay(EXIT_RECHECK_MS)
                val exit = timerEngine.onAppEvent(pkg) ?: break
                if (!inUse() || focusedApp() != pkg) break
                applyTimer(listOf(exit))
            }
        }
    }

    /** Screen on and unlocked. */
    private fun inUse(): Boolean =
        getSystemService(PowerManager::class.java).isInteractive && !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    /** The app whose window has focus, or null when unknown (for example under the notification shade). */
    private fun focusedApp(): String? = try {
        val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val root = (apps.firstOrNull { it.isFocused } ?: apps.firstOrNull { it.isActive })?.root
        val name = root?.packageName?.toString()
        root?.let { AccessibilityNodeView(it).release() }
        apps.forEach(::recycle)
        name
    } catch (e: RuntimeException) {
        Log.w(TAG, "Could not read the focused window", e)
        null
    }

    private fun isVisible(pkg: String): Boolean {
        val roots = rootsOf(pkg)
        roots.forEach { it.release() }
        return roots.isNotEmpty()
    }

    private fun timedConfigs(configs: List<TimedAppConfig>) = configs.filter { it.packageName !in neverTimed }

    /** Carries out what the timer engine decided. */
    private fun applyTimer(effects: List<SessionTimerEngine.Effect>) {
        for (effect in effects) {
            when (effect) {
                is SessionTimerEngine.Effect.Persist -> scope.launch { timers.saveState(effect.state) }
                is SessionTimerEngine.Effect.Exit -> {
                    val kind = if (effect.kind == SessionTimerEngine.ExitKind.TIME_UP) BlockReason.Kind.TIME_UP else BlockReason.Kind.LOCKED
                    val exited = enforcer.exit(BlockReason(kind, effect.packageName, appInfo.label(effect.packageName), untilWall = effect.untilWall))
                    if (exited) {
                        val reason = if (kind == BlockReason.Kind.TIME_UP) EnforcementReason.TIME_UP else EnforcementReason.LOCKED
                        scope.launch { timers.logEnforcement(effect.packageName, reason) }
                    }
                    confirmExit(effect.packageName)
                }
                is SessionTimerEngine.Effect.Warn -> notifier.warn(appInfo.label(effect.packageName), effect.remainingMs)
                is SessionTimerEngine.Effect.ScheduleUnlock -> alarms.scheduleUnlock(effect.packageName, effect.atElapsed)
                is SessionTimerEngine.Effect.Running -> onRunningChanged(effect)
            }
        }
    }

    private fun onRunningChanged(effect: SessionTimerEngine.Effect.Running) {
        val pkg = effect.packageName
        running = effect.takeIf { pkg != null }
        ticker?.cancel()
        if (pkg == null) {
            notifier.cancelRunning()
        } else {
            notifier.showRunning(appInfo.label(pkg), effect.remainingMs, clock.nowMillis())
            ticker = scope.launch {
                while (true) {
                    delay(TICK_MS)
                    noticeLeft()
                    applyTimer(timerEngine.tick())
                    updateChip()
                }
            }
        }
        updateChip()
        // While a timer runs, every app's window changes are needed to notice the owner leaving.
        applyPackageFilter()
    }

    private fun updateChip() {
        if (!::chip.isInitialized) return
        // Remaining and full length of what is counting down: the app's session, the watch time, or both.
        val session = running?.let { r ->
            r.packageName?.let(timerEngine::state)?.takeIf { it.state == TimerState.RUNNING }
                ?.let { it.remainingMs - (clock.elapsedRealtime() - it.lastTransitionElapsed) to r.sessionMs }
        }
        val watch = if (stopwatch.running) watchLeftMs() to watchLimitMs() else null
        val next = listOfNotNull(session, watch)
            .filter { (left, total) -> !overlayOnlyNearEnd || left <= total * NEAR_END_FRACTION }
            .minOfOrNull { it.first }
        if (!overlayEnabled || next == null) chip.hide() else chip.show(next)
    }

    /** Strict-mode edits that wait for "tomorrow" apply at each local midnight. */
    private suspend fun applyPendingEachDay() {
        while (true) {
            timers.applyDuePending()
            shortform.applyDuePending()
            val now = java.time.Instant.ofEpochMilli(clock.nowMillis()).atZone(clock.zone())
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay(clock.zone())
            delay(java.time.Duration.between(now, midnight).toMillis() + MIDNIGHT_GRACE_MS)
        }
    }

    private fun evaluate(pkg: String) {
        when (val outcome = detector.evaluate(pkg) { rootsOf(pkg) }) {
            is ShortFormDetector.Outcome.Evaluated -> outcome.events.forEach(::report)
            is ShortFormDetector.Outcome.Throttled -> {
                if (rechecks[pkg]?.isActive == true) return
                rechecks[pkg] = scope.launch {
                    delay((outcome.retryAtElapsed - clock.elapsedRealtime()).coerceAtLeast(0))
                    evaluate(pkg)
                }
            }
        }
    }

    private fun report(event: DetectorEvent) {
        val entered = event is DetectorEvent.Entered
        Log.d(TAG, "${if (entered) "Entered" else "Exited"} ${event.rule.id}")
        engineState.report(
            EngineState.Detection(event.rule.id, event.rule.label, event.rule.packageName, entered, clock.nowMillis()),
        )
        when (event) {
            is DetectorEvent.Entered -> onEntered(event.rule)
            is DetectorEvent.Exited -> {
                viewCounter.onExited(event.rule)
                watching.remove(event.rule.id)
                if (watching.isEmpty()) pauseWatch()
            }
        }
    }

    /** A feed scrolled: another video, if the counter says so (spec F3). */
    private fun onScrolled(pkg: String, scroll: ScrollInfo) {
        val rule = detector.activeRule(pkg) ?: return
        if (viewCounter.onScrolled(rule, scroll)) scope.launch { shortform.recordViewed(rule) }
    }

    private fun countEntered(rule: ShortformRule) {
        if (viewCounter.onEntered(rule)) scope.launch { shortform.recordViewed(rule) }
    }

    private fun onEntered(rule: ShortformRule) {
        when (ShortformPolicy.onEntered(settings[rule.id]?.mode, watchTimeLeft = watchLeftMs() > 0)) {
            ShortformPolicy.Action.BLOCK -> {
                val exited = enforcer.exit(shortformReason(rule))
                if (exited) {
                    scope.launch { shortform.recordBlocked(rule) }
                } else {
                    // Debounced: forget the surface so the next event from the feed tries again.
                    detector.onPackageLeft(rule.packageName)
                }
            }
            ShortformPolicy.Action.ALLOW_TIMED -> {
                countEntered(rule)
                watching[rule.id] = rule
                resumeWatch()
            }
            ShortformPolicy.Action.COUNT -> countEntered(rule)
            ShortformPolicy.Action.IGNORE -> Unit
        }
    }

    private fun watchLimitMs() = prefs.watch.limitMinOn(stopwatch.today()) * 60_000L

    private fun watchLeftMs() = watchLimitMs() - stopwatch.usedTodayMs()

    private fun shortformReason(rule: ShortformRule): BlockReason {
        if (watchLimitMs() == 0L) return BlockReason(BlockReason.Kind.SHORTFORM, rule.packageName, rule.label, rule.id)
        val midnight = stopwatch.today().plusDays(1).atStartOfDay(clock.zone()).toInstant().toEpochMilli()
        return BlockReason(BlockReason.Kind.WATCH_TIME_UP, rule.packageName, rule.label, rule.id, untilWall = midnight)
    }

    /** Starts the daily watch time counting if an allowed feed is on screen and the phone is in use. */
    private fun resumeWatch() {
        if (watching.isEmpty() || stopwatch.running || !inUse()) return
        stopwatch.start()
        lastWatchSave = clock.elapsedRealtime()
        notifier.showWatching(watchLeftMs(), clock.nowMillis())
        watchTicker = scope.launch {
            while (true) {
                delay(TICK_MS)
                tickWatch()
            }
        }
        updateChip()
    }

    private fun pauseWatch() {
        if (!stopwatch.running) return
        watchTicker?.cancel()
        stopwatch.stop()
        saveWatch()
        notifier.cancelWatching()
        updateChip()
    }

    private fun saveWatch() {
        lastWatchSave = clock.elapsedRealtime()
        val used = stopwatch.usedTodayMs()
        val day = stopwatch.today()
        scope.launch { settingsRepo.setWatchUsed(day, used) }
    }

    private fun tickWatch() {
        // A playing video may send no events, so look: is the feed still on screen?
        noticeLeft()
        watching.values.map { it.packageName }.distinct().forEach(::evaluate)
        if (!stopwatch.running) return
        val left = watchLeftMs()
        if (left <= 0) {
            endWatch()
            return
        }
        if (left > WATCH_WARN_MS) {
            watchWarned = false
        } else if (!watchWarned) {
            watchWarned = true
            if (watchLimitMs() > WATCH_WARN_MS) notifier.warnWatching(left)
        }
        if (clock.elapsedRealtime() - lastWatchSave >= WATCH_SAVE_MS) saveWatch()
        updateChip()
    }

    /** The day's watch time ran out with a feed open: close it. */
    private fun endWatch() {
        val open = watching.values.toList()
        watching.clear()
        pauseWatch()
        for (rule in open) {
            enforcer.exit(shortformReason(rule))
            viewCounter.onExited(rule)
            detector.onPackageLeft(rule.packageName)
            // If the feed is somehow still there, this enters it again, which now blocks.
            scope.launch {
                delay(EXIT_RECHECK_MS)
                evaluate(rule.packageName)
            }
        }
    }

    /** Root nodes of every visible app window of [pkg] (split screen and PiP included). */
    private fun rootsOf(pkg: String): List<NodeView> {
        val found = ArrayList<NodeView>()
        for (root in appWindowRoots()) {
            if (root.packageName?.toString() == pkg) found += AccessibilityNodeView(root) else AccessibilityNodeView(root).release()
        }
        if (found.isEmpty()) {
            rootInActiveWindow?.let { root ->
                if (root.packageName?.toString() == pkg) found += AccessibilityNodeView(root) else AccessibilityNodeView(root).release()
            }
        }
        return found
    }

    private fun appWindowRoots(): List<AccessibilityNodeInfo> = try {
        windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { window ->
            window.root.also { recycle(window) }
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "Could not read windows", e)
        emptyList()
    }

    /** Inspector: logs visible nodes of every app window, at most twice a second. */
    private fun capture() {
        val now = clock.elapsedRealtime()
        if (now - lastCaptureAt < CAPTURE_INTERVAL_MS) return
        lastCaptureAt = now
        val nodes = LinkedHashSet<CapturedNode>()
        appWindowRoots().forEach { root ->
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg != packageName) collect(root, pkg, 0, nodes)
            AccessibilityNodeView(root).release()
        }
        inspector.capture(nodes)
    }

    private fun collect(node: AccessibilityNodeInfo, pkg: String, depth: Int, out: MutableSet<CapturedNode>) {
        if (out.size >= CAPTURE_MAX_NODES) return
        val id = node.viewIdResourceName
        val desc = node.contentDescription?.toString()
        if (node.isVisibleToUser && (id != null || desc != null)) {
            out += CapturedNode(pkg, id, node.className?.toString(), desc)
        }
        if (depth >= RuleMatcher.MAX_DEPTH) return
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collect(child, pkg, depth + 1, out)
            AccessibilityNodeView(child).release()
        }
    }

    /**
     * Watched packages plus launchers (to see the user leave); every package while the Inspector
     * listens or a timer runs (leaving to any app must pause it).
     */
    private fun applyPackageFilter() {
        val info = serviceInfo ?: return
        val listenToAll = inspectorListening || running != null
        val packages = if (listenToAll) null else (detector.watchedPackages + timerEngine.watchedPackages + launchers).sorted()
        if (info.packageNames?.toList() == packages) return
        info.packageNames = packages?.toTypedArray()
        serviceInfo = info
    }

    private fun inputMethodPackages(): Set<String> =
        getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.map { it.packageName }?.toSet().orEmpty()

    private fun recycle(window: AccessibilityWindowInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            window.recycle()
        }
    }

    private companion object {
        const val TAG = "GuardService"
        const val SYSTEM_UI = "com.android.systemui"
        const val CAPTURE_INTERVAL_MS = 500L
        const val CAPTURE_MAX_NODES = 300
        const val WATCH_WARN_MS = 60_000L

        /** How often the watch time used is saved while a feed is open. */
        const val WATCH_SAVE_MS = 10_000L
        const val TICK_MS = 1_000L

        /** Longer than the Enforcer's debounce, so a repeated exit isn't ignored. */
        const val EXIT_RECHECK_MS = 2_000L
        const val MIDNIGHT_GRACE_MS = 1_000L

        /** "Show only near the end": the chip appears in the last 20% of the session. */
        const val NEAR_END_FRACTION = 0.2
    }
}

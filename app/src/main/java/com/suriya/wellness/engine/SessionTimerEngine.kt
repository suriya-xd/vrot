package com.suriya.wellness.engine

import com.suriya.wellness.core.Clock
import com.suriya.wellness.data.db.TimerStateEntity
import com.suriya.wellness.data.model.TimerState
import com.suriya.wellness.data.timers.TimedAppConfig
import java.time.Instant

/**
 * Per-app session timers with a cooldown lockout (spec F2: State machine).
 *
 *     Idle ──open──▶ Running ──leave──▶ Paused ──reopen before reset gap──▶ Running
 *                     │                   └──reset gap passes──▶ Idle
 *                     └──hits 0──▶ Locked ──cooldown ends──▶ Idle   (opening while Locked: sent home)
 *
 * Counts in elapsed realtime, so changing the clock can't shorten it. Pure: it returns
 * [Effect]s and GuardService carries them out (persist, exit, notify, alarms).
 */
class SessionTimerEngine(private val clock: Clock, private val bootCount: () -> Int) {

    enum class ExitKind { TIME_UP, LOCKED }

    sealed interface Effect {
        /** Write this state to Room now. */
        data class Persist(val state: TimerStateEntity) : Effect

        data class Exit(val packageName: String, val kind: ExitKind, val untilWall: Long) : Effect

        data class Warn(val packageName: String, val remainingMs: Long) : Effect

        /** Arm the cooldown-end alarm. */
        data class ScheduleUnlock(val packageName: String, val atElapsed: Long, val atWall: Long) : Effect

        /** The running timer changed: [packageName] null means none is running now. */
        data class Running(val packageName: String?, val remainingMs: Long = 0, val sessionMs: Long = 0) : Effect
    }

    private var configs: Map<String, TimedAppConfig> = emptyMap()
    private val timers = HashMap<String, TimerStateEntity>()
    private val warned = HashSet<String>()
    private var lastCheckpoint = 0L

    var foreground: String? = null
        private set

    /** Apps whose events GuardService must receive: enabled timers and anything still locked. */
    val watchedPackages: Set<String>
        get() = configs.values.filter { it.enabled }.map { it.packageName }.toSet() +
            timers.values.filter { it.state == TimerState.LOCKED }.map { it.packageName }

    val hasRunning: Boolean get() = foreground?.let { timers[it]?.state == TimerState.RUNNING } == true

    /** Restores stored timers (after [setConfigs], so reset gaps are known). */
    fun load(states: List<TimerStateEntity>): List<Effect> = buildList {
        states.forEach { stored ->
            val s = TimerRestore.normalize(stored, configs[stored.packageName], clock.elapsedRealtime(), clock.nowMillis(), bootCount())
            timers[s.packageName] = s
            if (s != stored) add(Effect.Persist(s))
            if (s.state == TimerState.LOCKED) add(Effect.ScheduleUnlock(s.packageName, s.lockedUntilElapsed!!, s.lockedUntilWall!!))
        }
    }

    fun setConfigs(list: List<TimedAppConfig>): List<Effect> = buildList {
        configs = list.associateBy { it.packageName }
        for ((pkg, t) in timers.toMap()) {
            val config = configs[pkg]
            when {
                t.state == TimerState.LOCKED || t.state == TimerState.IDLE -> Unit
                // Disabled or removed: the session ends. A lock is never lifted early.
                config == null || !config.enabled -> {
                    if (t.state == TimerState.RUNNING && pkg == foreground) add(Effect.Running(null))
                    addAll(store(idle(t)))
                }
                // A shorter session takes effect on the running one.
                t.state == TimerState.RUNNING && remainingNow(t) > config.sessionMs -> {
                    addAll(store(rebase(t, config.sessionMs)))
                    if (pkg == foreground) add(running(pkg, config.sessionMs, config))
                }
                t.state == TimerState.PAUSED && t.remainingMs > config.sessionMs -> addAll(store(t.copy(remainingMs = config.sessionMs)))
            }
        }
    }

    /** The app in front changed; null means none (screen off). */
    fun onForeground(packageName: String?): List<Effect> {
        if (packageName == foreground) return emptyList()
        val effects = mutableListOf<Effect>()
        foreground?.let { previous ->
            val t = timers[previous]
            if (t != null && t.state == TimerState.RUNNING) {
                effects += store(pause(t))
                effects += Effect.Running(null)
            }
        }
        foreground = packageName
        if (packageName != null) effects += enter(packageName)
        return effects
    }

    /** Any event from [packageName]: a locked app is sent home again, even without a foreground change. */
    fun onAppEvent(packageName: String): Effect.Exit? {
        val t = settled(packageName) ?: return null
        return if (t.state == TimerState.LOCKED) Effect.Exit(packageName, ExitKind.LOCKED, t.lockedUntilWall!!) else null
    }

    /** Called about once a second while [hasRunning]. */
    fun tick(): List<Effect> {
        val pkg = foreground ?: return emptyList()
        val t = timers[pkg]?.takeIf { it.state == TimerState.RUNNING } ?: return emptyList()
        val config = configs[pkg] ?: return emptyList()
        val remaining = remainingNow(t)
        if (remaining <= 0) return lock(t, config)
        return buildList {
            val warnMs = config.warnMin * 60_000L
            if (config.warnMin > 0 && remaining <= warnMs && config.sessionMs > warnMs && warned.add(pkg)) {
                add(Effect.Warn(pkg, remaining))
            }
            val now = clock.elapsedRealtime()
            if (now - lastCheckpoint >= CHECKPOINT_MS) {
                lastCheckpoint = now
                addAll(store(rebase(t, remaining)))
            }
        }
    }

    fun state(packageName: String): TimerStateEntity? = settled(packageName)

    private fun enter(pkg: String): List<Effect> {
        val config = configs[pkg]
        val t = settled(pkg) ?: if (config?.enabled == true) fresh(pkg) else return emptyList()
        return when (t.state) {
            TimerState.LOCKED -> listOf(Effect.Exit(pkg, ExitKind.LOCKED, t.lockedUntilWall!!))
            TimerState.PAUSED -> if (config?.enabled == true) start(t, t.remainingMs, config) else emptyList()
            TimerState.IDLE -> {
                val local = Instant.ofEpochMilli(clock.nowMillis()).atZone(clock.zone()).toLocalDateTime()
                if (config?.enabled == true && config.isActiveAt(local)) {
                    warned.remove(pkg)
                    start(t, config.sessionMs, config)
                } else {
                    emptyList()
                }
            }
            TimerState.RUNNING -> emptyList()
        }
    }

    private fun start(t: TimerStateEntity, remaining: Long, config: TimedAppConfig): List<Effect> {
        if (remaining <= 0) return lock(t, config)
        lastCheckpoint = clock.elapsedRealtime()
        return store(rebase(t.copy(state = TimerState.RUNNING), remaining)) + running(t.packageName, remaining, config)
    }

    private fun lock(t: TimerStateEntity, config: TimedAppConfig): List<Effect> {
        val now = clock.elapsedRealtime()
        val wall = clock.nowMillis()
        val locked = t.copy(
            state = TimerState.LOCKED,
            remainingMs = 0,
            lastTransitionElapsed = now,
            lastTransitionWall = wall,
            lockedUntilElapsed = now + config.cooldownMs,
            lockedUntilWall = wall + config.cooldownMs,
            bootCount = bootCount(),
        )
        return store(locked) + listOf(
            Effect.Exit(t.packageName, ExitKind.TIME_UP, locked.lockedUntilWall!!),
            Effect.ScheduleUnlock(t.packageName, locked.lockedUntilElapsed!!, locked.lockedUntilWall),
            Effect.Running(null),
        )
    }

    private fun pause(t: TimerStateEntity) = rebase(t.copy(state = TimerState.PAUSED), remainingNow(t).coerceAtLeast(0))

    /** Same state, remaining measured from now. */
    private fun rebase(t: TimerStateEntity, remaining: Long) = t.copy(
        remainingMs = remaining,
        lastTransitionElapsed = clock.elapsedRealtime(),
        lastTransitionWall = clock.nowMillis(),
        bootCount = bootCount(),
    )

    private fun remainingNow(t: TimerStateEntity) = t.remainingMs - (clock.elapsedRealtime() - t.lastTransitionElapsed)

    /** Applies lazy transitions: an expired lock or a long enough pause become Idle. */
    private fun settled(pkg: String): TimerStateEntity? {
        val t = timers[pkg] ?: return null
        val now = clock.elapsedRealtime()
        val expired = when (t.state) {
            TimerState.LOCKED -> now >= t.lockedUntilElapsed!!
            TimerState.PAUSED -> now - t.lastTransitionElapsed >= (configs[pkg]?.resetGapMs ?: 0)
            else -> false
        }
        if (!expired) return t
        return idle(t).also { timers[pkg] = it }
    }

    private fun idle(t: TimerStateEntity) = TimerRestore.idle(t, clock.elapsedRealtime(), clock.nowMillis(), bootCount())

    private fun fresh(pkg: String) = TimerRestore.idle(
        TimerStateEntity(pkg, TimerState.IDLE, 0, 0, 0, null, null, 0),
        clock.elapsedRealtime(), clock.nowMillis(), bootCount(),
    )

    private fun running(pkg: String, remaining: Long, config: TimedAppConfig) = Effect.Running(pkg, remaining, config.sessionMs)

    private fun store(t: TimerStateEntity): List<Effect> {
        timers[t.packageName] = t
        return listOf(Effect.Persist(t))
    }

    private companion object {
        /** How often a running timer is saved, so a killed service loses at most this much. */
        const val CHECKPOINT_MS = 30_000L
    }
}

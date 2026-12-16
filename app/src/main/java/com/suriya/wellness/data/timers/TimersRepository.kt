package com.suriya.wellness.data.timers

import com.suriya.wellness.core.BootCount
import com.suriya.wellness.core.Clock
import com.suriya.wellness.data.db.EnforcementLogEntity
import com.suriya.wellness.data.db.LogDao
import com.suriya.wellness.data.db.TimerDao
import com.suriya.wellness.data.db.TimerStateEntity
import com.suriya.wellness.data.model.EnforcementReason
import com.suriya.wellness.data.model.TimerState
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.strict.EditResult
import com.suriya.wellness.data.strict.StrictPolicy
import com.suriya.wellness.engine.TimerRestore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** A timed app as stored: what applies now and any loosening edit waiting under strict mode. */
data class TimedApp(val config: TimedAppConfig, val pending: PendingConfig?)

/** Timed-app settings and timer states (spec F2). */
@Singleton
class TimersRepository @Inject constructor(
    private val dao: TimerDao,
    private val logDao: LogDao,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val bootCount: BootCount,
) {
    val apps: Flow<List<TimedApp>> = dao.observeTimedApps().map { rows -> rows.map { TimedApp(it.toConfig(), it.pending()) } }

    /** The configs in force, for the engine. */
    val configs: Flow<List<TimedAppConfig>> = apps.map { list -> list.map { it.config } }.distinctUntilChanged()

    val states: Flow<List<TimerStateEntity>> = dao.observeStates()

    suspend fun app(packageName: String): TimedApp? = dao.timedApp(packageName)?.let { TimedApp(it.toConfig(), it.pending()) }

    suspend fun allConfigs(): List<TimedAppConfig> = dao.timedApps().map { it.toConfig() }

    suspend fun allStates(): List<TimerStateEntity> = dao.allStates()

    suspend fun saveState(state: TimerStateEntity) = dao.upsertState(state)

    /**
     * Adds or edits a timed app. Adding and tightening apply at once; under strict mode a looser
     * edit applies its stricter half now and the full edit from tomorrow, and never while the app
     * is locked (spec F2: Anti-cheat).
     */
    suspend fun save(config: TimedAppConfig): EditResult {
        val existing = dao.timedApp(config.packageName)
        if (existing == null) {
            dao.upsertTimedApp(config.toEntity(null))
            return EditResult.APPLIED
        }
        val today = today()
        val plan = StrictPolicy.plan(existing.toConfig(), config, settings.strictOn(today), StrictPolicy::stricterOf, StrictPolicy::isLoosening)
        val pending = plan.pending?.let { PendingConfig(it, tomorrow(today)) }
        dao.upsertTimedApp(plan.now.toEntity(pending))
        return if (pending == null) EditResult.APPLIED else EditResult.DEFERRED
    }

    suspend fun setEnabled(packageName: String, enabled: Boolean): EditResult? {
        val app = app(packageName) ?: return null
        return save((app.pending?.config ?: app.config).copy(enabled = enabled))
    }

    /** Removing a timer is loosening: under strict mode it waits like any other. */
    suspend fun remove(packageName: String): EditResult {
        val existing = dao.timedApp(packageName) ?: return EditResult.APPLIED
        val today = today()
        if (!settings.strictOn(today)) {
            dao.deleteTimedApp(packageName)
            return EditResult.APPLIED
        }
        dao.upsertTimedApp(existing.toConfig().toEntity(PendingConfig(null, tomorrow(today))))
        return EditResult.DEFERRED
    }

    /** Drops a waiting edit, keeping what applies now. */
    suspend fun cancelPending(packageName: String) {
        dao.timedApp(packageName)?.let { dao.upsertTimedApp(it.copy(pendingConfigJson = null)) }
    }

    /** Applies waiting edits whose day has come, except for apps that are locked right now. */
    suspend fun applyDuePending() {
        val today = today()
        dao.timedApps().forEach { row ->
            val pending = row.pending() ?: return@forEach
            if (LocalDate.parse(pending.effectiveFrom) > today || isLocked(row.packageName)) return@forEach
            val config = pending.config
            if (config == null) dao.deleteTimedApp(row.packageName) else dao.upsertTimedApp(config.toEntity(null))
        }
    }

    /** The cooldown alarm fired: the lock is over (if it really is: the alarm may run early after a clock change). */
    suspend fun unlockIfDue(packageName: String): Boolean {
        val state = dao.state(packageName) ?: return false
        if (state.state != TimerState.LOCKED) return false
        val sameBoot = state.bootCount == bootCount.current()
        val over = if (sameBoot) clock.elapsedRealtime() >= (state.lockedUntilElapsed ?: 0) else clock.nowMillis() >= (state.lockedUntilWall ?: 0)
        if (!over) return false
        dao.upsertState(TimerRestore.idle(state, clock.elapsedRealtime(), clock.nowMillis(), bootCount.current()))
        return true
    }

    /** After a reboot: bring stored timers to the new boot (locks kept, by wall time). Returns the states still locked. */
    suspend fun restoreAfterBoot(): List<TimerStateEntity> {
        val configs = dao.timedApps().associate { it.packageName to it.toConfig() }
        val boot = bootCount.current()
        return dao.allStates().mapNotNull { stored ->
            val state = if (stored.bootCount == boot) {
                stored
            } else {
                TimerRestore.normalize(stored, configs[stored.packageName], clock.elapsedRealtime(), clock.nowMillis(), boot)
                    .also { dao.upsertState(it) }
            }
            state.takeIf { it.state == TimerState.LOCKED }
        }
    }

    suspend fun logEnforcement(packageName: String, reason: EnforcementReason) {
        logDao.insertEnforcement(EnforcementLogEntity(at = clock.nowMillis(), packageName = packageName, reason = reason, ruleId = null))
    }

    private suspend fun isLocked(packageName: String): Boolean {
        val state = dao.state(packageName) ?: return false
        return state.state == TimerState.LOCKED && (state.lockedUntilWall ?: 0) > clock.nowMillis()
    }

    fun today(): LocalDate = Instant.ofEpochMilli(clock.nowMillis()).atZone(clock.zone()).toLocalDate()

    private fun tomorrow(today: LocalDate) = today.plusDays(1).toString()
}

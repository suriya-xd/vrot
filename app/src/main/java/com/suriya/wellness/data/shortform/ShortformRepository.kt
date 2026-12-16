package com.suriya.wellness.data.shortform

import com.suriya.wellness.core.Clock
import com.suriya.wellness.data.db.EnforcementLogEntity
import com.suriya.wellness.data.db.LogDao
import com.suriya.wellness.data.db.ShortformDailyEntity
import com.suriya.wellness.data.db.ShortformDao
import com.suriya.wellness.data.db.ShortformSurfaceSettingEntity
import com.suriya.wellness.data.db.ShortformTotals
import com.suriya.wellness.data.model.EnforcementReason
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.rules.RuleRepository
import com.suriya.wellness.widget.WidgetRefresher
import com.suriya.wellness.rules.ShortformRule
import kotlinx.coroutines.flow.Flow
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.strict.EditResult
import com.suriya.wellness.data.strict.StrictPolicy
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Surface modes, per-day short-form counters, bypass allowance and the enforcement log (spec F1). */
@Singleton
class ShortformRepository @Inject constructor(
    private val dao: ShortformDao,
    private val logDao: LogDao,
    private val rules: RuleRepository,
    private val clock: Clock,
    private val settings: SettingsRepository,
    private val widget: WidgetRefresher,
) {
    /** Every rule in force with its effective setting. */
    val surfaces: Flow<List<Pair<ShortformRule, SurfaceSetting>>> =
        rules.rules.combine(dao.observeSurfaceSettings()) { ruleList, rows ->
            val resolved = SurfaceModes.resolve(ruleList, rows)
            ruleList.map { it to resolved.getValue(it.id) }
        }

    /** Loosening edits waiting under strict mode, by rule id. */
    val pending: Flow<Map<String, PendingSurface>> = dao.observeSurfaceSettings().map { rows ->
        rows.mapNotNull { row -> SurfaceModes.pending(row)?.let { row.ruleId to it } }.toMap()
    }

    fun today(): LocalDate = Instant.ofEpochMilli(clock.nowMillis()).atZone(clock.zone()).toLocalDate()

    fun observeDaily(date: LocalDate): Flow<List<ShortformDailyEntity>> = dao.observeDaily(date.toString())

    suspend fun setMode(ruleId: String, mode: SurfaceMode): EditResult = edit(ruleId) { it.copy(mode = mode) }

    /** Onboarding's quick setup: modes only, keeping any pause limits. Applies at once (nothing to loosen yet). */
    suspend fun setModes(modes: Map<String, SurfaceMode>) = modes.forEach { (id, mode) ->
        val row = dao.surfaceSetting(id)
        dao.upsertSurfaceSettings(listOf(ShortformSurfaceSettingEntity(id, mode, row?.dailyBypassLimit ?: 0)))
    }

    suspend fun setBypassLimit(ruleId: String, limit: Int): EditResult =
        edit(ruleId) { it.copy(dailyBypassLimit = limit.coerceIn(0, SurfaceModes.MAX_BYPASSES_PER_DAY)) }

    /**
     * Strict mode (spec F2: Anti-cheat, applied to surfaces too): a stricter edit applies now; a
     * looser one applies its stricter half now and the rest tomorrow. The edit starts from any
     * waiting change, so changing the mode doesn't drop a queued pause limit.
     */
    private suspend fun edit(ruleId: String, change: (SurfaceSetting) -> SurfaceSetting): EditResult {
        val row = dao.surfaceSetting(ruleId)
        val current = row?.let(SurfaceModes::current) ?: SurfaceModes.default(ruleId)
        val target = change(SurfaceModes.pending(row)?.setting ?: current)
        val today = today()
        val plan = StrictPolicy.plan(current, target, settings.strictOn(today), StrictPolicy::stricterOf, StrictPolicy::isLoosening)
        val pending = plan.pending?.let { PendingSurface(it.mode, it.dailyBypassLimit, today.plusDays(1).toString()) }
        dao.upsertSurfaceSettings(
            listOf(ShortformSurfaceSettingEntity(ruleId, plan.now.mode, plan.now.dailyBypassLimit, SurfaceModes.encode(pending))),
        )
        return if (pending == null) EditResult.APPLIED else EditResult.DEFERRED
    }

    /** Applies waiting edits whose day has come. */
    suspend fun applyDuePending() {
        val today = today()
        dao.surfaceSettings().forEach { row ->
            val pending = SurfaceModes.pending(row) ?: return@forEach
            if (LocalDate.parse(pending.effectiveFrom) <= today) {
                dao.upsertSurfaceSettings(listOf(ShortformSurfaceSettingEntity(row.ruleId, pending.mode, pending.dailyBypassLimit)))
            }
        }
    }

    /** One short-form video viewed on a counted surface (spec F3). */
    suspend fun recordViewed(rule: ShortformRule) {
        dao.recordViewed(today().toString(), rule.id)
        widget.request()
    }

    suspend fun totals(date: LocalDate = today()): ShortformTotals = dao.totals(date.toString())

    /** Rows for [from]..[to] inclusive, any surface. */
    fun observeDays(from: LocalDate, to: LocalDate): Flow<List<ShortformDailyEntity>> =
        dao.observeDailyBetween(from.toString(), to.toString())

    /** A blocked attempt: counts toward today's Blocked number and goes in the enforcement log. */
    suspend fun recordBlocked(rule: ShortformRule) {
        dao.recordBlocked(today().toString(), rule.id)
        widget.request()
        logDao.insertEnforcement(
            EnforcementLogEntity(at = clock.nowMillis(), packageName = rule.packageName, reason = EnforcementReason.SHORTFORM, ruleId = rule.id),
        )
    }

    /** Pauses left today for a surface, and its daily limit. */
    suspend fun bypassAllowance(ruleId: String): Pair<Int, Int> {
        val limit = dao.surfaceSetting(ruleId)?.dailyBypassLimit ?: 0
        val used = dao.daily(today().toString(), ruleId)?.bypassesUsed ?: 0
        return (limit - used).coerceAtLeast(0) to limit
    }

    /** Uses one of today's pauses; false when none are left. */
    suspend fun useBypass(ruleId: String): Boolean {
        val limit = dao.surfaceSetting(ruleId)?.dailyBypassLimit ?: 0
        return limit > 0 && dao.tryUseBypass(today().toString(), ruleId, limit)
    }
}

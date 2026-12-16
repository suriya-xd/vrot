package com.suriya.wellness.data.usage

import com.suriya.wellness.core.Clock
import com.suriya.wellness.core.DispatcherProvider
import com.suriya.wellness.data.db.DailyUsageEntity
import com.suriya.wellness.data.db.HourlyUsageEntity
import com.suriya.wellness.data.db.UsageDao
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Packages left out of screen time. */
fun interface ExcludedPackages {
    fun get(): Set<String>
}

/** Whether usage access is granted right now. */
fun interface UsageAccess {
    fun granted(): Boolean
}

/** Remembers the last day persisted to Room. */
interface RollupBookmark {
    suspend fun rolledUpThrough(): LocalDate?
    suspend fun setRolledUpThrough(date: LocalDate)
}

/**
 * Per-app screen time (spec F0). Today is always computed live from usage events; finished days
 * are persisted to Room by [rollUp] so history outlives Android's own trimmed event log.
 */
@Singleton
class UsageRepository @Inject constructor(
    private val source: UsageEventSource,
    private val dao: UsageDao,
    private val excluded: ExcludedPackages,
    private val access: UsageAccess,
    private val bookmark: RollupBookmark,
    private val clock: Clock,
    private val dispatchers: DispatcherProvider,
) {
    private val rollupLock = Mutex()

    fun today(): LocalDate = Instant.ofEpochMilli(clock.nowMillis()).atZone(clock.zone()).toLocalDate()

    /** One day with hourly detail. Today is live; earlier days come from Room. */
    suspend fun day(date: LocalDate): DayUsage = withContext(dispatchers.io) {
        val today = today()
        when {
            date.isAfter(today) -> DayUsage.empty(date)
            date == today -> live(today, today).getValue(today)
            else -> {
                rollUp()
                stored(date)
            }
        }
    }

    /** Every day in [from]..[to] (inclusive), without hourly detail. */
    suspend fun days(from: LocalDate, to: LocalDate): List<DayUsage> = withContext(dispatchers.io) {
        rollUp()
        val today = today()
        val stored = dao.dailyBetween(from.toString(), to.toString()).groupBy { it.date }
        val todayLive = if (!today.isBefore(from) && !today.isAfter(to)) live(today, today).getValue(today) else null
        generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { date ->
            when {
                date == today -> todayLive!!
                date.isAfter(today) -> DayUsage.empty(date)
                else -> DayUsage(date, stored[date.toString()].orEmpty().associate { it.packageName to it.toApp() }, null)
            }
        }.toList()
    }

    /**
     * Persists every finished day not yet in Room (backfilling up to [BACKFILL_DAYS] on first run).
     * Skipped without usage access, so days are never stored as empty just because access was off.
     */
    suspend fun rollUp() = withContext(dispatchers.io) {
        rollupLock.withLock {
            if (!access.granted()) return@withLock
            val yesterday = today().minusDays(1)
            val start = bookmark.rolledUpThrough()?.plusDays(1) ?: yesterday.minusDays(BACKFILL_DAYS - 1)
            if (start.isAfter(yesterday)) return@withLock
            live(start, yesterday).forEach { (date, day) ->
                val key = date.toString()
                dao.replaceDay(
                    key,
                    daily = day.apps.map { (pkg, app) ->
                        DailyUsageEntity(key, pkg, app.foregroundMs, app.launches, app.firstUsedAt, app.lastUsedAt)
                    },
                    hourly = day.apps.flatMap { (pkg, app) ->
                        app.hourlyMs.map { (hour, ms) -> HourlyUsageEntity(key, hour, pkg, ms) }
                    },
                )
            }
            bookmark.setRolledUpThrough(yesterday)
        }
    }

    private fun live(from: LocalDate, to: LocalDate): Map<LocalDate, DayUsage> {
        val zone = clock.zone()
        val now = clock.nowMillis()
        val start = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val events = source.events(start - LOOKBACK_MS, minOf(end, now))
        return UsageCalculator.compute(events, start, end, now, zone, excluded.get())
    }

    private suspend fun stored(date: LocalDate): DayUsage {
        val key = date.toString()
        val hourly = dao.hourlyFor(key).groupBy({ it.packageName }, { it.hour to it.foregroundMs })
        val apps = dao.dailyBetween(key, key).associate { row ->
            row.packageName to row.toApp().copy(hourlyMs = hourly[row.packageName].orEmpty().toMap())
        }
        return DayUsage(date, apps, null)
    }

    private fun DailyUsageEntity.toApp() = AppDayUsage(foregroundMs, launches, firstUsedAt, lastUsedAt)

    companion object {
        /** Events read before the range so an app already open at its start is counted. */
        const val LOOKBACK_MS = 24L * 60 * 60 * 1000
        /** How far back the first rollup reaches; Android keeps raw events only for a limited window. */
        const val BACKFILL_DAYS = 30L
    }
}

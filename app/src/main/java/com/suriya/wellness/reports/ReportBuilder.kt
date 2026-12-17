package com.suriya.wellness.reports

import com.suriya.wellness.data.db.ShortformDao
import com.suriya.wellness.data.db.TimerDao
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.shortform.SurfaceModes
import com.suriya.wellness.data.timers.toConfig
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.data.usage.UsageRepository
import com.suriya.wellness.rules.RuleRepository
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import javax.inject.Inject

/**
 * Collects one [DailyReport] per finished day from what Vrot already stores: screen time (Room,
 * after the daily rollup), short-form counters, and the feed modes and app timers in force now.
 */
class ReportBuilder @Inject constructor(
    private val usage: UsageRepository,
    private val shortformDao: ShortformDao,
    private val rules: RuleRepository,
    private val timerDao: TimerDao,
    private val apps: AppInfoProvider,
) {
    suspend fun build(from: LocalDate, to: LocalDate): List<DailyReport> {
        val days = usage.days(from, to)
        val counters = shortformDao.dailyRowsBetween(from.toString(), to.toString()).groupBy { it.date }
        val ruleList = rules.rules.first()
        val ruleById = ruleList.associateBy { it.id }
        val modes = SurfaceModes.resolve(ruleList, shortformDao.surfaceSettings())
        val timers = timerDao.timedApps().map { it.toConfig() }.filter { it.enabled }
            .map { ReportTimer(it.packageName, apps.label(it.packageName), it.sessionMin, it.cooldownMin) }

        return days.map { day ->
            val dayCounters = counters[day.date.toString()].orEmpty().associateBy { it.ruleId }
            // Every feed that is on, plus any that counted something that day (e.g. turned off since).
            val feedIds = ruleList.filter { modes[it.id]?.mode != SurfaceMode.OFF }.map { it.id } + dayCounters.keys
            val feeds = feedIds.distinct().map { id ->
                val rule = ruleById[id]
                val pkg = rule?.packageName ?: id // A rule deleted since keeps its id.
                val row = dayCounters[id]
                ReportFeed(
                    packageName = pkg,
                    appLabel = apps.label(pkg),
                    feedLabel = rule?.label ?: id,
                    mode = when (modes[id]?.mode) {
                        SurfaceMode.BLOCK -> FeedMode.BLOCKED
                        SurfaceMode.COUNT -> FeedMode.COUNTED
                        else -> FeedMode.OFF
                    },
                    scrolled = row?.viewed ?: 0,
                    blocked = row?.blocked ?: 0,
                )
            }
            DailyReport(
                date = day.date,
                apps = day.apps.map { (pkg, app) -> ReportApp(pkg, apps.label(pkg), app.foregroundMs, app.launches) },
                feeds = feeds,
                timers = timers,
            )
        }
    }
}

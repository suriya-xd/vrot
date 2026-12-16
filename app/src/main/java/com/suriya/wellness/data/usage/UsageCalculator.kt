package com.suriya.wellness.data.usage

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Turns raw usage events into per-day, per-app foreground time (spec F0 → Algorithm).
 *
 * - An app's interval opens on its first ACTIVITY_RESUMED and closes when every resumed
 *   activity of that app has paused or stopped, or on SCREEN_NON_INTERACTIVE / DEVICE_SHUTDOWN.
 * - An interval still open at the end counts up to [now] only if its app is the current
 *   foreground app. Others (a missing PAUSED event) are closed when another app took the
 *   foreground after them, otherwise dropped.
 * - Intervals are clipped to [from, to) and split at local hour (and so day) boundaries.
 * - A launch is the app coming to the foreground when a different app was last in front.
 * - Unlocks are KEYGUARD_HIDDEN events.
 *
 * Pass events from before [from] (a lookback) so an app already open at [from] is counted.
 */
object UsageCalculator {

    fun compute(
        events: List<UsageEvent>,
        from: Long,
        to: Long,
        now: Long,
        zone: ZoneId,
        excluded: Set<String> = emptySet(),
    ): Map<LocalDate, DayUsage> {
        val end = minOf(to, now)
        val acc = Accumulator(from, end, zone, excluded)
        val open = HashMap<String, OpenInterval>()
        var foreground: String? = null

        for (e in events.sortedBy { it.timeMillis }) {
            val cls = e.className.orEmpty()
            when (e.type) {
                UsageEventTypes.ACTIVITY_RESUMED -> {
                    val current = open[e.packageName]
                    if (current == null) {
                        open[e.packageName] = OpenInterval(e.timeMillis, mutableSetOf(cls))
                        if (foreground != e.packageName) acc.launch(e.packageName, e.timeMillis)
                    } else {
                        current.classes += cls
                        current.supersededAt = null
                    }
                    open.forEach { (pkg, interval) ->
                        if (pkg != e.packageName && interval.supersededAt == null) interval.supersededAt = e.timeMillis
                    }
                    foreground = e.packageName
                }
                UsageEventTypes.ACTIVITY_PAUSED, UsageEventTypes.ACTIVITY_STOPPED -> {
                    val current = open[e.packageName] ?: continue
                    current.classes -= cls
                    if (current.classes.isEmpty()) {
                        acc.add(e.packageName, current.start, e.timeMillis)
                        open.remove(e.packageName)
                    }
                }
                UsageEventTypes.SCREEN_NON_INTERACTIVE, UsageEventTypes.DEVICE_SHUTDOWN -> {
                    open.forEach { (pkg, interval) -> acc.add(pkg, interval.start, e.timeMillis) }
                    open.clear()
                }
                UsageEventTypes.KEYGUARD_HIDDEN -> acc.unlock(e.timeMillis)
            }
        }

        open.forEach { (pkg, interval) ->
            when {
                pkg == foreground -> acc.add(pkg, interval.start, end)
                interval.supersededAt != null -> acc.add(pkg, interval.start, interval.supersededAt!!)
            }
        }
        return acc.result()
    }

    private class OpenInterval(val start: Long, val classes: MutableSet<String>) {
        var supersededAt: Long? = null
    }

    private class AppBuilder {
        var foregroundMs = 0L
        var launches = 0
        var first: Long? = null
        var last: Long? = null
        val hourly = HashMap<Int, Long>()
    }

    private class Accumulator(
        private val from: Long,
        private val end: Long,
        private val zone: ZoneId,
        private val excluded: Set<String>,
    ) {
        private val days = LinkedHashMap<LocalDate, HashMap<String, AppBuilder>>()
        private val unlocks = HashMap<LocalDate, Int>()

        init {
            // Every day in range appears in the result, even with no use.
            if (end > from) {
                var d = date(from)
                val last = date(end - 1)
                while (!d.isAfter(last)) {
                    days[d] = HashMap()
                    d = d.plusDays(1)
                }
            }
        }

        fun add(pkg: String, start: Long, stop: Long) {
            if (pkg in excluded) return
            var s = maxOf(start, from)
            val e = minOf(stop, end)
            while (s < e) {
                val zdt = Instant.ofEpochMilli(s).atZone(zone)
                val nextHour = zdt.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
                val segEnd = minOf(e, nextHour)
                val app = app(zdt.toLocalDate(), pkg)
                val ms = segEnd - s
                app.foregroundMs += ms
                app.hourly.merge(zdt.hour, ms, Long::plus)
                if (app.first == null || s < app.first!!) app.first = s
                if (app.last == null || segEnd > app.last!!) app.last = segEnd
                s = segEnd
            }
        }

        fun launch(pkg: String, at: Long) {
            if (pkg in excluded || at < from || at >= end) return
            app(date(at), pkg).launches++
        }

        fun unlock(at: Long) {
            if (at < from || at >= end) return
            unlocks.merge(date(at), 1, Int::plus)
        }

        fun result(): Map<LocalDate, DayUsage> = days.mapValues { (date, apps) ->
            DayUsage(
                date = date,
                apps = apps.mapValues { (_, b) -> AppDayUsage(b.foregroundMs, b.launches, b.first, b.last, b.hourly.toMap()) },
                unlocks = unlocks[date] ?: 0,
            )
        }

        private fun app(date: LocalDate, pkg: String) = days.getOrPut(date) { HashMap() }.getOrPut(pkg) { AppBuilder() }

        private fun date(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    }
}

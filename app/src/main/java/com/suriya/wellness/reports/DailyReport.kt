package com.suriya.wellness.reports

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One app's screen time on the report's day. */
data class ReportApp(
    val packageName: String,
    val label: String,
    val foregroundMs: Long,
    val launches: Int,
)

/** One short-form feed (a rule) on the report's day: videos scrolled and attempts blocked. */
data class ReportFeed(
    val packageName: String,
    val appLabel: String,
    val feedLabel: String,
    /** The feed's mode when the report was made: "Blocked", "Counted" or "Off". */
    val mode: FeedMode,
    val scrolled: Int,
    val blocked: Int,
)

enum class FeedMode { BLOCKED, COUNTED, OFF }

/** A session timer on an app (Apps tab), as set when the report was made. */
data class ReportTimer(
    val packageName: String,
    val label: String,
    val sessionMin: Int,
    val cooldownMin: Int,
)

/** Everything one day's report says. Built by [ReportBuilder], written by [ReportWriter]. */
data class DailyReport(
    val date: LocalDate,
    val apps: List<ReportApp>,
    val feeds: List<ReportFeed>,
    val timers: List<ReportTimer>,
) {
    val totalMs: Long get() = apps.sumOf { it.foregroundMs }
    val totalScrolled: Int get() = feeds.sumOf { it.scrolled }
}

/** Where reports go in the notes workspace: `vrot/DD-Month-YY.md`. */
object ReportFiles {
    const val FOLDER = "vrot"

    private val NAME = DateTimeFormatter.ofPattern("dd-MMMM-yy", Locale.ENGLISH)

    /** `16-December-26` for 16 Dec 2026. Also the note's title in Noty. */
    fun name(date: LocalDate): String = NAME.format(date)

    fun path(date: LocalDate): String = "$FOLDER/${name(date)}.md"

    fun commitMessage(days: List<LocalDate>): String =
        if (days.size == 1) "Vrot: report ${days.first()}" else "Vrot: reports ${days.first()}..${days.last()}"
}

/** Turns a [DailyReport] into the Markdown note uploaded for that day. */
object ReportWriter {
    private val TITLE_DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)

    fun markdown(report: DailyReport): String = buildString {
        val apps = report.apps.filter { it.foregroundMs > 0 || it.launches > 0 }.sortedByDescending { it.foregroundMs }
        val usageByPackage = report.apps.associateBy { it.packageName }
        val feedsByPackage = report.feeds.groupBy { it.packageName }
        val timersByPackage = report.timers.associateBy { it.packageName }

        appendLine("---")
        appendLine("date: ${report.date}")
        appendLine("screen_time_minutes: ${report.totalMs / 60_000}")
        appendLine("reels_scrolled: ${report.totalScrolled}")
        appendLine("---")
        appendLine()
        appendLine("# Screen time · ${TITLE_DATE.format(report.date)}")
        appendLine()
        val appCount = apps.size
        appendLine(
            "${duration(report.totalMs)} on screen across $appCount ${if (appCount == 1) "app" else "apps"} · " +
                "${report.totalScrolled} ${if (report.totalScrolled == 1) "reel" else "reels"} scrolled.",
        )

        // Restricted apps: a session timer, or a short-form feed set to Blocked.
        val restricted = (timersByPackage.keys + feedsByPackage.filterValues { feeds -> feeds.any { it.mode == FeedMode.BLOCKED } }.keys)
            .distinct()
            .map { pkg ->
                val label = usageByPackage[pkg]?.label ?: timersByPackage[pkg]?.label ?: feedsByPackage[pkg]?.first()?.appLabel ?: pkg
                Restricted(pkg, label, usageByPackage[pkg])
            }
            .sortedWith(compareByDescending<Restricted> { it.usage?.foregroundMs ?: 0L }.thenBy { it.label.lowercase() })
        appendLine()
        appendLine("## Restricted apps")
        appendLine()
        if (restricted.isEmpty()) {
            appendLine("No apps had a timer or a blocked feed.")
        } else {
            appendLine("| App | Screen time | Opens | Reels scrolled | Restriction |")
            appendLine("|---|---|---|---|---|")
            restricted.forEach { r ->
                val feeds = feedsByPackage[r.packageName].orEmpty()
                val limits = buildList {
                    feeds.filter { it.mode == FeedMode.BLOCKED }.forEach { add("${it.feedLabel} blocked") }
                    timersByPackage[r.packageName]?.let { add("${it.sessionMin} min sessions, ${it.cooldownMin} min cooldown") }
                }
                val scrolled = if (feeds.isEmpty()) "–" else feeds.sumOf { it.scrolled }.toString()
                appendLine(row(r.label, duration(r.usage?.foregroundMs ?: 0L), (r.usage?.launches ?: 0).toString(), scrolled, limits.joinToString(" · ")))
            }
        }

        appendLine()
        appendLine("## Reels scrolled")
        appendLine()
        val feeds = report.feeds.filter { it.scrolled > 0 || it.blocked > 0 }
            .sortedWith(compareByDescending<ReportFeed> { it.scrolled }.thenByDescending { it.blocked }.thenBy { it.feedLabel.lowercase() })
        if (feeds.isEmpty()) {
            appendLine("No reels or shorts scrolled.")
        } else {
            appendLine("| App | Feed | Scrolled | Blocked attempts |")
            appendLine("|---|---|---|---|")
            feeds.forEach { appendLine(row(it.appLabel, it.feedLabel, it.scrolled.toString(), it.blocked.toString())) }
        }

        appendLine()
        appendLine("## All apps")
        appendLine()
        if (apps.isEmpty()) {
            appendLine("No screen time recorded.")
        } else {
            appendLine("| App | Screen time | Opens |")
            appendLine("|---|---|---|")
            apps.forEach { appendLine(row(it.label, duration(it.foregroundMs), it.launches.toString())) }
        }
        appendLine()
        appendLine("#vrot")
    }

    /** "2h 14m", "45m", "<1m", "0m": whole minutes, rounded down. */
    fun duration(ms: Long): String {
        val minutes = ms.coerceAtLeast(0) / 60_000
        val h = minutes / 60
        val m = minutes % 60
        return when {
            minutes == 0L -> if (ms > 0) "<1m" else "0m"
            h == 0L -> "${m}m"
            m == 0L -> "${h}h"
            else -> "${h}h ${m}m"
        }
    }

    private data class Restricted(val packageName: String, val label: String, val usage: ReportApp?)

    private fun row(vararg cells: String) = cells.joinToString(" | ", "| ", " |") { cell(it) }

    /** Keeps a table cell on one line and its pipes literal. */
    private fun cell(text: String) = text.replace("\\", "\\\\").replace("|", "\\|").replace(Regex("\\s+"), " ").trim()
}

/** Which finished days still need a report. */
object ReportDays {
    /** How far back one sync reaches, as Android keeps raw usage events only for a few weeks. */
    const val MAX_BACKFILL_DAYS = 30L

    /** Days from [from] (or the day after [uploadedThrough]) through yesterday; empty when up to date. */
    fun pending(from: LocalDate?, uploadedThrough: LocalDate?, today: LocalDate): List<LocalDate> {
        val yesterday = today.minusDays(1)
        val start = listOfNotNull(from ?: yesterday, uploadedThrough?.plusDays(1), yesterday.minusDays(MAX_BACKFILL_DAYS - 1)).max()
        return generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(yesterday) }.toList()
    }
}

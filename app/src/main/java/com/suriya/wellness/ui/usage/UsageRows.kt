package com.suriya.wellness.ui.usage

import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.data.usage.DayUsage

/** One app in a ranked list. */
data class AppRow(val packageName: String, val label: String, val foregroundMs: Long, val launches: Int)

/** Call off the main thread: labels come from PackageManager. */
fun DayUsage.toRows(appInfo: AppInfoProvider): List<AppRow> =
    ranked.map { (pkg, app) -> AppRow(pkg, appInfo.label(pkg), app.foregroundMs, app.launches) }

/** Totals per app across several days, most used first. */
fun List<DayUsage>.toRangeRows(appInfo: AppInfoProvider): List<AppRow> =
    flatMap { it.apps.entries }
        .groupBy({ it.key }, { it.value })
        .map { (pkg, apps) -> AppRow(pkg, appInfo.label(pkg), apps.sumOf { it.foregroundMs }, apps.sumOf { it.launches }) }
        .filter { it.foregroundMs > 0 }
        .sortedByDescending { it.foregroundMs }

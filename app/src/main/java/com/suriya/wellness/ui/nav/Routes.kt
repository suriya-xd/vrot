package com.suriya.wellness.ui.nav

import kotlinx.serialization.Serializable

@Serializable data object TodayRoute
@Serializable data object ShortsRoute
@Serializable data object AppsRoute
@Serializable data object StatsRoute
@Serializable data object SettingsRoute
@Serializable data object ReportsRoute

/** One day's screen time; [date] is `yyyy-MM-dd`. */
@Serializable data class DayRoute(val date: String)

/** One app's screen time around [date] (`yyyy-MM-dd`); [period] is an AppDetailPeriod name. */
@Serializable data class AppDetailRoute(val packageName: String, val date: String, val period: String = "DAY")

@Serializable data object AppPickerRoute
@Serializable data object InspectorRoute
@Serializable data object RuleListRoute

/** Edit one rule; an empty [ruleId] starts a new one. */
@Serializable data class RuleEditRoute(val ruleId: String)

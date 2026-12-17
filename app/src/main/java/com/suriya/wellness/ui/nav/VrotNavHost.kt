package com.suriya.wellness.ui.nav

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.suriya.wellness.R
import com.suriya.wellness.permissions.PermissionStatus
import com.suriya.wellness.ui.appdetail.AppDetailPeriod
import com.suriya.wellness.ui.appdetail.AppDetailScreen
import com.suriya.wellness.ui.day.DayScreen
import com.suriya.wellness.ui.inspector.RuleInspectorScreen
import com.suriya.wellness.ui.apps.AppsScreen
import com.suriya.wellness.ui.shorts.ShortsScreen
import com.suriya.wellness.ui.timers.AppPickerScreen
import androidx.compose.runtime.LaunchedEffect
import com.suriya.wellness.ui.rules.RuleEditScreen
import com.suriya.wellness.ui.rules.RuleListScreen
import com.suriya.wellness.ui.reports.ReportsScreen
import com.suriya.wellness.ui.settings.SettingsScreen
import com.suriya.wellness.ui.stats.StatsActions
import com.suriya.wellness.ui.stats.StatsMode
import com.suriya.wellness.ui.stats.StatsScreen
import com.suriya.wellness.ui.today.TodayActions
import com.suriya.wellness.ui.today.TodayScreen
import java.time.LocalDate


private data class Tab(
    val route: Any,
    @StringRes val label: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val tabs = listOf(
    Tab(TodayRoute, R.string.tab_today, Icons.Outlined.HourglassEmpty, Icons.Filled.HourglassBottom),
    Tab(ShortsRoute, R.string.tab_shorts, Icons.Outlined.SmartDisplay, Icons.Filled.SmartDisplay),
    Tab(AppsRoute, R.string.tab_apps, Icons.Outlined.Timer, Icons.Filled.Timer),
    Tab(StatsRoute, R.string.tab_stats, Icons.Outlined.BarChart, Icons.Filled.BarChart),
)

/** Main app after onboarding: four tabs in a NavigationBar, Settings reached from each tab's top bar. */
@Composable
fun VrotNavHost(status: PermissionStatus, openShortform: Boolean = false, onShortformOpened: () -> Unit = {}) {
    val nav = rememberNavController()
    fun openTab(route: Any) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    LaunchedEffect(openShortform) {
        if (openShortform) {
            openTab(ShortsRoute)
            onShortformOpened()
        }
    }
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val onTab = tabs.any { tab -> destination?.hierarchy?.any { it.hasRoute(tab.route::class) } == true }
    val openSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } }

    Scaffold(
        // Each screen draws its own top bar edge-to-edge; this scaffold only reserves the NavigationBar.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (onTab) {
                NavigationBar {
                    tabs.forEach { tab ->
                        val selected = destination?.hierarchy?.any { it.hasRoute(tab.route::class) } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { openTab(tab.route) },
                            icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = TodayRoute,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) {
            composable<TodayRoute> {
                TodayScreen(
                    status,
                    TodayActions(
                        onOpenSettings = openSettings,
                        onOpenApp = { pkg -> nav.navigate(AppDetailRoute(pkg, LocalDate.now().toString())) },
                        onOpenShorts = { openTab(ShortsRoute) },
                        onOpenTimers = { openTab(AppsRoute) },
                        onOpenAllApps = { nav.navigate(DayRoute(LocalDate.now().toString())) },
                    ),
                )
            }
            composable<ShortsRoute> { ShortsScreen(status, onOpenSettings = openSettings) }
            composable<AppsRoute> { AppsScreen(status, onOpenSettings = openSettings, onAddApp = { nav.navigate(AppPickerRoute) }) }
            composable<AppPickerRoute> { AppPickerScreen(onBack = { nav.popBackStack() }) }
            composable<StatsRoute> {
                StatsScreen(
                    status,
                    StatsActions(
                        onOpenSettings = openSettings,
                        onOpenDay = { date -> nav.navigate(DayRoute(date.toString())) },
                        onOpenApp = { pkg, date, mode ->
                            val period = if (mode == StatsMode.WEEK) AppDetailPeriod.WEEK else AppDetailPeriod.MONTH
                            nav.navigate(AppDetailRoute(pkg, date.toString(), period.name))
                        },
                    ),
                )
            }
            composable<DayRoute> {
                DayScreen(
                    onBack = { nav.popBackStack() },
                    onOpenApp = { pkg, date -> nav.navigate(AppDetailRoute(pkg, date.toString())) },
                )
            }
            composable<AppDetailRoute> { AppDetailScreen(onBack = { nav.popBackStack() }) }
            composable<SettingsRoute> {
                SettingsScreen(
                    onBack = { nav.popBackStack() },
                    onOpenInspector = { nav.navigate(InspectorRoute) },
                    onOpenRules = { nav.navigate(RuleListRoute) },
                    onOpenReports = { nav.navigate(ReportsRoute) },
                )
            }
            composable<ReportsRoute> { ReportsScreen(onBack = { nav.popBackStack() }) }
            composable<RuleListRoute> {
                RuleListScreen(onBack = { nav.popBackStack() }, onEdit = { id -> nav.navigate(RuleEditRoute(id)) })
            }
            composable<RuleEditRoute> { RuleEditScreen(onBack = { nav.popBackStack() }) }
            composable<InspectorRoute> { RuleInspectorScreen(onBack = { nav.popBackStack() }) }
        }
    }
}

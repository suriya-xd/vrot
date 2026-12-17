package com.suriya.wellness.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.suriya.wellness.core.SystemClockSource
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.shortform.PendingSurface
import com.suriya.wellness.data.timers.TimedApp
import com.suriya.wellness.data.timers.TimedAppConfig
import com.suriya.wellness.data.timers.TimerStatus
import com.suriya.wellness.data.usage.AppDayUsage
import com.suriya.wellness.data.usage.DayUsage
import com.suriya.wellness.permissions.PermissionChecker
import com.suriya.wellness.permissions.PermissionStatus
import com.suriya.wellness.reports.ReportsState
import com.suriya.wellness.reports.ReportsStore
import com.suriya.wellness.ui.reports.ReportsActions
import com.suriya.wellness.ui.reports.ReportsContent
import com.suriya.wellness.ui.reports.ReportsUi
import com.suriya.wellness.ui.appdetail.AppDetailContent
import com.suriya.wellness.ui.appdetail.AppDetailPeriod
import com.suriya.wellness.ui.appdetail.AppDetailState
import com.suriya.wellness.ui.apps.AppsContent
import com.suriya.wellness.ui.apps.AppsState
import com.suriya.wellness.ui.apps.TimedRow
import com.suriya.wellness.ui.settings.SettingsScreen
import com.suriya.wellness.ui.settings.SettingsViewModel
import com.suriya.wellness.ui.shorts.FeedModeOptions
import com.suriya.wellness.ui.shorts.FeedRow
import com.suriya.wellness.ui.shorts.ShortsContent
import com.suriya.wellness.ui.shorts.ShortsState
import com.suriya.wellness.ui.shorts.WatchTimeState
import com.suriya.wellness.ui.stats.FeedTotal
import com.suriya.wellness.ui.stats.ShortsHistory
import com.suriya.wellness.ui.stats.StatsActions
import com.suriya.wellness.ui.stats.StatsContent
import com.suriya.wellness.ui.stats.StatsMode
import com.suriya.wellness.ui.stats.StatsSection
import com.suriya.wellness.ui.stats.StatsState
import com.suriya.wellness.ui.theme.VrotTheme
import com.suriya.wellness.ui.timers.TimerConfigContent
import com.suriya.wellness.ui.timers.TimerConfigUi
import com.suriya.wellness.ui.today.ActiveTimer
import com.suriya.wellness.ui.today.DayUiState
import com.suriya.wellness.ui.today.ShortsToday
import com.suriya.wellness.ui.today.TodayActions
import com.suriya.wellness.ui.today.TodayContent
import com.suriya.wellness.ui.usage.AppRow
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.LocalDate

/**
 * Draws each screen with made-up data, in both themes, to app/build/screens/ so layout can be
 * checked without a phone. Fails if a screen crashes or draws nothing.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h1100dp-420dpi")
class ScreensRenderTest {
    private val min = 60_000L
    private val today = LocalDate.of(2026, 12, 16)
    private val granted = PermissionStatus(usageAccess = true, accessibility = true, notifications = true, exactAlarms = true, batteryUnrestricted = true)

    private val rows = listOf(
        AppRow("yt", "YouTube", 74 * min, 12), AppRow("ig", "Instagram", 48 * min, 21), AppRow("wa", "WhatsApp", 31 * min, 40),
        AppRow("ch", "Chrome", 12 * min, 9), AppRow("sp", "Spotify", 6 * min, 3), AppRow("ma", "Maps", 2 * min, 1),
    )

    private fun day(date: LocalDate, minutes: Int) = DayUsage(date, mapOf("yt" to AppDayUsage(minutes * min, 12, null, null)), 64)

    private val todayActions = TodayActions({}, {}, {}, {}, {})

    private val feeds = listOf(
        FeedRow("yt", "YouTube Shorts", "yt", SurfaceMode.BLOCK, null, 4, 1, true),
        FeedRow("ig", "Instagram Reels", "ig", SurfaceMode.BLOCK, PendingSurface(SurfaceMode.OFF, "2026-12-17"), 8, 7, true),
        FeedRow("fb", "Facebook Reels", "fb", SurfaceMode.BLOCK, null, 0, 0, false),
        FeedRow("sc", "Snapchat Spotlight", "sc", SurfaceMode.OFF, null, 0, 0, false),
    )

    @Test
    fun today() = draw("today") {
        TodayContent(
            granted, DayUiState(day(today, 173), rows), ShortsToday(12, 8, 20, 11 * min),
            listOf(
                ActiveTimer("ig", "Instagram", TimerStatus.Locked(1_781_000_000_000)),
                ActiveTimer("ch", "Chrome", TimerStatus.InSession(4 * min, true)),
            ),
            todayActions,
        )
    }

    @Test
    fun todayFirstRun() = draw("today_first_run") {
        TodayContent(PermissionStatus(usageAccess = true, notifications = true, exactAlarms = true), DayUiState(DayUsage.empty(today, 3), emptyList()), ShortsToday(0, 0, 20, null), emptyList(), todayActions)
    }

    @Composable
    private fun Shorts(watch: WatchTimeState, status: PermissionStatus = granted) =
        ShortsContent(status, ShortsState(watch, feeds, 20), SnackbarHostState(), {}, { _, _ -> }, {}, {})

    @Test
    fun shorts() = draw("shorts") { Shorts(WatchTimeState(20, 11 * min, 45 to today.plusDays(1), strict = true, everSet = true)) }

    @Test
    fun shortsNoTime() = draw("shorts_no_time") { Shorts(WatchTimeState(0, 0, null, strict = false, everSet = false), PermissionStatus()) }

    @Test
    fun shortsUsedUp() = draw("shorts_used_up") { Shorts(WatchTimeState(20, 0, null, strict = true, everSet = true)) }

    @Test
    fun feedModes() = draw("feed_modes") { FeedModeOptions(feeds[1], strict = true) {} }

    @Composable
    private fun Apps(list: List<TimedRow>) = AppsContent(granted, AppsState(list, strict = true), SnackbarHostState(), {}, {}, {}, { _, _ -> })

    @Test
    fun apps() = draw("apps") {
        Apps(
            listOf(
                TimedRow(TimedApp(TimedAppConfig("ig"), null), "Instagram", TimerStatus.Locked(1_781_000_000_000)),
                TimedRow(TimedApp(TimedAppConfig("ch", sessionMin = 30, cooldownMin = 120), null), "Chrome", TimerStatus.InSession(4 * min, true)),
                TimedRow(TimedApp(TimedAppConfig("rd", enabled = false), null), "Reddit", TimerStatus.None),
            ),
        )
    }

    @Test
    fun appsEmpty() = draw("apps_empty") { Apps(emptyList()) }

    @Test
    fun timerSheet() = draw("timer_sheet") {
        val c = TimedAppConfig("ig")
        TimerConfigContent(TimerConfigUi("ig", "Instagram", null, null, c, strict = true, lockedUntilWall = null), {}, {}, {}, {}, {})
    }

    @Test
    fun timerSheetMore() = draw("timer_sheet_more") {
        val c = TimedAppConfig("ig", windowStart = 540, windowEnd = 1020)
        TimerConfigContent(TimerConfigUi("ig", "Instagram", c, null, c, strict = true, lockedUntilWall = null), {}, {}, {}, {}, {})
    }

    @Test
    fun appDetail() = draw("app_detail") {
        val hourly = List(24) { if (it in 8..22) (it % 5) * 3 * min else 0 }
        val state = AppDetailState(AppDetailPeriod.DAY, hourly.sum(), 21, null, 1_781_000_000_000, 1_781_030_000_000, hourly, emptyList())
        AppDetailContent("Instagram", state, TimedApp(TimedAppConfig("ig"), null), true, "Today", {}, {}, {})
    }

    private val week = StatsState(
        StatsMode.WEEK, 0, today.minusDays(2), today.plusDays(4), today,
        listOf(140, 95, 173, 0, 0, 0, 0).mapIndexed { i, m -> day(today.minusDays(2).plusDays(i.toLong()), m) }, rows,
    )
    private val history = ShortsHistory(
        listOf(30, 22, 41, 18, 9, 25, 12).mapIndexed { i, n -> today.minusDays(6L - i) to n },
        listOf(FeedTotal("Instagram Reels", "ig", 96, 22), FeedTotal("YouTube Shorts", "yt", 61, 5)),
    )

    @Test
    fun statsScreenTime() = draw("stats_screen_time") { Stats(StatsSection.SCREEN_TIME) }

    @Test
    fun statsShorts() = draw("stats_shorts") { Stats(StatsSection.SHORTS) }

    @Composable
    private fun Stats(section: StatsSection) =
        StatsContent(granted, section, {}, week, history, StatsActions({}, {}, { _, _, _ -> }), {}, {})

    @Test
    fun settings() {
        val context = RuntimeEnvironment.getApplication()
        val store = PreferenceDataStoreFactory.create { File(context.cacheDir, "render.preferences_pb") }
        val viewModel = SettingsViewModel(PermissionChecker(context), SettingsRepository(store), SystemClockSource(), ReportsStore(store))
        draw("settings") { SettingsScreen({}, {}, {}, viewModel = viewModel) }
    }

    @Test
    fun reports() {
        draw("reports_off") { ReportsContent(ReportsUi(), {}, ReportsActions()) }
        val on = ReportsState(enabled = true, login = "owner", workspace = "Personal", uploadedThrough = java.time.LocalDate.of(2026, 12, 16), lastSyncAt = 0)
        draw("reports_on") { ReportsContent(ReportsUi(state = on, signedIn = true), {}, ReportsActions()) }
    }

    private fun draw(name: String, content: @Composable () -> Unit) {
        for (dark in listOf(false, true)) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val activity = controller.get()
            activity.setContent { VrotTheme(darkTheme = dark, dynamicColor = false) { Surface(Modifier.fillMaxSize()) { content() } } }
            repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200)) }
            val view = activity.findViewById<View>(android.R.id.content)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file = File("build/screens/${name}_${if (dark) "dark" else "light"}.png").apply { parentFile?.mkdirs() }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val colors = (0 until bitmap.height step 20).flatMap { y -> (0 until bitmap.width step 20).map { x -> bitmap.getPixel(x, y) } }.toSet()
            assertTrue("$name drew only ${colors.size} colours", colors.size > 3)
            controller.pause().stop().destroy()
        }
    }
}

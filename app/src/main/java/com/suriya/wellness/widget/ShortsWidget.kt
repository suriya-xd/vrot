package com.suriya.wellness.widget

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.suriya.wellness.MainActivity
import com.suriya.wellness.R
import com.suriya.wellness.data.db.ShortformTotals
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.shortform.ShortformRepository
import com.suriya.wellness.data.usage.UsageAccess
import com.suriya.wellness.data.usage.UsageRepository
import com.suriya.wellness.ui.theme.VrotDarkColors
import com.suriya.wellness.ui.theme.VrotLightColors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first

/**
 * Today's short-form numbers on the home screen (spec F3: Widget). 1×1: Viewed, "shorts today",
 * Blocked. 2×1 and wider: Viewed · Blocked · screen time. Red once Viewed passes the daily goal.
 */
class ShortsWidget : GlanceAppWidget() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun shortform(): ShortformRepository
        fun settings(): SettingsRepository
        fun usage(): UsageRepository
        fun usageAccess(): UsageAccess
    }

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
        val shortform = deps.shortform()
        val totals = shortform.totals()
        val goal = deps.settings().settings.first().dailyShortformGoal
        val screenMs = if (deps.usageAccess().granted()) runCatching { deps.usage().day(shortform.today()).totalMs }.getOrNull() else null
        provideContent {
            val colors = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GlanceTheme.colors else ColorProviders(VrotLightColors, VrotDarkColors)
            GlanceTheme(colors = colors) { Content(totals, goal, screenMs) }
        }
    }

    companion object {
        val SMALL = DpSize(57.dp, 57.dp)
        val WIDE = DpSize(130.dp, 57.dp)
    }
}

class ShortsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShortsWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        MidnightAlarm.schedule(context)
    }
}

@Composable
private fun Content(totals: ShortformTotals, goal: Int, screenMs: Long?) {
    val context = LocalContext.current
    val over = totals.viewed > goal
    val c = GlanceTheme.colors
    val background = if (over) c.errorContainer else c.widgetBackground
    val text = if (over) c.onErrorContainer else c.onSurface
    val number = if (over) c.error else c.primary
    val muted = if (over) c.onErrorContainer else c.onSurfaceVariant

    val open = Intent(context, MainActivity::class.java)
        .setAction(MainActivity.ACTION_OPEN_SHORTFORM)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val res = context.resources
    val spoken = buildList {
        add(res.getQuantityString(R.plurals.widget_viewed_spoken, totals.viewed, totals.viewed))
        add(res.getQuantityString(R.plurals.widget_blocked_spoken, totals.blocked, totals.blocked))
        if (over) add(context.getString(R.string.widget_over_goal, goal))
    }.joinToString(", ")

    val corners = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GlanceModifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)
    } else {
        GlanceModifier.cornerRadius(16.dp)
    }
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .then(corners)
            .background(background)
            .clickable(actionStartActivity(open))
            .padding(6.dp)
            .semantics { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        if (LocalSize.current.width >= ShortsWidget.WIDE.width) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Stat(totals.viewed.toString(), context.getString(R.string.widget_viewed), number, muted)
                Spacer(GlanceModifier.width(12.dp))
                Stat(totals.blocked.toString(), context.getString(R.string.widget_blocked), text, muted)
                if (screenMs != null) {
                    Spacer(GlanceModifier.width(12.dp))
                    Stat(shortDuration(context, screenMs), context.getString(R.string.widget_screen_time), text, muted)
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(totals.viewed.toString(), style = TextStyle(color = number, fontSize = 26.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Text(context.getString(R.string.widget_shorts_today), style = TextStyle(color = text, fontSize = 11.sp), maxLines = 1)
                Text(
                    res.getQuantityString(R.plurals.widget_blocked_small, totals.blocked, totals.blocked),
                    style = TextStyle(color = muted, fontSize = 11.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, valueColor: ColorProvider, labelColor: ColorProvider) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = TextStyle(color = valueColor, fontSize = 20.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        Text(label, style = TextStyle(color = labelColor, fontSize = 11.sp), maxLines = 1)
    }
}

private fun shortDuration(context: Context, ms: Long): String {
    val minutes = (ms / 60_000).toInt()
    return if (minutes >= 60) {
        context.getString(R.string.duration_hours_minutes, minutes / 60, minutes % 60)
    } else {
        context.getString(R.string.duration_minutes, minutes)
    }
}

package com.suriya.wellness.ui.usage

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.suriya.wellness.R
import com.suriya.wellness.ui.components.GroupCard
import com.suriya.wellness.ui.components.GroupList
import com.suriya.wellness.ui.format.durationText

/** A duration with its spoken form for TalkBack; animates when the value changes. */
@Composable
fun DurationLabel(ms: Long, style: TextStyle, modifier: Modifier = Modifier) {
    val text = durationText(ms)
    AnimatedContent(targetState = text, label = "duration", modifier = modifier) { t ->
        Text(t.visual, style = style, modifier = Modifier.semantics { contentDescription = t.spoken })
    }
}

/** Hero tile: a caption, the big total, optional secondary lines, then optional extra content (a chart). */
@Composable
fun UsageHeroCard(
    caption: String,
    totalMs: Long,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    secondary: (@Composable () -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
) {
    // On a tinted card the quiet text follows the card; on a neutral one it stays subdued.
    val quiet = if (containerColor == MaterialTheme.colorScheme.surfaceContainer) MaterialTheme.colorScheme.onSurfaceVariant else contentColorFor(containerColor)
    GroupCard(modifier, containerColor = containerColor) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(caption, style = MaterialTheme.typography.titleMedium, color = quiet)
            DurationLabel(totalMs, MaterialTheme.typography.displayMedium)
            if (secondary != null) {
                CompositionLocalProvider(LocalContentColor provides quiet) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) { secondary() }
                }
            }
            if (content != null) {
                Spacer(Modifier.height(16.dp))
                content()
            }
        }
    }
}

/** "Daily average 2h 3m", with the duration spoken in words. */
@Composable
fun LabeledDuration(label: String, ms: Long) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text(label)
        DurationLabel(ms, LocalTextStyle.current)
    }
}

/** A small section heading above a card. */
@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp).semantics { heading() },
    )
}

/** Ranked apps in one card, each with a thin bar relative to the top app. */
@Composable
fun AppUsageList(rows: List<AppRow>, onClick: (AppRow) -> Unit, modifier: Modifier = Modifier) {
    val max = rows.maxOfOrNull { it.foregroundMs }?.coerceAtLeast(1) ?: 1
    GroupList(modifier) {
        rows.forEach { row -> AppUsageRow(row, max, onClick) }
    }
}

@Composable
private fun AppUsageRow(row: AppRow, maxMs: Long, onClick: (AppRow) -> Unit) {
    val duration = durationText(row.foregroundMs)
    val opens = pluralStringResource(R.plurals.launches, row.launches, row.launches)
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .clickable { onClick(row) }
            .clearAndSetSemantics { contentDescription = "${row.label}, ${duration.spoken}, $opens" },
        leadingContent = { AppIcon(row.packageName) },
        supportingContent = {
            LinearProgressIndicator(
                progress = { row.foregroundMs.toFloat() / maxMs },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp),
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {},
            )
        },
        trailingContent = { Text(duration.visual, style = MaterialTheme.typography.labelLarge) },
    ) { Text(row.label, maxLines = 1) }
}

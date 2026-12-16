package com.suriya.wellness.ui.usage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One bar: its value, an optional axis label, and what TalkBack says for it. */
data class ChartBar(val value: Float, val label: String?, val description: String)

/**
 * Single-series bar chart (one hue, no legend). Thin bars with rounded data ends sit on a
 * recessive baseline; a faint line marks the top of the scale, labelled with [maxLabel].
 * Every bar is a full-height tap target that TalkBack reads; the [selected] bar is emphasised.
 */
@Composable
fun BarChart(
    bars: List<ChartBar>,
    modifier: Modifier = Modifier,
    maxLabel: String? = null,
    selected: Int? = null,
    onBarClick: ((Int) -> Unit)? = null,
    height: Dp = 160.dp,
) {
    val colors = MaterialTheme.colorScheme
    val max = bars.maxOfOrNull { it.value }?.takeIf { it > 0f } ?: 1f
    Column(modifier.fillMaxWidth()) {
        if (maxLabel != null) {
            Text(
                maxLabel,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Box(Modifier.fillMaxWidth().height(height)) {
            Canvas(Modifier.fillMaxSize()) {
                val slot = size.width / bars.size.coerceAtLeast(1)
                val barWidth = minOf(slot * 0.6f, 24.dp.toPx())
                val radius = minOf(4.dp.toPx(), barWidth / 2)
                val minVisible = 2.dp.toPx()
                val hairline = 1.dp.toPx()
                drawLine(colors.outlineVariant.copy(alpha = 0.5f), Offset(0f, hairline / 2), Offset(size.width, hairline / 2), hairline)
                bars.forEachIndexed { i, bar ->
                    if (bar.value <= 0f) return@forEachIndexed
                    val h = maxOf(bar.value / max * size.height, minVisible)
                    val left = slot * i + (slot - barWidth) / 2
                    val color = if (selected == null || selected == i) colors.primary else colors.primary.copy(alpha = 0.38f)
                    val path = Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = left, top = size.height - h, right = left + barWidth, bottom = size.height,
                                topLeftCornerRadius = CornerRadius(radius), topRightCornerRadius = CornerRadius(radius),
                            ),
                        )
                    }
                    drawPath(path, color)
                }
                drawLine(colors.outline, Offset(0f, size.height), Offset(size.width, size.height), hairline)
            }
            Row(Modifier.fillMaxSize()) {
                bars.forEachIndexed { i, bar ->
                    val target = Modifier.weight(1f).fillMaxHeight()
                    Box(
                        if (onBarClick != null) {
                            target.clickable(role = Role.Button) { onBarClick(i) }
                                .semantics { contentDescription = bar.description; this.selected = selected == i }
                        } else {
                            target.semantics { contentDescription = bar.description }
                        },
                    )
                }
            }
        }
        // Axis labels are visual only: each bar's description already names its day or hour.
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics {}) {
            bars.forEach { bar ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (bar.label != null) {
                        Text(
                            bar.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

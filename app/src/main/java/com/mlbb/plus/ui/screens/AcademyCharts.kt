package com.mlbb.plus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.appDividerColor
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.HeroDurationBucket
import com.mlbb.plus.ui.model.HeroTrendDay
import com.mlbb.plus.ui.theme.AppDimens

/**
 * Win rate by match length as a bar chart. Bars are scaled to a 40–60% window (the range the
 * published buckets actually fall in) so a few points of difference stay readable; the 50% line
 * is the reference and the hero's overall rate, when published, is drawn as a second line.
 */
@Composable
internal fun DurationWinRateChart(
    points: List<HeroDurationBucket>,
    overallWinRate: Float?,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) return
    val aboveColor = MaterialTheme.colorScheme.primary
    val belowColor = MaterialTheme.colorScheme.tertiary
    val lineColor = appDividerColor()
    val overallLineColor = MaterialTheme.colorScheme.secondary
    val floor = 0.40f
    val ceiling = 0.60f
    val slotFraction = 0.68f

    Column(modifier = modifier.fillMaxWidth().testTag("academy_duration_chart")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .drawBehind {
                    fun yFor(rate: Float): Float =
                        size.height - ((rate - floor) / (ceiling - floor)).coerceIn(0f, 1f) * size.height
                    val slot = size.width / points.size
                    points.forEachIndexed { index, point ->
                        val barHeight = size.height - yFor(point.winRate)
                        drawRect(
                            color = if (point.winRate >= 0.5f) aboveColor else belowColor,
                            topLeft = Offset(index * slot + slot * (1f - slotFraction) / 2f, yFor(point.winRate)),
                            size = Size(slot * slotFraction, barHeight)
                        )
                    }
                    drawLine(lineColor, Offset(0f, yFor(0.5f)), Offset(size.width, yFor(0.5f)), strokeWidth = 1.dp.toPx())
                    if (overallWinRate != null && overallWinRate > 0f) {
                        val y = yFor(overallWinRate)
                        drawLine(overallLineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())
                    }
                },
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.Top
        ) {
            if (overallWinRate != null && overallWinRate > 0f) {
                AppStatusBadge(
                    text = stringResource(R.string.badge_overall_rate, percentText(overallWinRate)),
                    color = overallLineColor
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = AppDimens.Space4)) {
            points.forEach { point ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = percentText(point.winRate),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = point.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Label, a percentage and a thin proportional bar; used by the list layouts of both explorers. */
@Composable
internal fun MeterRow(label: String, fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(36.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.18f))
                .drawBehind {
                    // Rates are 0..1 fractions; ban/pick rarely exceed a third, so the bar is the
                    // fraction of the 0..1 range itself and stays honest across datasets.
                    drawRect(color = color, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height))
                }
        )
        Text(
            text = percentText(fraction),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(44.dp),
            textAlign = TextAlign.End,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * Win rate across the published daily trend (`heroes/ranking.json` → `trendDays`) as a line over
 * the days, scaled to the same 40–60% window as the duration chart so day-to-day movement stays
 * readable; the 50% line is the reference. The header carries the first→last change in points,
 * and every day is listed with its pick and ban rate so the whole series is readable, not just
 * the win-rate line.
 */
@Composable
internal fun TrendChart(days: List<HeroTrendDay>, modifier: Modifier = Modifier) {
    if (days.isEmpty()) return
    val lineColor = MaterialTheme.colorScheme.primary
    val dotColor = MaterialTheme.colorScheme.secondary
    val referenceColor = appDividerColor()
    val floor = 0.40f
    val ceiling = 0.60f
    val change = if (days.size >= 2) (days.last().winRate - days.first().winRate) * 100f else 0f
    val rising = change >= 0f
    val changeColor = if (rising) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error

    Column(modifier = modifier.fillMaxWidth().testTag("hero_trend_chart")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${days.first().date.takeLast(5)} → ${days.last().date.takeLast(5)} • ${days.size} days",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space4)
            ) {
                AppIcon(
                    icon = if (rising) AppIcons.ArrowTrendUp else AppIcons.ArrowTrendDown,
                    contentDescription = null,
                    tint = changeColor,
                    size = AppDimens.IconSizeSmall
                )
                Text(
                    text = "${if (rising) "+" else ""}${decimalOne(change)} pp",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = changeColor,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = AppDimens.Space8, start = 4.dp, end = 4.dp)
                .height(96.dp)
                .drawBehind {
                    fun xFor(index: Int): Float =
                        if (days.size == 1) size.width / 2f else index * size.width / (days.size - 1)
                    fun yFor(rate: Float): Float =
                        size.height - ((rate - floor) / (ceiling - floor)).coerceIn(0f, 1f) * size.height
                    drawLine(referenceColor, Offset(0f, yFor(0.5f)), Offset(size.width, yFor(0.5f)), strokeWidth = 1.dp.toPx())
                    var previous: Offset? = null
                    days.forEachIndexed { index, day ->
                        val point = Offset(xFor(index), yFor(day.winRate))
                        previous?.let { drawLine(lineColor, it, point, strokeWidth = 2.dp.toPx()) }
                        drawCircle(dotColor, radius = 3.dp.toPx(), center = point)
                        previous = point
                    }
                }
        ) {
            // The chart is drawn in drawBehind; the Row itself lays out nothing.
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = AppDimens.Space8),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
        ) {
            days.forEach { day ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = day.date.takeLast(5),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(
                            R.string.badge_win_pick_ban,
                            percentText(day.winRate),
                            percentText(day.pickRate),
                            percentText(day.banRate)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

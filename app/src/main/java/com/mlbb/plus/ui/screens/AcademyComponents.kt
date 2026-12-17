package com.mlbb.plus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.appDividerColor
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.HeroAcademyBuild
import com.mlbb.plus.ui.model.HeroDurationBucket
import com.mlbb.plus.ui.model.HeroTrendDay
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import java.util.Locale

/** Formats a floating-point value with one decimal using [Locale.ROOT] for consistent separators. */
internal fun decimalOne(value: Float): String = "%.1f".format(Locale.ROOT, value)

/** Formats a 0..1 fraction as a percentage with one decimal, the convention every screen shares. */
internal fun percentText(fraction: Float): String = "${decimalOne(fraction * 100f)}%"

/** One slot of a measured build: the catalogue item it resolved to, when it is one. */
private data class BuildItemSlot(val academyId: Int, val item: Item?, val fallbackName: String)

/**
 * Resolve a measured build's Academy equipment ids for display: the catalogue
 * item when the equipment table's published name joins one (icon + navigation),
 * otherwise the honest label — the table's own name for a verified item the
 * catalogue lacks (roam/jungle variants, new items), or an unknown-item chip for
 * an id no table publishes. Never a bare id, never a guessed catalogue row.
 */
private fun buildItemSlots(build: HeroAcademyBuild, academy: AcademyData): List<BuildItemSlot> =
    build.itemIds.map { id ->
        BuildItemSlot(
            academyId = id,
            item = academy.catalogItemFor(id),
            fallbackName = academy.itemNameFor(id) ?: "Unknown item (#$id)"
        )
    }

/**
 * A measured recommended build (Academy builds endpoint): lane, pick/win rates, the items as
 * tiles when they resolve to catalogue items and as name chips otherwise (equipment the
 * catalogue does not carry, or an honest unknown chip), plus the emblem with its attributes
 * and the battle spell.
 */
@Composable
internal fun AcademyBuildCard(
    build: HeroAcademyBuild,
    academy: AcademyData,
    rank: Int,
    modifier: Modifier = Modifier,
    onItemClick: (Item) -> Unit = {}
) {
    val slots = buildItemSlots(build, academy)
    AppCard(
        modifier = modifier.testTag("academy_build_$rank"),
        contentPadding = PaddingValues(AppDimens.Space12)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            Text(
                text = "#$rank • ${build.lane}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (build.hasRates) {
                AppStatusBadge(
                    text = stringResource(R.string.badge_pick_rate, percentText(build.pickRate)),
                    color = MaterialTheme.colorScheme.secondary
                )
                AppStatusBadge(
                    text = stringResource(R.string.badge_win_rate, percentText(build.winRate)),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        if (slots.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppDimens.Space10)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                verticalAlignment = Alignment.CenterVertically
            ) {
                slots.forEach { slot ->
                    val item = slot.item
                    if (item != null) {
                        BuildItemTile(item = item, onClick = { onItemClick(item) })
                    } else {
                        // No catalogue item: a verified equipment name the catalogue lacks
                        // (variant or newer item), or the unknown-item label — never a bare id.
                        Surface(
                            shape = AppShapes.Chip,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            border = appHairlineBorder()
                        ) {
                            Text(
                                text = slot.fallbackName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .width(88.dp)
                                    .heightIn(min = 44.dp)
                                    .padding(horizontal = AppDimens.Space8, vertical = AppDimens.Space6)
                            )
                        }
                    }
                }
            }
        }
        val loadout = listOfNotNull(
            build.emblemName.takeIf { it.isNotBlank() }?.let { emblem ->
                // Emblem name is the role key when the reference table knows it; its attributes are
                // published on the build itself, so they stay authoritative for this build.
                build.emblemAttributes.takeIf { it.isNotEmpty() }?.joinToString(" • ", prefix = "$emblem (", postfix = ")") ?: emblem
            },
            build.spellName.takeIf { it.isNotBlank() }
        )
        if (loadout.isNotEmpty()) {
            Text(
                text = loadout.joinToString("  •  "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = AppDimens.Space10)
            )
        }
    }
}

@Composable
private fun BuildItemTile(item: Item, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .size(44.dp)
            .clip(AppShapes.Chip)
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
            .testTag("academy_build_item_${item.id}"),
        shape = AppShapes.Chip,
        border = appHairlineBorder()
    ) {
        AssetImage(
            item = item,
            modifier = Modifier.size(44.dp),
            contentScale = ContentScale.Crop,
            contentDescription = item.name
        )
    }
}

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

/** A label on the left and its value on the right: the row shape every stats table in the app uses. */
@Composable
internal fun LabelValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.primary
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = valueColor,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * Small grey footer paragraph, blank-guarded.
 *
 * It used to end every measured card, so provenance travelled with the data; since 2026-12-11 the
 * cards carry [ApiSourceLink] instead and this renders the consolidated credit block in Settings →
 * Data status & troubleshooting (TD-014, support/docs/main/links.md §4).
 */
@Composable
internal fun ProvenanceLine(text: String, modifier: Modifier = Modifier) {
    if (text.isBlank()) return
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = AppDimens.Space8)
    )
}

/**
 * The affordance that stands in for a provider credit everywhere outside Settings: a small
 * "API source" link that opens Settings → Data status & troubleshooting, where the full credit
 * and the per-source breakdown live (support/docs/main/links.md §4).
 *
 * It names no provider itself — the link is the pointer, the section is the credit — and it is
 * built on [AppTextButton] so the touch target still meets [AppDimens.TouchTargetMin] at this
 * label size. Every call site tags its own link, because several of them share a screen and an
 * untagged pair would be indistinguishable to a test and to the semantics tree.
 */
@Composable
internal fun ApiSourceLink(
    onOpenDataStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppTextButton(onClick = onOpenDataStatus, modifier = modifier) {
        Text(
            text = stringResource(R.string.api_source_link),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * One-line form of [AcademyBuildCard] for the builds after a lane's most-picked one: rank, the items
 * as icons and the win rate. Tapping the row expands the full card in place on the Builds tab.
 */
@Composable
internal fun CompactBuildRow(
    academy: AcademyData,
    build: HeroAcademyBuild,
    rank: Int,
    onExpand: () -> Unit
) {
    val slots = buildItemSlots(build, academy)
    AppCard(
        modifier = Modifier
            .clip(AppShapes.CardLarge)
            .semantics { role = Role.Button }
            .clickable(onClick = onExpand)
            .testTag("academy_build_${rank}_collapsed"),
        contentPadding = PaddingValues(AppDimens.Space12)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            Text(
                text = "#$rank",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6),
                verticalAlignment = Alignment.CenterVertically
            ) {
                slots.forEach { slot ->
                    val item = slot.item
                    if (item != null) {
                        BuildItemIcon(item = item)
                    } else {
                        // No catalogue item: a verified equipment name the catalogue lacks
                        // (variant or newer item), or the unknown-item label — never a bare id.
                        Surface(
                            shape = AppShapes.Chip,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            border = appHairlineBorder()
                        ) {
                            Text(
                                text = slot.fallbackName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .width(64.dp)
                                    .heightIn(min = 36.dp)
                                    .padding(horizontal = AppDimens.Space6, vertical = AppDimens.Space4)
                            )
                        }
                    }
                }
            }
            if (build.hasRates) {
                Text(
                    text = percentText(build.winRate),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = if (build.winRate >= 0.5f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    maxLines = 1
                )
            }
            AppIcon(
                icon = AppIcons.ChevronDown,
                contentDescription = stringResource(R.string.a11y_expand_build, rank),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                size = AppDimens.IconSizeSmall
            )
        }
    }
}

/** The 36 dp, non-interactive icon form of [BuildItemTile] for inline rows. */
@Composable
private fun BuildItemIcon(item: Item) {
    Surface(
        modifier = Modifier.size(36.dp),
        shape = AppShapes.Chip,
        border = appHairlineBorder()
    ) {
        AssetImage(
            item = item,
            modifier = Modifier.size(36.dp),
            contentScale = ContentScale.Crop,
            contentDescription = item.name
        )
    }
}

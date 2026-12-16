package com.mlbb.plus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroTier
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes

/**
 * Feature-private sections of the Hero Explorer list, split out of `HeroesScreen.kt`.
 *
 * The screen keeps its filter/sort state and the list scaffold; these are the rows it renders and
 * the model that groups them. They are `internal` rather than `private` so tests in this package
 * can render one row, tile or the filter sheet directly against injected data instead of driving
 * the whole screen.
 */

/** One row of the grouped list layout: a tier band header, or a hero under it. */
internal sealed interface HeroListEntry {
    data class Section(val tier: HeroTier, val count: Int) : HeroListEntry
    data class Row(val hero: Hero) : HeroListEntry
}

/**
 * Groups a tier-ordered list into bands so a 133-row list reads as S+ / S / A / B instead of one
 * run. `groupBy` keeps first-encounter order, so the bands follow the sort's tier order.
 */
internal fun groupedHeroEntries(heroes: List<Hero>): List<HeroListEntry> {
    val entries = mutableListOf<HeroListEntry>()
    heroes.groupBy { it.tierValue }.forEach { (tier, group) ->
        entries += HeroListEntry.Section(tier, group.size)
        group.forEach { hero -> entries += HeroListEntry.Row(hero) }
    }
    return entries
}

/** A tier band header inside the grouped list: the tier badge on the left, the band size on the right. */
@Composable
internal fun HeroSectionHeader(section: HeroListEntry.Section) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AppDimens.Space8, bottom = AppDimens.Space2)
            .testTag("heroes_section_${section.tier.display.lowercase()}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        HeroTierBadge(tier = section.tier)
        Text(
            // "heroes", not "hero" + "s": the band header agrees with the rest of the screen
            // ("Patch 2.2.23 • 133 heroes") and with the heroes_filter_show_count plurals.
            text = pluralStringResource(R.plurals.hero_band_count, section.count, section.count),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Change in win rate across the published daily trend, in percentage points, or null. */
internal fun trendPoints(hero: Hero): Float? {
    val days = hero.trendDays
    return if (days.size >= 2) (days.last().winRate - days.first().winRate) * 100f else null
}

@Composable
internal fun HeroListRow(hero: Hero, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.Card)
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
            .padding(AppDimens.Space8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
    ) {
        Surface(
            modifier = Modifier.size(56.dp),
            shape = AppShapes.Card,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            AssetImage(
                hero = hero,
                modifier = Modifier.size(56.dp),
                contentScale = ContentScale.Crop,
                contentDescription = hero.name
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                Text(
                    text = hero.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                HeroTierBadge(tier = hero.tierValue)
                // Position in the measured roster, when the rankings block publishes one.
                if (hero.hasTrackedData && hero.compositeRank > 0) {
                    Text(
                        text = "#${hero.compositeRank}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Text(
                text = (listOfNotNull(hero.displayRole.takeIf { it.isNotBlank() }) +
                    (hero.academyLanes.ifEmpty { hero.lanes.ifEmpty { listOf(hero.lane) } }))
                    .joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hero.hasLiveStats) {
                MeterRow(
                    label = stringResource(R.string.rate_label_win),
                    fraction = hero.winRate,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(
                        R.string.hero_card_pick_ban,
                        percentText(hero.pickRate),
                        percentText(hero.banRate)
                    ) +
                        if (hero.lowSample) stringResource(R.string.hero_card_low_sample_suffix) else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun HeroGridTile(hero: Hero, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.Card)
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
            .padding(AppDimens.Space2)
            .testTag("hero_card_${hero.id}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = AppShapes.Card,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Box(Modifier.fillMaxSize()) {
                AssetImage(
                    hero = hero,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    contentDescription = hero.name
                )
                HeroTierBadge(
                    tier = hero.tierValue,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(AppDimens.Space4)
                )
            }
        }
        Text(
            text = hero.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = AppDimens.Space4)
        )
        // Measured win rate (and the trend across the published days) under the portrait: the
        // one number the grid could not show before. Hidden for untracked heroes, as elsewhere.
        if (hero.hasLiveStats) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space2)
            ) {
                val trend = trendPoints(hero)
                Text(
                    text = percentText(hero.winRate),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
                if (trend != null && kotlin.math.abs(trend) >= 0.05f) {
                    AppIcon(
                        icon = if (trend >= 0f) AppIcons.ArrowTrendUp else AppIcons.ArrowTrendDown,
                        contentDescription = null,
                        tint = if (trend >= 0f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        size = 12.dp
                    )
                }
            }
        }
    }
}

/**
 * Tier and lane filters in one Material 3 bottom sheet, so the list keeps a single chip row. The chips
 * keep their `hero_tier_chip_*` / `hero_lane_chip_*` tags; Clear resets both sections at once.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun HeroFiltersSheet(
    tiers: List<String>,
    tierCounts: Map<String, Int>,
    selectedTier: String,
    onTierSelected: (String) -> Unit,
    lanes: List<String>,
    selectedLane: String,
    onLaneSelected: (String) -> Unit,
    resultCount: Int,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppDimens.Space16)
                .padding(bottom = AppDimens.Space24),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.heroes_filter_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                AppTextButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("heroes_filters_clear")
                ) {
                    Text(
                        text = stringResource(R.string.action_clear),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            FilterChipGroup(
                title = "TIER",
                options = tiers,
                selected = selectedTier,
                onSelect = onTierSelected,
                textFor = { tier ->
                    if (tier == "All") "All Tiers • ${tierCounts.values.sum()}" else "$tier • ${tierCounts[tier] ?: 0}"
                },
                tagFor = { tier -> "hero_tier_chip_${tier.lowercase()}" }
            )
            FilterChipGroup(
                title = "LANE",
                options = lanes,
                selected = selectedLane,
                onSelect = onLaneSelected,
                textFor = { lane -> if (lane == "All") "All Lanes" else lane },
                tagFor = { lane -> "hero_lane_chip_${lane.lowercase().replace(' ', '_')}" }
            )

            AppButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("heroes_filters_show")
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.heroes_filter_show_count,
                        resultCount,
                        resultCount
                    )
                )
            }
        }
    }
}

/** A labelled group of single-select chips that wraps instead of scrolling, for the filter sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> FilterChipGroup(
    title: String,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    textFor: (T) -> String,
    tagFor: (T) -> String
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
        SectionLabel(text = title)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = selected == option,
                    onClick = { onSelect(option) },
                    label = { Text(text = textFor(option), style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier
                        .heightIn(min = AppDimens.TouchTargetMin)
                        .testTag(tagFor(option)),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }
    }
}

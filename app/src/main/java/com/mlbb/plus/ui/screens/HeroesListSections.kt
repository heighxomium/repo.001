package com.mlbb.plus.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.mlbb.plus.ui.components.AppMetricPill
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.components.appFilterChipBorder
import com.mlbb.plus.ui.components.appFilterChipColors
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroTier
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import java.util.Locale

/**
 * Feature-private sections of the Hero Explorer list, split out of `HeroesScreen.kt`.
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

/** A tier band header inside the grouped list: the tier badge on the left, tabular count pill on the right. */
@Composable
internal fun HeroSectionHeader(section: HeroListEntry.Section) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AppDimens.Space8, bottom = AppDimens.Space2)
            .testTag("heroes_section_${section.tier.display.lowercase(Locale.ROOT)}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        HeroTierBadge(tier = section.tier)
        AppMetricPill(
            text = pluralStringResource(R.plurals.hero_band_count, section.count, section.count)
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
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainer
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { role = Role.Button },
        shape = AppShapes.CardLarge,
        colors = CardDefaults.cardColors(containerColor = surfaceColor),
        border = appHairlineBorder(),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            HeroWallpaperBackdrop(
                hero = hero,
                modifier = Modifier.matchParentSize(),
                fadeBottom = false,
                surfaceColor = surfaceColor
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppDimens.Space12),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
            ) {
                Surface(
                    modifier = Modifier.size(56.dp),
                    shape = AppShapes.Card,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = appHairlineBorder()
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
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                    ) {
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
                        if (hero.hasTrackedData && hero.compositeRank > 0) {
                            Text(
                                text = "#${hero.compositeRank}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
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
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HeroGridTile(hero: Hero, onClick: () -> Unit) {
    val wallpaper = hero.wallpaperPath
    if (wallpaper == null) HeroGridPortraitTile(hero, onClick)
    else HeroGridWallpaperTile(hero, wallpaper, onClick)
}

/** Portrait-first tile, used when no wallpaper is bundled or the wallpaper fails to decode. */
@Composable
internal fun HeroGridPortraitTile(hero: Hero, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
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
            shape = AppShapes.CardLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = appHairlineBorder()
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
                        .padding(AppDimens.Space6)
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
            modifier = Modifier.padding(top = AppDimens.Space6)
        )
        if (hero.hasLiveStats) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space2)
            ) {
                val trend = trendPoints(hero)
                Text(
                    text = percentText(hero.winRate),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
 * Tier, lane, and type filters in one Material 3 bottom sheet, opened from the button inside
 * the Heroes search bar so the list keeps maximum vertical space.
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
    roles: List<String>,
    selectedRole: String,
    onRoleSelected: (String) -> Unit,
    resultCount: Int,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = AppShapes.Sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppDimens.Space20)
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
                    style = MaterialTheme.typography.titleLarge,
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
                title = stringResource(R.string.heroes_filter_tier),
                options = tiers,
                selected = selectedTier,
                onSelect = onTierSelected,
                textFor = { tier ->
                    if (tier == "All") "All Tiers • ${tierCounts.values.sum()}" else "$tier • ${tierCounts[tier] ?: 0}"
                },
                tagFor = { tier -> "hero_tier_chip_${tier.lowercase(Locale.ROOT)}" }
            )
            FilterChipGroup(
                title = stringResource(R.string.heroes_filter_lane),
                options = lanes,
                selected = selectedLane,
                onSelect = onLaneSelected,
                textFor = { lane -> if (lane == "All") "All Lanes" else lane },
                tagFor = { lane -> "hero_lane_chip_${lane.lowercase(Locale.ROOT).replace(' ', '_')}" }
            )
            val allTypesLabel = stringResource(R.string.heroes_filter_all_types)
            FilterChipGroup(
                title = stringResource(R.string.heroes_filter_type),
                options = roles,
                selected = selectedRole,
                onSelect = onRoleSelected,
                textFor = { role -> if (role == "All") allTypesLabel else role },
                tagFor = { role -> "hero_role_chip_${role.lowercase(Locale.ROOT)}" }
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

/** A labelled group of single-select hairline chips that wraps instead of scrolling. */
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
                val isSelected = selected == option
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(option) },
                    shape = AppShapes.Chip,
                    label = {
                        Text(
                            text = textFor(option),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = AppDimens.TouchTargetMin)
                        .testTag(tagFor(option)),
                    colors = appFilterChipColors(),
                    border = appFilterChipBorder(isSelected)
                )
            }
        }
    }
}

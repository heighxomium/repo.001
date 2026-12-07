package com.mlbb.plus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.mlbb.plus.ui.components.AppSearchBar
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.EmptyState
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.components.TierBadge
import com.mlbb.plus.ui.model.GameData
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons

private enum class HeroSort(val label: String) {
    RECOMMENDED("Recommended"),
    META_RANK("Meta rank"),
    WIN_RATE("Win rate"),
    PICK_RATE("Pick rate"),
    BAN_RATE("Ban rate"),
    NAME("Name")
}

/** Grid shows portraits only; List shows the measured rates and lanes inline. */
private enum class HeroLayout(val label: String) {
    GRID("Grid"),
    LIST("List")
}

/** MLBB's five lanes in their canonical order; anything else sorts after them, alphabetically. */
private val LANE_ORDER = listOf("EXP Lane", "Mid Lane", "Roam", "Jungle", "Gold Lane")

private fun laneOrder(lane: String): Int = LANE_ORDER.indexOf(lane).let { if (it < 0) LANE_ORDER.size else it }

/** Matches the explorer query against every user-facing hero identity field. */
internal fun heroMatchesQuery(hero: Hero, query: String): Boolean {
    val term = query.trim()
    return term.isEmpty() || hero.name.contains(term, ignoreCase = true) ||
        hero.title.contains(term, ignoreCase = true) ||
        hero.role.contains(term, ignoreCase = true) ||
        hero.secondaryRole?.contains(term, ignoreCase = true) == true
}

/** One row of the grouped list layout: a tier band header, or a hero under it. */
private sealed interface HeroListEntry {
    data class Section(val tier: String, val count: Int) : HeroListEntry
    data class Row(val hero: Hero) : HeroListEntry
}

/**
 * Groups a tier-ordered list into bands so a 133-row list reads as S+ / S / A / B instead of one
 * run. `groupBy` keeps first-encounter order, so the bands follow the sort's tier order.
 */
private fun groupedHeroEntries(heroes: List<Hero>): List<HeroListEntry> {
    val entries = mutableListOf<HeroListEntry>()
    heroes.groupBy { normalizedHeroTier(it.tier) }.forEach { (tier, group) ->
        entries += HeroListEntry.Section(tier, group.size)
        group.forEach { hero -> entries += HeroListEntry.Row(hero) }
    }
    return entries
}

/**
 * Collapse a tier label to one of the five tiers the ranking producer publishes
 * (S+ / S / A / B / C). The producer writes exactly these; anything else is an
 * unpublishable label and sorts after C rather than inventing a sixth section.
 */
internal fun normalizedHeroTier(tier: String): String {
    val t = tier.trim().uppercase()
    return when {
        t.startsWith("S+") -> "S+"
        t.startsWith("S") -> "S"
        t.startsWith("A") -> "A"
        t.startsWith("B") -> "B"
        t.startsWith("C") -> "C"
        else -> t
    }
}

private fun tierRank(tier: String): Int = when (normalizedHeroTier(tier)) {
    "S+" -> 0
    "S" -> 1
    "A" -> 2
    "B" -> 3
    "C" -> 4
    else -> 5
}

@Composable
fun HeroesScreen(
    onHeroClick: (Hero) -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedRole by rememberSaveable { mutableStateOf("All") }
    var selectedLane by rememberSaveable { mutableStateOf("All") }
    var selectedTier by rememberSaveable { mutableStateOf("All") }
    var sort by rememberSaveable { mutableStateOf(HeroSort.RECOMMENDED) }
    var layout by rememberSaveable { mutableStateOf(HeroLayout.GRID) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var filtersSheetVisible by rememberSaveable { mutableStateOf(false) }

    val allHeroes = remember { GameData.liveHeroes }

    val roles = remember(allHeroes) {
        val heroRoles = allHeroes.flatMap { listOfNotNull(it.role, it.secondaryRole) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
        listOf("All") + heroRoles
    }
    // Catalogue lanes plus any the Academy lane endpoint publishes for a hero.
    val lanes = remember(allHeroes) {
        val heroLanes = allHeroes.flatMap { it.lanes + it.academyLanes }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedWith(compareBy({ laneOrder(it) }, { it }))
        listOf("All") + heroLanes
    }
    val tiers = remember { listOf("All", "S+", "S", "A", "B", "C") }
    // Band sizes from the tier snapshot; shown on the tier chips so the filter doubles as a distribution.
    val tierCounts = remember(allHeroes) { allHeroes.groupingBy { normalizedHeroTier(it.tier) }.eachCount() }

    val filtered = remember(query, selectedRole, selectedLane, selectedTier, sort, allHeroes) {
        val base = allHeroes.filter { hero ->
            val matchesQuery = heroMatchesQuery(hero, query)
            val matchesRole = selectedRole == "All" ||
                hero.role.equals(selectedRole, ignoreCase = true) ||
                hero.secondaryRole?.equals(selectedRole, ignoreCase = true) == true
            val matchesLane = selectedLane == "All" || hero.hasLane(selectedLane)
            val matchesTier = selectedTier == "All" ||
                normalizedHeroTier(hero.tier) == selectedTier
            matchesQuery && matchesRole && matchesLane && matchesTier
        }
        when (sort) {
            // The rankings block's own ordering; untracked heroes keep catalogue order after the tracked ones.
            HeroSort.META_RANK -> base.sortedBy { if (it.compositeRank > 0) it.compositeRank else Int.MAX_VALUE }
            HeroSort.WIN_RATE -> base.sortedByDescending { it.winRate }
            HeroSort.PICK_RATE -> base.sortedWith(compareByDescending<Hero> { it.hasLiveStats }.thenByDescending { it.pickRate })
            HeroSort.BAN_RATE -> base.sortedWith(compareByDescending<Hero> { it.hasLiveStats }.thenByDescending { it.banRate })
            HeroSort.NAME -> base.sortedBy { it.name }
            HeroSort.RECOMMENDED -> base.sortedWith(
                compareBy({ tierRank(it.tier) }, { -it.winRate })
            )
        }
    }

    val hasFilters = query.isNotBlank() || selectedRole != "All" || selectedLane != "All" ||
        selectedTier != "All" || sort != HeroSort.RECOMMENDED
    // Tier and lane live behind the Filters sheet; the chip shows how many of them are active.
    val secondaryFilterCount = listOf(selectedTier, selectedLane).count { it != "All" }

    fun clearFilters() {
        query = ""
        selectedRole = "All"
        selectedLane = "All"
        selectedTier = "All"
        sort = HeroSort.RECOMMENDED
    }

    val shortPatch = GameData.patchNotes.shortVersion

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = "Hero Explorer",
            subtitle = "Patch $shortPatch • ${filtered.size} heroes",
            leadingIcon = AppIcons.UserGroup
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = AppDimens.MaxContentWidth)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = AppDimens.Space16, vertical = AppDimens.Space12),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            AppSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholderRes = R.string.search_heroes_hint,
                modifier = Modifier.testTag("heroes_search_input")
            )

            // One scrolling row: the Filters chip (tier + lane, in a bottom sheet) leads the role chips,
            // so the filters take one row instead of three.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = { filtersSheetVisible = true },
                    label = {
                        Text(
                            text = if (secondaryFilterCount > 0) "Filters • $secondaryFilterCount" else "Filters",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    leadingIcon = {
                        AppIcon(
                            icon = AppIcons.Sliders,
                            contentDescription = null,
                            tint = if (secondaryFilterCount > 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            size = AppDimens.IconSizeSmall
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = AppDimens.TouchTargetMin)
                        .testTag("heroes_filters_chip"),
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = if (secondaryFilterCount > 0) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                        labelColor = if (secondaryFilterCount > 0) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface
                    ),
                    border = if (secondaryFilterCount > 0) null
                    else AssistChipDefaults.assistChipBorder(enabled = true)
                )
                roles.forEach { role ->
                    val selected = selectedRole == role
                    FilterChip(
                        selected = selected,
                        onClick = { selectedRole = role },
                        label = { Text(role, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier
                            .heightIn(min = AppDimens.TouchTargetMin)
                            .testTag("hero_role_chip_${role.lowercase()}"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            // Count + Sort + Clear row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${filtered.size} of ${allHeroes.size} heroes",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                ) {
                    if (hasFilters) {
                        AppTextButton(
                            onClick = ::clearFilters,
                            modifier = Modifier.testTag("heroes_clear_filters")
                        ) {
                            Text(
                                text = stringResource(R.string.action_clear),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    AppTextButton(
                        onClick = { layout = if (layout == HeroLayout.GRID) HeroLayout.LIST else HeroLayout.GRID },
                        modifier = Modifier.testTag("heroes_layout_toggle")
                    ) {
                        AppIcon(
                            icon = if (layout == HeroLayout.GRID) AppIcons.ListCheck else AppIcons.LayerGroup,
                            contentDescription = "Switch to ${if (layout == HeroLayout.GRID) HeroLayout.LIST.label else HeroLayout.GRID.label} view",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            size = AppDimens.IconSizeSmall
                        )
                        Text(
                            text = " ${layout.label}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Box {
                        AppTextButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = Modifier.testTag("heroes_sort_button")
                        ) {
                            AppIcon(
                                icon = AppIcons.ArrowDownWideShort,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                size = AppDimens.IconSizeSmall
                            )
                            Text(
                                text = " ${sort.label}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            HeroSort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = option.label,
                                            fontWeight = if (sort == option) FontWeight.Bold else FontWeight.Normal,
                                            color = if (sort == option) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    trailingIcon = {
                                        if (sort == option) {
                                            AppIcon(
                                                icon = AppIcons.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                size = AppDimens.IconSizeSmall
                                            )
                                        }
                                    },
                                    onClick = {
                                        sort = option
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (filtersSheetVisible) {
                HeroFiltersSheet(
                    tiers = tiers,
                    tierCounts = tierCounts,
                    selectedTier = selectedTier,
                    onTierSelected = { selectedTier = it },
                    lanes = lanes,
                    selectedLane = selectedLane,
                    onLaneSelected = { selectedLane = it },
                    resultCount = filtered.size,
                    onClear = {
                        selectedTier = "All"
                        selectedLane = "All"
                    },
                    onDismiss = { filtersSheetVisible = false }
                )
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        icon = AppIcons.UserGroup,
                        titleRes = R.string.state_no_results_title,
                        messageRes = R.string.state_no_heroes_message,
                        actionLabelRes = if (hasFilters) R.string.action_clear_filters else null,
                        onAction = if (hasFilters) ::clearFilters else null
                    )
                }
            } else if (layout == HeroLayout.LIST) {
                // LazyListScope.items(count) is a member, so it needs no import that would clash
                // with the grid `items` extension above.
                // Tier bands turn the flat run into sections (S+ / S / A / B). Built here, outside
                // the LazyListScope lambda, which is not a composable scope.
                val grouped = (sort == HeroSort.RECOMMENDED || sort == HeroSort.META_RANK)
                val entries = remember(filtered, grouped) { if (grouped) groupedHeroEntries(filtered) else emptyList() }
                LazyColumn(
                    contentPadding = PaddingValues(vertical = AppDimens.Space4),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (grouped) {
                        items(
                            entries.size,
                            key = { index ->
                                when (val entry = entries[index]) {
                                    is HeroListEntry.Section -> "tier:${entry.tier}"
                                    is HeroListEntry.Row -> "hero:${entry.hero.id}"
                                }
                            }
                        ) { index ->
                            when (val entry = entries[index]) {
                                is HeroListEntry.Section -> HeroSectionHeader(section = entry)
                                is HeroListEntry.Row -> HeroListRow(hero = entry.hero, onClick = { onHeroClick(entry.hero) })
                            }
                        }
                    } else {
                        items(filtered.size, key = { filtered[it].id }) { index ->
                            val hero = filtered[index]
                            HeroListRow(hero = hero, onClick = { onHeroClick(hero) })
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 72.dp),
                    contentPadding = PaddingValues(vertical = AppDimens.Space4),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space10),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    items(filtered, key = { it.id }) { hero ->
                        HeroGridTile(hero = hero, onClick = { onHeroClick(hero) })
                    }
                }
            }
        }
    }
}

/** A tier band header inside the grouped list: the tier badge on the left, the band size on the right. */
@Composable
private fun HeroSectionHeader(section: HeroListEntry.Section) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AppDimens.Space8, bottom = AppDimens.Space2)
            .testTag("heroes_section_${section.tier.lowercase()}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TierBadge(tier = section.tier)
        Text(
            text = "${section.count} hero${if (section.count == 1) "" else "s"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Change in win rate across the published daily trend, in percentage points, or null. */
private fun trendPoints(hero: Hero): Float? {
    val days = hero.trendDays
    return if (days.size >= 2) (days.last().winRate - days.first().winRate) * 100f else null
}

@Composable
private fun HeroListRow(hero: Hero, onClick: () -> Unit) {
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
                TierBadge(tier = hero.tier)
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
private fun HeroGridTile(hero: Hero, onClick: () -> Unit) {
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
                TierBadge(
                    tier = hero.tier,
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
            maxLines = 1,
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
private fun HeroFiltersSheet(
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
private fun <T> FilterChipGroup(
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

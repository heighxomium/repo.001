package com.mlbb.plus.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppSearchBar
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.EmptyState
import com.mlbb.plus.ui.components.ExplorerToolbar
import com.mlbb.plus.ui.components.appAssistChipBorder
import com.mlbb.plus.ui.components.appFilterChipBorder
import com.mlbb.plus.ui.components.appFilterChipColors
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.TierBand
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import java.util.Locale

private enum class HeroSort(@StringRes val labelRes: Int) {
    RECOMMENDED(R.string.hero_sort_recommended),
    META_RANK(R.string.hero_sort_meta_rank),
    WIN_RATE(R.string.hero_sort_win_rate),
    PICK_RATE(R.string.hero_sort_pick_rate),
    BAN_RATE(R.string.hero_sort_ban_rate),
    NAME(R.string.hero_sort_name)
}

/** Grid shows portraits only; List shows the measured rates and lanes inline. */
private enum class HeroLayout(@StringRes val labelRes: Int) {
    GRID(R.string.layout_grid),
    LIST(R.string.layout_list)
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

@Composable
fun HeroesScreen(
    heroes: List<Hero>,
    patchVersion: String,
    onHeroClick: (Hero) -> Unit = {},
    onOpenDataStatus: () -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedRole by rememberSaveable { mutableStateOf("All") }
    var selectedLane by rememberSaveable { mutableStateOf("All") }
    var selectedTier by rememberSaveable { mutableStateOf("All") }
    var sort by rememberSaveable { mutableStateOf(HeroSort.RECOMMENDED) }
    var layout by rememberSaveable { mutableStateOf(HeroLayout.GRID) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var filtersSheetVisible by rememberSaveable { mutableStateOf(false) }

    val allHeroes = heroes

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
    // The filter offers exactly the bands the ranking producer publishes (support/docs/main/data.md).
    val tiers = remember { listOf("All") + TierBand.published.map { it.label } }
    // Band sizes from the tier snapshot; shown on the tier chips so the filter doubles as a distribution.
    val tierCounts = remember(allHeroes) { allHeroes.groupingBy { it.tierValue.display }.eachCount() }

    val filtered = remember(query, selectedRole, selectedLane, selectedTier, sort, allHeroes) {
        val base = allHeroes.filter { hero ->
            val matchesQuery = heroMatchesQuery(hero, query)
            val matchesRole = selectedRole == "All" ||
                hero.role.equals(selectedRole, ignoreCase = true) ||
                hero.secondaryRole?.equals(selectedRole, ignoreCase = true) == true
            val matchesLane = selectedLane == "All" || hero.hasLane(selectedLane)
            val matchesTier = selectedTier == "All" ||
                hero.tierValue.display == selectedTier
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
                compareBy({ it.tierValue.sortRank }, { -it.winRate })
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

    val shortPatch = patchVersion

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = stringResource(R.string.heroes_explorer_title),
            subtitle = pluralStringResource(
                R.plurals.heroes_patch_subtitle,
                filtered.size,
                shortPatch,
                filtered.size
            ),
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
                    shape = CircleShape,
                    label = {
                        Text(
                            text = if (secondaryFilterCount > 0) "Filters • $secondaryFilterCount" else "Filters",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                        )
                    },
                    leadingIcon = {
                        AppIcon(
                            icon = AppIcons.Sliders,
                            contentDescription = null,
                            tint = if (secondaryFilterCount > 0) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            size = AppDimens.IconSizeSmall
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = AppDimens.TouchTargetMin)
                        .testTag("heroes_filters_chip"),
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = if (secondaryFilterCount > 0) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer,
                        labelColor = if (secondaryFilterCount > 0) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    ),
                    border = appAssistChipBorder(active = secondaryFilterCount > 0)
                )
                roles.forEach { role ->
                    val selected = selectedRole == role
                    FilterChip(
                        selected = selected,
                        onClick = { selectedRole = role },
                        shape = CircleShape,
                        label = { Text(role, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier
                            .heightIn(min = AppDimens.TouchTargetMin)
                            .testTag("hero_role_chip_${role.lowercase(Locale.ROOT)}"),
                        colors = appFilterChipColors(),
                        border = appFilterChipBorder(selected)
                    )
                }
            }

            ExplorerToolbar(
                resultCount = pluralStringResource(
                    R.plurals.heroes_result_count,
                    filtered.size,
                    filtered.size,
                    allHeroes.size
                )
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
                        contentDescription = stringResource(
                            R.string.a11y_switch_view,
                            stringResource(
                                if (layout == HeroLayout.GRID) HeroLayout.LIST.labelRes else HeroLayout.GRID.labelRes
                            )
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = AppDimens.IconSizeSmall
                    )
                    Text(
                        text = stringResource(layout.labelRes),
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
                            tint = if (sort == HeroSort.RECOMMENDED) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.primary,
                            size = AppDimens.IconSizeSmall
                        )
                        Text(
                            text = stringResource(sort.labelRes),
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
                                        text = stringResource(option.labelRes),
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

            // Both layouts below are built from provider data — the tier list in either
            // layout, the measured rates in List — so the pointer to the credit sits above
            // the results rather than at the end of a scroll the reader may never reach.
            // The credit itself lives in Settings → Data status & troubleshooting, which
            // this link opens (support/docs/main/links.md §4).
            ApiSourceLink(
                onOpenDataStatus = onOpenDataStatus,
                modifier = Modifier.testTag("heroes_api_source")
            )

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
                                    is HeroListEntry.Section -> "tier:${entry.tier.display}"
                                    is HeroListEntry.Row -> "hero:${entry.hero.id}"
                                }
                            },
                            contentType = { index ->
                                when (entries[index]) {
                                    is HeroListEntry.Section -> "section"
                                    is HeroListEntry.Row -> "row"
                                }
                            }
                        ) { index ->
                            when (val entry = entries[index]) {
                                is HeroListEntry.Section -> HeroSectionHeader(section = entry)
                                is HeroListEntry.Row -> HeroListRow(hero = entry.hero, onClick = { onHeroClick(entry.hero) })
                            }
                        }
                    } else {
                        items(
                            filtered.size,
                            key = { filtered[it].id },
                            contentType = { "row" }
                        ) { index ->
                            val hero = filtered[index]
                            HeroListRow(hero = hero, onClick = { onHeroClick(hero) })
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    contentPadding = PaddingValues(vertical = AppDimens.Space4),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space10),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    items(filtered, key = { it.id }, contentType = { "hero_tile" }) { hero ->
                        HeroGridTile(hero = hero, onClick = { onHeroClick(hero) })
                    }
                }
            }
        }
    }
}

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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.mlbb.plus.ui.components.appFilterChipBorder
import com.mlbb.plus.ui.components.appFilterChipColors
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import java.util.Locale

/**
 * `label` is the full name shown in the sort menu; `shortLabel` is what the sort button itself shows,
 * so the count / Clear / Layout / Sort row never wraps on a narrow phone.
 */
private enum class ItemSort(@StringRes val labelRes: Int, @StringRes val shortLabelRes: Int) {
    RECOMMENDED(R.string.item_sort_recommended, R.string.item_sort_recommended),
    PRICE_LOW(R.string.item_sort_price_low, R.string.item_sort_price_low_short),
    PRICE_HIGH(R.string.item_sort_price_high, R.string.item_sort_price_high_short),
    /** Measured Academy builds containing the item; items no measured build uses sort last. */
    MOST_BUILT(R.string.item_sort_most_built, R.string.item_sort_most_built),
    BUILD_WIN_RATE(R.string.item_sort_build_win_rate, R.string.item_sort_build_win_rate_short)
}

/** Grid shows icons only; List shows stats and measured build usage inline. */
private enum class ItemLayout(@StringRes val labelRes: Int) {
    GRID(R.string.layout_grid),
    LIST(R.string.layout_list)
}

/**
 * Shop recipe tier for the "Recommended" / "Most built" sorts: 1 = base, 2 = intermediate,
 * 3 = finished, and untiered rows (consumables, specials, retired records) last. The ladder is
 * typed ([RecipeTier]), never the unmaintained hero-style `S`/`A`/`B` grades, which once sent
 * every `Tier 1`/`Tier 2`/`Tier 3` string to the same rank so 1500g potions sorted above 250g
 * Daggers inside a category band.
 */
private fun itemTierRank(item: Item): Int = item.recipeTierValue.sortRank

@Composable
fun ItemsScreen(
    items: List<Item>,
    academy: AcademyData,
    patchVersion: String,
    onItemClick: (Item) -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCat by rememberSaveable { mutableStateOf("All") }
    // Toggle: only items that at least one measured hero build contains (Academy builds endpoint).
    var builtOnly by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(ItemSort.RECOMMENDED) }
    var layout by rememberSaveable { mutableStateOf(ItemLayout.GRID) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val activeItems = remember(items) { items.filter { item -> item.isActive } }
    val categories = remember(activeItems) {
        val cats = activeItems.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
        listOf("All") + cats
    }
    // Category sizes for the chips, and how many items any measured build contains.
    val categoryCounts = remember(activeItems) { activeItems.groupingBy { it.category }.eachCount() }
    val builtCount = remember(activeItems, academy) { activeItems.count { academy.buildsUsing(it.id).isNotEmpty() } }

    val filtered = remember(query, selectedCat, builtOnly, sort, activeItems, academy) {
        val q = query.trim().lowercase(Locale.ROOT)
        val base = activeItems.filter { item ->
            val matchesQuery = q.isBlank() ||
                item.name.lowercase(Locale.ROOT).contains(q) ||
                item.category.lowercase(Locale.ROOT).contains(q)
            val matchesCat = selectedCat == "All" ||
                item.category.equals(selectedCat, ignoreCase = true)
            val matchesBuilt = !builtOnly || academy.buildsUsing(item.id).isNotEmpty()
            matchesQuery && matchesCat && matchesBuilt
        }
        when (sort) {
            ItemSort.PRICE_LOW -> base.sortedWith(compareBy({ it.priceType == "granted" }, { it.price }))
            ItemSort.PRICE_HIGH -> base.sortedWith(compareBy({ it.priceType == "granted" }, { -it.price }))
            // Category first so the list layout can band the items; then tier, then price.
            ItemSort.RECOMMENDED -> base.sortedWith(
                compareBy({ itemSectionKey(it) }, { itemTierRank(it) }, { it.priceType == "granted" }, { it.price })
            )
            ItemSort.MOST_BUILT -> base.sortedWith(
                compareByDescending<Item> { academy.buildsUsing(it.id).size }.thenBy { itemTierRank(it) }
            )
            // Null (never built) is smaller than any rate, so descending order leaves those last.
            ItemSort.BUILD_WIN_RATE -> base.sortedWith(compareByDescending<Item> { academy.buildWinRate(it.id) })
        }
    }

    val hasFilters = query.isNotBlank() || selectedCat != "All" || builtOnly || sort != ItemSort.RECOMMENDED
    fun clearFilters() {
        query = ""
        selectedCat = "All"
        builtOnly = false
        sort = ItemSort.RECOMMENDED
    }

    val shortPatch = patchVersion

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = stringResource(R.string.items_explorer_title),
            subtitle = pluralStringResource(
                R.plurals.items_patch_subtitle,
                filtered.size,
                shortPatch,
                filtered.size
            ),
            leadingIcon = AppIcons.LayerGroup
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
                placeholderRes = R.string.search_items_hint,
                modifier = Modifier.testTag("items_search_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Measured-build toggle, then the categories with their sizes (counts double as a distribution).
                FilterChip(
                    selected = builtOnly,
                    onClick = { builtOnly = !builtOnly },
                    shape = CircleShape,
                    label = {
                        Text(
                            text = stringResource(R.string.item_in_builds, builtCount),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = AppDimens.TouchTargetMin)
                        .testTag("items_in_builds_chip"),
                    leadingIcon = {
                        if (builtOnly) {
                            AppIcon(
                                icon = AppIcons.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                size = AppDimens.IconSizeSmall
                            )
                        }
                    },
                    colors = appFilterChipColors(),
                    border = appFilterChipBorder(builtOnly)
                )
                categories.forEach { cat ->
                    val selected = selectedCat == cat
                    val count = if (cat == "All") activeItems.size else categoryCounts[cat] ?: 0
                    FilterChip(
                        selected = selected,
                        onClick = { selectedCat = cat },
                        shape = CircleShape,
                        label = {
                            Text(
                                text = "$cat • $count",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = AppDimens.TouchTargetMin)
                            .testTag("item_category_chip_${cat.lowercase(Locale.ROOT)}"),
                        colors = appFilterChipColors(),
                        border = appFilterChipBorder(selected)
                    )
                }
            }

            ExplorerToolbar(resultCount = stringResource(R.string.items_result_count, filtered.size, activeItems.size)) {
                if (hasFilters) {
                    AppTextButton(
                        onClick = ::clearFilters,
                        modifier = Modifier.testTag("items_clear_filters")
                    ) {
                        Text(
                            text = stringResource(R.string.action_clear),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                AppTextButton(
                    onClick = { layout = if (layout == ItemLayout.GRID) ItemLayout.LIST else ItemLayout.GRID },
                    modifier = Modifier.testTag("items_layout_toggle")
                ) {
                    AppIcon(
                        icon = if (layout == ItemLayout.GRID) AppIcons.ListCheck else AppIcons.LayerGroup,
                        contentDescription = stringResource(
                            R.string.a11y_switch_view,
                            stringResource(
                                if (layout == ItemLayout.GRID) ItemLayout.LIST.labelRes else ItemLayout.GRID.labelRes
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
                        modifier = Modifier.testTag("items_sort_button")
                    ) {
                        AppIcon(
                            icon = AppIcons.ArrowDownWideShort,
                            contentDescription = null,
                            tint = if (sort == ItemSort.RECOMMENDED) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.primary,
                            size = AppDimens.IconSizeSmall
                        )
                        Text(
                            text = stringResource(sort.shortLabelRes),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
                        ItemSort.entries.forEach { option ->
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

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        icon = AppIcons.LayerGroup,
                        titleRes = R.string.state_no_results_title,
                        messageRes = R.string.state_no_items_message,
                        actionLabelRes = if (hasFilters) R.string.action_clear_filters else null,
                        onAction = if (hasFilters) ::clearFilters else null
                    )
                }
            } else if (layout == ItemLayout.LIST) {
                // Category bands (Attack / Magic / …) when the sort groups by category. Built here,
                // outside the LazyListScope lambda, which is not a composable scope.
                val grouped = sort == ItemSort.RECOMMENDED
                val entries = remember(filtered, grouped) { if (grouped) groupedItemEntries(filtered) else emptyList() }
                // LazyListScope.items(count) is a member, so no second `items` import is needed.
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
                                    is ItemListEntry.Section -> "category:${entry.category}"
                                    is ItemListEntry.Row -> "item:${entry.item.id}"
                                }
                            },
                            contentType = { index ->
                                when (entries[index]) {
                                    is ItemListEntry.Section -> "section"
                                    is ItemListEntry.Row -> "row"
                                }
                            }
                        ) { index ->
                            when (val entry = entries[index]) {
                                is ItemListEntry.Section -> ItemSectionHeader(section = entry)
                                is ItemListEntry.Row -> ItemListRow(item = entry.item, academy = academy, onClick = { onItemClick(entry.item) })
                            }
                        }
                    } else {
                        items(
                            filtered.size,
                            key = { filtered[it].id },
                            contentType = { "row" }
                        ) { index ->
                            val item = filtered[index]
                            ItemListRow(item = item, academy = academy, onClick = { onItemClick(item) })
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
                    items(filtered, key = { it.id }, contentType = { "item_tile" }) { item ->
                        ItemGridTile(item = item, academy = academy, onClick = { onItemClick(item) })
                    }
                }
            }
        }
    }
}

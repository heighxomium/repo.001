package com.mlbb.plus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppSearchBar
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.EmptyState
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.model.GameData
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons

/**
 * `label` is the full name shown in the sort menu; `shortLabel` is what the sort button itself shows,
 * so the count / Clear / Layout / Sort row never wraps on a narrow phone.
 */
private enum class ItemSort(val label: String, val shortLabel: String) {
    RECOMMENDED("Recommended", "Recommended"),
    PRICE_LOW("Price: low to high", "Price ↑"),
    PRICE_HIGH("Price: high to low", "Price ↓"),
    /** Measured Academy builds containing the item; items no measured build uses sort last. */
    MOST_BUILT("Most built", "Most built"),
    BUILD_WIN_RATE("Build win rate", "Build WR")
}

/** Grid shows icons only; List shows stats and measured build usage inline. */
private enum class ItemLayout(val label: String) {
    GRID("Grid"),
    LIST("List")
}

/** One row of the grouped list layout: a category header, or an item under it. */
private sealed interface ItemListEntry {
    data class Section(val category: String, val count: Int) : ItemListEntry
    data class Row(val item: Item) : ItemListEntry
}

/** Items without a published category sit in one trailing "Other" band rather than a blank header. */
private fun itemSectionKey(item: Item): String = item.category.trim().ifBlank { "Other" }

/**
 * Groups a category-ordered list into bands so 99 items read as Attack / Magic / Defense …
 * instead of one run. `groupBy` keeps first-encounter order, so bands follow the sort's order.
 */
private fun groupedItemEntries(items: List<Item>): List<ItemListEntry> {
    val entries = mutableListOf<ItemListEntry>()
    items.groupBy { itemSectionKey(it) }.forEach { (category, group) ->
        entries += ItemListEntry.Section(category, group.size)
        group.forEach { item -> entries += ItemListEntry.Row(item) }
    }
    return entries
}

/**
 * Shop recipe tier for the "Recommended" / "Most built" sorts: 1 = base, 2 = intermediate,
 * 3 = finished, and untiered rows (consumables, specials, retired records) last.
 *
 * The old mapping ranked the unmaintained hero-style `S`/`A`/`B` grades and sent every
 * `Tier 1`/`Tier 2`/`Tier 3` string to the same rank, so 1500g potions sorted above 250g
 * Daggers inside a category band.
 */
private fun itemTierRank(item: Item): Int {
    val tier = item.resolvedRecipeTier
    return if (tier in 1..3) tier else 4
}

@Composable
fun ItemsScreen(
    onItemClick: (Item) -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCat by rememberSaveable { mutableStateOf("All") }
    // Toggle: only items that at least one measured hero build contains (Academy builds endpoint).
    var builtOnly by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(ItemSort.RECOMMENDED) }
    var layout by rememberSaveable { mutableStateOf(ItemLayout.GRID) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val activeItems = remember { GameData.items.filter { it.status == "active" } }
    val academy = GameData.academy
    val categories = remember(activeItems) {
        val cats = activeItems.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
        listOf("All") + cats
    }
    // Category sizes for the chips, and how many items any measured build contains.
    val categoryCounts = remember(activeItems) { activeItems.groupingBy { it.category }.eachCount() }
    val builtCount = remember(activeItems, academy) { activeItems.count { academy.buildsUsing(it.id).isNotEmpty() } }

    val filtered = remember(query, selectedCat, builtOnly, sort, activeItems, academy) {
        val q = query.trim().lowercase()
        val base = activeItems.filter { item ->
            val matchesQuery = q.isBlank() ||
                item.name.lowercase().contains(q) ||
                item.category.lowercase().contains(q)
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

    val shortPatch = GameData.patchNotes.shortVersion

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = "Item Explorer",
            subtitle = "Patch $shortPatch • ${filtered.size} items",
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
                    label = {
                        Text(
                            text = "In builds • $builtCount",
                            style = MaterialTheme.typography.labelMedium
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
                                tint = MaterialTheme.colorScheme.primary,
                                size = AppDimens.IconSizeSmall
                            )
                        }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    )
                )
                categories.forEach { cat ->
                    val selected = selectedCat == cat
                    val count = if (cat == "All") activeItems.size else categoryCounts[cat] ?: 0
                    FilterChip(
                        selected = selected,
                        onClick = { selectedCat = cat },
                        label = {
                            Text(
                                text = "$cat • $count",
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = AppDimens.TouchTargetMin)
                            .testTag("item_category_chip_${cat.lowercase()}"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${filtered.size} of ${activeItems.size} items",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                ) {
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
                            contentDescription = "Switch to ${if (layout == ItemLayout.GRID) ItemLayout.LIST.label else ItemLayout.GRID.label} view",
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
                            modifier = Modifier.testTag("items_sort_button")
                        ) {
                            AppIcon(
                                icon = AppIcons.ArrowDownWideShort,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                size = AppDimens.IconSizeSmall
                            )
                            Text(
                                text = " ${sort.shortLabel}",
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
                            }
                        ) { index ->
                            when (val entry = entries[index]) {
                                is ItemListEntry.Section -> ItemSectionHeader(section = entry)
                                is ItemListEntry.Row -> ItemListRow(item = entry.item, onClick = { onItemClick(entry.item) })
                            }
                        }
                    } else {
                        items(filtered.size, key = { filtered[it].id }) { index ->
                            val item = filtered[index]
                            ItemListRow(item = item, onClick = { onItemClick(item) })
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
                    items(filtered, key = { it.id }) { item ->
                        ItemGridTile(item = item, onClick = { onItemClick(item) })
                    }
                }
            }
        }
    }
}

/** "Built in 12 builds • 52.1% WR" for items that measured hero builds contain, else null. */
/** A category band header inside the grouped list: the category on the left, the band size on the right. */
@Composable
private fun ItemSectionHeader(section: ItemListEntry.Section) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AppDimens.Space8, bottom = AppDimens.Space2)
            .testTag("items_section_${section.category.lowercase()}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = section.category.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "${section.count} item${if (section.count == 1) "" else "s"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun buildUsageLine(item: Item): String? {
    val uses = GameData.academy.buildsUsing(item.id)
    if (uses.isEmpty()) return null
    val rate = GameData.academy.buildWinRate(item.id)
    return "Built in ${uses.size} build${if (uses.size == 1) "" else "s"}" +
        (rate?.let { " • ${percentText(it)} WR" } ?: "")
}

@Composable
private fun ItemListRow(item: Item, onClick: () -> Unit) {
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
            modifier = Modifier.size(48.dp),
            shape = AppShapes.Card,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            AssetImage(
                item = item,
                modifier = Modifier.size(48.dp),
                contentScale = ContentScale.Crop,
                contentDescription = item.name
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // Shop chevron (T1/T2/T3), never the unmaintained hero-style S/A grade.
                item.recipeTierBadge?.let { badge ->
                    AppStatusBadge(text = badge, color = MaterialTheme.colorScheme.secondary)
                }
            }
            val usage = buildUsageLine(item)
            val details = listOfNotNull(
                item.priceLabel(),
                item.category.takeIf { it.isNotBlank() },
                usage
            )
            Text(
                text = details.joinToString("  •  "),
                style = MaterialTheme.typography.bodySmall,
                color = if (usage != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val statLine = item.statsDetailed.takeIf { it.isNotEmpty() }?.joinToString { "${it.stat} ${it.value}".trim() }
                ?: item.stats.takeIf { it.isNotEmpty() }?.joinToString()
            if (!statLine.isNullOrBlank()) {
                Text(
                    text = statLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ItemGridTile(item: Item, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.Card)
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
            .padding(AppDimens.Space2)
            .testTag("item_card_${item.id}"),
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
            AssetImage(
                item = item,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                contentDescription = item.name
            )
        }
        Text(
            text = item.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = AppDimens.Space4)
        )
        Text(
            text = if (item.priceType == "granted") "Granted" else "${item.price}g",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        // How many measured hero builds contain this item; absent when none do.
        val uses = GameData.academy.buildsUsing(item.id).size
        if (uses > 0) {
            Text(
                text = "$uses build${if (uses == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun ItemsScreenContent(onItemClick: (Item) -> Unit = {}) {
    ItemsScreen(onItemClick = onItemClick)
}

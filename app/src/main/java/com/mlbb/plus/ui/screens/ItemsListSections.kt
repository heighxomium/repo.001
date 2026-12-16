package com.mlbb.plus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes

/**
 * Feature-private sections of the Item Explorer list, split out of `ItemsScreen.kt`.
 *
 * The screen keeps its filter/sort state and the list scaffold; these are the category bands, the
 * rows and tiles it renders, and the grouping model behind them. They are `internal` rather than
 * `private` so tests in this package can render one row or tile against injected catalogue data
 * instead of driving the whole screen.
 */

/** One row of the grouped list layout: a category header, or an item under it. */
internal sealed interface ItemListEntry {
    data class Section(val category: String, val count: Int) : ItemListEntry
    data class Row(val item: Item) : ItemListEntry
}

/** Items without a published category sit in one trailing "Other" band rather than a blank header. */
internal fun itemSectionKey(item: Item): String = item.category.trim().ifBlank { "Other" }

/**
 * Groups a category-ordered list into bands so 99 items read as Attack / Magic / Defense …
 * instead of one run. `groupBy` keeps first-encounter order, so bands follow the sort's order.
 */
internal fun groupedItemEntries(items: List<Item>): List<ItemListEntry> {
    val entries = mutableListOf<ItemListEntry>()
    items.groupBy { itemSectionKey(it) }.forEach { (category, group) ->
        entries += ItemListEntry.Section(category, group.size)
        group.forEach { item -> entries += ItemListEntry.Row(item) }
    }
    return entries
}

/** A category band header inside the grouped list: the category on the left, the band size on the right. */
@Composable
internal fun ItemSectionHeader(section: ItemListEntry.Section) {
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
            text = pluralStringResource(R.plurals.item_band_count, section.count, section.count),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** "Built in 12 builds • 52.1% WR" for items that measured hero builds contain, else null. */
internal fun buildUsageLine(item: Item, academy: AcademyData): String? {
    val uses = academy.buildsUsing(item.id)
    if (uses.isEmpty()) return null
    val rate = academy.buildWinRate(item.id)
    return "Built in ${uses.size} build${if (uses.size == 1) "" else "s"}" +
        (rate?.let { " • ${percentText(it)} WR" } ?: "")
}

@Composable
internal fun ItemListRow(item: Item, academy: AcademyData, onClick: () -> Unit) {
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
            val usage = buildUsageLine(item, academy)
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
internal fun ItemGridTile(item: Item, academy: AcademyData, onClick: () -> Unit) {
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
            maxLines = 2,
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
        val uses = academy.buildsUsing(item.id).size
        if (uses > 0) {
            Text(
                text = pluralStringResource(R.plurals.item_used_in_builds, uses, uses),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

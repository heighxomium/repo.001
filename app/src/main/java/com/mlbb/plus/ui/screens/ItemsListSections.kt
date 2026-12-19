package com.mlbb.plus.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppMetricPill
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.components.appFilterChipBorder
import com.mlbb.plus.ui.components.appFilterChipColors
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import java.util.Locale

/**
 * Feature-private sections of the Item Explorer list, split out of `ItemsScreen.kt`.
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

/** A category band header inside the grouped list: calm title on the left, tabular count pill on the right. */
@Composable
internal fun ItemSectionHeader(section: ItemListEntry.Section) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AppDimens.Space8, bottom = AppDimens.Space2)
            .testTag("items_section_${section.category.lowercase(Locale.ROOT)}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = section.category,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        AppMetricPill(
            text = pluralStringResource(R.plurals.item_band_count, section.count, section.count)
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
    AppCard(
        onClick = onClick,
        contentPadding = PaddingValues(AppDimens.Space12)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = AppShapes.Card,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = appHairlineBorder()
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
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
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val statLine = item.statsDetailed.takeIf { it.isNotEmpty() }?.joinToString { "${it.stat} ${it.value}".trim() }
                    ?: item.stats.takeIf { it.isNotEmpty() }?.joinToString()
                if (!statLine.isNullOrBlank()) {
                    Text(
                        text = statLine,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun ItemGridTile(item: Item, academy: AcademyData, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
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
            shape = AppShapes.CardLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = appHairlineBorder()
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
            modifier = Modifier.padding(top = AppDimens.Space6)
        )
        Text(
            text = if (item.priceType == "granted") "Granted" else "${item.price}g",
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        val uses = academy.buildsUsing(item.id).size
        if (uses > 0) {
            Text(
                text = pluralStringResource(R.plurals.item_used_in_builds, uses, uses),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Measured-build toggle and category filters in one Material 3 bottom sheet, opened from the
 * button inside the Items search bar so the list keeps maximum vertical space.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ItemFiltersSheet(
    categories: List<String>,
    categoryCounts: Map<String, Int>,
    totalCount: Int,
    selectedCategory: String,
    onCategorySelected: (String) -> Unit,
    builtOnly: Boolean,
    builtCount: Int,
    onBuiltOnlyChange: (Boolean) -> Unit,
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
                    text = stringResource(R.string.items_filter_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                AppTextButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("items_filters_clear")
                ) {
                    Text(
                        text = stringResource(R.string.action_clear),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                SectionLabel(text = stringResource(R.string.items_filter_usage))
                FilterChip(
                    selected = builtOnly,
                    onClick = { onBuiltOnlyChange(!builtOnly) },
                    shape = AppShapes.Chip,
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
            }

            val allCategoriesLabel = stringResource(R.string.items_filter_all_categories, totalCount)
            FilterChipGroup(
                title = stringResource(R.string.items_filter_category),
                options = categories,
                selected = selectedCategory,
                onSelect = onCategorySelected,
                textFor = { cat ->
                    if (cat == "All") allCategoriesLabel else "$cat • ${categoryCounts[cat] ?: 0}"
                },
                tagFor = { cat -> "item_category_chip_${cat.lowercase(Locale.ROOT)}" }
            )

            AppButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("items_filters_show")
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.items_filter_show_count,
                        resultCount,
                        resultCount
                    )
                )
            }
        }
    }
}

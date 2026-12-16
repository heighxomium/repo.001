package com.mlbb.plus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.AcademyEquipment
import com.mlbb.plus.ui.model.BuildTreeNode
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.HeroLaneBuildSummary
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes

/**
 * Feature-private sections of the Item Detail screen, split out of `ItemDetailScreen.kt`.
 *
 * The screen keeps its header, tab row and the derived item/hero lookups; these are the tiles,
 * recipe rows and the boot-enchantment card it renders. They are `internal` rather than `private`
 * so tests in this package can render one section against injected items instead of driving the
 * whole screen through its tabs.
 */

/** One hero on one lane: portrait, name, build count and pick-weighted win rate (not a pairing delta). */
@Composable
internal fun HeroBuildTile(summary: HeroLaneBuildSummary, onClick: () -> Unit) {
    val hero = summary.hero
    val winRate = summary.weightedWinRate
    val buildCount = summary.builds.size
    val spokenRate = winRate?.let { ", weighted win rate ${percentText(it)}" }.orEmpty()
    // The singular form is its own resource, not a suffix glued on (P3.06).
    val usageDescription = stringResource(
        if (buildCount == 1) R.string.a11y_hero_usage_one else R.string.a11y_hero_usage,
        hero.name,
        buildCount,
        spokenRate
    )
    Column(
        modifier = Modifier
            .width(76.dp)
            .heightIn(min = AppDimens.TouchTargetMin)
            .clip(AppShapes.Card)
            .semantics {
                role = Role.Button
                contentDescription = usageDescription
            }
            .clickable(onClick = onClick)
            .padding(AppDimens.Space2)
            .testTag("item_usage_hero_${hero.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
    ) {
        Surface(
            modifier = Modifier.size(56.dp),
            shape = AppShapes.Card,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            AssetImage(
                hero = hero,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                contentDescription = hero.name
            )
        }
        Text(
            text = hero.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (buildCount > 1) {
            AppStatusBadge(
                text = pluralStringResource(R.plurals.item_build_count, buildCount, buildCount),
                color = MaterialTheme.colorScheme.secondary
            )
        }
        if (winRate != null) {
            Text(
                text = stringResource(R.string.badge_win_rate_short, percentText(winRate)),
                style = MaterialTheme.typography.labelSmall,
                color = if (winRate >= 0.5f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                maxLines = 1
            )
        }
    }
}

/** Roam and Jungle boot enchantment rows the Academy publishes (1511-1514, 1411-1413). */
internal data class BootEnchantmentGroup(val title: String, val rows: List<AcademyEquipment>)

internal val ROAM_ENCHANTMENT_IDS = listOf(1511, 1512, 1513, 1514)
internal val JUNGLE_ENCHANTMENT_IDS = listOf(1411, 1412, 1413)

internal fun enchantmentLabel(entry: AcademyEquipment): String =
    entry.name.removePrefix("Roaming Boots - ").removeSuffix("'s Speed Boots").trim()

/**
 * Blessings are boot enchantments in the current patch, not standalone shop items: read them
 * from the live Academy table (icon + name), preferring the published passive text and falling
 * back to the verified catalogue blessing description when upstream publishes only a stub
 * ("Passive - Favor:").
 */
@Composable
internal fun BootEnchantmentsCard(academy: AcademyData, items: List<Item>) {
    val catalogue = academy.catalogue
    val groups = listOfNotNull(
        ROAM_ENCHANTMENT_IDS.mapNotNull { catalogue[it] }
            .takeIf { it.isNotEmpty() }?.let { BootEnchantmentGroup("ROAM BLESSINGS", it) },
        JUNGLE_ENCHANTMENT_IDS.mapNotNull { catalogue[it] }
            .takeIf { it.isNotEmpty() }?.let { BootEnchantmentGroup("JUNGLE BLESSINGS", it) }
    )
    if (groups.isEmpty()) return
    AppCard(modifier = Modifier.testTag("item_boot_enchantments_card")) {
        SectionHeader(
            title = "BOOT ENCHANTMENTS",
            subtitle = stringResource(R.string.item_boot_enchantments_subtitle)
        )
        groups.forEach { group ->
            Text(
                text = group.title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = AppDimens.Space4)
            )
            group.rows.forEach { entry ->
                val label = enchantmentLabel(entry)
                val published = entry.passives.firstOrNull { line -> line.substringAfter(':').isNotBlank() }
                val fallback = items.firstOrNull { candidate ->
                    candidate.name.equals(label, ignoreCase = true) ||
                        candidate.name.equals("Blessing: $label", ignoreCase = true)
                }?.let { candidate -> candidate.activeDescription ?: candidate.passiveDescription }
                val detail = published ?: fallback
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = AppDimens.Space8),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                    verticalAlignment = Alignment.Top
                ) {
                    entry.iconPath?.let { path ->
                        // Quietly decorative: the blessing name is read by the Text below, and
                        // every row in this card uses the same family tint.
                        AssetIcon(
                            path = path,
                            initial = label.firstOrNull()?.uppercase() ?: "?",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(AppDimens.IconSize),
                            contentDescription = "",
                            stateKey = entry.id
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!detail.isNullOrBlank()) {
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LinkedItemTile(item: Item, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(68.dp)
            .heightIn(min = AppDimens.TouchTargetMin)
            .clip(AppShapes.Card)
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
            .padding(AppDimens.Space2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
    ) {
        Surface(
            modifier = Modifier.size(56.dp),
            shape = AppShapes.Card,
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
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * The Build Path tab's recipe tree: one indented row per component with its quantity,
 * nested rows for what that component is built from. A component that resolves to a
 * catalogue item carries the bundled icon and opens Item Detail; one the catalogue has
 * no record for keeps the upstream name with no icon and no navigation (TalkBack hears
 * why); a component already on this path — malformed upstream data — renders as a leaf
 * instead of recursing, so the tree always terminates.
 */
@Composable
internal fun BuildTreeRows(
    nodes: List<BuildTreeNode>,
    depth: Int,
    onItemClick: (Item) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
        nodes.forEach { node ->
            val item = node.item
            val notInCatalogue = stringResource(R.string.a11y_item_not_in_catalogue, node.name)
            val rowModifier = Modifier
                .fillMaxWidth()
                .padding(start = (depth * 18).dp)
                .heightIn(min = AppDimens.TouchTargetMin)
            Row(
                modifier = if (item != null) {
                    rowModifier
                        .clip(AppShapes.Card)
                        .semantics { role = Role.Button }
                        .clickable { onItemClick(item) }
                } else {
                    rowModifier.padding(vertical = AppDimens.Space2)
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = AppShapes.Chip,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    if (item != null) {
                        AssetImage(
                            item = item,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            contentDescription = item.name
                        )
                    } else {
                        // Deliberately blank: no verified icon exists for this component name.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        )
                    }
                }
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (item != null) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (item == null) {
                                Modifier.semantics {
                                    contentDescription = notInCatalogue
                                }
                            } else {
                                Modifier
                            }
                        )
                )
                if (node.showQuantityBadge) {
                    AppStatusBadge(text = "×${node.quantity}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (item != null) {
                    AppIcon(
                        icon = AppIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        size = AppDimens.IconSizeSmall
                    )
                }
            }
            // The component's own prerequisites, one deeper — the row above is its parent.
            if (node.children.isNotEmpty()) {
                BuildTreeRows(nodes = node.children, depth = depth + 1, onItemClick = onItemClick)
            }
        }
    }
}

/**
 * The item header's three large numbers. Items carry no pick/ban rates, so the row shows what
 * is measured instead: the average win rate of the Academy builds that contain the item, how
 * many such builds there are, and the price. Each appears only when its source does.
 */
internal fun itemSummaryStats(item: Item, buildWinRate: Float?, buildCount: Int): List<Pair<String, String>> {
    val stats = mutableListOf<Pair<String, String>>()
    if (buildWinRate != null) {
        stats += "WIN RATE" to "${"%.1f".format(buildWinRate * 100)}%"
    }
    if (buildCount > 0) {
        stats += "IN BUILDS" to buildCount.toString()
    }
    if (item.price > 0 || item.priceType == "granted") {
        stats += "PRICE" to item.priceLabel()
    }
    return stats.take(3)
}

/**
 * The item's TLDR at the top of Overview: derived from the catalogue record and the measured
 * builds — headline stats, the passive identity, and build presence with its average win rate.
 */
internal fun itemTldrBullets(item: Item, buildWinRate: Float?, buildCount: Int): List<String> {
    val bullets = mutableListOf<String>()
    if (item.stats.isNotEmpty()) {
        bullets += item.stats.take(2).joinToString(" · ")
    }
    item.passiveName?.takeIf { it.isNotBlank() }?.let { name -> bullets += "Passive: $name" }
    if (buildWinRate != null && buildCount > 0) {
        val noun = if (buildCount == 1) "build" else "builds"
        bullets += "In $buildCount measured $noun · ${"%.1f".format(buildWinRate * 100)}% average win rate"
    }
    item.activeName?.takeIf { it.isNotBlank() }?.let { name -> bullets += "Active: $name" }
    return bullets.distinct().take(3)
}

@Composable
internal fun ItemTldrCard(item: Item, buildWinRate: Float?, buildCount: Int) {
    val bullets = itemTldrBullets(item, buildWinRate, buildCount)
    if (bullets.isEmpty()) return
    AppCard(modifier = Modifier.testTag("item_tldr_card")) {
        SectionHeader(title = stringResource(R.string.summary_tldr))
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
            bullets.forEach { bullet ->
                Text(
                    text = stringResource(R.string.bullet_item, bullet),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

package com.mlbb.plus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.EmptyState
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.components.TierBadge
import com.mlbb.plus.ui.components.tierSemanticColor
import com.mlbb.plus.ui.model.GameData
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.BuildTreeNode
import com.mlbb.plus.ui.model.HeroBuildUse
import com.mlbb.plus.ui.model.ItemBuildTree
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons

private enum class ItemDetailTab(val label: String) {
    OVERVIEW("Overview"),
    BUILD_PATH("Build Path"),
    USAGE("Usage"),
    HERO_LINKS("Hero Links")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ItemDetailScreen(
    item: Item,
    onBack: () -> Unit = {},
    onItemClick: (Item) -> Unit = {},
    onHeroClick: (Hero) -> Unit = {}
) {
    var selectedTab by rememberSaveable(item.id) { mutableStateOf(ItemDetailTab.OVERVIEW) }

    // The recipe tree walks component names through the catalogue (quantities live in the
    // repeated names of buildPath); name-only components and cycles stay leaves.
    val componentTree = remember(item.id, item.buildPath) {
        ItemBuildTree.of(item) { name ->
            GameData.items.firstOrNull { it.name.equals(name, ignoreCase = true) }
        }
    }
    val buildsIntoItems = remember(item.id) {
        item.buildsInto.mapNotNull { GameData.itemsById[it] }.filter { it.status == "active" }
    }
    val goodAgainstItems = remember(item.id) {
        item.goodAgainstItemIds.mapNotNull { GameData.itemsById[it] }.filter { it.status == "active" }
    }
    val badAgainstItems = remember(item.id) {
        item.badAgainstItemIds.mapNotNull { GameData.itemsById[it] }.filter { it.status == "active" }
    }
    val relatedItems = remember(item.id) { (goodAgainstItems + badAgainstItems).distinctBy { it.id } }
    val synergyHeroes = remember(item.id) { item.goodWithHeroes.mapNotNull { GameData.heroesById[it] } }
    val matchupHeroes = remember(item.id) { item.goodAgainstHeroes.mapNotNull { GameData.heroesById[it] } }
    val badMatchupHeroes = remember(item.id) { item.badAgainstHeroes.mapNotNull { GameData.heroesById[it] } }
    // Academy equipment row for this item (joined by name; ids differ between the two tables) and
    // the measured hero builds that contain it. Both are absent on older generations.
    val academyEntry = remember(item.id, item.name) { GameData.academy.catalogue.named(item.name) }
    val buildUses = remember(item.id) { GameData.academy.buildsUsing(item.id) }
    val buildWinRate = remember(item.id) { GameData.academy.buildWinRate(item.id) }
    // Lanes the measured builds were recorded on, banded below so per-lane samples stay visible.
    val buildsByLane = remember(item.id) {
        buildUses.groupBy { it.build.lane.trim().takeIf { it.isNotEmpty() } ?: "Any lane" }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = item.name,
            subtitle = item.category.ifBlank { "Equipment" },
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = AppDimens.MaxContentWidth)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(AppDimens.Space16),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
        ) {
            AppCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
                ) {
                    Surface(
                        modifier = Modifier.size(72.dp),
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
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                        ) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            TierBadge(item.tier)
                        }
                        if (item.category.isNotBlank()) {
                            Text(
                                text = item.category,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = if (item.priceType == "granted") "Granted upgrade"
                            else "Tier ${item.tier.trim().uppercase()} • ${item.price} Gold",
                            style = MaterialTheme.typography.labelLarge,
                            color = tierSemanticColor(item.tier)
                        )
                        if (item.priceNote.isNotBlank()) {
                            Text(
                                text = item.priceNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            PrimaryTabRow(
                selectedTabIndex = selectedTab.ordinal,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(AppShapes.Card)
            ) {
                ItemDetailTab.entries.forEach { tab ->
                    Tab(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        text = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.testTag("item_tab_${tab.name.lowercase()}")
                    )
                }
            }

            when (selectedTab) {
                ItemDetailTab.OVERVIEW -> {
                    val hasOverviewContent = item.statsDetailed.isNotEmpty() ||
                        item.stats.isNotEmpty() ||
                        !item.passiveDescription.isNullOrBlank() ||
                        !item.activeDescription.isNullOrBlank() ||
                        relatedItems.isNotEmpty() ||
                        (academyEntry?.hasDetails == true && (item.statsDetailed.isEmpty() || item.passiveDescription.isNullOrBlank()))

                    if (!hasOverviewContent) {
                        EmptyState(
                            icon = AppIcons.LayerGroup,
                            titleRes = R.string.state_empty_title,
                            messageRes = R.string.state_empty_message
                        )
                    } else {
                        if (item.statsDetailed.isNotEmpty()) {
                            AppCard {
                                SectionHeader(title = "STATS")
                                item.statsDetailed.forEach { stat ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = stat.stat,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = stat.value,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        } else if (item.stats.isNotEmpty()) {
                            AppCard {
                                SectionHeader(title = "STATS")
                                item.stats.forEach { line ->
                                    Text(
                                        text = "• $line",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        if (!item.passiveDescription.isNullOrBlank()) {
                            AppCard {
                                SectionHeader(title = item.passiveName?.takeIf { it.isNotBlank() }?.uppercase() ?: "UNIQUE PASSIVE")
                                Text(
                                    text = item.passiveDescription,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        if (!item.activeDescription.isNullOrBlank()) {
                            AppCard {
                                SectionHeader(title = item.activeName?.takeIf { it.isNotBlank() }?.uppercase() ?: "ACTIVE SKILL")
                                Text(
                                    text = item.activeDescription,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // Academy equipment text fills the gaps the catalogue sidecars leave: stats when
                        // none are published, the full passive blocks when the catalogue has none.
                        val showAcademyStats = academyEntry != null && academyEntry.stats.isNotEmpty() &&
                            item.statsDetailed.isEmpty() && item.stats.isEmpty()
                        val showAcademyPassives = academyEntry != null && academyEntry.passives.isNotEmpty() &&
                            item.passiveDescription.isNullOrBlank()
                        val academyType = academyEntry?.typeName?.takeIf { it.isNotBlank() }
                        if (showAcademyStats || showAcademyPassives || academyType != null) {
                            AppCard {
                                SectionHeader(
                                    title = "EQUIPMENT DATA",
                                    subtitle = GameData.academy.catalogue.attribution.takeIf { it.isNotBlank() }
                                )
                                academyType?.let { type ->
                                    FlowRow(
                                        modifier = Modifier.padding(bottom = AppDimens.Space8),
                                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6),
                                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                                    ) {
                                        AppStatusBadge(text = type, color = MaterialTheme.colorScheme.secondary)
                                        academyEntry.buildsFromIds
                                            .ifEmpty { listOf(academyEntry.buildsFromId).filter { it > 0 } }
                                            .mapNotNull { GameData.academy.catalogue[it]?.name }
                                            .joinToString(", ")
                                            .takeIf { it.isNotBlank() }
                                            ?.let { base ->
                                                AppStatusBadge(text = "Upgrade of $base", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                    }
                                }
                                if (showAcademyStats) {
                                    academyEntry.stats.forEach { line ->
                                        Text(
                                            text = "• $line",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                if (showAcademyPassives) {
                                    Column(
                                        modifier = Modifier.padding(top = AppDimens.Space8),
                                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                                    ) {
                                        academyEntry.passives.forEach { passive ->
                                            Text(
                                                text = passive,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (relatedItems.isNotEmpty()) {
                            AppCard {
                                SectionHeader(title = "RELATED ITEMS")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                    items(relatedItems, key = { it.id }) { rel ->
                                        LinkedItemTile(item = rel, onClick = { onItemClick(rel) })
                                    }
                                }
                            }
                        }
                    }
                }

                ItemDetailTab.BUILD_PATH -> {
                    if (componentTree.isEmpty() && buildsIntoItems.isEmpty()) {
                        EmptyState(
                            icon = AppIcons.LayerGroup,
                            titleRes = R.string.state_empty_title,
                            messageRes = R.string.state_empty_message
                        )
                    } else {
                        AppCard(modifier = Modifier.testTag("item_build_path_card")) {
                            SectionHeader(
                                title = "BUILD PATH",
                                subtitle = "Components combine into this item; tap one to open it"
                            )
                            if (componentTree.isEmpty()) {
                                Text(
                                    text = "Base tier item — no component prerequisites.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                BuildTreeRows(
                                    nodes = componentTree,
                                    depth = 0,
                                    onItemClick = onItemClick
                                )
                            }
                        }

                        if (buildsIntoItems.isNotEmpty()) {
                            AppCard {
                                SectionHeader(title = "BUILDS INTO")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                    items(buildsIntoItems, key = { it.id }) { target ->
                                        LinkedItemTile(item = target, onClick = { onItemClick(target) })
                                    }
                                }
                            }
                        }
                    }
                }

                ItemDetailTab.USAGE -> {
                    if (buildUses.isEmpty()) {
                        EmptyState(
                            icon = AppIcons.Hammer,
                            titleRes = R.string.state_empty_title,
                            messageRes = R.string.state_empty_message
                        )
                    } else {
                        // What the measured builds say about this item as a whole, before the per-lane bands.
                        AppCard(modifier = Modifier.testTag("item_usage_summary")) {
                            SectionHeader(title = "MEASURED USAGE", subtitle = "Hero builds that contain this item")
                            LabelValueRow(label = "Builds", value = "${buildUses.size}")
                            buildWinRate?.let { LabelValueRow(label = "Average win rate", value = percentText(it)) }
                            LabelValueRow(label = "Lanes", value = buildsByLane.keys.joinToString(", "))
                        }
                        // Heroes that build it, banded by lane; each tile carries its build's win rate.
                        buildsByLane.forEach { (lane, uses) ->
                            val laneRates = uses.map { it.build.winRate }.filter { it > 0f }
                            val laneAverage = laneRates.takeIf { it.isNotEmpty() }?.let { rates -> rates.average() }
                            AppCard {
                                SectionHeader(
                                    title = "BUILT BY • ${lane.uppercase()}",
                                    subtitle = listOfNotNull(
                                        "${uses.size} build${if (uses.size == 1) "" else "s"}",
                                        laneAverage?.let { "${percentText(it.toFloat())} average win rate" }
                                    ).joinToString(" • ")
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                    items(uses.size, key = { "${lane}:${uses[it].hero.id}" }) { index ->
                                        val use = uses[index]
                                        HeroBuildTile(use = use, onClick = { onHeroClick(use.hero) })
                                    }
                                }
                            }
                        }
                        ProvenanceLine(text = GameData.academy.reference.attribution)
                    }
                }

                ItemDetailTab.HERO_LINKS -> {
                    val hasLinks = synergyHeroes.isNotEmpty() || matchupHeroes.isNotEmpty() ||
                        badMatchupHeroes.isNotEmpty() || goodAgainstItems.isNotEmpty() || badAgainstItems.isNotEmpty()

                    if (!hasLinks) {
                        EmptyState(
                            icon = AppIcons.UserGroup,
                            titleRes = R.string.state_empty_title,
                            messageRes = R.string.state_empty_message
                        )
                    } else {
                        AppCard {
                            SectionHeader(title = "HERO SYNERGIES")
                            if (synergyHeroes.isEmpty()) {
                                Text(
                                    text = "No hero synergy data for this item.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                    items(synergyHeroes, key = { it.id }) { hero ->
                                        LinkedHeroTile(hero = hero, onClick = { onHeroClick(hero) })
                                    }
                                }
                            }
                        }

                        AppCard {
                            SectionHeader(title = "EFFECTIVE AGAINST")
                            if (matchupHeroes.isEmpty()) {
                                Text(
                                    text = "No matchup data for this item.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                    items(matchupHeroes, key = { it.id }) { hero ->
                                        LinkedHeroTile(hero = hero, onClick = { onHeroClick(hero) })
                                    }
                                }
                            }
                        }

                        if (badMatchupHeroes.isNotEmpty()) {
                            AppCard {
                                SectionHeader(title = "BAD AGAINST HEROES")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                    items(badMatchupHeroes, key = { it.id }) { hero ->
                                        LinkedHeroTile(hero = hero, onClick = { onHeroClick(hero) })
                                    }
                                }
                            }
                        }

                        if (goodAgainstItems.isNotEmpty()) {
                            AppCard {
                                SectionHeader(title = "GOOD AGAINST ITEMS")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                    items(goodAgainstItems, key = { it.id }) { linked ->
                                        LinkedItemTile(item = linked, onClick = { onItemClick(linked) })
                                    }
                                }
                            }
                        }

                        if (badAgainstItems.isNotEmpty()) {
                            AppCard {
                                SectionHeader(title = "BAD AGAINST ITEMS")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                    items(badAgainstItems, key = { it.id }) { linked ->
                                        LinkedItemTile(item = linked, onClick = { onItemClick(linked) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One measured build's hero: portrait, name and that build's win rate (not a pairing delta). */
@Composable
private fun HeroBuildTile(use: HeroBuildUse, onClick: () -> Unit) {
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
                hero = use.hero,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                contentDescription = use.hero.name
            )
        }
        Text(
            text = use.hero.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = "WR ${percentText(use.build.winRate)}",
            style = MaterialTheme.typography.labelSmall,
            color = if (use.build.winRate >= 0.5f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            maxLines = 1
        )
    }
}

@Composable
private fun LinkedItemTile(item: Item, onClick: () -> Unit) {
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
private fun BuildTreeRows(
    nodes: List<BuildTreeNode>,
    depth: Int,
    onItemClick: (Item) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
        nodes.forEach { node ->
            val item = node.item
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
                                    contentDescription = "${node.name}, not in the item catalogue"
                                }
                            } else {
                                Modifier
                            }
                        )
                )
                if (node.quantity > 1) {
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

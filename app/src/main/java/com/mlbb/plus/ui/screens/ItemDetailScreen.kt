package com.mlbb.plus.ui.screens

import androidx.annotation.StringRes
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
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.EmptyState
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.AcademyEquipment
import com.mlbb.plus.ui.model.BuildTreeNode
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroLaneBuildSummary
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.model.ItemBuildTree
import com.mlbb.plus.ui.model.groupBuildUsesByLane
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes

private enum class ItemDetailTab(@StringRes val labelRes: Int) {
    OVERVIEW(R.string.item_tab_overview),
    BUILD_PATH(R.string.item_tab_build_path),
    USAGE(R.string.item_tab_usage),
    HERO_LINKS(R.string.item_tab_hero_links)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ItemDetailScreen(
    item: Item,
    items: List<Item>,
    itemsById: Map<Int, Item>,
    heroesById: Map<Int, Hero>,
    academy: AcademyData,
    onBack: () -> Unit = {},
    onItemClick: (Item) -> Unit = {},
    onHeroClick: (Hero) -> Unit = {}
) {
    var selectedTab by rememberSaveable(item.id) { mutableStateOf(ItemDetailTab.OVERVIEW) }

    // Live recipes walk catalogue component IDs (buildComponents); older generations fall back
    // to repeated buildPath names. Retired records and cycles stay non-navigable leaves.
    val componentTree = remember(item.id, item.buildComponents, item.buildPath, itemsById, items) {
        ItemBuildTree.of(
            item = item,
            byId = { id -> itemsById[id]?.takeIf { it.status == "active" } },
            byName = { name ->
                items.firstOrNull { it.status == "active" && it.name.equals(name, ignoreCase = true) }
            }
        )
    }
    val buildsIntoItems = remember(item.id, itemsById) {
        item.buildsInto.mapNotNull { itemsById[it] }.filter { it.status == "active" }
    }
    val goodAgainstItems = remember(item.id, itemsById) {
        item.goodAgainstItemIds.mapNotNull { itemsById[it] }.filter { it.status == "active" }
    }
    val badAgainstItems = remember(item.id, itemsById) {
        item.badAgainstItemIds.mapNotNull { itemsById[it] }.filter { it.status == "active" }
    }
    val relatedItems = remember(goodAgainstItems, badAgainstItems) {
        (goodAgainstItems + badAgainstItems).distinctBy { it.id }
    }
    val synergyHeroes = remember(item.id, heroesById) { item.goodWithHeroes.mapNotNull { heroesById[it] } }
    val matchupHeroes = remember(item.id, heroesById) { item.goodAgainstHeroes.mapNotNull { heroesById[it] } }
    val badMatchupHeroes = remember(item.id, heroesById) { item.badAgainstHeroes.mapNotNull { heroesById[it] } }
    // Academy equipment row for this item (joined by name; ids differ between the two tables) and
    // the measured hero builds that contain it. Both are absent on older generations.
    val academyEntry = remember(item.id, item.name, academy) { academy.equipmentFor(item) }
    val buildUses = remember(item.id, academy) { academy.buildsUsing(item.id) }
    val buildWinRate = remember(item.id, academy) { academy.buildWinRate(item.id) }
    // One tile per hero per lane: a hero's 3 same-lane builds group together so LazyRow keys
    // ("<lane>:<hero.id>") are unique by construction.
    val buildsByLane = remember(item.id, buildUses) { groupBuildUsesByLane(buildUses) }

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
                            item.recipeTierBadge?.let { badge ->
                                AppStatusBadge(text = badge, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                        if (item.category.isNotBlank()) {
                            Text(
                                text = item.category,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = listOfNotNull(item.recipeTierText, item.priceLabel()).joinToString(" • "),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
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
                                text = stringResource(tab.labelRes),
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
                        item.description.isNotBlank() ||
                        !item.passiveDescription.isNullOrBlank() ||
                        !item.activeDescription.isNullOrBlank() ||
                        relatedItems.isNotEmpty() ||
                        item.category.equals("Movement", ignoreCase = true) ||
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

                        if (item.description.isNotBlank()) {
                            AppCard {
                                SectionHeader(title = "OVERVIEW")
                                Text(
                                    text = item.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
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
                                    subtitle = academy.catalogue.attribution.takeIf { it.isNotBlank() }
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
                                            .mapNotNull { academy.catalogue[it]?.name }
                                            .joinToString(", ")
                                            .takeIf { it.isNotBlank() }
                                            ?.let { base ->
                                                AppStatusBadge(
                                                    text = stringResource(R.string.badge_upgrade_of, base),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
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

                        if (item.category.equals("Movement", ignoreCase = true)) {
                            BootEnchantmentsCard(academy = academy, items = items)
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
                                subtitle = if (item.buildComponents.isNotEmpty()) {
                                    "Live upgrade graph • tap a component to open it"
                                } else {
                                    "Components combine into this item; tap one to open it"
                                }
                            )
                            if (componentTree.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.item_base_tier_note),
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
                        val heroCount = remember(buildUses) { buildUses.map { it.hero.id }.distinct().size }
                        // What the measured builds say about this item as a whole, before the per-lane bands.
                        AppCard(modifier = Modifier.testTag("item_usage_summary")) {
                            SectionHeader(
                                title = "MEASURED USAGE",
                                subtitle = "Hero tiles show pick-weighted win rate across that hero's builds with this item"
                            )
                            LabelValueRow(
                                label = stringResource(R.string.label_builds),
                                value = buildUses.size.toString()
                            )
                            LabelValueRow(
                                label = stringResource(R.string.label_heroes),
                                value = heroCount.toString()
                            )
                            buildWinRate?.let {
                                LabelValueRow(
                                    label = stringResource(R.string.label_average_build_win_rate),
                                    value = percentText(it)
                                )
                            }
                            LabelValueRow(
                                label = stringResource(R.string.label_lanes),
                                value = buildsByLane.keys.joinToString(", ")
                            )
                        }
                        // Heroes that build it, banded by lane; one tile per hero per lane.
                        buildsByLane.forEach { (lane, summaries) ->
                            val laneBuilds = summaries.flatMap { it.builds }
                            val laneRates = laneBuilds.map { it.winRate }.filter { it > 0f }
                            val laneAverage = laneRates.takeIf { it.isNotEmpty() }?.average()?.toFloat()
                            AppCard {
                                SectionHeader(
                                    title = "BUILT BY • ${lane.uppercase()}",
                                    subtitle = listOfNotNull(
                                        "${summaries.size} hero${if (summaries.size == 1) "" else "es"}",
                                        "${laneBuilds.size} build${if (laneBuilds.size == 1) "" else "s"}",
                                        laneAverage?.let { "${percentText(it)} avg build WR" }
                                    ).joinToString(" • ")
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                    items(summaries, key = { "${lane}:${it.hero.id}" }) { summary ->
                                        HeroBuildTile(
                                            summary = summary,
                                            onClick = { onHeroClick(summary.hero) }
                                        )
                                    }
                                }
                            }
                        }
                        ProvenanceLine(text = academy.reference.attribution)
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
                                    text = stringResource(R.string.item_no_synergy),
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
                                    text = stringResource(R.string.item_no_matchups),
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

/** One hero on one lane: portrait, name, build count and pick-weighted win rate (not a pairing delta). */
@Composable
private fun HeroBuildTile(summary: HeroLaneBuildSummary, onClick: () -> Unit) {
    val hero = summary.hero
    val winRate = summary.weightedWinRate
    val buildCount = summary.builds.size
    val spokenRate = winRate?.let { ", weighted win rate ${percentText(it)}" }.orEmpty()
    Column(
        modifier = Modifier
            .width(76.dp)
            .heightIn(min = AppDimens.TouchTargetMin)
            .clip(AppShapes.Card)
            .semantics {
                role = Role.Button
                contentDescription = "${hero.name}, $buildCount build${if (buildCount == 1) "" else "s"}$spokenRate"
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
                text = "$buildCount builds",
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
private data class BootEnchantmentGroup(val title: String, val rows: List<AcademyEquipment>)

private val ROAM_ENCHANTMENT_IDS = listOf(1511, 1512, 1513, 1514)
private val JUNGLE_ENCHANTMENT_IDS = listOf(1411, 1412, 1413)

private fun enchantmentLabel(entry: AcademyEquipment): String =
    entry.name.removePrefix("Roaming Boots - ").removeSuffix("'s Speed Boots").trim()

/**
 * Blessings are boot enchantments in the current patch, not standalone shop items: read them
 * from the live Academy table (icon + name), preferring the published passive text and falling
 * back to the verified catalogue blessing description when upstream publishes only a stub
 * ("Passive - Favor:").
 */
@Composable
private fun BootEnchantmentsCard(academy: AcademyData, items: List<Item>) {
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
            subtitle = "Blessings upgrade boots through Roam / Jungle progression — they are not standalone shop items"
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

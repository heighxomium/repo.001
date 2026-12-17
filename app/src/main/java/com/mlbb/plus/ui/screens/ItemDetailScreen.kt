package com.mlbb.plus.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.EmptyState
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.components.appAmbientWash
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.model.ItemBuildTree
import com.mlbb.plus.ui.model.groupBuildUsesByLane
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import java.util.Locale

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
    onHeroClick: (Hero) -> Unit = {},
    onOpenDataStatus: () -> Unit = {}
) {
    var selectedTab by rememberSaveable(item.id) { mutableStateOf(ItemDetailTab.OVERVIEW) }

    // Live recipes walk catalogue component IDs (buildComponents); older generations fall back
    // to repeated buildPath names. Retired records and cycles stay non-navigable leaves.
    val componentTree = remember(item.id, item.buildComponents, item.buildPath, itemsById, items) {
        ItemBuildTree.of(
            item = item,
            byId = { id -> itemsById[id]?.takeIf { it.isActive } },
            byName = { name ->
                items.firstOrNull { it.isActive && it.name.equals(name, ignoreCase = true) }
            }
        )
    }
    val buildsIntoItems = remember(item.id, itemsById) {
        item.buildsInto.mapNotNull { itemsById[it] }.filter { it.isActive }
    }
    val goodAgainstItems = remember(item.id, itemsById) {
        item.goodAgainstItemIds.mapNotNull { itemsById[it] }.filter { it.isActive }
    }
    val badAgainstItems = remember(item.id, itemsById) {
        item.badAgainstItemIds.mapNotNull { itemsById[it] }.filter { it.isActive }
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

        // LazyColumn so the tab row pins (stickyHeader) while the header card and
        // tab content scroll under it; the tab index stays rememberSaveable.
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = AppDimens.MaxContentWidth)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AppDimens.Space16),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
        ) {
            item(key = "item_header") {
                AppCard(
                    shape = AppShapes.Spotlight,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(appAmbientWash())
                            .padding(AppDimens.Space20),
                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
                        ) {
                            Surface(
                                modifier = Modifier.size(72.dp),
                                shape = AppShapes.Card,
                                border = appHairlineBorder()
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
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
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
                        SummaryStatsRow(
                            stats = itemSummaryStats(item, buildWinRate, buildUses.size),
                            testTag = "item_summary_stats"
                        )
                    }
                }
            }
            // Pinned while scrolling: the solid backdrop keeps scrolling content
            // from showing through the tab row's rounded corners underneath it.
            stickyHeader {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(vertical = AppDimens.Space4)
                ) {
                    Surface(
                        shape = AppShapes.CardLarge,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = appHairlineBorder()
                    ) {
                        PrimaryTabRow(
                            selectedTabIndex = selectedTab.ordinal,
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.primary,
                            divider = {}
                        ) {
                            ItemDetailTab.entries.forEach { tab ->
                                Tab(
                                    selected = selectedTab == tab,
                                    onClick = { selectedTab = tab },
                                    text = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("item_tab_${tab.name.lowercase(Locale.ROOT)}")
                                )
                            }
                        }
                    }
                }
            }
            item(key = "item_content") {
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)) {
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
                                ItemTldrCard(
                                    item = item,
                                    buildWinRate = buildWinRate,
                                    buildCount = buildUses.size
                                )

                                if (item.statsDetailed.isNotEmpty()) {
                                    AppCard {
                                        SectionHeader(title = stringResource(R.string.item_section_stats))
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
                                        SectionHeader(title = stringResource(R.string.item_section_stats))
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
                                        SectionHeader(title = stringResource(R.string.item_section_overview))
                                        Text(
                                            text = item.description,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                if (!item.passiveDescription.isNullOrBlank()) {
                                    AppCard {
                                        SectionHeader(title = item.passiveName?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT) ?: stringResource(R.string.item_section_unique_passive))
                                        Text(
                                            text = item.passiveDescription,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                if (!item.activeDescription.isNullOrBlank()) {
                                    AppCard {
                                        SectionHeader(title = item.activeName?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT) ?: stringResource(R.string.item_section_active_skill))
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
                                        SectionHeader(title = stringResource(R.string.item_section_equipment_data))
                                        // The Academy table's provider credit moved to Settings →
                                        // Data status & troubleshooting; this opens it.
                                        if (academy.catalogue.attribution.isNotBlank()) {
                                            ApiSourceLink(
                                                onOpenDataStatus = onOpenDataStatus,
                                                modifier = Modifier.testTag("item_equipment_api_source")
                                            )
                                        }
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
                                        SectionHeader(title = stringResource(R.string.item_section_related))
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                            items(relatedItems, key = { it.id }, contentType = { "item_tile" }) { rel ->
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
                                        title = stringResource(R.string.item_section_build_path),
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
                                        SectionHeader(title = stringResource(R.string.item_section_builds_into))
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                            items(buildsIntoItems, key = { it.id }, contentType = { "item_tile" }) { target ->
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
                                        title = stringResource(R.string.item_section_measured_usage),
                                        subtitle = stringResource(R.string.item_usage_subtitle)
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
                                            title = stringResource(R.string.item_section_built_by, lane.uppercase(Locale.ROOT)),
                                            subtitle = listOfNotNull(
                                                "${summaries.size} hero${if (summaries.size == 1) "" else "es"}",
                                                "${laneBuilds.size} build${if (laneBuilds.size == 1) "" else "s"}",
                                                laneAverage?.let { "${percentText(it)} avg build WR" }
                                            ).joinToString(" • ")
                                        )
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                            items(summaries, key = { "${lane}:${it.hero.id}" }, contentType = { "hero_build_tile" }) { summary ->
                                                HeroBuildTile(
                                                    summary = summary,
                                                    onClick = { onHeroClick(summary.hero) }
                                                )
                                            }
                                        }
                                    }
                                }
                                if (academy.reference.attribution.isNotBlank()) {
                                    ApiSourceLink(
                                        onOpenDataStatus = onOpenDataStatus,
                                        modifier = Modifier.testTag("item_usage_api_source")
                                    )
                                }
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
                                    SectionHeader(title = stringResource(R.string.item_section_hero_synergies))
                                    if (synergyHeroes.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.item_no_synergy),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                            items(synergyHeroes, key = { it.id }, contentType = { "hero_tile" }) { hero ->
                                                LinkedHeroTile(hero = hero, onClick = { onHeroClick(hero) })
                                            }
                                        }
                                    }
                                }

                                AppCard {
                                    SectionHeader(title = stringResource(R.string.item_section_effective_against))
                                    if (matchupHeroes.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.item_no_matchups),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                            items(matchupHeroes, key = { it.id }, contentType = { "hero_tile" }) { hero ->
                                                LinkedHeroTile(hero = hero, onClick = { onHeroClick(hero) })
                                            }
                                        }
                                    }
                                }

                                if (badMatchupHeroes.isNotEmpty()) {
                                    AppCard {
                                        SectionHeader(title = stringResource(R.string.item_section_bad_against_heroes))
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                            items(badMatchupHeroes, key = { it.id }, contentType = { "hero_tile" }) { hero ->
                                                LinkedHeroTile(hero = hero, onClick = { onHeroClick(hero) })
                                            }
                                        }
                                    }
                                }

                                if (goodAgainstItems.isNotEmpty()) {
                                    AppCard {
                                        SectionHeader(title = stringResource(R.string.item_section_good_against_items))
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                            items(goodAgainstItems, key = { it.id }, contentType = { "item_tile" }) { linked ->
                                                LinkedItemTile(item = linked, onClick = { onItemClick(linked) })
                                            }
                                        }
                                    }
                                }

                                if (badAgainstItems.isNotEmpty()) {
                                    AppCard {
                                        SectionHeader(title = stringResource(R.string.item_section_bad_against_items))
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                            items(badAgainstItems, key = { it.id }, contentType = { "item_tile" }) { linked ->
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
    }
}

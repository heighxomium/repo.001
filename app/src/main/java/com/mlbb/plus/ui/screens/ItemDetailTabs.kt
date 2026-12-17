package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.EmptyState
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.BuildTreeNode
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroBuildUse
import com.mlbb.plus.ui.model.HeroLaneBuildSummary
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import java.util.Locale

@Composable
internal fun ItemBuildPathTab(
    item: Item,
    componentTree: List<BuildTreeNode>,
    buildsIntoItems: List<Item>,
    onItemClick: (Item) -> Unit
) {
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

@Composable
internal fun ItemUsageTab(
    academy: AcademyData,
    buildUses: List<HeroBuildUse>,
    buildWinRate: Float?,
    buildsByLane: Map<String, List<HeroLaneBuildSummary>>,
    onHeroClick: (Hero) -> Unit,
    onOpenDataStatus: () -> Unit
) {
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

@Composable
internal fun ItemHeroLinksTab(
    synergyHeroes: List<Hero>,
    matchupHeroes: List<Hero>,
    badMatchupHeroes: List<Hero>,
    goodAgainstItems: List<Item>,
    badAgainstItems: List<Item>,
    onHeroClick: (Hero) -> Unit,
    onItemClick: (Item) -> Unit
) {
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

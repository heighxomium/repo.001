package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import java.util.Locale
import com.mlbb.plus.ui.model.BuildItem

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HeroBuildsTab(
    hero: Hero,
    academy: AcademyData,
    items: List<Item>,
    itemsById: Map<Int, Item>,
    coreBuild: List<BuildItem>,
    onItemClick: (Item) -> Unit,
    onOpenDataStatus: () -> Unit
) {
    val reference = academy.reference

    if (hero.academyBuilds.isNotEmpty()) {
        // Measured builds per lane (Academy builds endpoint), most-picked first.
        val byLane = remember(hero.id, hero.academyBuilds) { hero.academyBuilds.groupBy { it.lane } }
        // Only each lane's most-picked build is expanded; the rest stay one-line rows
        // until tapped, so a three-lane hero does not stack a dozen full cards.
        val expandedBuilds = rememberSaveable(hero.id, stateSaver = ExpandedBuildKeysSaver) {
            mutableStateOf(emptySet<String>())
        }
        byLane.forEach { (lane, builds) ->
            SectionHeader(
                title = stringResource(R.string.hero_section_popular_builds, lane.uppercase(Locale.ROOT)),
                subtitle = pluralStringResource(
                    R.plurals.hero_builds_subtitle,
                    builds.size,
                    builds.size
                )
            )
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                builds.forEachIndexed { index, build ->
                    val buildKey = "$lane:${build.itemIds.joinToString("-")}"
                    if (index == 0 || buildKey in expandedBuilds.value) {
                        AcademyBuildCard(
                            academy = academy,
                            build = build,
                            rank = index + 1,
                            onItemClick = onItemClick
                        )
                    } else {
                        CompactBuildRow(
                            academy = academy,
                            build = build,
                            rank = index + 1,
                            onExpand = { expandedBuilds.value = expandedBuilds.value + buildKey }
                        )
                    }
                }
            }
        }
        if (reference.attribution.isNotBlank()) {
            ApiSourceLink(
                onOpenDataStatus = onOpenDataStatus,
                modifier = Modifier.testTag("hero_builds_api_source")
            )
        }
    }

    if (hero.durationWinRate.isNotEmpty()) {
        AppCard {
            SectionHeader(
                title = stringResource(R.string.hero_section_win_rate_by_length),
                subtitle = listOfNotNull(
                    hero.durationLane.takeIf { it.isNotBlank() },
                    hero.durationTotalWinRate?.let { "overall ${percentText(it)}" }
                ).joinToString(" • ").takeIf { it.isNotBlank() }
            )
            DurationWinRateChart(points = hero.durationWinRate, overallWinRate = hero.durationTotalWinRate)
        }
    }

    if (hero.recommendedSpells.isNotEmpty()) {
        AppCard {
            // Each recommendation is joined to the Academy spell table by name for its
            // published description; the name badge alone is shown when the table lacks it.
            val spells = hero.recommendedSpells.map { it to reference.spell(it) }
            SectionHeader(title = stringResource(R.string.hero_section_recommended_spells))
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space10)) {
                spells.forEach { (name, spell) ->
                    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                        ) {
                            spell?.let { joined ->
                                joined.iconPath?.let { iconPath ->
                                    AssetIcon(
                                        path = iconPath,
                                        initial = name.firstOrNull()?.uppercase(Locale.ROOT) ?: "?",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(AppDimens.IconSize),
                                        contentDescription = name,
                                        stateKey = joined.id
                                    )
                                }
                            }
                            AppStatusBadge(text = name, color = MaterialTheme.colorScheme.secondary)
                            spell?.shortDescription?.takeIf { it.isNotBlank() }?.let { short ->
                                Text(
                                    text = short,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        spell?.description?.takeIf { it.isNotBlank() }?.let { description ->
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    // Recommended emblem and talents (heroes/skills.json names) joined to the Academy
    // talent table for their descriptions, plus the emblem's attributes by role.
    val emblem = hero.recommendedEmblem
    val emblemRole = reference.role(emblem.emblem) ?: reference.role(hero.role)
    val talents = emblem.talents.mapNotNull { name -> reference.talent(name) }
    if (emblem.emblem.isNotBlank() || emblemRole != null || talents.isNotEmpty()) {
        AppCard {
            SectionHeader(
                title = stringResource(R.string.hero_section_emblem_talents),
                subtitle = listOfNotNull(
                    emblem.emblem.takeIf { it.isNotBlank() },
                    emblemRole?.name?.takeIf { it != emblem.emblem }
                ).distinct().joinToString(" • ").takeIf { it.isNotBlank() }
            )
            emblemRole?.attributes?.takeIf { it.isNotEmpty() }?.let { attributes ->
                FlowRow(
                    modifier = Modifier.padding(top = AppDimens.Space8),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                ) {
                    attributes.forEach { attribute ->
                        AppStatusBadge(text = attribute, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (talents.isNotEmpty()) {
                Column(
                    modifier = Modifier.padding(top = AppDimens.Space12),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space10)
                ) {
                    talents.forEach { talent ->
                        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                            ) {
                                talent.iconPath?.let { iconPath ->
                                    AssetIcon(
                                        path = iconPath,
                                        initial = talent.name.firstOrNull()?.uppercase(Locale.ROOT) ?: "?",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(AppDimens.IconSize),
                                        contentDescription = talent.name,
                                        stateKey = talent.id
                                    )
                                }
                                Text(
                                    text = talent.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                // Talent tier from the emblems endpoint; hidden when unpublished (0).
                                if (talent.tier > 0) {
                                    AppStatusBadge(
                                        text = stringResource(R.string.badge_talent_tier, talent.tier),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = talent.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else if (emblem.talents.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(top = AppDimens.Space8),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                ) {
                    emblem.talents.forEach { talent ->
                        AppStatusBadge(text = talent, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
            if (reference.attribution.isNotBlank()) {
                ApiSourceLink(
                    onOpenDataStatus = onOpenDataStatus,
                    modifier = Modifier
                        .padding(top = AppDimens.Space8)
                        .testTag("hero_emblem_api_source")
                )
            }
        }
    }

    if (coreBuild.isNotEmpty()) {
        SectionHeader(title = stringResource(R.string.hero_section_core_build))
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
            coreBuild.forEach { build ->
                val item = itemsById[build.itemId]
                    ?: items.firstOrNull { it.name.equals(build.name.trim(), ignoreCase = true) }
                if (item != null) {
                    AppCard(
                        onClick = { onItemClick(item) },
                        contentPadding = PaddingValues(AppDimens.Space12),
                        modifier = Modifier.testTag("hero_core_item_${item.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
                        ) {
                            Surface(
                                modifier = Modifier.size(44.dp),
                                shape = AppShapes.Chip,
                                border = appHairlineBorder()
                            ) {
                                AssetImage(
                                    item = item,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                    contentDescription = item.name
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (item.priceType == "granted") "Granted upgrade" else "${item.price} Gold",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            AppIcon(
                                icon = AppIcons.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    // The Academy tables' own version and date used to print here beside the
    // provider credit; both now live in Settings → Data status & troubleshooting,
    // and this link is the pointer to them. The generation still has to carry
    // Academy data for the link to appear at all.
    val academyMeta = listOfNotNull(
        reference.gameVersion.takeIf { it.isNotBlank() }?.let { "Academy game version $it" },
        reference.updated.takeIf { it.isNotBlank() }?.let { "updated $it" }
    ).joinToString(" • ")
    if (academyMeta.isNotBlank() || reference.attribution.isNotBlank()) {
        ApiSourceLink(
            onOpenDataStatus = onOpenDataStatus,
            modifier = Modifier.testTag("hero_academy_api_source")
        )
    }
}

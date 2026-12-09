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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.graphicsLayer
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
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.EmptyState
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.components.TierBadge
import com.mlbb.plus.ui.components.tierSemanticColor
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons

private enum class HeroDetailTab(@StringRes val labelRes: Int) {
    OVERVIEW(R.string.hero_tab_overview),
    STATS(R.string.hero_tab_stats),
    BUILDS(R.string.hero_tab_builds),
    MATCHUPS(R.string.hero_tab_matchups)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HeroDetailScreen(
    hero: Hero,
    liveHeroes: List<Hero>,
    academy: AcademyData,
    items: List<Item>,
    itemsById: Map<Int, Item>,
    heroesById: Map<Int, Hero>,
    onBack: () -> Unit = {},
    onHeroClick: (Hero) -> Unit = {},
    onItemClick: (Item) -> Unit = {}
) {
    var selectedTab by rememberSaveable(hero.id) { mutableStateOf(HeroDetailTab.OVERVIEW) }

    val coreBuild = remember(hero.id, hero.coreItems) {
        hero.coreItems.filter { it.itemId != 0 }
    }
    // Composite and win-rate ranks are positions within the tracked roster, so labels need its size.
    val trackedCount = remember(liveHeroes) { liveHeroes.count { it.hasTrackedData } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = hero.name,
            subtitle = hero.title.ifBlank { hero.displayRole },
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
            // Hero Header Card
            AppCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
                ) {
                    Surface(
                        modifier = Modifier.size(76.dp),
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
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                        ) {
                            Text(
                                text = hero.name,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            TierBadge(hero.tier)
                        }
                        if (hero.title.isNotBlank()) {
                            Text(
                                text = hero.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            // Every lane the hero is published for (Academy lane endpoint when present).
                            text = "${hero.displayRole} • ${hero.academyLanes.ifEmpty { listOf(hero.lane) }.distinct().joinToString("/")}" +
                                " • ${"%.1f".format(hero.winRate * 100)}% WR",
                            style = MaterialTheme.typography.labelLarge,
                            color = tierSemanticColor(hero.tier)
                        )
                        if (hero.tierUpdated.isNotBlank()) {
                            Text(
                                text = stringResource(R.string.hero_meta_snapshot, hero.tierUpdated),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (hero.hasLiveStats) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                    ) {
                        AppStatusBadge(
                            text = stringResource(R.string.hero_stat_win, "%.1f".format(hero.winRate * 100)),
                            color = MaterialTheme.colorScheme.primary
                        )
                        AppStatusBadge(
                            text = stringResource(R.string.hero_stat_pick, "%.1f".format(hero.pickRate * 100)),
                            color = MaterialTheme.colorScheme.secondary
                        )
                        AppStatusBadge(
                            text = stringResource(R.string.hero_stat_ban, "%.1f".format(hero.banRate * 100)),
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        // Rank within the measured roster and the producer's low-sample flag.
                        if (hero.hasTrackedData && hero.compositeRank > 0) {
                            AppStatusBadge(
                                text = stringResource(R.string.badge_meta_rank, hero.compositeRank),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (hero.lowSample) {
                            AppStatusBadge(
                                text = stringResource(R.string.badge_low_sample),
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }
            }

            // Material 3 Primary Tabs
            PrimaryTabRow(
                selectedTabIndex = selectedTab.ordinal,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(AppShapes.Card)
            ) {
                HeroDetailTab.entries.forEach { tab ->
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
                        modifier = Modifier.testTag("hero_tab_${tab.name.lowercase()}")
                    )
                }
            }

            when (selectedTab) {
                HeroDetailTab.OVERVIEW -> {
                    SkillsCard(hero = hero)

                    val loreText = hero.loreFirstParagraph.ifBlank { hero.lore }
                    if (loreText.isNotBlank()) {
                        // Collapsed by default like the Skills card and the Settings security
                        // card: the Overview stays scannable, the text and attribution are
                        // one tap away, and the choice survives a saveable-state restore.
                        var loreExpanded by rememberSaveable { mutableStateOf(false) }
                        AppCard(modifier = Modifier.testTag("hero_lore_card")) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = AppDimens.TouchTargetMin)
                                    .clip(AppShapes.Card)
                                    .semantics { role = Role.Button }
                                    .clickable { loreExpanded = !loreExpanded }
                                    .testTag("hero_lore_toggle"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                            ) {
                                SectionHeader(
                                    title = "HERO LORE",
                                    modifier = Modifier.weight(1f)
                                )
                                AppIcon(
                                    icon = AppIcons.ChevronDown,
                                    contentDescription = if (loreExpanded) {
                                        "Collapse hero lore"
                                    } else {
                                        "Expand hero lore"
                                    },
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.graphicsLayer {
                                        rotationZ = if (loreExpanded) 180f else 0f
                                    }
                                )
                            }
                            if (loreExpanded) {
                                Column(
                                    modifier = Modifier.testTag("hero_lore_body"),
                                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                                ) {
                                    Text(
                                        text = loreText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.source_fandom),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (hero.specialty.isNotEmpty()) {
                        AppCard {
                            SectionHeader(title = "SPECIALTY")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                                verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                            ) {
                                hero.specialty.forEach { tag ->
                                    AppStatusBadge(text = tag, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }

                    if (hero.combos.isNotEmpty()) {
                        AppCard {
                            SectionHeader(title = "COMBOS")
                            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
                                hero.combos.forEach { combo ->
                                    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                                        Text(
                                            text = combo.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = combo.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Text(
                                text = stringResource(R.string.source_rone),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                }

                HeroDetailTab.STATS -> {
                    if (!hero.hasLiveStats && hero.trendDays.isEmpty()) {
                        EmptyState(
                            icon = AppIcons.HeartPulse,
                            titleRes = R.string.state_empty_title,
                            messageRes = R.string.state_empty_message
                        )
                    } else {
                        AppCard(modifier = Modifier.testTag("hero_meta_standing")) {
                            SectionHeader(
                                title = "META STANDING",
                                subtitle = listOfNotNull(
                                    hero.tierSource.takeIf { it.isNotBlank() },
                                    hero.tierUpdated.takeIf { it.isNotBlank() }
                                ).joinToString(" • ").takeIf { it.isNotBlank() }
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)) {
                                MeterRow(
                                    label = stringResource(R.string.rate_label_win),
                                    fraction = hero.winRate,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                MeterRow(
                                    label = stringResource(R.string.rate_label_pick),
                                    fraction = hero.pickRate,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                MeterRow(
                                    label = stringResource(R.string.rate_label_ban),
                                    fraction = hero.banRate,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            // Positions and scores from the generated rankings block; absent on untracked heroes.
                            if (hero.hasTrackedData) {
                                Column(
                                    modifier = Modifier.padding(top = AppDimens.Space12),
                                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                                ) {
                                    if (hero.compositeRank > 0) LabelValueRow(
                                        label = stringResource(R.string.label_composite_rank),
                                        value = stringResource(R.string.value_rank_of, hero.compositeRank, trackedCount)
                                    )
                                    if (hero.winRateRank > 0) LabelValueRow(
                                        label = stringResource(R.string.label_win_rate_rank),
                                        value = stringResource(R.string.value_rank_of, hero.winRateRank, trackedCount)
                                    )
                                    if (hero.metaScore > 0f) LabelValueRow(
                                        label = stringResource(R.string.label_meta_score),
                                        value = "%.1f".format(hero.metaScore)
                                    )
                                    if (hero.adjustedScore > 0f) LabelValueRow(
                                        label = stringResource(R.string.label_adjusted_score),
                                        value = "%.1f".format(hero.adjustedScore)
                                    )
                                    if (hero.lowSample) {
                                        AppStatusBadge(
                                        text = stringResource(R.string.badge_low_sample),
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                    }
                                }
                            }
                            // Untracked heroes already carry their tier provenance in the subtitle.
                            if (hero.hasTrackedData) {
                                ProvenanceLine(text = stringResource(R.string.provenance_measured_rates))
                            }
                        }

                        if (hero.trendDays.isNotEmpty()) {
                            AppCard {
                                SectionHeader(title = "7-DAY TREND", subtitle = "Win, pick and ban rate per day")
                                TrendChart(days = hero.trendDays)
                                ProvenanceLine(text = stringResource(R.string.provenance_statistics))
                            }
                        }
                    }
                }

                HeroDetailTab.BUILDS -> {
                    val reference = academy.reference

                    if (hero.academyBuilds.isNotEmpty()) {
                        // Measured builds per lane (Academy builds endpoint), most-picked first.
                        val byLane = remember(hero.id, hero.academyBuilds) { hero.academyBuilds.groupBy { it.lane } }
                        // Only each lane's most-picked build is expanded; the rest stay one-line rows
                        // until tapped, so a three-lane hero does not stack a dozen full cards.
                        val expandedBuilds = remember(hero.id) { mutableStateOf(setOf<String>()) }
                        byLane.forEach { (lane, builds) ->
                            SectionHeader(
                                title = "POPULAR BUILDS • $lane".uppercase(),
                                subtitle = "${builds.size} measured build${if (builds.size == 1) "" else "s"} • most picked first"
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
                            Text(
                                text = reference.attribution,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (hero.durationWinRate.isNotEmpty()) {
                        AppCard {
                            SectionHeader(
                                title = "WIN RATE BY MATCH LENGTH",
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
                            SectionHeader(title = "RECOMMENDED SPELLS")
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
                                                        initial = name.firstOrNull()?.uppercase() ?: "?",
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
                    val emblemRole = reference.role(hero.role) ?: reference.role(emblem.emblem)
                    val talents = emblem.talents.mapNotNull { name -> reference.talent(name) }
                    if (emblem.emblem.isNotBlank() || emblemRole != null || talents.isNotEmpty()) {
                        AppCard {
                            SectionHeader(
                                title = "EMBLEM & TALENTS",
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
                                                        initial = talent.name.firstOrNull()?.uppercase() ?: "?",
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
                                Text(
                                    text = reference.attribution,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = AppDimens.Space8)
                                )
                            }
                        }
                    }

                    if (coreBuild.isNotEmpty()) {
                        SectionHeader(title = "CORE BUILD")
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
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // The Academy tables' own version and date travel with everything built from them.
                    val academyMeta = listOfNotNull(
                        reference.gameVersion.takeIf { it.isNotBlank() }?.let { "Academy game version $it" },
                        reference.updated.takeIf { it.isNotBlank() }?.let { "updated $it" }
                    ).joinToString(" • ")
                    if (academyMeta.isNotBlank() || reference.attribution.isNotBlank()) {
                        ProvenanceLine(text = listOfNotNull(academyMeta.takeIf { it.isNotBlank() }, reference.attribution.takeIf { it.isNotBlank() }).joinToString(" • "))
                    }
                }

                HeroDetailTab.MATCHUPS -> {
                    MatchupsBody(hero = hero, heroesById = heroesById, onHeroClick = onHeroClick)
                }
            }
        }
    }
}

/**
 * The Matchups tab: the three relation groups of the official hero API — assist
 * ("works well with"), strong ("counters") and weak ("countered by") — on one screen
 * so the whole matchup story is readable without switching tabs. One provenance line
 * covers every group, groups without data are hidden rather than padded, and a hero
 * with no measured pairings gets the shared empty state.
 */
@Composable
private fun MatchupsBody(hero: Hero, heroesById: Map<Int, Hero>, onHeroClick: (Hero) -> Unit) {
    val goodWith = remember(hero.id, heroesById) {
        hero.goodWith.ifEmpty { hero.bestPartners }.mapNotNull { heroesById[it] }
    }
    val strong = remember(hero.id, heroesById) { hero.goodAgainst.mapNotNull { heroesById[it] } }
    val weak = remember(hero.id, heroesById) { hero.badAgainst.mapNotNull { heroesById[it] } }

    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)) {
        // One source line for all three groups: provider, rank scope, window, updated date.
        if (hero.matchupDataSource.isNotBlank()) {
            AppCard {
                Text(
                    text = listOfNotNull(
                        hero.matchupDataSource.takeIf { it.isNotBlank() },
                        hero.matchupDataRank.takeIf { it.isNotBlank() },
                        hero.matchupDataWindow.takeIf { it.isNotBlank() },
                        hero.matchupDataUpdated.takeIf { it.isNotBlank() }?.let { "updated $it" }
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (goodWith.isEmpty() && strong.isEmpty() && weak.isEmpty()) {
            EmptyState(
                icon = AppIcons.UserGroup,
                titleRes = R.string.matchups_empty_title,
                messageRes = R.string.matchups_empty_message
            )
        } else {
            if (goodWith.isNotEmpty()) {
                MatchupSection(
                    testTag = "hero_matchups_good_with",
                    title = stringResource(R.string.matchups_good_with),
                    targets = goodWith,
                    hero = hero,
                    onHeroClick = onHeroClick
                )
            }
            if (strong.isNotEmpty()) {
                MatchupSection(
                    testTag = "hero_matchups_counters",
                    title = stringResource(R.string.matchups_counters),
                    reason = hero.countersReason.takeIf { it.isNotBlank() },
                    targets = strong,
                    hero = hero,
                    onHeroClick = onHeroClick
                )
            }
            if (weak.isNotEmpty()) {
                MatchupSection(
                    testTag = "hero_matchups_countered_by",
                    title = stringResource(R.string.matchups_countered_by),
                    targets = weak,
                    hero = hero,
                    onHeroClick = onHeroClick
                )
            }
        }
    }
}

/** One relation group of the Matchups tab: label, the published reason when the dataset has one, and the target tiles. */
@Composable
private fun MatchupSection(
    testTag: String,
    title: String,
    targets: List<Hero>,
    hero: Hero,
    onHeroClick: (Hero) -> Unit,
    reason: String? = null
) {
    AppCard(modifier = Modifier.testTag(testTag)) {
        SectionHeader(title = title)
        if (reason != null) {
            Text(
                text = reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
            items(targets, key = { it.id }) { target ->
                LinkedHeroTile(
                    hero = target,
                    onClick = { onHeroClick(target) },
                    delta = hero.winRateDeltaFor(target.id)
                )
            }
        }
    }
}

/**
 * The hero's kit: one block per skill with its type, plus the cooldown/cost text, tags and the
 * level-up priority when the Rone detail pass has enriched the record. Catalogue skill text alone
 * still renders, so the card is useful on generations built before that producer ran.
 *
 * Collapsed by default with a saved toggle (same interaction as the Settings security card),
 * so a first visit to Overview is a header, not a wall of skill text; the priority subtitle
 * stays visible while collapsed because it is the card's summary line.
 */
@Composable
private fun SkillsCard(hero: Hero) {
    if (hero.skills.isEmpty()) return
    val enriched = hero.skills.any { it.cdCost.isNotBlank() || it.tags.isNotEmpty() } || hero.skillPriorityLabels.isNotEmpty()
    var expanded by rememberSaveable { mutableStateOf(false) }
    AppCard(modifier = Modifier.testTag("hero_skills_card")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AppDimens.TouchTargetMin)
                .clip(AppShapes.Card)
                .semantics { role = Role.Button }
                .clickable { expanded = !expanded }
                .testTag("hero_skills_toggle"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            SectionHeader(
                title = "SKILLS",
                subtitle = hero.skillPriorityLabels.takeIf { it.isNotEmpty() }?.joinToString(" › ")?.let { "Priority $it" },
                modifier = Modifier.weight(1f)
            )
            AppIcon(
                icon = AppIcons.ChevronDown,
                contentDescription = if (expanded) "Collapse skills" else "Expand skills",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }
            )
        }
        if (expanded) {
            SkillsBody(hero = hero, enriched = enriched)
        }
    }
}

/** Expanded content of the skills card: the per-skill blocks plus the enrichment provenance. */
@Composable
private fun SkillsBody(hero: Hero, enriched: Boolean) {
    Column(
        modifier = Modifier.testTag("hero_skills_body"),
        verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
    ) {
        hero.skills.forEach { skill ->
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                ) {
                    skill.iconPath?.let { iconPath ->
                        AssetIcon(
                            path = iconPath,
                            initial = skill.name.firstOrNull()?.uppercase() ?: "?",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(AppDimens.IconSize),
                            contentDescription = skill.name,
                            stateKey = skill.skillId
                        )
                    }
                    AppStatusBadge(
                        text = skill.type,
                        color = if (skill.type.equals("Ultimate", ignoreCase = true)) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = skill.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                // Upstream separates cooldown and cost with runs of spaces; render them as one chip pair.
                val cost = skill.cdCost.replace(Regex("\\s{2,}"), " • ").trim()
                if (cost.isNotBlank() || skill.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6),
                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                    ) {
                        if (cost.isNotBlank()) {
                            AppStatusBadge(text = cost, color = MaterialTheme.colorScheme.tertiary)
                        }
                        skill.tags.forEach { tag -> AppStatusBadge(text = tag, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                if (skill.description.isNotBlank()) {
                    Text(
                        text = skill.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
    if (enriched) {
        ProvenanceLine(text = stringResource(R.string.provenance_skill_text))
    }
}

@Composable
internal fun LinkedHeroTile(hero: Hero, onClick: () -> Unit, delta: Float? = null) {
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
        // Measured win-rate delta for this pairing, when the loaded dataset publishes one.
        // Absent on generations built before the Rone enrichment ran, so the tile is unchanged.
        if (delta != null) {
            Text(
                text = "${if (delta >= 0f) "+" else ""}${"%.1f".format(delta * 100)}%",
                style = MaterialTheme.typography.labelSmall,
                color = if (delta >= 0f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                maxLines = 1
            )
        }
    }
}

package com.mlbb.plus.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import java.util.Locale

private enum class HeroDetailTab(@StringRes val labelRes: Int) {
    OVERVIEW(R.string.hero_tab_overview),
    STATS(R.string.hero_tab_stats),
    BUILDS(R.string.hero_tab_builds),
    MATCHUPS(R.string.hero_tab_matchups)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
private val ExpandedBuildKeysSaver = listSaver<Set<String>, String>(
    save = { it.toList() },
    restore = { it.toSet() }
)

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
    onItemClick: (Item) -> Unit = {},
    onOpenDataStatus: () -> Unit = {}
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

        // LazyColumn so the tab row pins (stickyHeader) while the header card and
        // tab content scroll under it; the tab index stays rememberSaveable.
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = AppDimens.MaxContentWidth)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .testTag("hero_detail_list"),
            contentPadding = PaddingValues(AppDimens.Space16),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
        ) {
            item(key = "hero_header") {
                // Hero Header Card — spotlight treatment matching Home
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
                                modifier = Modifier.size(76.dp),
                                shape = AppShapes.Card,
                                border = appHairlineBorder()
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
                                    HeroTierBadge(tier = hero.tierValue)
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
                                    text = "${hero.displayRole} • ${hero.academyLanes.ifEmpty { listOf(hero.lane) }.distinct().joinToString("/")}" +
                                        (if (hero.hasLiveStats) "" else " • ${percentText(hero.winRate)} WR"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    color = heroTierColor(hero.tierValue)
                                )
                                if (hero.tierUpdated.isNotBlank()) {
                                    Text(
                                        text = stringResource(R.string.hero_meta_snapshot, hero.tierUpdated),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (hero.hasLiveStats) {
                            SummaryStatsRow(
                                stats = listOf(
                                    stringResource(R.string.hero_stat_win_label) to percentText(hero.winRate),
                                    stringResource(R.string.hero_stat_pick_label) to percentText(hero.pickRate),
                                    stringResource(R.string.hero_stat_ban_label) to percentText(hero.banRate)
                                ),
                                testTag = "hero_summary_stats"
                            )
                            if ((hero.hasTrackedData && hero.compositeRank > 0) || hero.lowSample) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                                ) {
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
                            HeroDetailTab.entries.forEach { tab ->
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
                                    modifier = Modifier.testTag("hero_tab_${tab.name.lowercase(Locale.ROOT)}")
                                )
                            }
                        }
                    }
                }
            }
            item(key = "hero_content") {
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)) {
                    when (selectedTab) {
                        HeroDetailTab.OVERVIEW -> {
                            HeroTldrCard(hero = hero)

                            SkillsCard(hero = hero, onOpenDataStatus = onOpenDataStatus)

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
                                            title = stringResource(R.string.hero_section_lore),
                                            modifier = Modifier.weight(1f)
                                        )
                                        AppIcon(
                                            icon = AppIcons.ChevronDown,
                                            contentDescription = if (loreExpanded) {
                                                "Collapse hero lore"
                                            } else {
                                                "Expand hero lore"
                                            },
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                    SectionHeader(title = stringResource(R.string.hero_section_specialty))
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
                                    SectionHeader(title = stringResource(R.string.hero_section_combos))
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
                                    ApiSourceLink(
                                        onOpenDataStatus = onOpenDataStatus,
                                        modifier = Modifier.testTag("hero_combos_api_source")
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
                                    SectionHeader(title = stringResource(R.string.hero_section_meta_standing))
                                    // The meters below are provider data, so the card carries the pointer
                                    // to the credit. It used to print the provider, the rank scope, the
                                    // trailing window and the snapshot date here; those now live in
                                    // Settings → Data status & troubleshooting (support/docs/main/links.md §4).
                                    ApiSourceLink(
                                        onOpenDataStatus = onOpenDataStatus,
                                        modifier = Modifier.testTag("hero_meta_api_source")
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
                                                value = decimalOne(hero.metaScore)
                                            )
                                            if (hero.adjustedScore > 0f) LabelValueRow(
                                                label = stringResource(R.string.label_adjusted_score),
                                                value = decimalOne(hero.adjustedScore)
                                            )
                                            if (hero.lowSample) {
                                                AppStatusBadge(
                                                text = stringResource(R.string.badge_low_sample),
                                                color = MaterialTheme.colorScheme.tertiary
                                            )
                                            }
                                        }
                                    }
                                    // The measured rates are provider data; an untracked hero has none,
                                    // so there is nothing to point at a credit for.
                                    if (hero.hasTrackedData) {
                                        ApiSourceLink(
                                            onOpenDataStatus = onOpenDataStatus,
                                            modifier = Modifier.testTag("hero_rates_api_source")
                                        )
                                    }
                                }

                                if (hero.trendDays.isNotEmpty()) {
                                    AppCard {
                                        SectionHeader(
                                            title = stringResource(R.string.hero_trend_title),
                                            subtitle = stringResource(R.string.hero_trend_subtitle)
                                        )
                                        TrendChart(days = hero.trendDays)
                                        ApiSourceLink(
                                            onOpenDataStatus = onOpenDataStatus,
                                            modifier = Modifier.testTag("hero_trend_api_source")
                                        )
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

                        HeroDetailTab.MATCHUPS -> {
                            MatchupsBody(
                                hero = hero,
                                heroesById = heroesById,
                                onHeroClick = onHeroClick,
                                onOpenDataStatus = onOpenDataStatus
                            )
                        }
                    }
                }
            }
        }
    }
}

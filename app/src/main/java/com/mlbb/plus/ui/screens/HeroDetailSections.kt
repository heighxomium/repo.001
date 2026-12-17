package com.mlbb.plus.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.EmptyState
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.components.appDividerColor
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import java.util.Locale

private val SKILL_MULTI_SPACE_REGEX = Regex("\\s{2,}")

/**
 * Feature-private sections of the Hero Detail screen, split out of `HeroDetailScreen.kt`.
 *
 * The screen keeps its header, tab row and per-tab wiring; these are the tab bodies and the tiles
 * they render. They are `internal` rather than `private` so tests in this package can render one
 * section against injected heroes instead of driving the whole screen through its tabs.
 */

/**
 * The Matchups tab: the three relation groups of the official hero API — assist
 * ("works well with"), strong ("counters") and weak ("countered by") — on one screen
 * so the whole matchup story is readable without switching tabs. One [ApiSourceLink] covers
 * every group — the source, rank scope, window and updated date it used to print are in the
 * consolidated credit in Settings (TD-014) — groups without data are hidden rather than padded,
 * and a hero with no measured pairings gets the shared empty state.
 */
@Composable
internal fun MatchupsBody(
    hero: Hero,
    heroesById: Map<Int, Hero>,
    onHeroClick: (Hero) -> Unit,
    onOpenDataStatus: () -> Unit = {}
) {
    // Canonical spellings only: the loader folds the legacy list names into them, so the
    // `goodWith.ifEmpty { bestPartners }` chain that used to run here is gone with them.
    val goodWith = remember(hero.id, heroesById) { hero.synergies.mapNotNull { heroesById[it] } }
    val strong = remember(hero.id, heroesById) { hero.counters.mapNotNull { heroesById[it] } }
    val weak = remember(hero.id, heroesById) { hero.counteredBy.mapNotNull { heroesById[it] } }

    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)) {
        // One pointer for all three groups. The provider, rank scope, window and updated
        // date it used to print are in Settings → Data status & troubleshooting, which this
        // opens; the groups below only render when the generation carries measured pairings.
        if (hero.matchupDataSource.isNotBlank()) {
            ApiSourceLink(
                onOpenDataStatus = onOpenDataStatus,
                modifier = Modifier.testTag("hero_matchups_api_source")
            )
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
internal fun MatchupSection(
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
            items(targets, key = { it.id }, contentType = { "hero_tile" }) { target ->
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
internal fun SkillsCard(hero: Hero, onOpenDataStatus: () -> Unit = {}) {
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
                title = stringResource(R.string.hero_section_skills),
                subtitle = hero.skillPriorityLabels.takeIf { it.isNotEmpty() }?.joinToString(" › ")?.let { "Priority $it" },
                modifier = Modifier.weight(1f)
            )
            AppIcon(
                icon = AppIcons.ChevronDown,
                contentDescription = if (expanded) "Collapse skills" else "Expand skills",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }
            )
        }
        if (expanded) {
            SkillsBody(hero = hero, enriched = enriched, onOpenDataStatus = onOpenDataStatus)
        }
    }
}

/**
 * Expanded content of the skills card: the per-skill blocks, plus [ApiSourceLink] when the record
 * carries the enrichment (cooldowns, tags, priority) that the provider's detail pass adds.
 */
@Composable
internal fun SkillsBody(hero: Hero, enriched: Boolean, onOpenDataStatus: () -> Unit = {}) {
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
                            initial = skill.name.firstOrNull()?.uppercase(Locale.ROOT) ?: "?",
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
                val cost = skill.cdCost.replace(SKILL_MULTI_SPACE_REGEX, " • ").trim()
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
        ApiSourceLink(
            onOpenDataStatus = onOpenDataStatus,
            modifier = Modifier.testTag("hero_skills_api_source")
        )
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
            border = appHairlineBorder()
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
                text = "${if (delta >= 0f) "+" else ""}${percentText(delta)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = if (delta >= 0f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                maxLines = 1
            )
        }
    }
}

/**
 * The at-a-glance rates under a detail header: up to three large numbers with small captions,
 * hairline-separated inside the header card so the summary stays readable with the tabs pinned.
 * Shared by Hero Detail (win/pick/ban) and Item Detail (build-derived win rate, build count,
 * price) — each screen decides which numbers exist and passes them in already formatted.
 */
@Composable
internal fun SummaryStatsRow(stats: List<Pair<String, String>>, testTag: String) {
    if (stats.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        stats.forEachIndexed { index, (label, value) ->
            if (index > 0) {
                VerticalDivider(
                    modifier = Modifier.height(36.dp),
                    color = appDividerColor()
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * The hero's TLDR at the top of Overview: derived, never authored — the published skill
 * priority, the direction of the measured 7-day win-rate trend, and the tracked standing.
 * Each bullet appears only when its source field does, so a hero without enrichment simply
 * shows a shorter card (or none).
 */
@Composable
internal fun HeroTldrCard(hero: Hero) {
    val bullets = heroTldrBullets(hero)
    if (bullets.isEmpty()) return
    AppCard(modifier = Modifier.testTag("hero_tldr_card")) {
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

internal fun heroTldrBullets(hero: Hero): List<String> {
    val bullets = mutableListOf<String>()
    if (hero.skillPriorityLabels.isNotEmpty()) {
        bullets += "Priority ${hero.skillPriorityLabels.joinToString(" › ")}"
    }
    heroTrendBullet(hero)?.let { bullets += it }
    if (hero.hasTrackedData) {
        val standing = "${percentText(hero.winRate)} win rate" +
            if (hero.compositeRank > 0) " · Meta #${hero.compositeRank}" else ""
        bullets += standing
    }
    return bullets.distinct().take(3)
}

/**
 * "Trending up/down" from the published daily series: average the first days against the last
 * (two at most each end) and call the direction only past half a point, so a flat week says
 * nothing instead of inventing a trend.
 */
private fun heroTrendBullet(hero: Hero): String? {
    val days = hero.trendDays.filter { day -> day.winRate > 0f }
    if (days.size < 2) return null
    val window = minOf(2, days.size / 2)
    if (window == 0) return null
    val early = days.take(window).map { day -> day.winRate }.average()
    val late = days.takeLast(window).map { day -> day.winRate }.average()
    return when {
        late - early >= 0.005 -> "Win rate trending up over the last 7 days"
        early - late >= 0.005 -> "Win rate trending down over the last 7 days"
        else -> null
    }
}

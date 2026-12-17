package com.mlbb.plus.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.appDividerColor
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroPick
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Briefing, loadout grid, and recommended-picks sections split from `HomeSections.kt` (Batch 4A). */
/** WIN / AVOID as icon + label + text — colour is one signal, not a container, a fill and a tint. */
@Composable
internal fun BriefLine(labelRes: Int, text: String, color: Color, icon: ImageVector) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = HOME_PROSE_MAX_WIDTH),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
        verticalAlignment = Alignment.Top
    ) {
        AppIcon(
            icon = icon,
            contentDescription = null,
            tint = color,
            size = AppDimens.IconSizeSmall
        )
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.bodySmall,
                color = color
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
internal fun GuideTypeBriefing(
    guideType: GuideType,
    heroesById: Map<Int, Hero>,
    onHeroClick: (Int) -> Unit,
    onOpenDataStatus: () -> Unit = {},
    roleKey: String = ""
) {
    val ext = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)) {
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
            if (guideType.winCondition.isNotBlank()) {
                BriefLine(R.string.home_win, guideType.winCondition, ext.success, AppIcons.Trophy)
            }
            if (guideType.loseCondition.isNotBlank()) {
                BriefLine(
                    R.string.home_avoid,
                    guideType.loseCondition,
                    MaterialTheme.colorScheme.error,
                    AppIcons.CircleXmark
                )
            }
        }

        if (guideType.heroes.isNotEmpty()) {
            RecommendedPicks(
                guideType = guideType,
                heroesById = heroesById,
                onHeroClick = onHeroClick,
                onOpenDataStatus = onOpenDataStatus,
                roleKey = roleKey
            )
        }

        val loadout = buildList {
            if (guideType.blessing.isNotBlank()) {
                add(LoadoutEntry(R.string.home_loadout_blessing, AppIcons.Star, guideType.blessing))
            }
            if (guideType.emblem.isNotBlank()) {
                add(LoadoutEntry(R.string.home_loadout_emblem, AppIcons.ShieldHalved, guideType.emblem))
            }
            if (guideType.battleSpells.isNotEmpty()) {
                add(
                    LoadoutEntry(
                        R.string.home_loadout_spells,
                        AppIcons.WandMagicSparkles,
                        guideType.battleSpells.joinToString(" • ")
                    )
                )
            }
            if (guideType.coreItems.isNotEmpty()) {
                add(
                    LoadoutEntry(
                        R.string.home_loadout_core_items,
                        AppIcons.CartShopping,
                        guideType.coreItems.joinToString(" • ")
                    )
                )
            }
        }
        if (loadout.isNotEmpty()) {
            LoadoutGrid(entries = loadout)
        }
    }
}

/** One loadout field: which blessing, emblem, spell set or core items the type builds. */
private data class LoadoutEntry(val labelRes: Int, val icon: ImageVector, val value: String)

/**
 * Loadout as a two-column grid with one inset divider above it — the four label/value stacks in
 * their own bordered surface read as a card inside a card, which is a boundary too many.
 */
@Composable
private fun LoadoutGrid(entries: List<LoadoutEntry>) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
    ) {
        HorizontalDivider(color = appDividerColor())
        entries.chunked(2).forEach { rowEntries ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12),
                verticalAlignment = Alignment.Top
            ) {
                rowEntries.forEach { entry ->
                    LoadoutCell(entry = entry, modifier = Modifier.weight(1f))
                }
                if (rowEntries.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun LoadoutCell(entry: LoadoutEntry, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
        verticalAlignment = Alignment.Top
    ) {
        AppIcon(
            icon = entry.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            size = AppDimens.IconSizeSmall
        )
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
            Text(
                text = stringResource(entry.labelRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = entry.value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/**
 * Recommended picks: a peeking row that turns into a wrap once the reader asks for all of them.
 *
 * The horizontal row keeps the first chip fully visible and lets the second peek, which is the
 * affordance that says "there are more"; "See all (n)" replaces the row with a wrapping grid so
 * every pick is one tap from being read without a nested horizontal scroll gesture.
 *
 * A chip whose guide note is blank falls back to the hero's tier, which is provider data — so the
 * pointer to the credit (links.md §4) appears exactly when that fallback is on screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecommendedPicks(
    guideType: GuideType,
    heroesById: Map<Int, Hero>,
    onHeroClick: (Int) -> Unit,
    onOpenDataStatus: () -> Unit,
    roleKey: String
) {
    // Key by role and type id: roles such as Mid and Roam share playstyle ids (e.g. "control").
    var showAll by rememberSaveable("$roleKey:${guideType.id}") { mutableStateOf(false) }
    val showsATier = guideType.heroes.any { pick ->
        pick.note.isBlank() && pick.heroId?.let { id -> heroesById[id] } != null
    }
    val wrapped = showAll || guideType.heroes.size <= 3

    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
        Text(
            text = stringResource(R.string.home_picks_title),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (wrapped) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
            ) {
                guideType.heroes.forEach { pick -> PickChip(pick, heroesById, onHeroClick) }
            }
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                contentPadding = PaddingValues(end = AppDimens.Space24)
            ) {
                items(
                    guideType.heroes.size,
                    key = { index ->
                        val pick = guideType.heroes[index]
                        "${pick.heroId ?: pick.name}_$index"
                    },
                    contentType = { "pick" }
                ) { index ->
                    PickChip(guideType.heroes[index], heroesById, onHeroClick)
                }
            }
        }
        if (guideType.heroes.size > 3) {
            AppTextButton(
                onClick = { showAll = !showAll },
                modifier = Modifier.testTag("home_picks_see_all")
            ) {
                Text(
                    text = if (showAll) stringResource(R.string.home_picks_show_less)
                    else stringResource(R.string.home_picks_see_all, guideType.heroes.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        if (showsATier) {
            ApiSourceLink(
                onOpenDataStatus = onOpenDataStatus,
                modifier = Modifier.testTag("home_tier_api_source")
            )
        }
    }
}

@Composable
internal fun PickChip(
    pick: HeroPick,
    heroesById: Map<Int, Hero>,
    onHeroClick: (Int) -> Unit
) {
    val hero = pick.heroId?.let { heroesById[it] }
    Surface(
        modifier = Modifier
            .width(if (pick.note.isBlank()) 132.dp else 188.dp)
            .heightIn(min = AppDimens.TouchTargetMin)
            .clip(AppShapes.Card)
            .then(
                if (hero != null) {
                    Modifier
                        .clickable(role = Role.Button) { onHeroClick(hero.id) }
                        .testTag("home_pick_${hero.id}")
                } else {
                    Modifier
                }
            ),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(AppDimens.Space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            if (hero != null) {
                HeroImage(
                    hero = hero,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = pick.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (pick.note.isNotBlank()) {
                    Text(
                        text = pick.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (hero != null) {
                    Text(
                        text = stringResource(R.string.badge_hero_tier, hero.tier),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

package com.mlbb.plus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.LaneIcon
import com.mlbb.plus.ui.components.appFilterChipBorder
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import java.util.Locale

/**
 * Compact quick-jump overview grouping changed heroes by primary [PatchToken] plus changed items.
 * Tapping any portrait clears filters if needed, expands the target card, and scrolls to it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AtAGlanceCard(
    groups: List<PatchQuickJumpGroup>,
    heroCount: Int,
    itemCount: Int,
    highlights: List<String>,
    onJumpToKey: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val itemsLabel = stringResource(R.string.patch_items_group)
    AppCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.patch_at_a_glance),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.patch_counts_summary, heroCount, itemCount),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space10)) {
            groups.forEach { group ->
                val groupLabel = group.token?.label ?: itemsLabel
                val ringColor = group.token?.let { patchTokenColor(it) } ?: MaterialTheme.colorScheme.primary
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
                    Text(
                        text = groupLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = ringColor
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6),
                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                    ) {
                        group.entities.forEach { entity ->
                            val jumpDescription = stringResource(R.string.patch_jump_to, entity.name)
                            val initial = entity.name.firstOrNull()?.toString()?.uppercase(Locale.ROOT) ?: "?"
                            Box(
                                modifier = Modifier
                                    .size(AppDimens.TouchTargetMin)
                                    .clip(CircleShape)
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = jumpDescription
                                    }
                                    .clickable { onJumpToKey(entity.key) }
                                    .testTag("patch_jump_${entity.key}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .border(2.dp, ringColor, CircleShape)
                                        .padding(2.dp)
                                        .clip(CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when {
                                        entity.hero != null -> HeroImage(
                                            hero = entity.hero,
                                            modifier = Modifier.size(34.dp).clip(CircleShape),
                                            contentDescription = ""
                                        )
                                        entity.item != null || entity.itemId > 0 -> PatchItemPortrait(
                                            item = entity.item,
                                            itemId = entity.itemId,
                                            itemName = entity.name,
                                            modifier = Modifier.size(34.dp).clip(CircleShape),
                                            contentDescription = ""
                                        )
                                        else -> Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = initial,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (highlights.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
                highlights.forEach { bullet ->
                    Text(
                        text = "• $bullet",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Scrollable dynamic filter-chip row containing only non-empty buckets. */
@Composable
internal fun PatchFilterChipRow(
    buckets: List<PatchFilterBucket>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val allLabel = stringResource(R.string.patch_filter_all)
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
        contentPadding = PaddingValues(vertical = AppDimens.Space2)
    ) {
        items(items = buckets, key = { it.id }) { bucket ->
            val selected = bucket.id == selectedId
            val displayLabel = if (bucket.id == PATCH_FILTER_ALL) {
                "$allLabel ${bucket.count}"
            } else {
                "${bucket.label} ${bucket.count}"
            }
            FilterChip(
                selected = selected,
                onClick = { onSelect(bucket.id) },
                label = {
                    Text(
                        text = displayLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                    )
                },
                border = appFilterChipBorder(selected),
                modifier = Modifier.testTag("patch_filter_${bucket.id.lowercase(Locale.ROOT)}")
            )
        }
    }
}

/** Wrapping skill-icon pills; shows [AssetIcon] only when a verified bundled icon exists. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AffectedSkillsRow(
    skills: List<ResolvedAffectedSkill>,
    accentColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)) {
        Text(
            text = stringResource(R.string.patch_affected_skills),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)
        ) {
            skills.forEach { skill ->
                Surface(
                    shape = AppShapes.Chip,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = AppDimens.Space6, vertical = AppDimens.Space4),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                    ) {
                        if (skill.iconPath != null) {
                            AssetIcon(
                                path = skill.iconPath,
                                initial = skill.slotLabel,
                                tint = accentColor,
                                modifier = Modifier.size(28.dp).clip(AppShapes.IconTile),
                                contentDescription = null,
                                stateKey = skill.iconPath
                            )
                        }
                        Text(
                            text = skill.slotLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                        if (skill.skillName.isNotBlank()) {
                            Text(
                                text = skill.skillName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Bullet list highlighting numeric `old → new` deltas in tabular figures plus optional Impact strip. */
@Composable
internal fun PatchDiffBulletList(
    title: String? = null,
    changes: List<String>,
    impact: String = "",
    emptyText: String
) {
    val highlightColor = MaterialTheme.colorScheme.onSurface
    val baseColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = highlightColor
            )
        }
        if (changes.isEmpty()) {
            Text(text = emptyText, style = MaterialTheme.typography.bodyMedium, color = baseColor)
        } else {
            changes.forEach { rawLine ->
                val formatted = remember(rawLine, highlightColor) {
                    val line = rawLine.replace("->", "→")
                    val ranges = findDeltaRanges(line)
                    buildAnnotatedString {
                        append(line)
                        ranges.forEach { range ->
                            addStyle(
                                style = SpanStyle(
                                    color = highlightColor,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                start = range.first,
                                end = range.last + 1
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6)) {
                    Text(text = "•", style = MaterialTheme.typography.bodyMedium, color = baseColor)
                    Text(
                        text = formatted,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = baseColor,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        if (impact.isNotBlank()) {
            Surface(
                shape = AppShapes.Chip,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = AppDimens.Space10, vertical = AppDimens.Space8),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
                ) {
                    Text(
                        text = stringResource(R.string.patch_impact_heading),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = impact,
                        style = MaterialTheme.typography.bodySmall,
                        color = baseColor
                    )
                }
            }
        }
    }
}

/** Lane-grouped live meta heroes with bundled lane emblems and tappable hero portrait pills. */
@Composable
internal fun MetaByLaneCard(
    shortVersion: String,
    groups: List<MetaLaneGroup>,
    onHeroClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    AppCard(modifier = modifier) {
        Text(
            text = stringResource(R.string.patch_card_meta_by_lane, shortVersion),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
            groups.forEach { group ->
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                    ) {
                        if (group.laneKey != null) {
                            LaneIcon(
                                lane = group.laneKey,
                                fallbackLetter = group.laneKey.take(1),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = group.laneLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                        items(items = group.heroes, key = { it.id }) { hero ->
                            MetaHeroPill(hero = hero, onClick = { onHeroClick(hero.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaHeroPill(hero: Hero, onClick: () -> Unit) {
    Surface(
        shape = AppShapes.Chip,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .heightIn(min = AppDimens.TouchTargetMin)
            .clip(AppShapes.Chip)
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
            .testTag("patch_meta_hero_${hero.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppDimens.Space8, vertical = AppDimens.Space6),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            HeroImage(
                hero = hero,
                modifier = Modifier.size(36.dp).clip(AppShapes.IconTile),
                contentDescription = ""
            )
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = hero.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (hero.hasLiveStats) {
                    Text(
                        text = percentText(hero.winRate),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
internal fun PatchEmptyStateCard(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    AppCard(modifier = modifier) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            AppTextButton(onClick = onAction, modifier = Modifier.testTag("patch_empty_action")) {
                Text(text = actionLabel)
            }
        }
    }
}

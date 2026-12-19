package com.mlbb.plus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme

/**
 * First card on the Patch Notes screen: the lead story chosen by the
 * [PatchHighlightKind] hierarchy. Visual treatment deliberately outranks every other card
 * on the screen — accent hairline border, accent-tinted wash, tracked eyebrow, display
 * headline, KPI chip row — so the "what's big in this patch?" answer reads in one glance
 * (see `todo.md` §3.5 for the spec).
 *
 * Never color-alone: every accent is paired with a text badge and icon
 * ([AppStatusBadge]) carrying the story kind.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PatchHighlightCard(
    highlight: PatchHighlightModel,
    onJump: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val accent = patchHighlightColor(highlight.kind)
    val hero = highlight.hero
    val item = highlight.item
    val stats = highlight.stats

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.CardLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.14f), Color.Transparent)
                    )
                )
        ) {
            Column(
                modifier = Modifier.padding(PaddingValues(AppDimens.Space16)),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space10)
            ) {
                // Eyebrow + story-kind badge (text + icon + color, never color alone).
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.patch_highlight_eyebrow),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier.weight(1f)
                    )
                    AppStatusBadge(
                        text = stringResource(patchHighlightLabel(highlight.kind)),
                        color = accent,
                        leadingIcon = patchHighlightIcon(highlight.kind)
                    )
                }

                // Display headline beside the entity portrait (when the story has one).
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        hero != null -> HeroImage(
                            hero = hero,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(AppShapes.IconTile),
                            contentDescription = ""
                        )
                        item != null -> PatchItemPortrait(
                            item = item,
                            itemId = item.id,
                            itemName = item.name,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(AppShapes.IconTile)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                    ) {
                        Text(
                            text = highlightHeadline(highlight),
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { heading() }
                        )
                        if (highlight.subline.isNotBlank()) {
                            Text(
                                text = highlight.subline,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // KPI chip row — the patch's shape at a glance ("2 new · 10 changes …").
                val chipTexts = mutableListOf<String>()
                if (stats.entityChanges > 0) {
                    chipTexts += pluralStringResource(R.plurals.patch_kpi_changes, stats.entityChanges, stats.entityChanges)
                }
                if (stats.newHeroes > 0) {
                    chipTexts += pluralStringResource(R.plurals.patch_kpi_new_heroes, stats.newHeroes, stats.newHeroes)
                }
                if (stats.newItems > 0) {
                    chipTexts += pluralStringResource(R.plurals.patch_kpi_new_items, stats.newItems, stats.newItems)
                }
                if (stats.revampedTotal > 0) {
                    chipTexts += pluralStringResource(R.plurals.patch_kpi_revamped, stats.revampedTotal, stats.revampedTotal)
                }
                if (stats.systemLines > 0) {
                    chipTexts += pluralStringResource(R.plurals.patch_kpi_system_changes, stats.systemLines, stats.systemLines)
                }
                if (chipTexts.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6),
                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                    ) {
                        chipTexts.forEach { text -> HighlightStatChip(text = text, accent = accent) }
                    }
                }

                // Custom change title ("Revamp — Ride Kupa") above the preview bullets.
                if (highlight.detailTitle.isNotBlank()) {
                    Text(
                        text = highlight.detailTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (highlight.bullets.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
                        highlight.bullets.forEach { line ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                            ) {
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                if (onJump != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppTextButton(
                            onClick = onJump,
                            modifier = Modifier.testTag("patch_highlight_jump")
                        ) {
                            Text(
                                text = stringResource(R.string.patch_highlight_view_change),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Accent color per story kind; entity kinds reuse their in-list token colors. */
@Composable
internal fun patchHighlightColor(kind: PatchHighlightKind): Color = when (kind) {
    PatchHighlightKind.NEW_HERO, PatchHighlightKind.NEW_ITEM -> patchTokenColor(PatchToken.NEW)
    PatchHighlightKind.REVAMP_HERO, PatchHighlightKind.REVAMP_ITEM -> patchTokenColor(PatchToken.REVAMP)
    PatchHighlightKind.MECHANICS_UPDATE -> AppTheme.colors.info
    PatchHighlightKind.UI_UPDATE -> patchTokenColor(PatchToken.VISUAL)
    PatchHighlightKind.HEADLINE -> AppTheme.colors.gold
}

/** Badge icon per story kind (pairs with the badge text — never color alone). */
internal fun patchHighlightIcon(kind: PatchHighlightKind): ImageVector = when (kind) {
    PatchHighlightKind.NEW_HERO, PatchHighlightKind.NEW_ITEM -> AppIcons.CircleCheck
    PatchHighlightKind.REVAMP_HERO, PatchHighlightKind.REVAMP_ITEM -> AppIcons.WandMagicSparkles
    PatchHighlightKind.MECHANICS_UPDATE -> AppIcons.Sliders
    PatchHighlightKind.UI_UPDATE -> AppIcons.Eye
    PatchHighlightKind.HEADLINE -> AppIcons.Star
}

/** @StringRes label for the story-kind badge. */
internal fun patchHighlightLabel(kind: PatchHighlightKind): Int = when (kind) {
    PatchHighlightKind.NEW_HERO -> R.string.patch_highlight_kind_new_hero
    PatchHighlightKind.NEW_ITEM -> R.string.patch_highlight_kind_new_item
    PatchHighlightKind.REVAMP_HERO -> R.string.patch_highlight_kind_revamp_hero
    PatchHighlightKind.REVAMP_ITEM -> R.string.patch_highlight_kind_revamp_item
    PatchHighlightKind.MECHANICS_UPDATE -> R.string.patch_highlight_kind_mechanics
    PatchHighlightKind.UI_UPDATE -> R.string.patch_highlight_kind_ui
    PatchHighlightKind.HEADLINE -> R.string.patch_highlight_kind_headline
}

/** Entity kinds carry the raw name; mechanics/UI fall back to formatted titles. */
@Composable
private fun highlightHeadline(highlight: PatchHighlightModel): String = when {
    highlight.headline.isNotBlank() -> highlight.headline
    highlight.kind == PatchHighlightKind.MECHANICS_UPDATE ->
        stringResource(R.string.patch_highlight_mechanics_title)
    highlight.kind == PatchHighlightKind.UI_UPDATE ->
        stringResource(R.string.patch_highlight_ui_title)
    highlight.kind == PatchHighlightKind.NEW_HERO || highlight.kind == PatchHighlightKind.REVAMP_HERO ->
        stringResource(R.string.patch_fallback_hero)
    else -> stringResource(R.string.patch_fallback_item)
}

@Composable
private fun HighlightStatChip(text: String, accent: Color) {
    Surface(
        shape = AppShapes.Chip,
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.24f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = AppDimens.Space8, vertical = AppDimens.Space4)
        )
    }
}

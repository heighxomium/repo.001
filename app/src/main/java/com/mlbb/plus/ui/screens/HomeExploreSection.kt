package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppMetricPill
import com.mlbb.plus.ui.components.IconTile
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes

/** Quiet destination explore-grid section split from `HomeSections.kt` (Batch 4A). */
private val HOME_EXPLORE_TWO_COL_BREAKPOINT = 340.dp

private data class HomeExploreEntry(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val badgeText: String?,
    val badgeDescription: String?,
    val tag: String,
    val onClick: () -> Unit
)

/**
 * Quiet card-grid overview of the rest of MLBB Plus so players see the app's other core
 * destinations cleanly without competing primary actions or a boxed settings-style list.
 * Uses an unboxed section header, concentric card/tile radii, subtle hairlines, and tabular
 * metadata pills. Collapses to a single column on narrow widths or large font scales.
 */
@Composable
internal fun HomeExploreSection(
    liveHeroCount: Int,
    itemCount: Int,
    patchVersion: String,
    onOpenHeroes: (() -> Unit)?,
    onOpenItems: (() -> Unit)?,
    onOpenPatchNotes: (() -> Unit)?,
    onOpenKnowledgeBase: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val entries = buildList {
        if (onOpenHeroes != null) {
            val hasCount = liveHeroCount > 0
            add(
                HomeExploreEntry(
                    icon = AppIcons.UserGroup,
                    title = stringResource(R.string.nav_heroes),
                    subtitle = stringResource(R.string.home_explore_heroes_fallback),
                    badgeText = if (hasCount) stringResource(R.string.home_metric_number, liveHeroCount) else null,
                    badgeDescription = if (hasCount) {
                        pluralStringResource(R.plurals.home_explore_heroes_count, liveHeroCount, liveHeroCount)
                    } else null,
                    tag = "home_explore_heroes",
                    onClick = onOpenHeroes
                )
            )
        }
        if (onOpenItems != null) {
            val hasCount = itemCount > 0
            add(
                HomeExploreEntry(
                    icon = AppIcons.LayerGroup,
                    title = stringResource(R.string.nav_items),
                    subtitle = stringResource(R.string.home_explore_items_fallback),
                    badgeText = if (hasCount) stringResource(R.string.home_metric_number, itemCount) else null,
                    badgeDescription = if (hasCount) {
                        pluralStringResource(R.plurals.home_explore_items_count, itemCount, itemCount)
                    } else null,
                    tag = "home_explore_items",
                    onClick = onOpenItems
                )
            )
        }
        if (onOpenPatchNotes != null) {
            val hasPatch = patchVersion.isNotBlank()
            add(
                HomeExploreEntry(
                    icon = AppIcons.ClockRotateLeft,
                    title = stringResource(R.string.nav_patch),
                    subtitle = stringResource(R.string.home_explore_patch_fallback),
                    badgeText = if (hasPatch) patchVersion else null,
                    badgeDescription = if (hasPatch) {
                        stringResource(R.string.home_explore_patch_version, patchVersion)
                    } else null,
                    tag = "home_explore_patch",
                    onClick = onOpenPatchNotes
                )
            )
        }
        if (onOpenKnowledgeBase != null) {
            add(
                HomeExploreEntry(
                    icon = AppIcons.BookOpen,
                    title = stringResource(R.string.home_explore_kb_title),
                    subtitle = stringResource(R.string.home_explore_kb_subtitle),
                    badgeText = null,
                    badgeDescription = null,
                    tag = "home_explore_kb",
                    onClick = onOpenKnowledgeBase
                )
            )
        }
    }
    if (entries.isEmpty()) return

    val fontScale = LocalDensity.current.fontScale

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_explore_section"),
        verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = AppDimens.Space4),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
        ) {
            Text(
                text = stringResource(R.string.home_explore_eyebrow),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.home_explore_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = stringResource(R.string.home_explore_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val useTwoColumns = maxWidth >= HOME_EXPLORE_TWO_COL_BREAKPOINT && fontScale < 1.5f
            if (useTwoColumns) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.CardGap)
                ) {
                    entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.CardGap)
                        ) {
                            pair.forEach { entry ->
                                HomeExploreTile(
                                    entry = entry,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.CardGap)
                ) {
                    entries.forEach { entry ->
                        HomeExploreTile(
                            entry = entry,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeExploreTile(
    entry: HomeExploreEntry,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = entry.onClick,
        modifier = modifier
            .testTag(entry.tag)
            .semantics { role = Role.Button },
        shape = AppShapes.CardLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = appHairlineBorder()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppDimens.Space16),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconTile(icon = entry.icon)
                if (entry.badgeText != null) {
                    AppMetricPill(
                        text = entry.badgeText,
                        description = entry.badgeDescription
                    )
                } else {
                    AppIcon(
                        icon = AppIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = AppDimens.IconSizeSmall
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

package com.mlbb.plus.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.HeroAcademyBuild
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import java.util.Locale

/** Formats a floating-point value with one decimal using [Locale.ROOT] for consistent separators. */
internal fun decimalOne(value: Float): String = "%.1f".format(Locale.ROOT, value)

/** Formats a 0..1 fraction as a percentage with one decimal, the convention every screen shares. */
internal fun percentText(fraction: Float): String = "${decimalOne(fraction * 100f)}%"

/** One slot of a measured build: the catalogue item it resolved to, when it is one. */
private data class BuildItemSlot(val academyId: Int, val item: Item?, val fallbackName: String)

/**
 * Resolve a measured build's Academy equipment ids for display: the catalogue
 * item when the equipment table's published name joins one (icon + navigation),
 * otherwise the honest label — the table's own name for a verified item the
 * catalogue lacks (roam/jungle variants, new items), or an unknown-item chip for
 * an id no table publishes. Never a bare id, never a guessed catalogue row.
 */
private fun buildItemSlots(build: HeroAcademyBuild, academy: AcademyData): List<BuildItemSlot> =
    build.itemIds.map { id ->
        BuildItemSlot(
            academyId = id,
            item = academy.catalogItemFor(id),
            fallbackName = academy.itemNameFor(id) ?: "Unknown item (#$id)"
        )
    }

/**
 * A measured recommended build (Academy builds endpoint): lane, pick/win rates, the items as
 * tiles when they resolve to catalogue items and as name chips otherwise (equipment the
 * catalogue does not carry, or an honest unknown chip), plus the emblem with its attributes
 * and the battle spell.
 */
@Composable
internal fun AcademyBuildCard(
    build: HeroAcademyBuild,
    academy: AcademyData,
    rank: Int,
    modifier: Modifier = Modifier,
    onItemClick: (Item) -> Unit = {}
) {
    val slots = buildItemSlots(build, academy)
    AppCard(
        modifier = modifier.testTag("academy_build_$rank"),
        contentPadding = PaddingValues(AppDimens.Space12)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            Text(
                text = "#$rank • ${build.lane}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (build.hasRates) {
                AppStatusBadge(
                    text = stringResource(R.string.badge_pick_rate, percentText(build.pickRate)),
                    color = MaterialTheme.colorScheme.secondary
                )
                AppStatusBadge(
                    text = stringResource(R.string.badge_win_rate, percentText(build.winRate)),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        if (slots.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppDimens.Space10)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                verticalAlignment = Alignment.CenterVertically
            ) {
                slots.forEach { slot ->
                    val item = slot.item
                    if (item != null) {
                        BuildItemTile(item = item, onClick = { onItemClick(item) })
                    } else {
                        // No catalogue item: a verified equipment name the catalogue lacks
                        // (variant or newer item), or the unknown-item label — never a bare id.
                        Surface(
                            shape = AppShapes.Chip,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            border = appHairlineBorder()
                        ) {
                            Text(
                                text = slot.fallbackName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .width(88.dp)
                                    .heightIn(min = 44.dp)
                                    .padding(horizontal = AppDimens.Space8, vertical = AppDimens.Space6)
                            )
                        }
                    }
                }
            }
        }
        val loadout = listOfNotNull(
            build.emblemName.takeIf { it.isNotBlank() }?.let { emblem ->
                // Emblem name is the role key when the reference table knows it; its attributes are
                // published on the build itself, so they stay authoritative for this build.
                build.emblemAttributes.takeIf { it.isNotEmpty() }?.joinToString(" • ", prefix = "$emblem (", postfix = ")") ?: emblem
            },
            build.spellName.takeIf { it.isNotBlank() }
        )
        if (loadout.isNotEmpty()) {
            Text(
                text = loadout.joinToString("  •  "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = AppDimens.Space10)
            )
        }
    }
}

@Composable
private fun BuildItemTile(item: Item, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .size(44.dp)
            .clip(AppShapes.Chip)
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
            .testTag("academy_build_item_${item.id}"),
        shape = AppShapes.Chip,
        border = appHairlineBorder()
    ) {
        AssetImage(
            item = item,
            modifier = Modifier.size(44.dp),
            contentScale = ContentScale.Crop,
            contentDescription = item.name
        )
    }
}


/** A label on the left and its value on the right: the row shape every stats table in the app uses. */
@Composable
internal fun LabelValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.primary
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = valueColor,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * Small grey footer paragraph, blank-guarded.
 *
 * It used to end every measured card, so provenance travelled with the data; since 2026-12-11 the
 * cards carry [ApiSourceLink] instead and this renders the consolidated credit block in Settings →
 * Data status & troubleshooting (TD-014, support/docs/main/links.md §4).
 */
@Composable
internal fun ProvenanceLine(text: String, modifier: Modifier = Modifier) {
    if (text.isBlank()) return
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = AppDimens.Space8)
    )
}

/**
 * The affordance that stands in for a provider credit everywhere outside Settings: a small
 * "API source" link that opens Settings → Data status & troubleshooting, where the full credit
 * and the per-source breakdown live (support/docs/main/links.md §4).
 *
 * It names no provider itself — the link is the pointer, the section is the credit — and it is
 * built on [AppTextButton] so the touch target still meets [AppDimens.TouchTargetMin] at this
 * label size. Every call site tags its own link, because several of them share a screen and an
 * untagged pair would be indistinguishable to a test and to the semantics tree.
 */
@Composable
internal fun ApiSourceLink(
    onOpenDataStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppTextButton(onClick = onOpenDataStatus, modifier = modifier) {
        Text(
            text = stringResource(R.string.api_source_link),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * One-line form of [AcademyBuildCard] for the builds after a lane's most-picked one: rank, the items
 * as icons and the win rate. Tapping the row expands the full card in place on the Builds tab.
 */
@Composable
internal fun CompactBuildRow(
    academy: AcademyData,
    build: HeroAcademyBuild,
    rank: Int,
    onExpand: () -> Unit
) {
    val slots = buildItemSlots(build, academy)
    AppCard(
        modifier = Modifier
            .clip(AppShapes.CardLarge)
            .semantics { role = Role.Button }
            .clickable(onClick = onExpand)
            .testTag("academy_build_${rank}_collapsed"),
        contentPadding = PaddingValues(AppDimens.Space12)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            Text(
                text = "#$rank",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6),
                verticalAlignment = Alignment.CenterVertically
            ) {
                slots.forEach { slot ->
                    val item = slot.item
                    if (item != null) {
                        BuildItemIcon(item = item)
                    } else {
                        // No catalogue item: a verified equipment name the catalogue lacks
                        // (variant or newer item), or the unknown-item label — never a bare id.
                        Surface(
                            shape = AppShapes.Chip,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            border = appHairlineBorder()
                        ) {
                            Text(
                                text = slot.fallbackName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .width(64.dp)
                                    .heightIn(min = 36.dp)
                                    .padding(horizontal = AppDimens.Space6, vertical = AppDimens.Space4)
                            )
                        }
                    }
                }
            }
            if (build.hasRates) {
                Text(
                    text = percentText(build.winRate),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = if (build.winRate >= 0.5f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    maxLines = 1
                )
            }
            AppIcon(
                icon = AppIcons.ChevronDown,
                contentDescription = stringResource(R.string.a11y_expand_build, rank),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                size = AppDimens.IconSizeSmall
            )
        }
    }
}

/** The 36 dp, non-interactive icon form of [BuildItemTile] for inline rows. */
@Composable
private fun BuildItemIcon(item: Item) {
    Surface(
        modifier = Modifier.size(36.dp),
        shape = AppShapes.Chip,
        border = appHairlineBorder()
    ) {
        AssetImage(
            item = item,
            modifier = Modifier.size(36.dp),
            contentScale = ContentScale.Crop,
            contentDescription = item.name
        )
    }
}

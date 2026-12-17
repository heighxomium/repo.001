package com.mlbb.plus.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.model.PatchData
import com.mlbb.plus.ui.model.PatchNotesFile
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import java.util.Locale

private enum class PatchTab(@StringRes val labelRes: Int) {
    CURRENT(R.string.patch_tab_current),
    ADVANCED(R.string.patch_tab_advanced),
    NOV01(R.string.patch_tab_nov01)
}

@Composable
internal fun patchBadgeColor(type: String): Color {
    val ext = AppTheme.colors
    return when (type.trim().lowercase(Locale.ROOT)) {
        "buff" -> ext.patchBuff
        "nerf" -> ext.patchNerf
        "revamp" -> ext.patchRevamp
        "adjust" -> ext.patchAdjust
        "reversion" -> ext.patchReversion
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

private fun patchBadgeIcon(type: String): ImageVector = when (type.trim().lowercase(Locale.ROOT)) {
    "buff" -> AppIcons.ArrowTrendUp
    "nerf" -> AppIcons.ArrowTrendDown
    "revamp" -> AppIcons.WandMagicSparkles
    "adjust", "reversion" -> AppIcons.Sliders
    else -> AppIcons.CircleInfo
}

@Composable
fun PatchNotesScreen(
    notes: PatchNotesFile,
    heroesById: Map<Int, Hero>,
    itemsById: Map<Int, Item>,
    liveHeroes: List<Hero>,
    guides: Map<String, GuideFile>,
    onHeroClick: (Int) -> Unit = {},
    onItemClick: (Int) -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = stringResource(R.string.patch_notes_title),
            subtitle = buildString {
                if (notes.updated.isNotBlank()) append("Updated ${notes.updated} • ")
                append("Patch ${notes.shortVersion}")
                if (notes.originalServer.season.isNotBlank()) append(" • ${notes.originalServer.season}")
            },
            leadingIcon = AppIcons.ClockRotateLeft
        )
        PatchNotesContent(
            notes = notes,
            heroesById = heroesById,
            itemsById = itemsById,
            liveHeroes = liveHeroes,
            guides = guides,
            onHeroClick = onHeroClick,
            onItemClick = onItemClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PatchNotesContent(
    notes: PatchNotesFile,
    heroesById: Map<Int, Hero>,
    itemsById: Map<Int, Item>,
    liveHeroes: List<Hero>,
    guides: Map<String, GuideFile>,
    onHeroClick: (Int) -> Unit,
    onItemClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = remember(notes) {
        buildList {
            add(PatchTab.CURRENT)
            if (notes.advancedServer.hasContent) add(PatchTab.ADVANCED)
            if (notes.nov01Advanced.hasContent || notes.nov01OriginalEvent.isNotEmpty()) add(PatchTab.NOV01)
        }
    }
    var requested by rememberSaveable { mutableStateOf(PatchTab.CURRENT) }
    val tab = if (requested in tabs) requested else PatchTab.CURRENT
    val data: PatchData = when (tab) {
        PatchTab.ADVANCED -> notes.advancedServer
        PatchTab.NOV01 -> notes.nov01Advanced
        PatchTab.CURRENT -> notes.originalServer
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(AppDimens.Space16),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = AppDimens.MaxContentWidth)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
        ) {
            if (tabs.size > 1) {
                Surface(
                    shape = AppShapes.CardLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = appHairlineBorder()
                ) {
                    PrimaryTabRow(
                        selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0),
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.primary,
                        divider = {}
                    ) {
                        tabs.forEach { t ->
                            Tab(
                                selected = tab == t,
                                onClick = { requested = t },
                                text = { Text(stringResource(t.labelRes), style = MaterialTheme.typography.labelLarge) },
                                modifier = Modifier.testTag("patch_tab_${t.name.lowercase(Locale.ROOT)}")
                            )
                        }
                    }
                }
            }

            if (tab == PatchTab.NOV01) {
                val body = buildString {
                    append("Live patch on Nov 01 was still ${notes.nov01LivePatch.ifBlank { notes.shortVersion }}.")
                    if (notes.nov01OriginalEvent.isNotEmpty()) {
                        append("\n")
                        append(notes.nov01OriginalEvent.joinToString("\n• ", prefix = "• "))
                    } else {
                        append("\nNo event details in patch_notes.json")
                    }
                }
                PatchCard(
                    title = stringResource(R.string.patch_card_nov01_event),
                    expandKey = "${tab.name}:nov01-event",
                    body = body
                )
            }

            val cardTitle = listOfNotNull(
                data.title.ifBlank { "Patch ${data.version.ifBlank { notes.shortVersion }}" },
                data.server.takeIf { it.isNotBlank() },
                data.date.takeIf { it.isNotBlank() }
            ).joinToString(" • ")

            PatchCard(
                title = cardTitle,
                expandKey = "${tab.name}:summary",
                body = data.summary.ifBlank { "Patch details are supplied by the heroes.json patch manifest." }
            )

            if (data.warning.isNotBlank()) {
                PatchCard(
                    title = stringResource(R.string.patch_card_testing_only),
                    expandKey = "${tab.name}:warning",
                    body = data.warning,
                    badgeLabel = "NOTICE",
                    badgeColor = AppTheme.colors.warning,
                    badgeIcon = AppIcons.TriangleExclamation
                )
            }

            if (data.highlights.isNotEmpty()) {
                PatchCard(
                    title = stringResource(R.string.patch_card_highlights),
                    expandKey = "${tab.name}:highlights",
                    body = data.highlights.joinToString("\n• ", prefix = "• ")
                )
            }

            if (data.heroChanges.isNotEmpty()) {
                SectionHeader(title = stringResource(R.string.patch_section_hero_changes, data.heroChanges.size))
                data.heroChanges.forEach { ch ->
                    val typeLabel = ch.type.trim().uppercase(Locale.ROOT).ifBlank { "CHANGE" }
                    val known = heroesById[ch.heroId]
                    val body = buildString {
                        if (ch.title.isNotBlank() && !ch.title.trim().equals(ch.type.trim(), ignoreCase = true)) {
                            append("${ch.title}\n")
                        }
                        if (ch.changes.isNotEmpty()) {
                            append(ch.changes.joinToString("\n• ", prefix = "• "))
                        } else {
                            append("No additional change details supplied.")
                        }
                        if (ch.skillsAffected.isNotEmpty()) {
                            append("\n\nSkills: ${ch.skillsAffected.joinToString(", ")}")
                        }
                        if (ch.impact.isNotBlank()) {
                            append("\nImpact: ${ch.impact}")
                        }
                    }
                    val headline = buildString {
                        append(ch.heroName.ifBlank { "Hero" })
                        if (ch.tierChange.isNotBlank()) append(" • ${ch.tierChange.replace("->", "→")}")
                        if (ch.isMeta) append(" • META")
                    }
                    PatchCard(
                        title = headline,
                        expandKey = "${tab.name}:hero:${ch.heroId}",
                        body = body,
                        badgeLabel = typeLabel,
                        badgeColor = patchBadgeColor(ch.type),
                        badgeIcon = patchBadgeIcon(ch.type),
                        linkHint = if (known != null) "Tap to inspect hero" else null,
                        inspectTag = if (known != null) "patch_hero_${ch.heroId}_inspect" else null,
                        onClick = if (known != null) ({ onHeroClick(known.id) }) else null,
                        modifier = Modifier.testTag("patch_hero_${ch.heroId}")
                    )
                }
            }

            if (data.itemChanges.isNotEmpty()) {
                SectionHeader(title = stringResource(R.string.patch_section_item_changes, data.itemChanges.size))
                data.itemChanges.forEach { ic ->
                    val typeLabel = ic.type.trim().uppercase(Locale.ROOT).ifBlank { "CHANGE" }
                    val known = itemsById[ic.itemId]
                    val body = if (ic.changes.isNotEmpty()) {
                        ic.changes.joinToString("\n• ", prefix = "• ")
                    } else {
                        "No additional change details supplied."
                    }
                    PatchCard(
                        title = ic.itemName.ifBlank { "Item" },
                        expandKey = "${tab.name}:item:${ic.itemId}",
                        body = body,
                        badgeLabel = typeLabel,
                        badgeColor = patchBadgeColor(ic.type),
                        badgeIcon = patchBadgeIcon(ic.type),
                        linkHint = if (known != null) "Tap to inspect item" else null,
                        inspectTag = if (known != null) "patch_item_${ic.itemId}_inspect" else null,
                        onClick = if (known != null) ({ onItemClick(known.id) }) else null,
                        modifier = Modifier.testTag("patch_item_${ic.itemId}")
                    )
                }
            }

            if (data.battlefieldChanges.isNotEmpty()) {
                PatchCard(
                    title = stringResource(R.string.patch_card_battlefield),
                    expandKey = "${tab.name}:battlefield",
                    body = data.battlefieldChanges.joinToString("\n• ", prefix = "• ")
                )
            }
            if (data.systemChanges.isNotEmpty()) {
                PatchCard(
                    title = stringResource(R.string.patch_card_system),
                    expandKey = "${tab.name}:system",
                    body = data.systemChanges.joinToString("\n• ", prefix = "• ")
                )
            }
            if (data.equipmentChanges.isNotEmpty()) {
                PatchCard(
                    title = stringResource(R.string.patch_card_equipment),
                    expandKey = "${tab.name}:equipment",
                    body = data.equipmentChanges.joinToString("\n• ", prefix = "• ")
                )
            }
            if (data.metaNotes.isNotBlank()) {
                PatchCard(title = stringResource(R.string.patch_card_meta_notes), body = data.metaNotes, expandKey = "${tab.name}:meta")
            }

            if (tab == PatchTab.CURRENT) {
                val metaLaneBody = remember(liveHeroes) {
                    val metaByLane = liveHeroes.filter { it.isMeta }.groupBy { it.lane }
                    if (metaByLane.isEmpty()) "" else metaByLane.entries.joinToString("\n") { (lane, heroes) ->
                        "$lane: " + heroes.sortedByDescending { it.winRate }.joinToString(", ") { h ->
                            if (h.hasLiveStats) "${h.name} ${percentText(h.winRate)}" else h.name
                        }
                    }
                }
                if (metaLaneBody.isNotEmpty()) {
                    PatchCard(title = stringResource(R.string.patch_card_meta_by_lane, notes.shortVersion), body = metaLaneBody, expandKey = "${tab.name}:meta-lane")
                }

                val coverage = guides.values
                if (coverage.isNotEmpty()) {
                    AppCard {
                        Text(
                            text = stringResource(R.string.patch_overlay_coverage),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        coverage.forEach { g ->
                            val guidePatch = g.patch.substringBefore("-")
                            val older = guidePatch.isNotBlank() && guidePatch != notes.shortVersion
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                                verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                            ) {
                                Text(
                                    text = "${g.role}: ${g.types.size} types • patch ${g.patch.ifBlank { "?" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                                AppStatusBadge(
                                    text = if (older) "OLDER THAN ${notes.shortVersion}" else "CURRENT",
                                    color = if (older) AppTheme.colors.warning else AppTheme.colors.success,
                                    leadingIcon = if (older) AppIcons.TriangleExclamation else AppIcons.CircleCheck
                                )
                            }
                        }
                    }
                }

                if (data.roamGuideLink.isNotBlank()) {
                    PatchCard(title = stringResource(R.string.patch_card_roam_guide), body = data.roamGuideLink, expandKey = "${tab.name}:roam-guide")
                }
            }

            val footer = listOfNotNull(
                data.source.takeIf { it.isNotBlank() },
                data.previousPatch.takeIf { it.isNotBlank() }?.let { "Previous patch: $it" }
            )
            if (footer.isNotEmpty()) {
                Text(
                    text = footer.joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * One patch-notes card behind a full-width 48dp expand row: the title and chevron own the top
 * toggle row so narrow phones never squeeze a hero or item name into single letters, and the
 * optional change-type badge and inspect link share a wrapping [FlowRow] underneath.
 * Cards start expanded so the notes open complete; collapsing one is the reader's choice and
 * is saved per [expandKey] (tab-scoped, so the same hero's card on another tab is independent).
 * Navigation lives on the inspect chip rather than the whole card, so inspecting a hero or
 * item never fights the toggle. Scroll restoration is untouched: the column's
 * `rememberScrollState` is already saveable.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PatchCard(
    title: String,
    body: String,
    expandKey: String,
    modifier: Modifier = Modifier,
    badgeLabel: String? = null,
    badgeColor: Color? = null,
    badgeIcon: ImageVector? = null,
    linkHint: String? = null,
    inspectTag: String? = null,
    onClick: (() -> Unit)? = null
) {
    var expanded by rememberSaveable(expandKey) { mutableStateOf(true) }
    AppCard(modifier = modifier) {
        val stateLabel = stringResource(
            if (expanded) R.string.patch_state_expanded else R.string.patch_state_collapsed
        )
        val hasBadge = !badgeLabel.isNullOrBlank() && badgeColor != null
        val hasInspect = !linkHint.isNullOrBlank() && onClick != null
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppDimens.TouchTargetMin)
                    .clip(AppShapes.Card)
                    .semantics {
                        role = Role.Button
                        stateDescription = stateLabel
                    }
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                AppIcon(
                    icon = AppIcons.ChevronDown,
                    contentDescription = stringResource(
                        if (expanded) R.string.action_collapse_named else R.string.action_expand_named,
                        title
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = AppDimens.IconSizeSmall,
                    modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }
                )
            }
            if (hasBadge || hasInspect) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                ) {
                    if (!badgeLabel.isNullOrBlank() && badgeColor != null) {
                        AppStatusBadge(
                            text = badgeLabel,
                            color = badgeColor,
                            leadingIcon = badgeIcon,
                            modifier = Modifier
                                .padding(end = AppDimens.Space8)
                                .align(Alignment.CenterVertically)
                        )
                    }
                    if (!linkHint.isNullOrBlank() && onClick != null) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = AppDimens.TouchTargetMin)
                                .clip(AppShapes.Card)
                                .semantics { role = Role.Button }
                                .clickable(onClick = onClick)
                                .then(if (inspectTag != null) Modifier.testTag(inspectTag) else Modifier),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                        ) {
                            Text(
                                text = linkHint,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            AppIcon(
                                icon = AppIcons.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                size = AppDimens.IconSizeSmall
                            )
                        }
                    }
                }
            }
        }
        if (expanded) {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

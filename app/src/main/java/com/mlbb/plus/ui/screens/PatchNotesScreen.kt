package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.model.PatchNotesFile
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme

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
    val season = notes.originalServer.season
    val shortDate = remember(notes.updated) { formatShortPatchDate(notes.updated) }
    val subtitle = when {
        season.isNotBlank() && shortDate.isNotBlank() ->
            stringResource(R.string.patch_subtitle_full, notes.shortVersion, season, shortDate)
        notes.updated.isNotBlank() ->
            stringResource(R.string.patch_subtitle_updated, notes.updated, notes.shortVersion)
        else -> stringResource(R.string.patch_subtitle_version, notes.shortVersion)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = stringResource(R.string.patch_notes_title),
            subtitle = subtitle,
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
    val tabs = remember(notes) { buildPatchTabs(notes) }
    var requestedTabId by rememberSaveable { mutableStateOf(tabs.first().id) }
    val tab = tabs.firstOrNull { it.id == requestedTabId } ?: tabs.first()
    val state = remember(notes, tab, heroesById, itemsById, liveHeroes, guides) {
        buildPatchNotesUiState(notes, tab, heroesById, itemsById, liveHeroes, guides)
    }
    val data = tab.data
    val tabPrefix = tab.id.uppercase(Locale.ROOT)

    // Hoisted tab-scoped collapsed card keys: empty by default so every card opens expanded.
    val collapsedSaver = remember {
        listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })
    }
    var collapsedKeys by rememberSaveable(tab.id, stateSaver = collapsedSaver) { mutableStateOf(emptySet()) }
    val toggleKey: (String) -> Unit = remember(tab.id) {
        { key ->
            collapsedKeys = if (key in collapsedKeys) collapsedKeys - key else collapsedKeys + key
        }
    }
    val listState = rememberLazyListState()

    val noDetailsText = stringResource(R.string.patch_no_additional_details)
    val defaultSummaryText = stringResource(R.string.patch_default_summary)
    val inspectHeroText = stringResource(R.string.patch_inspect_hero)
    val inspectItemText = stringResource(R.string.patch_inspect_item)
    val heroFallbackText = stringResource(R.string.patch_fallback_hero)
    val itemFallbackText = stringResource(R.string.patch_fallback_item)
    val noticeLabel = stringResource(R.string.patch_badge_notice)

    LazyColumn(
        state = listState,
        modifier = modifier.testTag("patch_notes_list"),
        contentPadding = PaddingValues(AppDimens.Space16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
    ) {
        if (tabs.size > 1) {
            item(key = "tabs", contentType = "tabs") {
                Column(modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()) {
                    PatchTabRow(
                        tabs = tabs,
                        selectedTab = tab,
                        onSelect = { requestedTabId = it.id }
                    )
                }
            }
        }

        if (tab.isEventOnly) {
            val eventKey = "$tabPrefix:event"
            item(key = eventKey, contentType = "card") {
                val liveLine = stringResource(R.string.patch_event_live_line, tab.eventLivePatch)
                val emptyDetails = stringResource(R.string.patch_event_empty_details)
                val eventBody = buildString {
                    append(liveLine)
                    if (tab.eventNotes.isNotEmpty()) {
                        append("\n")
                        append(tab.eventNotes.joinToString("\n• ", prefix = "• "))
                    } else {
                        append("\n")
                        append(emptyDetails)
                    }
                }
                PatchCard(
                    title = stringResource(R.string.patch_card_nov01_event),
                    body = eventBody,
                    expanded = eventKey !in collapsedKeys,
                    onToggle = { toggleKey(eventKey) },
                    modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()
                )
            }
        }

        item(key = state.summaryKey, contentType = "card") {
            PatchCard(
                title = state.summaryTitle,
                body = state.summaryBody.ifBlank { defaultSummaryText },
                expanded = state.summaryKey !in collapsedKeys,
                onToggle = { toggleKey(state.summaryKey) },
                modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()
            )
        }

        if (state.warningBody.isNotBlank()) {
            val warningKey = "$tabPrefix:warning"
            item(key = warningKey, contentType = "card") {
                PatchCard(
                    title = stringResource(R.string.patch_card_testing_only),
                    body = state.warningBody,
                    expanded = warningKey !in collapsedKeys,
                    onToggle = { toggleKey(warningKey) },
                    badgeLabel = noticeLabel,
                    badgeColor = AppTheme.colors.warning,
                    badgeIcon = AppIcons.TriangleExclamation,
                    modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()
                )
            }
        }

        if (state.highlights.isNotEmpty()) {
            val hlKey = "$tabPrefix:highlights"
            item(key = hlKey, contentType = "card") {
                PatchCard(
                    title = stringResource(R.string.patch_card_highlights),
                    body = state.highlights.joinToString("\n• ", prefix = "• "),
                    expanded = hlKey !in collapsedKeys,
                    onToggle = { toggleKey(hlKey) },
                    modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()
                )
            }
        }

        if (state.heroCards.isNotEmpty()) {
            item(key = "$tabPrefix:hero-header", contentType = "header") {
                SectionHeader(
                    title = stringResource(R.string.patch_section_hero_changes, state.heroCards.size),
                    modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()
                )
            }
            items(
                items = state.heroCards,
                key = { it.key },
                contentType = { "hero_card" }
            ) { card ->
                val ch = card.change
                val skillsLine = if (ch.skillsAffected.isNotEmpty()) {
                    stringResource(R.string.patch_skills_label, ch.skillsAffected.joinToString(", "))
                } else ""
                val impactLine = if (ch.impact.isNotBlank()) {
                    stringResource(R.string.patch_impact_label, ch.impact)
                } else ""
                val body = buildString {
                    if (ch.title.isNotBlank() && !ch.title.trim().equals(ch.type.trim(), ignoreCase = true)) {
                        append("${ch.title}\n")
                    }
                    if (ch.changes.isNotEmpty()) {
                        append(ch.changes.joinToString("\n• ", prefix = "• "))
                    } else {
                        append(noDetailsText)
                    }
                    if (skillsLine.isNotEmpty()) {
                        append("\n\n$skillsLine")
                    }
                    if (impactLine.isNotEmpty()) {
                        append("\n$impactLine")
                    }
                }
                val known = card.hero
                PatchCard(
                    title = ch.heroName.ifBlank { heroFallbackText },
                    subtitle = card.metaLine.ifBlank { null },
                    body = body,
                    expanded = card.key !in collapsedKeys,
                    onToggle = { toggleKey(card.key) },
                    badgeLabel = card.typeLabel,
                    badgeColor = patchTokenColor(card.primaryToken),
                    secondaryAccentColor = card.secondaryToken?.let { patchTokenColor(it) },
                    badgeIcon = patchTokenIcon(card.primaryToken),
                    portrait = { PatchHeroPortrait(card) },
                    linkHint = if (known != null) inspectHeroText else null,
                    inspectTag = if (known != null) "patch_hero_${ch.heroId}_inspect" else null,
                    onClick = if (known != null) ({ onHeroClick(known.id) }) else null,
                    modifier = Modifier
                        .widthIn(max = AppDimens.MaxContentWidth)
                        .fillMaxWidth()
                        .testTag("patch_hero_${ch.heroId}")
                )
            }
        }

        if (state.itemCards.isNotEmpty()) {
            item(key = "$tabPrefix:item-header", contentType = "header") {
                SectionHeader(
                    title = stringResource(R.string.patch_section_item_changes, state.itemCards.size),
                    modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()
                )
            }
            items(
                items = state.itemCards,
                key = { it.key },
                contentType = { "item_card" }
            ) { card ->
                val ic = card.change
                val known = card.item
                val body = if (ic.changes.isNotEmpty()) {
                    ic.changes.joinToString("\n• ", prefix = "• ")
                } else {
                    noDetailsText
                }
                PatchCard(
                    title = ic.itemName.ifBlank { itemFallbackText },
                    body = body,
                    expanded = card.key !in collapsedKeys,
                    onToggle = { toggleKey(card.key) },
                    badgeLabel = card.typeLabel,
                    badgeColor = patchTokenColor(card.primaryToken),
                    secondaryAccentColor = card.secondaryToken?.let { patchTokenColor(it) },
                    badgeIcon = patchTokenIcon(card.primaryToken),
                    portrait = {
                        PatchItemPortrait(
                            item = known,
                            itemId = ic.itemId,
                            itemName = ic.itemName,
                            modifier = Modifier.size(48.dp).clip(AppShapes.IconTile)
                        )
                    },
                    linkHint = if (known != null) inspectItemText else null,
                    inspectTag = if (known != null) "patch_item_${ic.itemId}_inspect" else null,
                    onClick = if (known != null) ({ onItemClick(known.id) }) else null,
                    modifier = Modifier
                        .widthIn(max = AppDimens.MaxContentWidth)
                        .fillMaxWidth()
                        .testTag("patch_item_${ic.itemId}")
                )
            }
        }

        val otherCards = listOfNotNull(
            data.battlefieldChanges.takeIf { it.isNotEmpty() }?.let {
                Triple("$tabPrefix:battlefield", R.string.patch_card_battlefield, it.joinToString("\n• ", prefix = "• "))
            },
            data.systemChanges.takeIf { it.isNotEmpty() }?.let {
                Triple("$tabPrefix:system", R.string.patch_card_system, it.joinToString("\n• ", prefix = "• "))
            },
            data.equipmentChanges.takeIf { it.isNotEmpty() }?.let {
                Triple("$tabPrefix:equipment", R.string.patch_card_equipment, it.joinToString("\n• ", prefix = "• "))
            },
            data.metaNotes.takeIf { it.isNotBlank() }?.let {
                Triple("$tabPrefix:meta", R.string.patch_card_meta_notes, it)
            }
        )
        items(items = otherCards, key = { it.first }, contentType = { "card" }) { (key, titleRes, body) ->
            PatchCard(
                title = stringResource(titleRes),
                body = body,
                expanded = key !in collapsedKeys,
                onToggle = { toggleKey(key) },
                modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()
            )
        }

        if (state.metaLaneGroups.isNotEmpty()) {
            val metaLaneKey = "$tabPrefix:meta-lane"
            val metaLaneBody = state.metaLaneGroups.joinToString("\n") { group ->
                "${group.laneLabel}: " + group.heroes.joinToString(", ") { h ->
                    if (h.hasLiveStats) "${h.name} ${percentText(h.winRate)}" else h.name
                }
            }
            item(key = metaLaneKey, contentType = "card") {
                PatchCard(
                    title = stringResource(R.string.patch_card_meta_by_lane, notes.shortVersion),
                    body = metaLaneBody,
                    expanded = metaLaneKey !in collapsedKeys,
                    onToggle = { toggleKey(metaLaneKey) },
                    modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()
                )
            }
        }

        if (state.coverageRows.isNotEmpty()) {
            item(key = "$tabPrefix:coverage", contentType = "coverage") {
                Column(modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()) {
                    OverlayCoverageCard(shortVersion = notes.shortVersion, rows = state.coverageRows)
                }
            }
        }

        if (tab.kind == PatchTabDescriptor.Kind.CURRENT && data.roamGuideLink.isNotBlank()) {
            val roamKey = "$tabPrefix:roam-guide"
            item(key = roamKey, contentType = "card") {
                PatchCard(
                    title = stringResource(R.string.patch_card_roam_guide),
                    body = data.roamGuideLink,
                    expanded = roamKey !in collapsedKeys,
                    onToggle = { toggleKey(roamKey) },
                    modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()
                )
            }
        }

        if (state.footerLines.isNotEmpty()) {
            item(key = "$tabPrefix:footer", contentType = "footer") {
                Text(
                    text = state.footerLines.joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .widthIn(max = AppDimens.MaxContentWidth)
                        .fillMaxWidth()
                        .padding(top = AppDimens.Space4)
                )
            }
        }
    }
}

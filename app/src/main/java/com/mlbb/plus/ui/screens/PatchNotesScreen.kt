package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppTextButton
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
import java.util.Locale
import kotlinx.coroutines.launch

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

    val collapsedSaver = remember {
        listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })
    }
    var collapsedKeys by rememberSaveable(tab.id, stateSaver = collapsedSaver) { mutableStateOf(emptySet()) }
    var footerExpanded by rememberSaveable(tab.id) { mutableStateOf(false) }
    var requestedFilterId by rememberSaveable(tab.id) { mutableStateOf(PATCH_FILTER_ALL) }
    val activeFilterId = if (state.filterBuckets.any { it.id == requestedFilterId }) requestedFilterId else PATCH_FILTER_ALL
    val activeToken = state.filterBuckets.firstOrNull { it.id == activeFilterId }?.token

    val visibleHeroes = remember(state.heroCards, activeToken) {
        if (activeToken == null) state.heroCards else state.heroCards.filter { activeToken in it.tokens }
    }
    val visibleItems = remember(state.itemCards, activeToken) {
        if (activeToken == null) state.itemCards else state.itemCards.filter { activeToken in it.tokens }
    }

    val toggleKey: (String) -> Unit = remember(tab.id) {
        { key ->
            collapsedKeys = if (key in collapsedKeys) collapsedKeys - key else collapsedKeys + key
        }
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showTabs = tabs.size > 1
    val highlight = state.highlight
    val showHighlight = highlight != null
    // The HEADLINE story borrows the first bullet, so glance/Highlights cards show the rest.
    val glanceHighlights = if (highlight?.kind == PatchHighlightKind.HEADLINE) {
        state.highlights.drop(1)
    } else {
        state.highlights
    }
    val showAtAGlance = state.quickJumpGroups.isNotEmpty()
    val showHighlightsOnly = !showAtAGlance && glanceHighlights.isNotEmpty()
    val showFilterChips = state.filterBuckets.size > 2
    val hasNoEntityChanges = state.heroCards.isEmpty() && state.itemCards.isEmpty()
    val filterMatchedNothing = !hasNoEntityChanges && visibleHeroes.isEmpty() && visibleItems.isEmpty()

    // Jump indexes for jumpToKey: fixed section keys are identical in both views, hero/item
    // keys differ per view, and tail keys mirror every card rendered after the item list so
    // any target — including the highlight card's Battlefield/System link — resolves to the
    // correct LazyColumn index.
    val fixedKeys = remember(
        showTabs, showHighlight, tab.isEventOnly, state.summaryKey, state.warningBody,
        showAtAGlance, showHighlightsOnly, showFilterChips, hasNoEntityChanges,
        filterMatchedNothing, tabPrefix
    ) {
        buildList {
            if (showTabs) add("tabs")
            if (showHighlight) add("$tabPrefix:highlight")
            if (tab.isEventOnly) add("$tabPrefix:event")
            add(state.summaryKey)
            if (state.warningBody.isNotBlank()) add("$tabPrefix:warning")
            if (showAtAGlance) add("$tabPrefix:glance")
            if (showHighlightsOnly) add("$tabPrefix:highlights")
            if (showFilterChips) add("$tabPrefix:filters")
            if (hasNoEntityChanges) add("$tabPrefix:empty")
            if (filterMatchedNothing) add("$tabPrefix:filter-empty")
        }
    }

    val tailKeys = remember(
        data.battlefieldChanges, data.systemChanges, data.equipmentChanges, data.metaNotes,
        state.metaLaneGroups, state.coverageRows, state.footerLines, tabPrefix
    ) {
        buildList {
            if (data.battlefieldChanges.isNotEmpty()) add("$tabPrefix:battlefield")
            if (data.systemChanges.isNotEmpty()) add("$tabPrefix:system")
            if (data.equipmentChanges.isNotEmpty()) add("$tabPrefix:equipment")
            if (data.metaNotes.isNotBlank()) add("$tabPrefix:meta")
            if (state.metaLaneGroups.isNotEmpty()) add("$tabPrefix:meta-lane")
            if (state.coverageRows.isNotEmpty()) add("$tabPrefix:coverage")
            if (state.footerLines.isNotEmpty()) add("$tabPrefix:footer")
        }
    }

    val heroKeys = remember(visibleHeroes) { visibleHeroes.map { it.key } }
    val itemKeys = remember(visibleItems) { visibleItems.map { it.key } }
    val allHeroKeys = remember(state.heroCards) { state.heroCards.map { it.key } }
    val allItemKeys = remember(state.itemCards) { state.itemCards.map { it.key } }

    val itemKeyOrder = remember(fixedKeys, tailKeys, heroKeys, itemKeys, tabPrefix) {
        buildList {
            addAll(fixedKeys)
            if (heroKeys.isNotEmpty()) {
                add("$tabPrefix:hero-header")
                addAll(heroKeys)
            }
            if (itemKeys.isNotEmpty()) {
                add("$tabPrefix:item-header")
                addAll(itemKeys)
            }
            addAll(tailKeys)
        }
    }

    val unfilteredKeyOrder = remember(fixedKeys, tailKeys, allHeroKeys, allItemKeys, tabPrefix) {
        buildList {
            addAll(fixedKeys)
            if (allHeroKeys.isNotEmpty()) {
                add("$tabPrefix:hero-header")
                addAll(allHeroKeys)
            }
            if (allItemKeys.isNotEmpty()) {
                add("$tabPrefix:item-header")
                addAll(allItemKeys)
            }
            addAll(tailKeys)
        }
    }

    val jumpToKey: (String) -> Unit = { targetKey ->
        collapsedKeys = collapsedKeys - targetKey
        val clearingFilter = activeFilterId != PATCH_FILTER_ALL && targetKey !in itemKeyOrder
        if (clearingFilter) requestedFilterId = PATCH_FILTER_ALL
        val targetIndex = (if (clearingFilter) unfilteredKeyOrder else itemKeyOrder).indexOf(targetKey)
        if (targetIndex >= 0) {
            scope.launch { listState.animateScrollToItem(targetIndex) }
        }
    }

    val noDetailsText = stringResource(R.string.patch_no_additional_details)
    val defaultSummaryText = stringResource(R.string.patch_default_summary)
    val inspectHeroText = stringResource(R.string.patch_inspect_hero)
    val inspectItemText = stringResource(R.string.patch_inspect_item)
    val heroFallbackText = stringResource(R.string.patch_fallback_hero)
    val itemFallbackText = stringResource(R.string.patch_fallback_item)
    val noticeLabel = stringResource(R.string.patch_badge_notice)
    val contentMod = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth()

    LazyColumn(
        state = listState,
        modifier = modifier.testTag("patch_notes_list"),
        contentPadding = PaddingValues(AppDimens.Space16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
    ) {
        if (showTabs) {
            item(key = "tabs", contentType = "tabs") {
                Column(modifier = contentMod) {
                    PatchTabRow(tabs = tabs, selectedTab = tab, onSelect = { requestedTabId = it.id })
                }
            }
        }

        // First card: the lead story chosen by the PatchHighlightKind hierarchy.
        val leadHighlight = highlight
        if (leadHighlight != null) {
            item(key = "$tabPrefix:highlight", contentType = "highlight") {
                PatchHighlightCard(
                    highlight = leadHighlight,
                    onJump = leadHighlight.jumpKey?.let { target -> { jumpToKey(target) } },
                    modifier = contentMod.testTag("patch_highlight")
                )
            }
        }

        if (tab.isEventOnly) {
            val eventKey = "$tabPrefix:event"
            item(key = eventKey, contentType = "card") {
                val liveLine = stringResource(R.string.patch_event_live_line, tab.eventLivePatch)
                val emptyDetails = stringResource(R.string.patch_event_empty_details)
                val eventBody = buildString {
                    append(liveLine)
                    if (tab.eventNotes.isNotEmpty()) append("\n" + tab.eventNotes.joinToString("\n• ", prefix = "• "))
                    else append("\n$emptyDetails")
                }
                PatchCard(
                    title = stringResource(R.string.patch_card_nov01_event),
                    body = eventBody,
                    expanded = eventKey !in collapsedKeys,
                    onToggle = { toggleKey(eventKey) },
                    modifier = contentMod
                )
            }
        }

        item(key = state.summaryKey, contentType = "card") {
            PatchCard(
                title = state.summaryTitle,
                body = state.summaryBody.ifBlank { defaultSummaryText },
                expanded = state.summaryKey !in collapsedKeys,
                onToggle = { toggleKey(state.summaryKey) },
                modifier = contentMod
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
                    modifier = contentMod
                )
            }
        }

        if (showAtAGlance) {
            item(key = "$tabPrefix:glance", contentType = "glance") {
                AtAGlanceCard(
                    groups = state.quickJumpGroups,
                    heroCount = state.heroCards.size,
                    itemCount = state.itemCards.size,
                    highlights = glanceHighlights,
                    onJumpToKey = jumpToKey,
                    modifier = contentMod
                )
            }
        } else if (showHighlightsOnly) {
            val hlKey = "$tabPrefix:highlights"
            item(key = hlKey, contentType = "card") {
                PatchCard(
                    title = stringResource(R.string.patch_card_highlights),
                    body = glanceHighlights.joinToString("\n• ", prefix = "• "),
                    expanded = hlKey !in collapsedKeys,
                    onToggle = { toggleKey(hlKey) },
                    modifier = contentMod
                )
            }
        }

        if (showFilterChips) {
            item(key = "$tabPrefix:filters", contentType = "filters") {
                PatchFilterChipRow(
                    buckets = state.filterBuckets,
                    selectedId = activeFilterId,
                    onSelect = { requestedFilterId = it },
                    modifier = contentMod
                )
            }
        }

        if (hasNoEntityChanges) {
            item(key = "$tabPrefix:empty", contentType = "empty") {
                PatchEmptyStateCard(message = stringResource(R.string.patch_empty_changes), modifier = contentMod)
            }
        } else if (filterMatchedNothing) {
            item(key = "$tabPrefix:filter-empty", contentType = "empty") {
                PatchEmptyStateCard(
                    message = stringResource(R.string.patch_filter_empty),
                    actionLabel = stringResource(R.string.patch_filter_show_all),
                    onAction = { requestedFilterId = PATCH_FILTER_ALL },
                    modifier = contentMod
                )
            }
        }

        if (visibleHeroes.isNotEmpty()) {
            item(key = "$tabPrefix:hero-header", contentType = "header") {
                val heroKeys = visibleHeroes.map { it.key }
                val allCollapsed = heroKeys.all { it in collapsedKeys }
                Row(
                    modifier = contentMod,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader(
                        title = stringResource(R.string.patch_section_hero_changes, visibleHeroes.size),
                        modifier = Modifier.weight(1f)
                    )
                    if (visibleHeroes.size >= 3) {
                        AppTextButton(
                            onClick = {
                                collapsedKeys = if (allCollapsed) collapsedKeys - heroKeys.toSet() else collapsedKeys + heroKeys.toSet()
                            },
                            modifier = Modifier.testTag("patch_bulk_toggle")
                        ) {
                            Text(
                                text = stringResource(
                                    if (allCollapsed) R.string.patch_expand_all else R.string.patch_collapse_all
                                )
                            )
                        }
                    }
                }
            }
            items(items = visibleHeroes, key = { it.key }, contentType = { "hero_card" }) { card ->
                val ch = card.change
                val known = card.hero
                val accent = patchTokenColor(card.primaryToken)
                val showCustomTitle = ch.title.isNotBlank() && !ch.title.trim().equals(ch.type.trim(), ignoreCase = true)
                PatchCard(
                    title = ch.heroName.ifBlank { heroFallbackText },
                    subtitle = card.metaLine.ifBlank { null },
                    body = "",
                    expanded = card.key !in collapsedKeys,
                    onToggle = { toggleKey(card.key) },
                    badgeLabel = card.typeLabel,
                    badgeColor = accent,
                    secondaryAccentColor = card.secondaryToken?.let { patchTokenColor(it) },
                    badgeIcon = patchTokenIcon(card.primaryToken),
                    portrait = { PatchHeroPortrait(card) },
                    linkHint = if (known != null) inspectHeroText else null,
                    inspectTag = if (known != null) "patch_hero_${ch.heroId}_inspect" else null,
                    onClick = if (known != null) ({ onHeroClick(known.id) }) else null,
                    backdrop = if (known != null) {
                        {
                            HeroWallpaperBackdrop(
                                hero = known,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(108.dp),
                                fadeBottom = true
                            )
                        }
                    } else null,
                    expandedContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space10)) {
                            if (card.resolvedSkills.isNotEmpty()) {
                                AffectedSkillsRow(skills = card.resolvedSkills, accentColor = accent)
                            }
                            PatchDiffBulletList(
                                title = ch.title.takeIf { showCustomTitle },
                                changes = ch.changes,
                                impact = ch.impact,
                                emptyText = noDetailsText
                            )
                        }
                    },
                    modifier = contentMod.testTag("patch_hero_${ch.heroId}")
                )
            }
        }

        if (visibleItems.isNotEmpty()) {
            item(key = "$tabPrefix:item-header", contentType = "header") {
                SectionHeader(
                    title = stringResource(R.string.patch_section_item_changes, visibleItems.size),
                    modifier = contentMod
                )
            }
            items(items = visibleItems, key = { it.key }, contentType = { "item_card" }) { card ->
                val ic = card.change
                val known = card.item
                PatchCard(
                    title = ic.itemName.ifBlank { itemFallbackText },
                    body = "",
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
                    expandedContent = {
                        PatchDiffBulletList(changes = ic.changes, emptyText = noDetailsText)
                    },
                    modifier = contentMod.testTag("patch_item_${ic.itemId}")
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
                modifier = contentMod
            )
        }

        if (state.metaLaneGroups.isNotEmpty()) {
            item(key = "$tabPrefix:meta-lane", contentType = "meta_lane") {
                MetaByLaneCard(
                    shortVersion = notes.shortVersion,
                    groups = state.metaLaneGroups,
                    onHeroClick = onHeroClick,
                    modifier = contentMod
                )
            }
        }

        if (state.coverageRows.isNotEmpty()) {
            item(key = "$tabPrefix:coverage", contentType = "coverage") {
                Column(modifier = contentMod) {
                    OverlayCoverageCard(shortVersion = notes.shortVersion, rows = state.coverageRows)
                }
            }
        }

        if (state.footerLines.isNotEmpty()) {
            item(key = "$tabPrefix:footer", contentType = "footer") {
                PatchCard(
                    title = stringResource(R.string.patch_card_source),
                    body = state.footerLines.joinToString("\n"),
                    expanded = footerExpanded,
                    onToggle = { footerExpanded = !footerExpanded },
                    modifier = contentMod.testTag("patch_source_card")
                )
            }
        }
    }
}

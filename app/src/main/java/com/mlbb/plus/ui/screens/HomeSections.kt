package com.mlbb.plus.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
import com.mlbb.plus.ui.BackgroundStartSettings
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroPick
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme

/**
 * Feature-private sections of the Home screen, split out of `HomeScreen.kt`.
 *
 * Home answers three questions in order — *am I set up?* (a checklist card), *what is my plan?*
 * (one plan card: selection, briefing, picks, loadout) and *what do I do minute by minute?* (the
 * game-plan accordions) — with the launch action pinned in a bar that states what will launch.
 *
 * The panels are `internal` rather than `private` so tests in this package can render one panel
 * against injected guide data.
 */

/** Widest a prose block gets inside a card; beyond this a line stops being comfortable to read. */
internal val HOME_PROSE_MAX_WIDTH = 640.dp

/** One option in a [HomeChoiceGroup]: the stable id the screen stores, and its display label. */
internal data class HomeChoice(val id: String, val label: String)

/**
 * Single-select control used for Position and Playstyle.
 *
 * A wrapping row of segments — one boundary per control, the selected segment filled with the
 * brand container colour and marked with a check, so selection never rests on colour alone. The
 * container is a `selectableGroup` and every segment is `selectable` with [Role.RadioButton], so
 * TalkBack announces "2 of 5, selected" and a single tap changes the value (the dropdowns this
 * replaced cost two taps and hid the other options).
 *
 * A wrapping row rather than a connected button group: Roam ships six playstyles (the connected
 * guidance carries five), and one control shape for both selectors beats a selector that changes
 * shape depending on which role is selected. Recorded in `screens.md` §3 and the plan.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeChoiceGroup(
    labelRes: Int,
    options: List<HomeChoice>,
    selectedId: String,
    onSelect: (String) -> Unit,
    groupTag: String,
    itemTag: (String) -> String,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    if (options.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .testTag(groupTag),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            options.forEach { choice ->
                HomeChoiceSegment(
                    choice = choice,
                    selected = choice.id == selectedId,
                    onClick = { if (choice.id != selectedId) onSelect(choice.id) },
                    tag = itemTag(choice.id)
                )
            }
        }
    }
}

@Composable
private fun HomeChoiceSegment(
    choice: HomeChoice,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val content = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onSurface
    Surface(
        modifier = Modifier
            .heightIn(min = AppDimens.TouchTargetMin)
            .clip(AppShapes.Chip)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag(tag),
        shape = AppShapes.Chip,
        color = container,
        contentColor = content,
        border = BorderStroke(
            1.dp,
            if (selected) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = AppDimens.TouchTargetMin)
                .padding(horizontal = AppDimens.Space12, vertical = AppDimens.Space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space4)
        ) {
            if (selected) {
                AppIcon(
                    icon = AppIcons.Check,
                    contentDescription = null,
                    tint = content,
                    size = AppDimens.IconSizeSmall
                )
            }
            Text(
                text = choice.label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Install/permission state, kept out of the plan card.
 *
 * One row per *unmet* item, each with the action that fixes it. When setup is complete, the card
 * disappears because the pinned launch action already communicates readiness.
 */
@Composable
internal fun HomeSetupCard(
    overlayGranted: Boolean,
    batteryUnrestricted: Boolean,
    onLaunchWidget: () -> Unit,
    onBackgroundStartReturned: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = AppTheme.colors
    val context = LocalContext.current
    // Fires when the player returns from the autostart / battery settings screen the row opens.
    val backgroundStartLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { onBackgroundStartReturned() }

    val overlayPending = !overlayGranted
    val batteryPending = !batteryUnrestricted

    // When everything is ready, the pinned launch action already says so. Avoid spending the
    // first viewport on a second success message; keep this card for actionable setup only.
    if (!overlayPending && !batteryPending) return

    val hairline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = HOME_TILE_CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, hairline)
    ) {
        Column(
            modifier = Modifier.padding(AppDimens.Space16),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(HOME_ICON_TILE_SHAPE)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    AppIcon(
                        icon = AppIcons.TriangleExclamation,
                        contentDescription = null,
                        tint = ext.warning,
                        size = AppDimens.IconSizeSmall
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                    Text(
                        text = stringResource(R.string.home_setup_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = stringResource(R.string.home_setup_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (overlayPending) {
                HomeSetupRow(
                    // The launch handler already routes a missing permission to the guided setup
                    // screen, which is the one place that walks through 'Display over other apps'.
                    icon = AppIcons.MobileScreenButton,
                    labelRes = R.string.home_setup_overlay,
                    onAction = onLaunchWidget,
                    tag = "home_setup_overlay"
                )
            }

            if (overlayPending && batteryPending) {
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            }

            if (batteryPending) {
                HomeSetupRow(
                    icon = AppIcons.Bolt,
                    labelRes = R.string.home_setup_battery,
                    onAction = {
                        BackgroundStartSettings.launchBackgroundStart(context) { intent ->
                            backgroundStartLauncher.launch(intent)
                        }
                    },
                    tag = "home_setup_battery"
                )
            }
        }
    }
}

/** One unmet setup row: icon, short label, and the action that resolves it. */
@Composable
private fun HomeSetupRow(
    icon: ImageVector,
    labelRes: Int,
    onAction: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AppDimens.TouchTargetMin)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
    ) {
        AppIcon(
            icon = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            size = AppDimens.IconSizeSmall
        )
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        val fixContentDescription = stringResource(
            R.string.home_setup_fix_named,
            stringResource(labelRes)
        )
        AppTextButton(
            onClick = onAction,
            modifier = Modifier.semantics { contentDescription = fixContentDescription }
        ) {
            Text(
                text = stringResource(R.string.home_setup_fix),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/**
 * The plan: what is selected, what it means this game, and what to build.
 *
 * One card and one boundary level — no gradient strip, no gold border, no gold title. Gold is
 * reserved for interaction (the selected segment, the fix/link actions, the primary button), so
 * the card reads as content and the two controls read as things you can press.
 */
@Composable
internal fun HomePlanCard(
    selectedRole: String,
    selectedRoleType: String,
    roles: List<String>,
    typeIds: List<String>,
    guide: GuideFile?,
    guideType: GuideType?,
    livePatch: String,
    heroesById: Map<Int, Hero>,
    onRoleChange: (String) -> Unit,
    onRoleTypeChange: (String) -> Unit,
    onHeroClick: (Int) -> Unit,
    onOpenDataStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val guidePatch = guide?.patch?.substringBefore("-")?.ifBlank { livePatch } ?: livePatch
    val guideStale = guide != null && guide.patch.isNotBlank() && livePatch.isNotBlank() &&
        guide.patch.substringBefore("-") != livePatch

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.CardLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(AppDimens.Space16),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
                Text(
                    text = stringResource(R.string.home_role_guide, selectedRole),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Two lines, never one: a long role name at 200% text must wrap, not truncate.
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                    Text(
                        text = stringResource(R.string.home_plan_patch, guidePatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val updated = guide?.updated?.trim().orEmpty()
                    if (updated.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.home_plan_updated, updated),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (guide != null && guideStale) {
                StaleGuideNotice(
                    guidePatch = guide.patch.ifBlank { livePatch },
                    livePatch = livePatch,
                    onOpenDataStatus = onOpenDataStatus
                )
            }

            // The position selector is never hidden: a role whose guide file is missing must still
            // be one tap away from a role that has one, or the missing-guide state would trap the
            // reader on the screen that just told them the guide is missing.
            HomeRoleSelectors(
                selectedRole = selectedRole,
                selectedRoleType = selectedRoleType,
                roles = roles,
                typeIds = typeIds,
                typeLabelFor = { typeId -> guide?.type(typeId)?.shortLabel ?: typeId },
                onRoleChange = onRoleChange,
                onRoleTypeChange = onRoleTypeChange
            )

            when {
                guide == null -> HomePlanEmpty(selectedRole = selectedRole)
                guideType != null -> {
                    // Keep the first view to one plain-language takeaway. Competitive detail is
                    // still here, but users choose when they want the longer briefing.
                    val quickSummary = guideType.blurb.ifBlank { guideType.playstyle }
                    if (quickSummary.isNotBlank()) {
                        Text(
                            text = quickSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
                        )
                    }
                    HomeDisclosureCard(
                        title = stringResource(R.string.home_details_title),
                        subtitle = stringResource(R.string.home_details_subtitle),
                        cardTag = "home_plan_details",
                        toggleTag = "home_plan_details_toggle",
                        bodyTag = "home_plan_details_body",
                        stateKey = "details:${guide.role}:${guideType.id}",
                        headerMinHeight = 56.dp
                    ) {
                        if (guideType.playstyle.isNotBlank() && guideType.playstyle != quickSummary) {
                            Text(
                                text = guideType.playstyle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
                            )
                        }
                        GuideTypeBriefing(
                            guideType = guideType,
                            heroesById = heroesById,
                            onHeroClick = onHeroClick,
                            onOpenDataStatus = onOpenDataStatus,
                            roleKey = guide.role
                        )
                    }
                }
            }
        }
    }
}

/**
 * Missing guide: what is missing *and* what still works. A one-sentence notice read as an error;
 * this is a state of the data, and the overlay the screen launches is unaffected by it.
 */
@Composable
private fun HomePlanEmpty(selectedRole: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_empty_plan"),
        verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                icon = AppIcons.BookOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                size = AppDimens.IconSize
            )
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = stringResource(R.string.home_empty_title, selectedRole.lowercase()),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.home_empty_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        listOf(
            R.string.home_empty_bullet_timer,
            R.string.home_empty_bullet_spells,
            R.string.home_empty_bullet_guide
        ).forEach { bullet ->
            Text(
                text = stringResource(R.string.bullet_item, stringResource(bullet)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
            )
        }
    }
}

/** Stale guide warning as an inline notice row, not a badge: text, icon and the data-status link. */
@Composable
private fun StaleGuideNotice(
    guidePatch: String,
    livePatch: String,
    onOpenDataStatus: () -> Unit
) {
    val ext = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_guide_stale_notice"),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
        verticalAlignment = Alignment.Top
    ) {
        AppIcon(
            icon = AppIcons.TriangleExclamation,
            contentDescription = null,
            tint = ext.warning,
            size = AppDimens.IconSizeSmall
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
        ) {
            Text(
                text = stringResource(R.string.home_plan_stale, guidePatch, livePatch),
                style = MaterialTheme.typography.bodySmall,
                color = ext.warning
            )
            ApiSourceLink(
                onOpenDataStatus = onOpenDataStatus,
                modifier = Modifier.testTag("home_stale_api_source")
            )
        }
    }
}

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
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
                items(guideType.heroes.size) { index ->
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

private val HOME_TILE_CARD_SHAPE = RoundedCornerShape(18.dp)
private val HOME_ICON_TILE_SHAPE = RoundedCornerShape(10.dp)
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
    val hairline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Surface(
        onClick = entry.onClick,
        modifier = modifier
            .testTag(entry.tag)
            .semantics { role = Role.Button },
        shape = HOME_TILE_CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, hairline)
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
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(HOME_ICON_TILE_SHAPE)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    AppIcon(
                        icon = entry.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = AppDimens.IconSizeSmall
                    )
                }
                if (entry.badgeText != null) {
                    val pillDesc = entry.badgeDescription
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, hairline),
                        modifier = if (pillDesc != null) {
                            Modifier.semantics { contentDescription = pillDesc }
                        } else {
                            Modifier
                        }
                    ) {
                        Text(
                            text = entry.badgeText,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(
                                horizontal = AppDimens.Space8,
                                vertical = AppDimens.Space2
                            )
                        )
                    }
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

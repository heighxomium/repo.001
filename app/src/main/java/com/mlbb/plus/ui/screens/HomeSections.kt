package com.mlbb.plus.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.BackgroundStartSettings
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideTimelineStep
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroPick
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons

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

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.CardLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(AppDimens.Space16),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(
                    icon = AppIcons.TriangleExclamation,
                    contentDescription = null,
                    tint = ext.warning,
                    size = AppDimens.IconSizeSmall
                )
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

            if (batteryPending) {
                HomeSetupRow(
                    icon = AppIcons.Bolt,
                    labelRes = R.string.home_setup_battery,
                    onAction = {
                        val screen = BackgroundStartSettings.resolveBackgroundStart(context)
                        runCatching { backgroundStartLauncher.launch(screen.intent) }
                            .onFailure {
                                // Last resort on exotic OEM builds that throw on start: the
                                // app-info page is a system, always-exported screen.
                                runCatching {
                                    context.startActivity(BackgroundStartSettings.appDetailsIntent(context))
                                }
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

            if (guide == null) {
                HomePlanEmpty(selectedRole = selectedRole)
            } else {
                if (guideType != null) {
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

/** Mechanics notes and the guide-wide rules of thumb, behind the same accordion as the phases. */
@Composable
internal fun MechanicsCard(guide: GuideFile, role: String, livePatch: String) {
    val patch = guide.patch.substringBefore("-").ifBlank { livePatch }
    HomeDisclosureCard(
        title = stringResource(R.string.home_mechanics_title, role.lowercase()),
        subtitle = stringResource(R.string.home_plan_patch, patch),
        cardTag = "home_mechanics",
        toggleTag = "home_mechanics_toggle",
        bodyTag = "home_mechanics_body",
        stateKey = guide.role,
        headerMinHeight = 56.dp
    ) {
        guide.mechanics.forEach { note ->
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = note.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = note.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
                )
            }
        }
        if (guide.globalRules.isNotEmpty()) {
            HomeSubheading(stringResource(R.string.home_rules_title))
            guide.globalRules.forEach { rule ->
                Text(
                    text = stringResource(R.string.bullet_item, rule),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
                )
            }
        }
    }
}

internal fun hasHomeStrategy(guide: GuideFile?, guideType: GuideType?): Boolean =
    guideType?.steps?.isNotEmpty() == true ||
        guide?.let { it.mechanics.isNotEmpty() || it.globalRules.isNotEmpty() } == true

/**
 * One optional entry point for the longer in-game reference. The collapsed Home view stays focused
 * on choosing a role and launching; experienced players can open this for the timeline and notes.
 */
@Composable
internal fun HomeStrategyDisclosure(
    guide: GuideFile?,
    guideType: GuideType?,
    role: String,
    livePatch: String
) {
    val hasTimeline = guideType?.steps?.isNotEmpty() == true
    val hasMechanics = guide?.let { it.mechanics.isNotEmpty() || it.globalRules.isNotEmpty() } == true
    if (!hasHomeStrategy(guide, guideType)) return

    HomeDisclosureCard(
        title = stringResource(R.string.home_strategy_title),
        subtitle = stringResource(R.string.home_strategy_subtitle),
        cardTag = "home_strategy_details",
        toggleTag = "home_strategy_details_toggle",
        bodyTag = "home_strategy_details_body",
        stateKey = "strategy:${guide?.role.orEmpty()}:${guideType?.id.orEmpty()}",
        headerMinHeight = 56.dp
    ) {
        if (hasTimeline) GuideTimelineSection(guide = guide, guideType = guideType)
        if (hasMechanics && guide != null) {
            MechanicsCard(guide = guide, role = role, livePatch = livePatch)
        }
    }
}

/**
 * The selected type's timeline as phase accordions, with a three-bullet TLDR on top.
 *
 * The steps were previously only rendered by the floating overlay; Home showed the briefing
 * (win/lose conditions, picks, loadout) but never the game-by-game plan behind it. Grouping is
 * over the published `phase` values in first-appearance order (the steps arrive sorted by start
 * time), and every line the accordions and the TLDR show is a selection over fields the guide
 * assets already carry — `decision`, `vision`, `checklist`, `dont`, the rules of thumb — so no
 * copy is authored here. A final accordion gathers every step's `dont` as the type's common
 * mistakes. Collapsed by default like the other disclosure cards — the headers carry the phase
 * name, its clock range and its step count, so the collapsed column is a readable outline; the
 * choice is saveable and keyed by role, type and phase so switching guides never leaks another
 * type's open state.
 */
@Composable
internal fun GuideTimelineSection(guide: GuideFile?, guideType: GuideType?) {
    if (guideType == null || guideType.steps.isEmpty()) return
    val roleKey = guide?.role.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
        HomeSectionTitle(
            titleRes = R.string.home_guide_game_plan,
            trailing = pluralStringResource(R.plurals.home_phase_steps, guideType.steps.size, guideType.steps.size)
        )

        val bullets = guideTldrBullets(guide, guideType)
        if (bullets.isNotEmpty()) {
            // The "if you read one thing" surface: a filled container, no border, so it is
            // distinguishable from the accordions below by weight rather than by another outline.
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_guide_tldr"),
                shape = AppShapes.Card,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Column(
                    modifier = Modifier.padding(AppDimens.Space16),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                ) {
                    Text(
                        text = stringResource(R.string.summary_tldr),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    // Glyph and text stay separate nodes: the bullet is decoration, the bullet
                    // text is the sentence a reader (and a test) quotes back.
                    bullets.forEach { bullet ->
                        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = bullet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
                            )
                        }
                    }
                }
            }
        }

        guideType.stepsByPhase().forEach { (phase, phaseSteps) ->
            val slug = guidePhaseSlug(phase)
            HomeDisclosureCard(
                title = phase,
                subtitle = guidePhaseSubtitle(
                    phaseSteps,
                    pluralStringResource(R.plurals.home_phase_steps, phaseSteps.size, phaseSteps.size)
                ),
                cardTag = "home_guide_phase_$slug",
                toggleTag = "home_guide_phase_${slug}_toggle",
                bodyTag = "home_guide_phase_${slug}_body",
                stateKey = "$roleKey:${guideType.id}:$slug",
                marker = guidePhaseMarker(phaseSteps)
            ) {
                phaseSteps.forEach { step -> GuideStepRow(step) }
            }
        }

        val donts = guideType.steps.map { step -> step.dont.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (donts.isNotEmpty()) {
            HomeDisclosureCard(
                title = stringResource(R.string.kb_common_mistakes),
                subtitle = pluralStringResource(R.plurals.home_guide_mistakes_count, donts.size, donts.size),
                cardTag = "home_guide_mistakes",
                toggleTag = "home_guide_mistakes_toggle",
                bodyTag = "home_guide_mistakes_body",
                stateKey = "$roleKey:${guideType.id}:mistakes"
            ) {
                donts.forEach { dont ->
                    Text(
                        text = stringResource(R.string.bullet_item, dont),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
                    )
                }
            }
        }
    }
}

/** Steps grouped by their published phase, in first-appearance (timeline) order. */
internal fun GuideType.stepsByPhase(): List<Pair<String, List<GuideTimelineStep>>> {
    val grouped = LinkedHashMap<String, MutableList<GuideTimelineStep>>()
    steps.forEach { step ->
        val phase = step.phase.ifBlank { "Timeline" }
        grouped.getOrPut(phase) { mutableListOf() }.add(step)
    }
    return grouped.entries.map { entry -> entry.key to entry.value.toList() }
}

/** "Mid Game / Third Turtle" -> "mid_game_third_turtle", for stable test tags. */
internal fun guidePhaseSlug(phase: String): String =
    phase.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

/**
 * The TLDR is a selection, not authored copy: the first decision the timeline calls for, the
 * first vision priority, and the first rule of thumb, falling back to the first checklist item.
 * At most three bullets, de-duplicated; fewer when the guide carries fewer.
 */
internal fun guideTldrBullets(guide: GuideFile?, guideType: GuideType): List<String> {
    val steps = guideType.steps
    val candidates = listOf(
        steps.firstOrNull { step -> step.decision.isNotBlank() }?.decision,
        steps.firstOrNull { step -> step.vision.isNotBlank() }?.vision,
        guide?.globalRules?.firstOrNull(),
        steps.firstOrNull { step -> step.checklist.isNotEmpty() }?.checklist?.firstOrNull()
    )
    return candidates
        .filterNotNull()
        .map { text -> text.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(3)
}

/**
 * The phase's start clock ("0:00") — the gutter marker that turns the collapsed accordion column
 * into a timeline. Empty when the steps carry no clock at all, in which case no gutter is drawn.
 */
internal fun guidePhaseMarker(steps: List<GuideTimelineStep>): String =
    steps.firstOrNull()?.timeLabel?.trim()?.substringBefore("-")?.trim().orEmpty()

/**
 * "3 steps • 0:00-0:40 – 1:20-2:00" — the collapsed phase header's summary line.
 *
 * `stepsLabel` is the localized plural ("3 steps"); when it is null the English form is built here,
 * which keeps this helper pure and its unit test unchanged.
 */
internal fun guidePhaseSubtitle(steps: List<GuideTimelineStep>, stepsLabel: String? = null): String {
    if (steps.isEmpty()) return ""
    val count = stepsLabel ?: if (steps.size == 1) "1 step" else "${steps.size} steps"
    val first = steps.first().timeLabel.trim()
    val last = steps.last().timeLabel.trim()
    val range = when {
        first.isEmpty() -> ""
        last.isEmpty() || last == first -> first
        else -> "$first – $last"
    }
    return listOf(count, range).filter { it.isNotEmpty() }.joinToString(" • ")
}

/** One timeline step: clock, instruction, checklist, then the vision/decision/mistake lines. */
@Composable
private fun GuideStepRow(step: GuideTimelineStep) {
    val ext = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
        if (step.timeLabel.isNotBlank()) {
            Text(
                text = step.timeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (step.description.isNotBlank()) {
            Text(
                text = step.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        step.checklist.forEach { item ->
            Text(
                text = stringResource(R.string.bullet_item, item),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        GuideStepLine(labelRes = R.string.home_vision, text = step.vision, color = ext.info)
        GuideStepLine(labelRes = R.string.home_decision, text = step.decision, color = ext.success)
        GuideStepLine(
            labelRes = R.string.home_avoid,
            text = step.dont,
            color = MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun GuideStepLine(labelRes: Int, text: String, color: Color) {
    if (text.isBlank()) return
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

/** A section heading outside the cards: title, optional trailing count, spoken as a heading. */
@Composable
private fun HomeSectionTitle(titleRes: Int, trailing: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
    ) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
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
}

/** Section heading inside an accordion body. */
@Composable
private fun HomeSubheading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() }
    )
}

/**
 * The house disclosure card, shared by the phase accordions and the mechanics card.
 *
 * One focusable header row: the whole row is the target (≥48dp), the chevron is decorative
 * because the row already carries `stateDescription`, and the body animates open and closed with
 * the same duration the chevron rotates over, so the two cannot disagree. The state is keyed by
 * the caller so opening one guide never opens another's section.
 */
@Composable
private fun HomeDisclosureCard(
    title: String,
    subtitle: String,
    cardTag: String,
    toggleTag: String,
    bodyTag: String,
    stateKey: String,
    marker: String? = null,
    headerMinHeight: Dp = AppDimens.TouchTargetMin,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(stateKey) { mutableStateOf(false) }
    val expandedText = stringResource(R.string.state_expanded)
    val collapsedText = stringResource(R.string.state_collapsed)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "chevron"
    )
    AppCard(modifier = Modifier.testTag(cardTag)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    role = Role.Button
                    stateDescription = if (expanded) expandedText else collapsedText
                }
                .clickable { expanded = !expanded }
                .heightIn(min = headerMinHeight)
                .testTag(toggleTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            if (marker != null) {
                Text(
                    text = marker,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // A gutter, not a fixed column: it grows with the text scale instead of
                    // clipping the clock (WCAG 1.4.4), and every phase shares the same left edge.
                    modifier = Modifier.widthIn(min = 44.dp)
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            AppIcon(
                icon = AppIcons.ChevronDown,
                // Decorative: the row already announces expanded/collapsed, and a described
                // chevron inside a merged clickable row would be announced twice.
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(chevronRotation)
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppDimens.Space8)
                    .testTag(bodyTag),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                content()
            }
        }
    }
}

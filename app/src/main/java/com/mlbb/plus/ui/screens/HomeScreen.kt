package com.mlbb.plus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.util.Locale
import com.mlbb.plus.R
import com.mlbb.plus.ui.rememberIgnoringBatteryOptimizations
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.GradientHairline
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppTheme

/**
 * Home: *am I set up? → what is my plan? → launch it.*
 *
 * Setup state lives in its own checklist card, the plan in a single card, the minute-by-minute
 * game plan in accordions below it, and the launch action in a pinned bar that names the selection
 * it will launch. On an expanded window (>=840dp) the plan and the game plan share a two-pane
 * layout instead of stacking; the launch bar stays pinned in both.
 */
@Composable
fun HomeScreen(
    selectedRole: String,
    guide: GuideFile?,
    patchVersion: String,
    heroesById: Map<Int, Hero>,
    onRoleChange: (String) -> Unit,
    selectedRoleType: String,
    onRoleTypeChange: (String) -> Unit,
    overlayGranted: Boolean,
    overlayRunning: Boolean,
    onLaunchWidget: () -> Unit,
    onBackgroundStartReturned: () -> Unit,
    onHeroClick: (Int) -> Unit,
    onOpenDataStatus: () -> Unit = {},
    liveHeroCount: Int = 0,
    itemCount: Int = 0,
    onOpenHeroes: (() -> Unit)? = null,
    onOpenItems: (() -> Unit)? = null,
    onOpenPatchNotes: (() -> Unit)? = null,
    onOpenKnowledgeBase: (() -> Unit)? = null
) {
    val roles = remember { RoleTypes.roles }
    val typeIds = remember(guide) { guide?.types?.map { it.id }.orEmpty() }
    val shortPatch = patchVersion
    val guideType = guide?.type(selectedRoleType) ?: guide?.types?.firstOrNull()
    // Empty when the role has no guide file: the bar then names the role alone rather than an id.
    val typeLabel = guideType?.shortLabel.orEmpty()
    // Resume-reactive: recomputes when the player returns from the system settings screen, so a
    // satisfied setup row disappears without leaving and re-entering Home.
    val batteryUnrestricted = rememberIgnoringBatteryOptimizations()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        // Title only: the role and patch used to be repeated here and again in the card header,
        // and the screen must answer "what is my plan" once, in the card.
        AppTopBar(
            title = stringResource(R.string.app_name),
            leadingIcon = AppIcons.ShieldHalved
        )

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val hasExplore = onOpenHeroes != null || onOpenItems != null ||
                onOpenPatchNotes != null || onOpenKnowledgeBase != null
            val twoPane = maxWidth >= HOME_TWO_PANE_BREAKPOINT &&
                (hasHomeStrategy(guide, guideType) || hasExplore)
            val margin = if (maxWidth >= HOME_WIDE_MARGIN_BREAKPOINT) {
                AppDimens.ScreenMarginWide
            } else {
                AppDimens.ScreenMargin
            }

            val setup: @Composable () -> Unit = {
                HomeSetupCard(
                    overlayGranted = overlayGranted,
                    batteryUnrestricted = batteryUnrestricted,
                    onLaunchWidget = onLaunchWidget,
                    onBackgroundStartReturned = onBackgroundStartReturned
                )
            }
            val plan: @Composable () -> Unit = {
                HomePlanCard(
                    selectedRole = selectedRole,
                    selectedRoleType = selectedRoleType,
                    roles = roles,
                    typeIds = typeIds,
                    guide = guide,
                    guideType = guideType,
                    livePatch = shortPatch,
                    heroesById = heroesById,
                    onRoleChange = onRoleChange,
                    onRoleTypeChange = onRoleTypeChange,
                    onHeroClick = onHeroClick,
                    onOpenDataStatus = onOpenDataStatus
                )
            }
            val supporting: @Composable () -> Unit = {
                HomeStrategyDisclosure(
                    guide = guide,
                    guideType = guideType,
                    role = selectedRole,
                    livePatch = shortPatch
                )
            }
            val explore: @Composable () -> Unit = {
                HomeExploreSection(
                    liveHeroCount = liveHeroCount,
                    itemCount = itemCount,
                    patchVersion = shortPatch,
                    onOpenHeroes = onOpenHeroes,
                    onOpenItems = onOpenItems,
                    onOpenPatchNotes = onOpenPatchNotes,
                    onOpenKnowledgeBase = onOpenKnowledgeBase
                )
            }

            // The launch bar is a sibling of this scroll viewport, not an overlay, so it can never
            // obscure the last item at any scroll position or text scale (WCAG 2.4.11) — no extra
            // bottom padding is needed to keep content clear of it.
            Column(
                modifier = Modifier
                    .widthIn(max = AppDimens.MaxContentWidth)
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = margin, vertical = AppDimens.Space16),
                verticalArrangement = Arrangement.spacedBy(AppDimens.SectionGap)
            ) {
                if (twoPane) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space24),
                        verticalAlignment = Alignment.Top
                    ) {
                        // Primary pane wider than the supporting one (~490dp vs ~350dp at the
                        // 840dp breakpoint), close to M3's fixed-360dp supporting pane.
                        Column(
                            modifier = Modifier.weight(1.4f),
                            verticalArrangement = Arrangement.spacedBy(AppDimens.SectionGap)
                        ) {
                            setup()
                            plan()
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(AppDimens.SectionGap)
                        ) {
                            supporting()
                            explore()
                        }
                    }
                } else {
                    setup()
                    plan()
                    supporting()
                    explore()
                }
            }
        }

        HomeLaunchBar(
            overlayGranted = overlayGranted,
            overlayRunning = overlayRunning,
            selectedRole = selectedRole,
            typeLabel = typeLabel,
            onLaunchWidget = onLaunchWidget
        )
    }
}

/** Below this width the plan and the game plan stack; at or above it they share a two-pane row. */
private val HOME_TWO_PANE_BREAKPOINT = 840.dp

/** At or above this width Home uses the 24dp expanded margin instead of the 16dp compact one. */
private val HOME_WIDE_MARGIN_BREAKPOINT = 600.dp

/**
 * Position and playstyle, both as single-tap single-select groups.
 *
 * There is no side-by-side-versus-stacked breakpoint any more: each group wraps its own segments,
 * so a narrow window, a long localized playstyle label and 200% text scale all resolve by
 * wrapping rather than by a layout mode the reader can't see.
 */
@Composable
internal fun HomeRoleSelectors(
    selectedRole: String,
    selectedRoleType: String,
    roles: List<String>,
    typeIds: List<String>,
    typeLabelFor: (String) -> String,
    onRoleChange: (String) -> Unit,
    onRoleTypeChange: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
    ) {
        HomeChoiceGroup(
            labelRes = R.string.label_position,
            options = roles.map { HomeChoice(id = it, label = it) },
            selectedId = selectedRole,
            onSelect = onRoleChange,
            groupTag = "home_role_group",
            itemTag = { role -> "home_role_${homeTagId(role)}" }
        )
        if (typeIds.isNotEmpty()) {
            HomeChoiceGroup(
                labelRes = R.string.label_playstyle,
                options = typeIds.map { typeId -> HomeChoice(id = typeId, label = typeLabelFor(typeId)) },
                selectedId = selectedRoleType,
                onSelect = onRoleTypeChange,
                groupTag = "home_playstyle_group",
                itemTag = { typeId -> "home_playstyle_${homeTagId(typeId)}" },
                trailing = pluralStringResource(
                    R.plurals.home_playstyle_types,
                    typeIds.size,
                    typeIds.size
                )
            )
        }
    }
}

/** Guide ids, phase names, and role names as a stable test-tag fragment ("Jungle" -> "jungle"). */
private val HOME_SLUG_REGEX = Regex("[^a-z0-9]+")

internal fun homeSlug(value: String): String =
    value.lowercase(Locale.ROOT).replace(HOME_SLUG_REGEX, "_").trim('_')

private fun homeTagId(value: String): String = homeSlug(value)

/**
 * The pinned launch bar: what will launch, then the one primary action.
 *
 * The context line states the current selection ("Ready — Roam · Initiator") or what is missing
 * ("Finish setup to launch"), so the bar answers "launch *what*" without a trip up the screen, and
 * the running state stays visible after the launch snackbar has auto-dismissed. The tap uses
 * [HapticFeedbackType.Confirm] — a launch is a confirmation, not a long press.
 */
@Composable
internal fun HomeLaunchBar(
    overlayGranted: Boolean,
    overlayRunning: Boolean,
    selectedRole: String,
    typeLabel: String,
    onLaunchWidget: () -> Unit
) {
    val ext = AppTheme.colors
    val haptics = LocalHapticFeedback.current
    val contextText = when {
        !overlayGranted -> stringResource(R.string.home_launch_setup)
        overlayRunning && typeLabel.isNotBlank() ->
            stringResource(R.string.home_launch_running, selectedRole, typeLabel)
        overlayRunning -> stringResource(R.string.home_launch_running_role, selectedRole)
        typeLabel.isNotBlank() -> stringResource(R.string.home_launch_ready, selectedRole, typeLabel)
        else -> stringResource(R.string.home_launch_ready_role, selectedRole)
    }
    val indicator = if (overlayGranted) ext.success else ext.warning

    Column(modifier = Modifier.fillMaxWidth()) {
        // A brand-gradient hairline caps the bar instead of a flat border.
        GradientHairline()
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = AppTheme.colors.headerContainer,
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppDimens.ScreenMargin, vertical = AppDimens.Space12),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .testTag("home_launch_context"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(indicator, CircleShape)
                    )
                    Text(
                        text = contextText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
                AppButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onLaunchWidget()
                    },
                    leadingIcon = AppIcons.Play,
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .testTag("home_launch_button")
                ) {
                    Text(
                        text = stringResource(
                            if (overlayGranted) R.string.action_launch_widget
                            else R.string.action_enable_widget
                        ),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

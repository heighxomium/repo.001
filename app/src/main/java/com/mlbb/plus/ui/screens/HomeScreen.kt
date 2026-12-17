package com.mlbb.plus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.rememberIgnoringBatteryOptimizations
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppTheme
import java.util.Locale

private val HOME_SPOTLIGHT_SHAPE = RoundedCornerShape(22.dp)
private val HOME_DOCK_SHAPE = RoundedCornerShape(24.dp)

/**
 * Home: *active guide spotlight → unmet setup (when needed) → explore → floating launch dock.*
 *
 * Keeps MLBB Plus's own theme colors untouched while using generous whitespace, soft hairline
 * borders, concentric corners, tabular numeric pills, and a clean floating launch dock.
 */
@Composable
fun HomeScreen(
    selectedRole: String,
    selectedRoleTypeLabel: String,
    patchVersion: String,
    overlayGranted: Boolean,
    overlayRunning: Boolean,
    onLaunchWidget: () -> Unit,
    onBackgroundStartReturned: () -> Unit,
    onOpenGuideSettings: (() -> Unit)? = null,
    liveHeroCount: Int = 0,
    itemCount: Int = 0,
    onOpenHeroes: (() -> Unit)? = null,
    onOpenItems: (() -> Unit)? = null,
    onOpenPatchNotes: (() -> Unit)? = null,
    onOpenKnowledgeBase: (() -> Unit)? = null
) {
    // Resume-reactive: recomputes when the player returns from the system settings screen, so a
    // satisfied setup row disappears without leaving and re-entering Home.
    val batteryUnrestricted = rememberIgnoringBatteryOptimizations()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        val margin = if (maxWidth >= HOME_WIDE_MARGIN_BREAKPOINT) {
            AppDimens.ScreenMarginWide
        } else {
            AppDimens.ScreenMargin
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // The scroll area and launch dock are siblings, never overlaid, so the dock can never
            // obscure the last card at any scroll position or text scale (WCAG 2.4.11).
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = AppDimens.MaxContentWidth)
                        .fillMaxWidth()
                        .padding(horizontal = margin)
                        .padding(top = AppDimens.Space16, bottom = AppDimens.Space20),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.SectionGap)
                ) {
                    HomeMasthead(patchVersion = patchVersion)
                    HomeSpotlightCard(
                        selectedRole = selectedRole,
                        typeLabel = selectedRoleTypeLabel,
                        overlayGranted = overlayGranted,
                        overlayRunning = overlayRunning,
                        onOpenGuideSettings = onOpenGuideSettings
                    )
                    HomeSetupCard(
                        overlayGranted = overlayGranted,
                        batteryUnrestricted = batteryUnrestricted,
                        onLaunchWidget = onLaunchWidget,
                        onBackgroundStartReturned = onBackgroundStartReturned
                    )
                    HomeExploreSection(
                        liveHeroCount = liveHeroCount,
                        itemCount = itemCount,
                        patchVersion = patchVersion,
                        onOpenHeroes = onOpenHeroes,
                        onOpenItems = onOpenItems,
                        onOpenPatchNotes = onOpenPatchNotes,
                        onOpenKnowledgeBase = onOpenKnowledgeBase
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = margin, vertical = AppDimens.Space12),
                contentAlignment = Alignment.Center
            ) {
                HomeLaunchBar(
                    overlayGranted = overlayGranted,
                    overlayRunning = overlayRunning,
                    selectedRole = selectedRole,
                    typeLabel = selectedRoleTypeLabel,
                    onLaunchWidget = onLaunchWidget,
                    onOpenGuideSettings = onOpenGuideSettings,
                    modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth)
                )
            }
        }
    }
}

/** At or above this width Home uses the 24dp expanded margin instead of the 16dp compact one. */
private val HOME_WIDE_MARGIN_BREAKPOINT = 600.dp

/** Quiet brand header sitting directly on the screen wash — no heavy bar or divider slab. */
@Composable
private fun HomeMasthead(patchVersion: String) {
    val hairline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10)
    ) {
        AppIcon(
            icon = AppIcons.ShieldHalved,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            size = AppDimens.IconSize
        )
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )
        if (patchVersion.isNotBlank()) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, hairline)
            ) {
                Text(
                    text = stringResource(R.string.home_plan_patch, patchVersion),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = AppDimens.Space10, vertical = AppDimens.Space4)
                )
            }
        }
    }
}

/**
 * Calm focal card showing the active guide selection and live readiness state.
 * Keeps text clean ("Roam" + "Initiator" pill rather than a duplicated guide card heading) and
 * lets the player tap through to Floating guide settings when wired.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeSpotlightCard(
    selectedRole: String,
    typeLabel: String,
    overlayGranted: Boolean,
    overlayRunning: Boolean,
    onOpenGuideSettings: (() -> Unit)?
) {
    val ext = AppTheme.colors
    val hairline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val ambientWash = Brush.verticalGradient(
        listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.07f),
            Color.Transparent
        )
    )
    val indicator = if (overlayGranted) ext.success else ext.warning
    val statusText = stringResource(
        when {
            !overlayGranted -> R.string.home_hero_status_setup
            overlayRunning -> R.string.home_hero_status_running
            else -> R.string.home_hero_status_ready
        }
    )
    val roleTitle = selectedRole.ifBlank { stringResource(R.string.settings_row_floating_title) }

    val cardContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(ambientWash)
                .padding(AppDimens.Space20)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                ) {
                    Text(
                        text = stringResource(R.string.home_hero_eyebrow),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, hairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = AppDimens.Space10,
                                vertical = AppDimens.Space4
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(indicator, CircleShape)
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10),
                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = roleTitle,
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (typeLabel.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, hairline)
                            ) {
                                Text(
                                    text = typeLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(
                                        horizontal = AppDimens.Space10,
                                        vertical = AppDimens.Space4
                                    )
                                )
                            }
                        }
                    }
                    if (onOpenGuideSettings != null) {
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

    if (onOpenGuideSettings != null) {
        Surface(
            onClick = onOpenGuideSettings,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_spotlight_card")
                .semantics { role = Role.Button },
            shape = HOME_SPOTLIGHT_SHAPE,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, hairline),
            content = cardContent
        )
    } else {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_spotlight_card"),
            shape = HOME_SPOTLIGHT_SHAPE,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, hairline),
            content = cardContent
        )
    }
}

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
 * Floating rounded launch dock: what will launch, route to change the guide, and the one primary
 * pill action. Uses existing theme colors without an edge-to-edge slab or heavy gradient bar.
 */
@Composable
internal fun HomeLaunchBar(
    overlayGranted: Boolean,
    overlayRunning: Boolean,
    selectedRole: String,
    typeLabel: String,
    onLaunchWidget: () -> Unit,
    onOpenGuideSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = AppTheme.colors
    val haptics = LocalHapticFeedback.current
    val hairline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val contextText = when {
        !overlayGranted -> stringResource(R.string.home_launch_setup)
        overlayRunning && typeLabel.isNotBlank() ->
            stringResource(R.string.home_launch_running, selectedRole, typeLabel)
        overlayRunning -> stringResource(R.string.home_launch_running_role, selectedRole)
        typeLabel.isNotBlank() -> stringResource(R.string.home_launch_ready, selectedRole, typeLabel)
        else -> stringResource(R.string.home_launch_ready_role, selectedRole)
    }
    val indicator = if (overlayGranted) ext.success else ext.warning

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = HOME_DOCK_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, hairline),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppDimens.Space16, vertical = AppDimens.Space12),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_launch_context"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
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
                if (onOpenGuideSettings != null) {
                    AppTextButton(
                        onClick = onOpenGuideSettings,
                        modifier = Modifier.testTag("home_launch_change_guide")
                    ) {
                        Text(
                            text = stringResource(R.string.home_launch_change_guide),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onLaunchWidget()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppDimens.TouchTargetMin)
                    .testTag("home_launch_button"),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(horizontal = AppDimens.Space20, vertical = AppDimens.Space12)
            ) {
                AppIcon(
                    icon = AppIcons.Play,
                    contentDescription = null,
                    size = AppDimens.IconSizeSmall
                )
                Spacer(Modifier.width(AppDimens.Space8))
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

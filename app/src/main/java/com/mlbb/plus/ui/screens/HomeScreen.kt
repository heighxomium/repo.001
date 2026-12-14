package com.mlbb.plus.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.GradientHairline
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppTheme
import com.mlbb.plus.ui.icons.AppIcons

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
    /**
     * False while the session is locked: Home stays reachable but shows the "no datasets" shell
     * (empty guide, empty hero row) instead of any dataset-derived content (contract §8.3).
     */
    hasDatasetAccess: Boolean = true
) {
    val roles = remember { RoleTypes.roles }
    val typeIds = remember(guide) { guide?.types?.map { it.id }.orEmpty() }
    val shortPatch = patchVersion
    val guidePatch = guide?.patch?.substringBefore("-")?.ifBlank { shortPatch } ?: shortPatch
    val guideType = guide?.type(selectedRoleType) ?: guide?.types?.firstOrNull()
    val haptics = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = stringResource(R.string.app_name),
            subtitle = stringResource(R.string.home_role_subtitle, selectedRole, guidePatch),
            leadingIcon = AppIcons.ShieldHalved
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = AppDimens.MaxContentWidth)
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = AppDimens.Space16, vertical = AppDimens.Space16),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
            ) {
                RolePanel(
                    selectedRole = selectedRole,
                    selectedRoleType = selectedRoleType,
                    roles = roles,
                    typeIds = typeIds,
                    guide = guide,
                    guideType = guideType,
                    patchVersion = shortPatch,
                    heroesById = heroesById,
                    onRoleChange = onRoleChange,
                    onRoleTypeChange = onRoleTypeChange,
                    overlayGranted = overlayGranted,
                    overlayRunning = overlayRunning,
                    onBackgroundStartReturned = onBackgroundStartReturned,
                    onHeroClick = onHeroClick,
                    onOpenDataStatus = onOpenDataStatus
                )

                if (guide != null && guide.mechanics.isNotEmpty()) {
                    MechanicsCard(
                        guide = guide,
                        title = "${selectedRole.uppercase()} MECHANICS • PATCH $guidePatch"
                    )
                }
            }
        }

        // Sticky bottom CTA bar so primary action never overlaps card text.
        // A brand-gradient hairline caps the bar instead of a flat border.
        Column(modifier = Modifier.fillMaxWidth()) {
            GradientHairline()
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = AppTheme.colors.headerContainer,
                tonalElevation = 4.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppDimens.Space16, vertical = AppDimens.Space12),
                    contentAlignment = Alignment.Center
                ) {
                    AppButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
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
}

// Below this available card width, stacked selectors keep long playstyle labels readable.
private val HOME_ROLE_SELECTOR_STACK_BREAKPOINT = 340.dp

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
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < HOME_ROLE_SELECTOR_STACK_BREAKPOINT) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                HomeRoleDropdown(
                    labelRes = R.string.label_position,
                    selectedOption = selectedRole,
                    options = roles,
                    displayFor = { it },
                    onSelect = onRoleChange,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "home_role_dropdown"
                )
                HomeRoleDropdown(
                    labelRes = R.string.label_playstyle,
                    selectedOption = selectedRoleType,
                    options = typeIds,
                    displayFor = typeLabelFor,
                    onSelect = onRoleTypeChange,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "home_playstyle_dropdown"
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10)
            ) {
                HomeRoleDropdown(
                    labelRes = R.string.label_position,
                    selectedOption = selectedRole,
                    options = roles,
                    displayFor = { it },
                    onSelect = onRoleChange,
                    modifier = Modifier.weight(1f),
                    testTag = "home_role_dropdown"
                )
                HomeRoleDropdown(
                    labelRes = R.string.label_playstyle,
                    selectedOption = selectedRoleType,
                    options = typeIds,
                    displayFor = typeLabelFor,
                    onSelect = onRoleTypeChange,
                    modifier = Modifier.weight(1f),
                    testTag = "home_playstyle_dropdown"
                )
            }
        }
    }
}

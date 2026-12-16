package com.mlbb.plus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mlbb.plus.BuildConfig
import com.mlbb.plus.R
import com.mlbb.plus.security.IntegrityReport
import com.mlbb.plus.security.IntegrityVerdict
import com.mlbb.plus.ui.FloatingGuideSettings
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.rememberIgnoringBatteryOptimizations
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme

/**
 * Settings is a list, not a stack of cards (Phase 3): one row per group, each showing its
 * title and its live status, pushing a detail subscreen on tap — the Android platform's own
 * shape. Account is a row like the others but it leaves this list for its own destination.
 *
 * Rows carry status, not description, so the whole screen answers "what is true right now"
 * at a glance: the account's access phase, the widget display mode and overlay permission,
 * the integrity verdict, and whether the background permissions are healthy. Everything
 * that needs steps, files or logs lives one tap away on the subscreens.
 *
 * The list stays reachable in every access phase, including a missing access state (which
 * fails closed): what changes with approval is only whether the Datasets row exists.
 */
@Composable
internal fun SettingsScreen(
    overlayGranted: Boolean,
    integrityReport: IntegrityReport? = null,
    access: DatasetAccessUiState? = null,
    onOpenFloatingGuide: () -> Unit = {},
    onOpenDatasets: () -> Unit = {},
    onOpenSecurity: () -> Unit = {},
    onOpenSetup: () -> Unit = {},
    onOpenAccount: () -> Unit = {},
    onOpenKnowledgeBase: () -> Unit = {}
) {
    val ext = AppTheme.colors
    // Resume-reactive read for the setup row's summary.
    val batteryUnrestricted = rememberIgnoringBatteryOptimizations()
    val datasetVisible = access?.permitsProtectedContent == true

    // The display mode is a persisted preference; the row summary mirrors the card's read.
    val context = LocalContext.current
    val revision = FloatingGuideSettings.revision
    val mode = remember(revision, context) { FloatingGuideSettings.widgetDisplayMode(context) }
    val modeLabel = stringResource(modeStrings(mode).first)
    val overlayStatusRes = if (overlayGranted) {
        R.string.settings_status_overlay_on
    } else {
        R.string.settings_status_overlay_needed
    }

    val verdict = integrityReport?.verdict ?: IntegrityVerdict.PENDING
    val securityTint = when {
        verdict.isBuildFinding -> MaterialTheme.colorScheme.error
        verdict == IntegrityVerdict.DEVICE_UNVERIFIED -> ext.warning
        verdict.isFullyVerified -> ext.success
        else -> ext.info
    }
    val setupNeedsAttention = !overlayGranted || !batteryUnrestricted

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = stringResource(R.string.nav_settings),
            subtitle = stringResource(R.string.settings_list_subtitle),
            leadingIcon = AppIcons.Gear
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(AppDimens.Space16),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = AppDimens.MaxContentWidth)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
            ) {
                SettingsListRow(
                    icon = AppIcons.User,
                    tint = ext.info,
                    title = stringResource(R.string.settings_account_title),
                    summary = stringResource(access?.labelRes ?: R.string.access_state_signed_out),
                    testTag = "settings_row_account",
                    onClick = onOpenAccount
                )

                SectionLabel(stringResource(R.string.settings_section_preferences))

                SettingsListRow(
                    icon = AppIcons.Rocket,
                    tint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_row_floating_title),
                    summary = stringResource(
                        R.string.settings_row_floating_summary,
                        modeLabel,
                        stringResource(overlayStatusRes)
                    ),
                    summaryIsWarning = !overlayGranted,
                    testTag = "settings_row_floating_guide",
                    onClick = onOpenFloatingGuide
                )

                if (datasetVisible) {
                    SettingsListRow(
                        icon = AppIcons.LayerGroup,
                        tint = ext.info,
                        title = stringResource(R.string.settings_row_datasets_title),
                        summary = stringResource(R.string.settings_row_datasets_summary),
                        testTag = "settings_row_datasets",
                        onClick = onOpenDatasets
                    )
                }

                SectionLabel(stringResource(R.string.security_section_label))

                SettingsListRow(
                    icon = AppIcons.ShieldHalved,
                    tint = securityTint,
                    title = stringResource(R.string.settings_row_security_title),
                    summary = stringResource(verdict.labelRes),
                    summaryIsWarning = verdict.isBuildFinding ||
                        verdict == IntegrityVerdict.DEVICE_UNVERIFIED,
                    testTag = "settings_row_security",
                    onClick = onOpenSecurity
                )

                SectionLabel(stringResource(R.string.settings_section_setup_help))

                SettingsListRow(
                    icon = AppIcons.Sliders,
                    tint = if (setupNeedsAttention) ext.warning else ext.info,
                    title = stringResource(R.string.settings_row_setup_title),
                    summary = stringResource(
                        when {
                            !overlayGranted -> R.string.settings_row_setup_summary_overlay_needed
                            !batteryUnrestricted -> R.string.settings_row_setup_summary_background_blocked
                            else -> R.string.settings_row_setup_summary_ok
                        }
                    ),
                    summaryIsWarning = setupNeedsAttention,
                    testTag = "settings_row_setup",
                    onClick = onOpenSetup
                )

                SettingsListRow(
                    icon = AppIcons.BookOpen,
                    tint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_kb_title),
                    summary = stringResource(R.string.settings_kb_subtitle),
                    testTag = "settings_knowledge_base_card",
                    onClick = onOpenKnowledgeBase
                )

                Text(
                    text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}

/**
 * One list row: icon tile, title, and the one-line live status beneath it. The summary is
 * the status in words ("Approved", "Overlay permission needed", a verdict label) — never a
 * description of what the group does; the detail behind the tap carries the explanation.
 */
@Composable
internal fun SettingsListRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    summary: String,
    summaryIsWarning: Boolean = false,
    testTag: String,
    onClick: () -> Unit
) {
    val ext = AppTheme.colors
    AppCard(onClick = onClick, modifier = Modifier.testTag(testTag)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AppDimens.TouchTargetMin),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(AppShapes.Card)
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(icon = icon, contentDescription = null, tint = tint)
            }
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (summaryIsWarning) ext.warning else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AppIcon(
                icon = AppIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

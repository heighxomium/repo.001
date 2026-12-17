package com.mlbb.plus.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mlbb.plus.BuildConfig
import com.mlbb.plus.Diagnostics
import com.mlbb.plus.R
import com.mlbb.plus.security.IntegrityReport
import com.mlbb.plus.ui.BackgroundStartSettings
import com.mlbb.plus.ui.OemFamily
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.IconTile
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.rememberIgnoringBatteryOptimizations
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme

/**
 * The Settings subscreens (Phase 3): each list row's detail lives here, behind a pushed
 * destination with its own top bar and back affordance. Permission checks are framed as
 * guided setup [FloatingGuideSetupScreen]; Datasets keeps the data-status arrival path
 * (an "API source" tap lands here with the tick already consumed by the scroll below).
 */

/** Shared chrome for a Settings subscreen: top bar with back, then the scrolling column. */
@Composable
internal fun SettingsSubScreen(
    @StringRes titleRes: Int,
    onBack: () -> Unit,
    scrollState: ScrollState? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val effectiveScrollState = scrollState ?: rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(title = stringResource(titleRes), onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(effectiveScrollState)
                .padding(AppDimens.Space16),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = AppDimens.MaxContentWidth)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space12),
                content = content
            )
        }
    }
}

/**
 * Floating guide preferences: permission status, display mode, role guide card (gated by
 * [showGuideCard] because this route stays unclassified as protected), and guided setup.
 */
@Composable
internal fun FloatingGuideSettingsScreen(
    overlayGranted: Boolean,
    onOpenSystemSettings: () -> Unit,
    onOpenGuidedSetup: () -> Unit,
    onBack: () -> Unit,
    showGuideCard: Boolean = false,
    selectedRole: String = "Roam",
    selectedRoleType: String = "",
    guide: GuideFile? = null,
    patchVersion: String = "",
    heroesById: Map<Int, Hero> = emptyMap(),
    onRoleChange: (String) -> Unit = {},
    onRoleTypeChange: (String) -> Unit = {},
    onHeroClick: (Int) -> Unit = {},
    onOpenDataStatus: () -> Unit = {}
) {
    val roles = remember { RoleTypes.roles }
    val typeIds = remember(guide) { guide?.types?.map { it.id }.orEmpty() }
    val guideType = guide?.type(selectedRoleType) ?: guide?.types?.firstOrNull()
    SettingsSubScreen(titleRes = R.string.settings_row_floating_title, onBack = onBack) {
        OverlayPermissionCard(
            overlayGranted = overlayGranted,
            onOpenSystemSettings = onOpenSystemSettings
        )
        WidgetDisplayModeCard()
        if (showGuideCard) {
            HomePlanCard(
                selectedRole = selectedRole,
                selectedRoleType = selectedRoleType,
                roles = roles,
                typeIds = typeIds,
                guide = guide,
                guideType = guideType,
                livePatch = patchVersion,
                heroesById = heroesById,
                onRoleChange = onRoleChange,
                onRoleTypeChange = onRoleTypeChange,
                onHeroClick = onHeroClick,
                onOpenDataStatus = onOpenDataStatus
            )
            HomeStrategyDisclosure(
                guide = guide,
                guideType = guideType,
                role = selectedRole,
                livePatch = patchVersion
            )
        }
        SettingsListRow(
            icon = AppIcons.Rocket,
            tint = MaterialTheme.colorScheme.primary,
            title = stringResource(R.string.settings_setup_review_title),
            summary = stringResource(R.string.settings_setup_review_summary),
            testTag = "settings_row_guided_setup",
            onClick = onOpenGuidedSetup
        )
    }
}

/**
 * Datasets: the update control, the download log and the per-file data status — the
 * consolidated credit every "API source" link in the app points at. Not approved (or no
 * access state at all) fails closed to the locked card, exactly as the flat screen did.
 */
@Composable
internal fun DatasetsSettingsScreen(
    dataSnapshot: GameDataSnapshot,
    access: DatasetAccessUiState?,
    onSignOut: () -> Unit,
    openDataStatusRequest: Int = 0,
    onOpenDataStatusConsumed: () -> Unit = {},
    onBack: () -> Unit
) {
    val scrollState = rememberScrollState()
    // The "API source" arrival: the tick expands DataFilesSection (its own effect) and this
    // scroll lands on the credit at the bottom of the list. Two frames are waited out for
    // the recomposition and the layout, as the flat screen did — and the tick is consumed
    // last, because consuming it re-keys this effect mid-scroll.
    LaunchedEffect(openDataStatusRequest) {
        if (openDataStatusRequest > 0) {
            withFrameNanos { }
            withFrameNanos { }
            scrollState.scrollTo(scrollState.maxValue)
            onOpenDataStatusConsumed()
        }
    }
    SettingsSubScreen(
        titleRes = R.string.settings_row_datasets_title,
        onBack = onBack,
        scrollState = scrollState
    ) {
        if (access?.permitsProtectedContent == true) {
            DatasetUpdateCard()
            DatasetDownloadLogSection()
            DataFilesSection(
                dataSnapshot = dataSnapshot,
                openRequest = openDataStatusRequest
            )
        } else {
            LockedAccessCard(onSignOut = onSignOut)
        }
    }
}

/** Security & integrity: the verdict summary and, below it, the detail that explains it. */
@Composable
internal fun SecuritySettingsScreen(
    report: IntegrityReport?,
    running: Boolean,
    onRunAgain: () -> Unit,
    onBack: () -> Unit
) {
    SettingsSubScreen(titleRes = R.string.settings_row_security_title, onBack = onBack) {
        SecuritySection(report = report, running = running, onRunAgain = onRunAgain)
        SecurityDetails(report = report, running = running, onRunAgain = onRunAgain)
    }
}

/**
 * Setup & diagnostics: the two permission health checks as status rows (the permanent way
 * back to guided setup when a permission is revoked later), then the copy-diagnostics and
 * support-report cards. No steps live here — they belong to the guided setup screen.
 */
@Composable
internal fun SetupDiagnosticsScreen(
    overlayGranted: Boolean,
    integrityReport: IntegrityReport?,
    @StringRes accessLabelRes: Int,
    onOpenGuidedSetup: () -> Unit,
    onBack: () -> Unit
) {
    val ext = AppTheme.colors
    val batteryUnrestricted = rememberIgnoringBatteryOptimizations()
    SettingsSubScreen(titleRes = R.string.settings_row_setup_title, onBack = onBack) {
        SectionLabel(stringResource(R.string.settings_permissions_section))
        SettingsListRow(
            icon = AppIcons.Rocket,
            tint = MaterialTheme.colorScheme.primary,
            title = stringResource(R.string.settings_row_floating_title),
            summary = stringResource(
                if (overlayGranted) R.string.settings_status_overlay_on
                else R.string.settings_status_overlay_needed
            ),
            summaryIsWarning = !overlayGranted,
            testTag = "settings_setup_row_floating",
            onClick = onOpenGuidedSetup
        )
        SettingsListRow(
            icon = AppIcons.Bolt,
            tint = if (batteryUnrestricted) ext.success else ext.warning,
            title = stringResource(R.string.settings_row_startup_title),
            summary = stringResource(
                if (batteryUnrestricted) R.string.settings_status_background_on
                else R.string.settings_background_blocked_title
            ),
            summaryIsWarning = !batteryUnrestricted,
            testTag = "settings_setup_row_startup",
            onClick = onOpenGuidedSetup
        )

        SectionLabel(stringResource(R.string.settings_diagnostics_section))
        DiagnosticsCard(
            verdict = integrityReport?.let { report -> "${report.verdict}/${report.signer}" }
        )
        SupportCard(
            versionName = BuildConfig.VERSION_NAME,
            accessLabel = stringResource(accessLabelRes)
        )
    }
}

/**
 * Guided permission setup (Phase 3, option C): pushed when the player taps Enable Widget
 * without the overlay permission — the moment of intent — and from the status rows as the
 * fix path. Both Android permissions are walked in order, each opening the owning system
 * screen; the app itself can neither read nor flip either switch, so the cards are
 * indicators with a hand-off, exactly as the flat screen's cards were.
 */
@Composable
internal fun FloatingGuideSetupScreen(
    overlayGranted: Boolean,
    onOpenSystemSettings: () -> Unit,
    onBackgroundStartReturned: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val batteryUnrestricted = rememberIgnoringBatteryOptimizations()
    // Declared here so the launcher stays registered for the screen's whole life, which is
    // exactly while its buttons can fire.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { onBackgroundStartReturned() }

    SettingsSubScreen(titleRes = R.string.settings_setup_title, onBack = onBack) {
        Text(
            text = stringResource(R.string.settings_setup_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (overlayGranted) {
            Text(
                text = stringResource(R.string.settings_setup_ready),
                style = MaterialTheme.typography.bodyMedium,
                color = AppTheme.colors.success
            )
        }
        OverlayPermissionCard(
            overlayGranted = overlayGranted,
            onOpenSystemSettings = onOpenSystemSettings
        )
        AutostartCard(onOpen = {
            BackgroundStartSettings.launchAutostart(context) { intent ->
                permissionLauncher.launch(intent)
            }
        })
        BackgroundStartCard(
            allowed = batteryUnrestricted,
            onOpen = {
                BackgroundStartSettings.launchBackgroundStart(context) { intent ->
                    permissionLauncher.launch(intent)
                }
            }
        )
        AppButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_setup_done))
        }
    }
}

/**
 * The overlay-permission status card: live status, a hand-off to the Android screen that
 * owns the switch, and the steps for finding it there. Shared by the floating-guide
 * preferences subscreen (the permanent status + fix) and guided setup.
 */
@Composable
internal fun OverlayPermissionCard(overlayGranted: Boolean, onOpenSystemSettings: () -> Unit) {
    val ext = AppTheme.colors
    AppCard(modifier = Modifier.testTag("settings_overlay_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            val statusTint = if (overlayGranted) ext.success else ext.warning
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(AppShapes.Card)
                    .background(statusTint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(
                    icon = if (overlayGranted) AppIcons.CircleCheck else AppIcons.TriangleExclamation,
                    contentDescription = null,
                    tint = statusTint
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = stringResource(
                        if (overlayGranted) R.string.settings_overlay_allowed_title
                        else R.string.settings_overlay_needed_title
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(
                        if (overlayGranted) R.string.settings_overlay_allowed_body
                        else R.string.settings_overlay_needed_body
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        AppButton(
            onClick = onOpenSystemSettings,
            modifier = Modifier.testTag("settings_overlay_permission_button")
        ) {
            Text(
                text = stringResource(
                    if (overlayGranted) R.string.settings_overlay_manage
                    else R.string.settings_overlay_open
                ),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Text(
            text = stringResource(R.string.settings_overlay_permission_steps),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * The autostart status card: an indicator, not a switch — the toggle lives in the phone's
 * security app (MIUI Autostart, HyperOS, EMUI…) and no public API can read or flip it, so
 * the card hands the player to the owning screen.
 */
@Composable
internal fun AutostartCard(onOpen: () -> Unit) {
    val ext = AppTheme.colors
    val oemFamily = remember { BackgroundStartSettings.detectedOemFamily() }
    AppCard(modifier = Modifier.testTag("settings_autostart_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(AppShapes.Card)
                    .background(ext.info.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(icon = AppIcons.Rocket, contentDescription = null, tint = ext.info)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = stringResource(R.string.settings_autostart_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_autostart_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        AppButton(
            onClick = onOpen,
            modifier = Modifier.testTag("settings_autostart_open_button")
        ) {
            Text(
                text = stringResource(R.string.settings_open_autostart),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Text(
            text = stringResource(autostartStepsRes(oemFamily)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The background-start (battery) status card: same indicator shape as [AutostartCard]. */
@Composable
internal fun BackgroundStartCard(allowed: Boolean, onOpen: () -> Unit) {
    val ext = AppTheme.colors
    val oemFamily = remember { BackgroundStartSettings.detectedOemFamily() }
    AppCard(modifier = Modifier.testTag("settings_background_start_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            val statusTint = if (allowed) ext.success else ext.warning
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(AppShapes.Card)
                    .background(statusTint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(
                    icon = if (allowed) AppIcons.CircleCheck else AppIcons.Bolt,
                    contentDescription = null,
                    tint = statusTint
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = stringResource(
                        if (allowed) R.string.settings_background_allowed_title
                        else R.string.settings_background_blocked_title
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_battery_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        AppButton(
            onClick = onOpen,
            modifier = Modifier.testTag("settings_background_start_open_button")
        ) {
            Text(
                text = stringResource(R.string.settings_open_background),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Text(
            text = stringResource(batteryStepsRes(oemFamily)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun autostartStepsRes(family: OemFamily?): Int = when (family) {
    OemFamily.XIAOMI -> R.string.settings_autostart_steps_xiaomi
    OemFamily.OPLUS -> R.string.settings_autostart_steps_oplus
    OemFamily.VIVO -> R.string.settings_autostart_steps_vivo
    OemFamily.HUAWEI, OemFamily.HONOR -> R.string.settings_autostart_steps_huawei_honor
    OemFamily.TRANSSION -> R.string.settings_autostart_steps_transsion
    OemFamily.ASUS -> R.string.settings_autostart_steps_asus
    else -> R.string.settings_autostart_steps
}

private fun batteryStepsRes(family: OemFamily?): Int = when (family) {
    OemFamily.XIAOMI -> R.string.settings_battery_steps_xiaomi
    OemFamily.SAMSUNG -> R.string.settings_battery_steps_samsung
    OemFamily.OPLUS -> R.string.settings_battery_steps_oplus
    OemFamily.VIVO -> R.string.settings_battery_steps_vivo
    OemFamily.HUAWEI, OemFamily.HONOR -> R.string.settings_battery_steps_huawei_honor
    OemFamily.TRANSSION -> R.string.settings_battery_steps_transsion
    else -> R.string.settings_battery_steps
}

/**
 * Copy the whole diagnostic picture in one tap.
 *
 * It sits in Setup & diagnostics because that is where a player looks when something is wrong,
 * and it copies rather than shares or uploads: the app makes no third-party request, so the
 * report travels the way the player chooses to send it. The block itself is `Diagnostics.text`,
 * which is bounded and cannot reach the session token or the account identity — it is given a
 * verdict string, not an account.
 */
@Composable
private fun DiagnosticsCard(verdict: String?) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    AppCard(modifier = Modifier.testTag("settings_diagnostics_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconTile(icon = AppIcons.CircleInfo, size = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = stringResource(R.string.settings_diagnostics_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_diagnostics_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(
                onClick = {
                    copyDiagnostics(context, verdict)
                    copied = true
                },
                modifier = Modifier.testTag("settings_copy_diagnostics_button")
            ) {
                Text(stringResource(R.string.settings_diagnostics_copy))
            }
        }
        if (copied) {
            Text(
                text = stringResource(R.string.settings_diagnostics_copied),
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.success
            )
        }
    }
}

/** Put the diagnostics block on the clipboard. No permission, no intent, no file to find later. */
private fun copyDiagnostics(context: Context, verdict: String?) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(
        ClipData.newPlainText("MLBB Plus diagnostics", Diagnostics.text(context, verdict))
    )
}

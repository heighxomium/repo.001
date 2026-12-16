package com.mlbb.plus.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mlbb.plus.BuildConfig
import com.mlbb.plus.Diagnostics
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.components.IconTile
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.BackgroundStartSettings
import com.mlbb.plus.ui.rememberIgnoringBatteryOptimizations
import com.mlbb.plus.security.IntegrityReport
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.access.AccountActions
import com.mlbb.plus.ui.model.access.AccountUiState
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons

@Composable
internal fun SettingsScreen(
    dataSnapshot: GameDataSnapshot,
    overlayGranted: Boolean,
    onOverlayGrantedChange: (Boolean) -> Unit,
    onOpenKnowledgeBase: () -> Unit = {},
    onBackgroundStartReturned: () -> Unit = {},
    integrityReport: IntegrityReport? = null,
    integrityRunning: Boolean = false,
    onRunIntegrityChecks: () -> Unit = {},
    openDataStatusRequest: Int = 0,
    onOpenDataStatusConsumed: () -> Unit = {},
    /**
     * The access state. Settings is reachable while locked, and only an approved state shows
     * dataset health, per-file versions or the update control -- those describe data the user
     * cannot see (contract §8.3). Null means "no access information", which is locked.
     */
    access: DatasetAccessUiState? = null,
    onSignOut: () -> Unit = {},
    /** Account lifecycle state (P2.08). Defaults to idle, which offers the actions unsigned-in. */
    account: AccountUiState = AccountUiState.Idle,
    accountActions: AccountActions = AccountActions()
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = "Settings",
            subtitle = stringResource(R.string.settings_subtitle),
            leadingIcon = AppIcons.Gear
        )
        SettingsContent(
            dataSnapshot = dataSnapshot,
            overlayGranted = overlayGranted,
            onOverlayGrantedChange = onOverlayGrantedChange,
            onOpenKnowledgeBase = onOpenKnowledgeBase,
            onBackgroundStartReturned = onBackgroundStartReturned,
            integrityReport = integrityReport,
            integrityRunning = integrityRunning,
            onRunIntegrityChecks = onRunIntegrityChecks,
            openDataStatusRequest = openDataStatusRequest,
            onOpenDataStatusConsumed = onOpenDataStatusConsumed,
            access = access,
            onSignOut = onSignOut,
            account = account,
            accountActions = accountActions,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )
    }
}

@Composable
private fun SettingsContent(
    dataSnapshot: GameDataSnapshot,
    overlayGranted: Boolean,
    onOverlayGrantedChange: (Boolean) -> Unit,
    onOpenKnowledgeBase: () -> Unit,
    onBackgroundStartReturned: () -> Unit,
    integrityReport: IntegrityReport?,
    integrityRunning: Boolean,
    onRunIntegrityChecks: () -> Unit,
    openDataStatusRequest: Int = 0,
    onOpenDataStatusConsumed: () -> Unit = {},
    /**
     * The access state. Only an explicit approval renders the dataset sections; null (no state
     * supplied) renders the locked card, so forgetting to pass this fails closed (P2.02).
     */
    access: DatasetAccessUiState? = null,
    onSignOut: () -> Unit = {},
    account: AccountUiState = AccountUiState.Idle,
    accountActions: AccountActions = AccountActions(),
    modifier: Modifier = Modifier
) {
    val ext = AppTheme.colors
    // Resume-reactive read for the background-start indicator's status badge.
    val batteryUnrestricted = rememberIgnoringBatteryOptimizations()
    // Each section is one card collapsed by default, matching the SECURITY & INTEGRITY
    // card's interaction; rememberSaveable restores the choice across a state restore.
    var floatingGuideExpanded by rememberSaveable { mutableStateOf(false) }
    var startupPermissionsExpanded by rememberSaveable { mutableStateOf(false) }
    // Declared outside the collapsed bodies: the activity-result launcher must stay
    // registered while the card is closed, exactly as it was when the cards were flat.
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { onBackgroundStartReturned() }
    // Arrival from an "API source" link elsewhere in the app. The tick makes the Data status
    // section expand (it owns that state) and this scroll lands on it: the section is the last
    // card, so its credit block sits at the bottom of the list. Two frames are waited out —
    // one for the recomposition that expands the section, one for the layout that measures it —
    // because scrollTo(maxValue) before that stops short, the same reason DatasetDownloadLog
    // waits a frame. The tick is consumed last: consuming it re-keys this effect, and a
    // coroutine cancelled mid-scroll would never reach the credit.
    val scrollState = rememberScrollState()
    LaunchedEffect(openDataStatusRequest) {
        if (openDataStatusRequest > 0) {
            withFrameNanos { }
            withFrameNanos { }
            scrollState.scrollTo(scrollState.maxValue)
            onOpenDataStatusConsumed()
        }
    }
    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(AppDimens.Space16),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = AppDimens.MaxContentWidth)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
        ) {
            SectionLabel("FLOATING GUIDE")
            CollapsibleSettingsCard(
                title = "Floating Guide",
                subtitle = if (overlayGranted) {
                    "Permission is enabled — the guide can appear over other apps."
                } else {
                    "Permission is needed — Android must allow the guide over other apps."
                },
                icon = if (overlayGranted) AppIcons.CircleCheck else AppIcons.TriangleExclamation,
                tint = if (overlayGranted) ext.success else ext.warning,
                expanded = floatingGuideExpanded,
                onToggle = { floatingGuideExpanded = !floatingGuideExpanded },
                testTag = "settings_floating_guide_card",
                toggleTestTag = "settings_floating_guide_toggle"
            ) {
                AppCard {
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
                                text = if (overlayGranted) "Permission is enabled" else "Permission is needed",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (overlayGranted) {
                                    "The floating guide is allowed to appear over other apps."
                                } else {
                                    "Android needs your permission before the guide can appear over Mobile Legends."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    AppButton(
                        onClick = { onOverlayGrantedChange(true) },
                        modifier = Modifier.testTag("settings_overlay_permission_button")
                    ) {
                        Text(
                            text = if (overlayGranted) "Manage Android permission" else "Open Android settings",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_overlay_permission_steps),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                WidgetDisplayModeCard()
            }

            SectionLabel("STARTUP PERMISSIONS")
            CollapsibleSettingsCard(
                title = "Startup Permissions",
                subtitle = if (batteryUnrestricted) {
                    "Background start is allowed on this phone; autostart still needs a manual check."
                } else {
                    "Background start may be blocked by your phone's battery manager."
                },
                icon = AppIcons.Rocket,
                tint = ext.info,
                expanded = startupPermissionsExpanded,
                onToggle = { startupPermissionsExpanded = !startupPermissionsExpanded },
                testTag = "settings_startup_permissions_card",
                toggleTestTag = "settings_startup_permissions_toggle"
            ) {
                // Same card design as the overlay permission card above: icon tile + title +
                // subtitle, a full-width action button, then the instruction line. These are
                // indicators, not switches: the toggles that govern background execution live
                // in the phone's settings (MIUI Autostart, HyperOS Background autostart, EMUI
                // App launch, battery optimization...), and no public API can read or flip
                // them — so the cards hand the player to the owning screen. The return fires
                // the shared "back from settings" snackbar. (context/launcher are declared at
                // the top of SettingsContent so they stay composed while the card is closed.)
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
                            AppIcon(
                                icon = AppIcons.Rocket,
                                contentDescription = null,
                                tint = ext.info
                            )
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
                        onClick = {
                            val screen = BackgroundStartSettings.resolveAutostart(context)
                            runCatching { permissionLauncher.launch(screen.intent) }
                                .onFailure {
                                    // Exotic OEM builds can throw on start; the app-info page
                                    // is a system, always-exported screen and never fails.
                                    runCatching { context.startActivity(BackgroundStartSettings.appDetailsIntent(context)) }
                                }
                        },
                        modifier = Modifier.testTag("settings_autostart_open_button")
                    ) {
                        Text(
                            text = stringResource(R.string.settings_open_autostart),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_autostart_steps),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AppCard(modifier = Modifier.testTag("settings_background_start_card")) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
                    ) {
                        val statusTint = if (batteryUnrestricted) ext.success else ext.warning
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(AppShapes.Card)
                                .background(statusTint.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            AppIcon(
                                icon = if (batteryUnrestricted) AppIcons.CircleCheck else AppIcons.Bolt,
                                contentDescription = null,
                                tint = statusTint
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                            Text(
                                text = if (batteryUnrestricted) "Background start is allowed" else "Background start may be blocked",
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
                        onClick = {
                            val screen = BackgroundStartSettings.resolveBackgroundStart(context)
                            runCatching { permissionLauncher.launch(screen.intent) }
                                .onFailure {
                                    runCatching { context.startActivity(BackgroundStartSettings.appDetailsIntent(context)) }
                                }
                        },
                        modifier = Modifier.testTag("settings_background_start_open_button")
                    ) {
                        Text(
                            text = stringResource(R.string.settings_open_background),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_battery_steps),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SecuritySection(
                report = integrityReport,
                running = integrityRunning,
                onRunAgain = onRunIntegrityChecks
            )

            // Fail closed on a missing access state (P2.02): the updater names files and a
            // generation, so "no access information" is treated as locked rather than as an
            // approved preview. The default parameter exists for previews and for tests that hand
            // in a state explicitly, not as an implicit approval.
            val datasetVisible = access != null && access.permitsProtectedContent
            if (datasetVisible) {
                SectionLabel("DATASETS")
                DatasetUpdateCard()
            }

            SectionLabel(stringResource(R.string.settings_advanced_label))
            SettingsAdvancedSection(
                report = integrityReport,
                running = integrityRunning,
                onRunAgain = onRunIntegrityChecks
            )

            SectionLabel("HELP")
            AppCard(
                onClick = onOpenKnowledgeBase,
                modifier = Modifier.testTag("settings_knowledge_base_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = AppDimens.TouchTargetMin),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconTile(
                        icon = AppIcons.BookOpen,
                        size = 40.dp
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                        Text(
                            text = stringResource(R.string.settings_kb_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.settings_kb_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AppIcon(
                        icon = AppIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            DiagnosticsCard(verdict = integrityReport?.let { report -> "${report.verdict}/${report.signer}" })

            if (datasetVisible) {
                DataFilesSection(
                    dataSnapshot = dataSnapshot,
                    openRequest = openDataStatusRequest
                )
            } else {
                AppCard(modifier = Modifier.testTag("settings_access_locked")) {
                    SectionHeader(title = stringResource(R.string.access_status_title))
                    Text(
                        text = stringResource(R.string.settings_locked_data_notice),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    AppButton(
                        onClick = onSignOut,
                        modifier = Modifier.padding(top = AppDimens.Space8)
                    ) { Text(stringResource(R.string.access_sign_out)) }
                }
            }

            // Only for a signed-in account, and independent of approval: an account that was
            // denied (or whose approval was revoked) still has to be able to delete itself or ask
            // for help, so this card is not behind the dataset gate.
            access?.takeIf { it.signedIn }?.let { signedIn ->
                AccountSection(
                    account = account,
                    actions = accountActions,
                    versionName = BuildConfig.VERSION_NAME,
                    accessLabel = stringResource(signedIn.labelRes)
                )
            }

            Text(
                text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}


/**
 * Copy the whole diagnostic picture in one tap.
 *
 * It sits in Settings ▸ HELP because that is where a player looks when something is wrong, and it
 * copies rather than shares or uploads: the app makes no third-party request, so the report travels
 * the way the player chooses to send it. The block itself is `Diagnostics.text`, which is bounded
 * and cannot reach the session token or the account identity — it is given a verdict string, not an
 * account.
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

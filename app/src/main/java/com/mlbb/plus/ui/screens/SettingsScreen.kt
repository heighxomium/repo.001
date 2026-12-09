package com.mlbb.plus.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mlbb.plus.BuildConfig
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppExposedDropdown
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.components.IconTile
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.BackgroundStartSettings
import com.mlbb.plus.ui.FloatingGuideSettings
import com.mlbb.plus.ui.rememberIgnoringBatteryOptimizations
import com.mlbb.plus.security.IntegrityReport
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.RoleTypes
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
    onRunIntegrityChecks: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = "Settings",
            subtitle = "Overlay permissions & data health",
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
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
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

            SectionLabel("DATASETS")
            DatasetUpdateCard()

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

            DataFilesSection(dataSnapshot)

            Text(
                text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * The floating guide's three display modes, as one drop-down in the FLOATING GUIDE section.
 *
 * Exactly one mode is ever true and each needs an explanation, so this is a menu rather than a row
 * of chips: the field names the choice, the line under it says what the choice means.
 *
 * Writes go through [FloatingGuideSettings], and its `revision` is read here and inside the
 * overlay, so a change lands on a running guide immediately — no relaunch, and the game clock,
 * objective counts and enemy spell cooldowns carry straight across the switch.
 */
@Composable
private fun WidgetDisplayModeCard() {
    val context = LocalContext.current
    val revision = FloatingGuideSettings.revision
    val selectedMode = remember(revision, context) { FloatingGuideSettings.widgetDisplayMode(context) }

    AppCard(modifier = Modifier.testTag("settings_widget_display_mode_card")) {
        Text(
            text = stringResource(R.string.guide_mode_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(R.string.guide_mode_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AppExposedDropdown(
            label = stringResource(R.string.guide_mode_field_label),
            selectedOption = selectedMode,
            options = FloatingGuideSettings.MODES,
            // displayFor is a plain (String) -> String the menu calls while it composes, not a
            // composable slot, so its labels come from the context rather than stringResource.
            displayFor = { mode -> context.getString(modeStrings(mode).first) },
            onSelect = { FloatingGuideSettings.setWidgetDisplayMode(context, it) },
            fieldModifier = Modifier.testTag("settings_widget_display_mode_menu")
        )
        // A drop-down can only ever show the one value that is true, so the chosen mode's own
        // explanation stays below it — the row of chips used to carry all three at once.
        Text(
            text = stringResource(modeStrings(selectedMode).second),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.guide_mode_applied),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Label + one-line description for a display mode; the menu lists them in `MODES` order. */
private fun modeStrings(mode: String): Pair<Int, Int> = when (mode) {
    FloatingGuideSettings.MODE_SIMPLIFIED ->
        R.string.guide_mode_simplified to R.string.guide_mode_simplified_desc

    FloatingGuideSettings.MODE_MINI ->
        R.string.guide_mode_mini to R.string.guide_mode_mini_desc

    else -> R.string.guide_mode_full to R.string.guide_mode_full_desc
}

@Composable
private fun DataFilesSection(dataSnapshot: GameDataSnapshot) {
    val ext = AppTheme.colors
    val notes = dataSnapshot.patchNotes
    val livePatch = notes.shortVersion
    var expanded by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space10)) {
        AppCard(
            onClick = { expanded = !expanded },
            modifier = Modifier.testTag("settings_data_diagnostics_toggle")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_data_status_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.settings_data_status_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AppIcon(
                    icon = AppIcons.ChevronDown,
                    contentDescription = if (expanded) "Collapse diagnostics" else "Expand diagnostics",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Instant disclosure (no expand animation): the row content appears in place,
        // like the platform Settings apps.
        if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                val fullProfiles = dataSnapshot.heroes.count { it.hasFullProfile }
                val liveHeroes = dataSnapshot.heroes.count { it.isLive }
                val advancedHeroes = dataSnapshot.heroes.size - liveHeroes
                DataRow(
                    name = "heroes.json",
                    detail = "$liveHeroes live • $advancedHeroes advanced • $fullProfiles with full profile",
                    status = if (dataSnapshot.heroes.isEmpty()) "MISSING"
                    else if (dataSnapshot.heroesLatest) "LATEST"
                    else if (fullProfiles < dataSnapshot.heroes.size) "PARTIAL"
                    else "OK",
                    color = if (dataSnapshot.heroes.isEmpty()) MaterialTheme.colorScheme.error
                    else if (!dataSnapshot.heroesLatest && fullProfiles < dataSnapshot.heroes.size) ext.warning
                    else ext.success
                )
                DataRow(
                    name = "items.json",
                    detail = "${dataSnapshot.items.size} items",
                    status = if (dataSnapshot.items.isEmpty()) "MISSING" else if (dataSnapshot.itemsLatest) "LATEST" else "OK",
                    color = if (dataSnapshot.items.isEmpty()) MaterialTheme.colorScheme.error else ext.success
                )
                val adv = if (notes.advancedServer.hasContent) " • Advanced ${notes.advancedDisplayVersion}"
                else " • no Advanced / Nov 01 data in file"
                DataRow(
                    name = "patch_notes.json",
                    detail = "Patch $livePatch • ${notes.originalServer.heroChanges.size} hero / ${notes.originalServer.itemChanges.size} item changes$adv",
                    status = if (!notes.originalServer.hasContent) "MISSING" else if (notes.latest) "LATEST" else "OK",
                    color = if (notes.originalServer.hasContent) ext.success else MaterialTheme.colorScheme.error
                )
                RoleTypes.roles.forEach { role ->
                    val g = dataSnapshot.guides[role]
                    if (g == null) {
                        DataRow(
                            name = "${role.lowercase()}_guide.json",
                            detail = "Not found or invalid — overlay runs without a guide",
                            status = "MISSING",
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        val guidePatch = g.patch.substringBefore("-")
                        val older = guidePatch.isNotBlank() && guidePatch != livePatch
                        DataRow(
                            name = g.assetName,
                            detail = "${g.types.size} types • ${g.stepCount} steps • patch ${g.patch.ifBlank { "?" }}" +
                                (if (g.updated.isNotBlank()) " • ${g.updated}" else "") +
                                (if (older) " • older than $livePatch" else ""),
                            status = when {
                                older -> "OLDER"
                                g.latest -> "LATEST"
                                else -> "OK"
                            },
                            color = if (older) ext.warning else ext.success
                        )
                    }
                }
                val missingPicks = dataSnapshot.guides.values
                    .flatMap { guide ->
                        guide.types.flatMap { type ->
                            type.heroes.filter { it.heroId == null }.map { it.name }
                        }
                    }
                    .distinct()
                    .sorted()
                val knownItemNames = dataSnapshot.items.map { it.name.trim().lowercase() }.toSet()
                val missingItems = dataSnapshot.guides.values
                    .flatMap { guide -> guide.types.flatMap { it.coreItems } }
                    .filter { it.trim().lowercase() !in knownItemNames }
                    .distinct()
                    .sorted()
                if (missingPicks.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_missing_hero_picks, missingPicks.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning
                    )
                }
                if (missingItems.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_missing_core_items, missingItems.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning
                    )
                }
            }
        }
    }
}

@Composable
private fun DataRow(name: String, detail: String, status: String, color: Color) {
    AppCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AppStatusBadge(text = status, color = color)
        }
    }
}

/**
 * One expandable settings section in the shape of the SECURITY & INTEGRITY card: a
 * header row with an icon tile, title and one-line status summary, and a chevron that
 * rotates with the state. The section's controls live in [body] and render only while
 * expanded — collapsed by default, with the choice saved across a state restore — so
 * the whole section costs one row until the player opens it. Every control inside the
 * original cards keeps its tag and behaviour.
 */
@Composable
private fun CollapsibleSettingsCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    toggleTestTag: String,
    body: @Composable ColumnScope.() -> Unit
) {
    AppCard(modifier = Modifier.testTag(testTag)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AppDimens.TouchTargetMin)
                .clip(AppShapes.Card)
                .semantics { role = Role.Button }
                .clickable(onClick = onToggle)
                .testTag(toggleTestTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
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
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AppIcon(
                icon = AppIcons.ChevronDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }
            )
        }
        if (expanded) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(content = body)
        }
    }
}

package com.mlbb.plus.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mlbb.plus.BuildConfig
import com.mlbb.plus.R
import com.mlbb.plus.tts.VoiceGuideManager
import com.mlbb.plus.tts.VoiceGuideSettings
import com.mlbb.plus.tts.VoiceModel
import com.mlbb.plus.tts.VoiceModelInstaller
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppOutlinedButton
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.components.IconTile
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.BackgroundStartSettings
import com.mlbb.plus.ui.FloatingGuideSettings
import com.mlbb.plus.ui.rememberIgnoringBatteryOptimizations
import com.mlbb.plus.ui.model.GameData
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

@Composable
fun SettingsScreen(
    overlayGranted: Boolean,
    onOverlayGrantedChange: (Boolean) -> Unit,
    onOpenKnowledgeBase: () -> Unit = {},
    onBackgroundStartReturned: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = "Settings",
            subtitle = "Overlay permissions, voice coach & data health",
            leadingIcon = AppIcons.Gear
        )
        SettingsContent(
            overlayGranted = overlayGranted,
            onOverlayGrantedChange = onOverlayGrantedChange,
            onOpenKnowledgeBase = onOpenKnowledgeBase,
            onBackgroundStartReturned = onBackgroundStartReturned,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )
    }
}

@Composable
private fun SettingsContent(
    overlayGranted: Boolean,
    onOverlayGrantedChange: (Boolean) -> Unit,
    onOpenKnowledgeBase: () -> Unit,
    onBackgroundStartReturned: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = AppTheme.colors
    // Resume-reactive read for the background-start indicator's status badge.
    val batteryUnrestricted = rememberIgnoringBatteryOptimizations()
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
                    text = "On the next screen, find MLBB Plus and enable ‘Display over other apps’. Return here afterward.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            WidgetDisplayModeCard()

            SectionLabel("STARTUP PERMISSIONS")
            // Same card design as the overlay permission card above: icon tile + title +
            // subtitle, a full-width action button, then the instruction line. These are
            // indicators, not switches: the toggles that govern background execution live
            // in the phone's settings (MIUI Autostart, HyperOS Background autostart, EMUI
            // App launch, battery optimization...), and no public API can read or flip
            // them — so the cards hand the player to the owning screen. The return fires
            // the shared "back from settings" snackbar.
            val context = LocalContext.current
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { onBackgroundStartReturned() }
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
                            text = "Autostart / Auto launch",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Your phone's security app owns the auto-launch switch (MIUI: Autostart). Apps cannot read or flip it, so it needs a manual check.",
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
                        text = "Open autostart settings",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Text(
                    text = "On the next screen, find MLBB Plus and enable ‘Autostart’ / ‘Auto-launch’, then return to this app.",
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
                            text = "Your phone's battery manager (MIUI: Background autostart) may stop the guide while you are in-game unless background activity is allowed.",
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
                        text = "Open background settings",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Text(
                    text = "On the next screen, enable ‘Background autostart’ / ‘No battery restrictions’ for MLBB Plus, then return to this app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            VoiceGuideSection()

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
                            text = "Help & Knowledge Base",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Meta, hero tiers, rotation, CC matrix, battle spell CDs & objective timers",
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

            DataFilesSection()

            Text(
                text = "MLBB Plus v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * The floating guide's three display modes, as a one-of-N row in the FLOATING GUIDE section.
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            FloatingGuideSettings.MODES.forEach { mode ->
                val (labelRes, descriptionRes) = modeStrings(mode)
                FilterChip(
                    selected = mode == selectedMode,
                    onClick = { FloatingGuideSettings.setWidgetDisplayMode(context, mode) },
                    modifier = Modifier
                        .heightIn(min = AppDimens.TouchTargetMin)
                        .testTag("settings_widget_display_mode_$mode"),
                    shape = AppShapes.Chip,
                    label = {
                        Column {
                            Text(stringResource(labelRes), style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = stringResource(descriptionRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }
        Text(
            text = stringResource(R.string.guide_mode_applied),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Label + one-line description for a display mode, in the order the chips show them. */
private fun modeStrings(mode: String): Pair<Int, Int> = when (mode) {
    FloatingGuideSettings.MODE_SIMPLIFIED ->
        R.string.guide_mode_simplified to R.string.guide_mode_simplified_desc

    FloatingGuideSettings.MODE_MINI ->
        R.string.guide_mode_mini to R.string.guide_mode_mini_desc

    else -> R.string.guide_mode_full to R.string.guide_mode_full_desc
}

@Composable
private fun VoiceGuideSection() {
    val context = LocalContext.current
    val ext = AppTheme.colors
    val manager = remember { VoiceGuideManager(context) }
    DisposableEffect(Unit) {
        onDispose { manager.release() }
    }

    val revision = VoiceGuideSettings.revision
    val state = manager.state
    val enabled = remember(revision) { VoiceGuideSettings.isEnabled(context) }
    val engine = remember(revision) { VoiceGuideSettings.engine(context) }
    val voiceId = remember(revision) { VoiceGuideSettings.voice(context) }
    val rate = remember(revision) { VoiceGuideSettings.rate(context) }
    val autoSpeak = remember(revision) { VoiceGuideSettings.autoSpeak(context) }
    val announceSpells = remember(revision) { VoiceGuideSettings.announceSpells(context) }
    val installer = remember { VoiceModelInstaller(context) }

    val installedIds by produceState<Set<String>>(emptySet(), revision, state.installing, state.modelLabel) {
        value = withContext(Dispatchers.IO) {
            installer.models.filter { installer.isInstalled(it) }.map { it.id }.toSet()
        }
    }
    val selectedModel = installer.forVoice(voiceId)
    val selectedInstalled = selectedModel != null && selectedModel.id in installedIds

    SectionLabel("VOICE GUIDE")

    SettingsRow(
        title = "Voice Guide",
        subtitle = "Hear the current step through the floating guide. Nothing is spoken or focused until you switch this on.",
        checked = enabled,
        onChecked = { manager.setEnabled(it) },
        modifier = Modifier.testTag("settings_voice_guide_switch")
    )

    if (!enabled) {
        Text(
            text = "Off. The floating guide behaves exactly as before: no voice controls, no audio focus, no voice model downloaded.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    AppCard {
        VoiceSettingLabel("VOICE")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            installer.models.forEach { model ->
                model.speakers.keys.forEach { id ->
                    VoiceOptionChip(
                        label = voiceLabel(id, model),
                        selected = voiceId == id,
                        trailing = if (model.id in installedIds) "installed" else model.sizeLabel,
                        onClick = {
                            VoiceGuideSettings.setVoice(context, id)
                            manager.onSettingsChanged()
                        }
                    )
                }
            }
        }

        VoiceSettingLabel("SPEED")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            VoiceGuideSettings.RATES.forEach { option ->
                VoiceOptionChip(
                    label = speedLabel(option),
                    selected = abs(rate - option) < 0.001f,
                    trailing = null,
                    onClick = { manager.setRate(option) }
                )
            }
        }

        VoiceSettingLabel("ENGINE")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            VoiceOptionChip(
                label = "Automatic",
                selected = engine == VoiceGuideSettings.ENGINE_AUTO,
                trailing = "recommended",
                onClick = {
                    VoiceGuideSettings.setEngine(context, VoiceGuideSettings.ENGINE_AUTO)
                    manager.onSettingsChanged()
                }
            )
            VoiceOptionChip(
                label = "Neural (offline)",
                selected = engine == VoiceGuideSettings.ENGINE_SHERPA,
                trailing = "downloads once",
                onClick = {
                    VoiceGuideSettings.setEngine(context, VoiceGuideSettings.ENGINE_SHERPA)
                    manager.onSettingsChanged()
                }
            )
            VoiceOptionChip(
                label = "System voice",
                selected = engine == VoiceGuideSettings.ENGINE_SYSTEM,
                trailing = "no model needed",
                onClick = {
                    VoiceGuideSettings.setEngine(context, VoiceGuideSettings.ENGINE_SYSTEM)
                    manager.onSettingsChanged()
                }
            )
        }

        VoiceSettingLabel("VOICE MODEL ON THIS DEVICE")
        if (installedIds.isEmpty()) {
            Text(
                text = "No voice model downloaded yet. Turning Voice Guide on downloads the selected one (about 20 to 105 MB) to Android/data/<app>/files/tts. Speech then works offline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            installer.models.filter { it.id in installedIds }.forEach { model ->
                VoiceModelRow(model = model, onDelete = { manager.deleteModel(model) })
            }
        }

        if (state.installing) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
                Text(
                    text = state.progressLabel.ifBlank { "Preparing install" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppOutlinedButton(
                    onClick = { manager.cancelInstall() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cancel install")
                }
            }
        } else if (selectedModel != null) {
            AppButton(
                onClick = { manager.installSelectedModel() },
                leadingIcon = AppIcons.Download,
                modifier = Modifier.testTag("settings_install_voice_button")
            ) {
                Text(
                    text = if (selectedInstalled) {
                        "Reinstall voice • ${selectedModel.sizeLabel}"
                    } else {
                        "Install voice • ${selectedModel.sizeLabel}"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        AppOutlinedButton(
            onClick = { manager.playTestLine() },
            leadingIcon = AppIcons.VolumeHigh,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_test_voice_button")
        ) {
            Text("Play test voice", style = MaterialTheme.typography.labelLarge)
        }

        if (state.message.isNotBlank()) {
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.phase == VoiceGuideManager.Phase.ERROR) MaterialTheme.colorScheme.error else ext.success
            )
        }
        if (state.engineLabel.isNotBlank()) {
            Text(
                text = "Active engine: ${state.engineLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text(
            text = "Neural voice packs download once (" +
                installer.models.joinToString(", ") { "${it.sizeBytes / 1_000_000} MB" } +
                ") and then synthesise completely offline. Game audio is ducked cleanly while speaking.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    SettingsRow(
        title = "Speak automatically on each step",
        subtitle = "Read the new step once when the guide advances. Off means the Speaker button is the only way to hear a step.",
        checked = autoSpeak,
        onChecked = { VoiceGuideSettings.setAutoSpeak(context, it) }
    )
    SettingsRow(
        title = "Announce enemy battle spells",
        subtitle = "Say \"Enemy Flicker used\" when you tap a lane in the cooldown tracker. Off by default.",
        checked = announceSpells,
        onChecked = { VoiceGuideSettings.setAnnounceSpells(context, it) }
    )
}

@Composable
private fun VoiceSettingLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun VoiceOptionChip(label: String, selected: Boolean, trailing: String?, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.heightIn(min = AppDimens.TouchTargetMin),
        shape = AppShapes.Chip,
        label = {
            Column {
                Text(label, style = MaterialTheme.typography.labelMedium)
                if (!trailing.isNullOrBlank()) {
                    Text(
                        text = trailing,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.primary
        )
    )
}

@Composable
private fun VoiceModelRow(model: VoiceModel, onDelete: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppDimens.Space12, vertical = AppDimens.Space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = model.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${model.diskLabel} • ${model.speakers.size} voice" +
                        (if (model.speakers.size == 1) "" else "s"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AppTextButton(onClick = onDelete) {
                AppIcon(
                    icon = AppIcons.TrashCan,
                    contentDescription = "Delete ${model.label}",
                    tint = MaterialTheme.colorScheme.error,
                    size = AppDimens.IconSizeSmall
                )
                Text(" Delete", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun voiceLabel(id: String, model: VoiceModel): String = when (id) {
    VoiceGuideSettings.VOICE_KOKORO_FEMALE -> "Natural female"
    VoiceGuideSettings.VOICE_KOKORO_MALE -> "Natural male"
    VoiceGuideSettings.VOICE_PIPER_FEMALE -> "Fast female"
    VoiceGuideSettings.VOICE_PIPER_MALE -> "Fast male"
    else -> model.label
}

private fun speedLabel(rate: Float): String = when {
    rate < 0.9f -> "Relaxed 0.85×"
    rate > 1.1f -> "Brisk 1.25×"
    else -> "Normal 1.0×"
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppShapes.CardLarge)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChecked),
        shape = AppShapes.CardLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(AppDimens.Space16),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = AppDimens.Space12),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun DataFilesSection() {
    val ext = AppTheme.colors
    val notes = GameData.patchNotes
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
                        text = "Data status & troubleshooting",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Inspect bundled JSON datasets and guide versions",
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
                val fullProfiles = GameData.heroes.count { it.hasFullProfile }
                DataRow(
                    name = "heroes.json",
                    detail = "${GameData.liveHeroes.size} live • ${GameData.advancedHeroes.size} advanced • $fullProfiles with full profile",
                    status = if (GameData.heroes.isEmpty()) "MISSING"
                    else if (GameData.heroesLatest) "LATEST"
                    else if (fullProfiles < GameData.heroes.size) "PARTIAL"
                    else "OK",
                    color = if (GameData.heroes.isEmpty()) MaterialTheme.colorScheme.error
                    else if (!GameData.heroesLatest && fullProfiles < GameData.heroes.size) ext.warning
                    else ext.success
                )
                DataRow(
                    name = "items.json",
                    detail = "${GameData.items.size} items",
                    status = if (GameData.items.isEmpty()) "MISSING" else if (GameData.itemsLatest) "LATEST" else "OK",
                    color = if (GameData.items.isEmpty()) MaterialTheme.colorScheme.error else ext.success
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
                    val g = GameData.guides[role]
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
                val missingPicks = GameData.unlinkedGuidePicks
                val missingItems = GameData.unlinkedGuideItems
                if (missingPicks.isNotEmpty()) {
                    Text(
                        text = "Guide picks not in heroes.json: ${missingPicks.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning
                    )
                }
                if (missingItems.isNotEmpty()) {
                    Text(
                        text = "Guide core items not in items.json: ${missingItems.joinToString(", ")}",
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

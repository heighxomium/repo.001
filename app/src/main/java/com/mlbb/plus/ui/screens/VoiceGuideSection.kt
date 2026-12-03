package com.mlbb.plus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mlbb.plus.tts.VoiceGuideManager
import com.mlbb.plus.tts.VoiceGuideSettings
import com.mlbb.plus.tts.VoiceModel
import com.mlbb.plus.tts.VoiceModelInstaller
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppOutlinedButton
import com.mlbb.plus.ui.components.AppTextButton
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

@Composable
internal fun VoiceGuideSection() {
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

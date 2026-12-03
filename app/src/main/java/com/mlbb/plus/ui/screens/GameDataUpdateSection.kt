package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mlbb.plus.data.GameDataFileState
import com.mlbb.plus.data.GameDataFileStatus
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.IconTile
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.GameDataCredits
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppTheme
import com.mlbb.plus.ui.viewmodel.GameDataUpdateUiState

/**
 * The game-data update card in Settings.
 *
 * It shows what the app reads (the bundled catalogue or a downloaded copy), how fresh
 * every file is, and lets the player check for updates by hand or leave the periodic
 * check on. The status is decided on the patch the files really describe — the
 * `latest` flag a file may carry is never the answer on its own.
 */
@Composable
internal fun GameDataUpdateSection(
    state: GameDataUpdateUiState,
    onCheck: () -> Unit,
    onAutoChange: (Boolean) -> Unit
) {
    val ext = AppTheme.colors

    SectionLabel("GAME DATA")
    AppCard(modifier = Modifier.testTag("settings_game_data_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            IconTile(icon = AppIcons.Download, size = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = "Game data updates",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = summaryLine(state),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        AppButton(
            onClick = onCheck,
            loading = state.isChecking,
            leadingIcon = AppIcons.RotateRight,
            modifier = Modifier.testTag("settings_game_data_update_button")
        ) {
            Text(
                text = if (state.isChecking) "Checking for updates…" else "Check for updates",
                style = MaterialTheme.typography.labelLarge
            )
        }

        if (state.message.isNotBlank()) {
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.lastError.isNotBlank()) {
            Text(
                text = state.lastError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        SettingsRow(
            title = "Automatic updates",
            subtitle = "Check every few hours and install new catalogue data in the background",
            checked = state.autoUpdateEnabled,
            onChecked = onAutoChange,
            modifier = Modifier.testTag("settings_game_data_auto_row")
        )

        Text(
            text = "Files",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )

        state.files.forEach { file ->
            GameDataFileRow(file = file, cataloguePatch = state.cataloguePatch)
        }

        // The credit the data requires, and the line that says what this project is
        // not. A reader of the numbers has to be able to see where they came from.
        Text(
            text = GameDataCredits.ATTRIBUTION,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = GameDataCredits.NON_AFFILIATION,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** One file of the data set, with the state it is in. */
@Composable
private fun GameDataFileRow(file: GameDataFileStatus, cataloguePatch: String) {
    val ext = AppTheme.colors
    val label = when (file.state) {
        GameDataFileState.CURRENT -> "CURRENT"
        GameDataFileState.UPDATE_AVAILABLE -> "UPDATE"
        GameDataFileState.OUTDATED_PATCH -> "OLDER"
        GameDataFileState.FAILED -> "FAILED"
        GameDataFileState.UNKNOWN -> "UNKNOWN"
    }
    val color = when (file.state) {
        GameDataFileState.CURRENT -> ext.success
        GameDataFileState.UPDATE_AVAILABLE -> ext.info
        GameDataFileState.OUTDATED_PATCH -> ext.warning
        GameDataFileState.FAILED -> MaterialTheme.colorScheme.error
        GameDataFileState.UNKNOWN -> ext.warning
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_game_data_file_${file.name}"),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = fileDetail(file, cataloguePatch),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AppStatusBadge(text = label, color = color)
    }
}

/** The one-line summary above the button. */
private fun summaryLine(state: GameDataUpdateUiState): String {
    val parts = mutableListOf<String>()
    if (state.cataloguePatch.isNotBlank()) parts += "Patch ${state.cataloguePatch}"
    parts += "${state.files.size} files"
    parts += checkedLabel(state.lastCheckAt)
    return parts.joinToString(" · ")
}

/** What one file is and how fresh it is. */
private fun fileDetail(file: GameDataFileStatus, cataloguePatch: String): String {
    val parts = mutableListOf<String>()
    parts += if (file.downloaded) "downloaded" else "bundled"
    if (file.patch.isNotBlank()) parts += "patch ${file.patch}"
    if (file.date.isNotBlank()) parts += file.date
    when (file.state) {
        GameDataFileState.OUTDATED_PATCH ->
            if (cataloguePatch.isNotBlank()) parts += "older than patch $cataloguePatch"

        GameDataFileState.UPDATE_AVAILABLE -> parts += "a newer version is published"
        else -> Unit
    }
    return parts.joinToString(" · ")
}

/** When the source was read last. */
private fun checkedLabel(lastCheckAt: Long): String {
    if (lastCheckAt <= 0L) return "not checked yet"
    val minutes = (System.currentTimeMillis() - lastCheckAt) / 60_000
    return when {
        minutes < 1L -> "checked just now"
        minutes < 60L -> "checked $minutes min ago"
        minutes < 60L * 24L -> "checked ${minutes / 60L} h ago"
        else -> "checked ${minutes / (60L * 24L)} d ago"
    }
}

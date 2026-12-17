package com.mlbb.plus.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.IconTile
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.DatasetLogLine
import com.mlbb.plus.ui.model.DatasetStore
import com.mlbb.plus.ui.model.DatasetUpdateRunner
import com.mlbb.plus.ui.model.DatasetUpdateState
import com.mlbb.plus.ui.model.DatasetVersionStatus
import com.mlbb.plus.ui.model.DownloadLogStore
import com.mlbb.plus.ui.model.GameDataRepositories
import com.mlbb.plus.ui.model.MAX_DATASET_LOG_LINES
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * The GAME DATASETS card: what is installed, and one button that updates it.
 *
 * The download itself is not started here. It runs in [DatasetUpdateRunner], whose scope outlives
 * this composable: the card used to launch it from `rememberCoroutineScope()`, so switching to Home
 * or Heroes disposed Settings, cancelled the coroutine and cut the transfer mid-file. The card now
 * observes the run and draws it, so leaving and coming back shows the same progress and result
 * (the run's log itself is sheltered under Settings -> Advanced, see [DatasetDownloadLogSection]).
 */
@Composable
internal fun DatasetUpdateCard(
    updateStateFlow: StateFlow<DatasetUpdateState> = DatasetUpdateRunner.state,
    onUpdate: (Context) -> Unit = { target -> DatasetUpdateRunner.start(target) }
) {
    // The hosting Activity is kept separately: applying a generation recreates it, and an
    // application context cannot recreate anything.
    val host = LocalContext.current
    val context = host.applicationContext
    val updateState by updateStateFlow.collectAsStateWithLifecycle()
    val ext = AppTheme.colors
    var expanded by rememberSaveable { mutableStateOf(false) }
    var statuses by remember { mutableStateOf<List<DatasetVersionStatus>>(emptyList()) }
    var loadingStatus by remember { mutableStateOf(false) }
    // A finished run read the rows back after installing, so they beat the ones read on expand.
    val versionRows = updateState.statuses.ifEmpty { statuses }

    // Rows are read when the card is opened and the run has not supplied them.
    LaunchedEffect(expanded) {
        if (expanded && statuses.isEmpty()) {
            loadingStatus = true
            try {
                statuses = withContext(Dispatchers.IO) { DatasetStore.versionStatuses(context) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                statuses = emptyList()
            } finally {
                loadingStatus = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space10)) {
        AppCard(
            onClick = { expanded = !expanded },
            modifier = Modifier.testTag("settings_dataset_update_toggle")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTile(icon = AppIcons.Download, size = 40.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                    Text(
                        text = stringResource(R.string.dataset_card_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.dataset_card_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AppIcon(
                    icon = AppIcons.ChevronDown,
                    contentDescription = if (expanded) "Collapse dataset updates" else "Expand dataset updates",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }
                )
            }
        }

        if (expanded) {
            AppCard(modifier = Modifier.testTag("settings_dataset_update_content")) {
                Text(
                    text = stringResource(R.string.dataset_card_versions),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                when {
                    loadingStatus -> Text(
                        stringResource(R.string.dataset_card_reading_versions),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    versionRows.isEmpty() -> Text(
                        stringResource(R.string.dataset_card_versions_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning
                    )
                    else -> versionRows.forEach { status ->
                        DatasetVersionRow(status)
                    }
                }

                AppButton(
                    // The tap only *asks* for a run; the run itself belongs to the runner, so a
                    // navigation event cannot cancel it the way disposing this screen used to.
                    onClick = { if (!updateState.running) onUpdate(context) },
                    enabled = !updateState.running,
                    loading = updateState.running,
                    modifier = Modifier.testTag("settings_update_all_datasets_button")
                ) {
                    Text(
                        stringResource(
                            if (updateState.running) R.string.dataset_card_updating
                            else R.string.dataset_card_update_all
                        )
                    )
                }

                updateState.message?.let { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            updateState.running -> MaterialTheme.colorScheme.onSurfaceVariant
                            updateState.succeeded -> ext.success
                            else -> ext.warning
                        }
                    )
                }

                if (updateState.succeeded) {
                    // Deliberate instead of a force-stop instruction (P4.03): applying re-reads the
                    // installed generation in this process. A running floating guide keeps its own
                    // snapshot until that service restarts, which is why the message above says
                    // "apply" rather than promising the overlay follows immediately.
                    TextButton(
                        onClick = {
                            DatasetUpdateRunner.clearResult()
                            applyInstalledGeneration(host)
                        },
                        modifier = Modifier.testTag("settings_apply_datasets_button")
                    ) {
                        Text(stringResource(R.string.dataset_apply_now))
                    }
                }


                Text(
                    text = stringResource(R.string.dataset_card_explainer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // The provider credit no longer lives here: this card and the Data status &
                // troubleshooting section below are both in Settings, so the credit is
                // consolidated there (owner decision 2026-12-11, support/docs/main/links.md §4).
                // Every bundled or downloaded JSON file still carries the same sentence in
                // its own attribution field (support/scripts/datasets/sync_attribution.py keeps them in step).
            }
        }
    }
}

/**
 * The download log, sheltered under Settings -> Advanced: the live run's lines while a run is
 * in flight, the on-disk log of the last run otherwise, so a failure the player wants to report
 * is still there after a restart. The stored log is read when this first composes — the
 * Advanced card composes it only while expanded, the same read-on-open behaviour the dataset
 * card had when the log lived inside it.
 */
@Composable
internal fun DatasetDownloadLogSection(
    updateStateFlow: StateFlow<DatasetUpdateState> = DatasetUpdateRunner.state
) {
    val host = LocalContext.current
    val context = host.applicationContext
    val ext = AppTheme.colors
    val updateState by updateStateFlow.collectAsStateWithLifecycle()
    val storedLines = remember { mutableStateListOf<DatasetLogLine>() }
    var logCopied by remember { mutableStateOf(false) }
    val logLines: List<DatasetLogLine> = updateState.lines.ifEmpty { storedLines }

    LaunchedEffect(Unit) {
        if (storedLines.isEmpty()) {
            val stored = withContext(Dispatchers.IO) { DownloadLogStore.read(context) }
            if (storedLines.isEmpty()) storedLines.addAll(stored.takeLast(MAX_DATASET_LOG_LINES))
        }
    }

    if (logLines.isEmpty()) {
        Text(
            text = stringResource(R.string.dataset_log_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.dataset_card_log),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // A screenshot is a lossy bug report: the player cannot select text out of the box, and
        // a paste is what a maintainer can actually diff. Clipboard only -- no storage
        // permission, no share sheet, nothing to find afterwards.
        TextButton(
            onClick = {
                copyDownloadLog(host, logLines)
                logCopied = true
            },
            modifier = Modifier.testTag("settings_dataset_copy_log")
        ) {
            Text(stringResource(R.string.dataset_card_copy_log))
        }
    }
    DatasetDownloadLog(lines = logLines)
    if (logCopied) {
        Text(
            text = stringResource(R.string.dataset_card_log_copied),
            style = MaterialTheme.typography.labelSmall,
            color = ext.success
        )
    }
}

/**
 * Put the visible log on the clipboard as plain text, one line each. Nothing is redacted here
 * because nothing redactable is ever written: `DownloadTrace` lines carry a path, a size, a
 * duration and a reason, and `InstallProgress` has no field for a token or a URL.
 */
private fun copyDownloadLog(context: Context, lines: List<DatasetLogLine>) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val text = lines.joinToString(separator = "\n") { it.text }
    clipboard.setPrimaryClip(
        ClipData.newPlainText(context.getString(R.string.dataset_card_log_clip_label), text)
    )
}

/**
 * Compact terminal-style log under the update button. It scrolls on its own (the settings
 * page scrolls around it) and follows the newest line, so a running download stays visible
 * without the player having to scroll.
 */
@Composable
private fun DatasetDownloadLog(
    lines: List<DatasetLogLine>,
    modifier: Modifier = Modifier
) {
    val ext = AppTheme.colors
    val scroll = rememberScrollState()
    LaunchedEffect(lines.size) {
        if (lines.isEmpty()) return@LaunchedEffect
        // Wait one frame so this line has been laid out and scroll.maxValue is current.
        withFrameNanos { }
        scroll.scrollTo(scroll.maxValue)
    }
    val lineStyle = MaterialTheme.typography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_dataset_update_log"),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = appHairlineBorder()
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 132.dp)
                .verticalScroll(scroll)
                .padding(AppDimens.Space10),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
        ) {
            lines.forEach { line ->
                Text(
                    text = line.text,
                    style = lineStyle,
                    color = when (line.level) {
                        DatasetLogLine.Level.FILE -> MaterialTheme.colorScheme.onSurface
                        DatasetLogLine.Level.SUCCESS -> ext.success
                        DatasetLogLine.Level.ERROR -> MaterialTheme.colorScheme.error
                        DatasetLogLine.Level.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DatasetVersionRow(status: DatasetVersionStatus) {
    val ext = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AppDimens.Space2)
            .testTag("dataset_version_${status.fileName}"),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
            Text("${status.title} · ${status.fileName}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = buildString {
                    append(status.version)
                    if (status.updated.isNotBlank()) append(" • as of ${status.updated}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AppStatusBadge(
            text = if (status.isDownloadedOverride) "UPDATED" else "BUNDLED",
            color = if (status.isDownloadedOverride) ext.info else ext.success
        )
    }
}

/**
 * Re-read the generation that was just installed.
 *
 * Invalidating first is the whole point: `load()` publishes once and then early-returns, so
 * recreating the Activity alone would render the old generation again. The overlay service reads
 * the same repository, so it picks the new set up when it next starts -- not mid-session.
 */
private fun applyInstalledGeneration(context: Context) {
    GameDataRepositories.default.invalidate()
    context.findActivity()?.recreate()
}

/** The hosting Activity, unwrapped from Compose's context chain. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

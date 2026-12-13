package com.mlbb.plus.ui.model

import android.content.Context
import com.mlbb.plus.ui.model.access.DatasetRuntime
import com.mlbb.plus.ui.model.access.InstallOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/**
 * One line of the Settings download log.
 *
 * [level] only chooses the line colour; the text itself is plain, so a copied log can be
 * pasted into a bug report without translation.
 */
data class DatasetLogLine(val text: String, val level: Level = Level.INFO) {
    enum class Level { INFO, FILE, SUCCESS, ERROR }
}

/**
 * Downloads the private generation through the authenticated dataset API.
 *
 * This object used to fetch every file from GitHub's raw host under a public commit SHA, with no
 * authentication at all (docs/temp/temp.rep.1212.md#archive-private-dataset-contract §8.4). That path is gone: there is
 * no public URL, no commit SHA and no unauthenticated request in this file any more -- a guard in
 * `scripts/tests/test_sync_cdn_assets.py` fails the build if one reappears. Every byte now comes
 * from `PrivateDatasetInstaller`, which requires a fresh approval and installs only after
 * downloading and verifying the complete set.
 *
 * It also refuses to run at all unless the access state says approved *right now*, so a Settings
 * tap cannot start a download during a revocation or an outage.
 */
object DatasetUpdater {
    /**
     * Download, validate and install the active private generation.
     *
     * [onLog] receives one line per step so the Settings card can show live progress. It is
     * invoked from the IO dispatcher, so a UI collector has to hop to the main thread itself.
     */
    suspend fun updateAll(
        context: Context,
        onLog: suspend (DatasetLogLine) -> Unit = {}
    ): List<DatasetVersionStatus> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val coroutineContext = currentCoroutineContext()
        coroutineContext.ensureActive()

        val runtime = DatasetRuntime.get(appContext)
        if (!runtime.isApprovedNow()) {
            onLog(DatasetLogLine("Access is not currently approved; nothing was downloaded.", DatasetLogLine.Level.ERROR))
            throw IllegalStateException("Dataset access is not approved.")
        }

        onLog(DatasetLogLine("Requesting the active dataset manifest…"))
        val outcome = runtime.installer.update(appContext)
        when (outcome) {
            is InstallOutcome.Installed -> {
                onLog(
                    DatasetLogLine(
                        text = "Installed generation ${outcome.generation} (${outcome.files} files).",
                        level = DatasetLogLine.Level.SUCCESS
                    )
                )
            }
            is InstallOutcome.Denied -> {
                onLog(DatasetLogLine("The server did not approve this account.", DatasetLogLine.Level.ERROR))
                throw IllegalStateException("Dataset access was refused.")
            }
            is InstallOutcome.Unavailable -> {
                onLog(DatasetLogLine("Could not verify access: ${outcome.reason}", DatasetLogLine.Level.ERROR))
                throw IllegalStateException("Dataset access could not be verified.")
            }
            is InstallOutcome.Failed -> {
                onLog(DatasetLogLine("Download failed: ${outcome.reason}", DatasetLogLine.Level.ERROR))
                throw IllegalStateException("Dataset download failed.")
            }
        }
        DatasetStore.versionStatuses(appContext)
    }
}

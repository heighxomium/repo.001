package com.mlbb.plus.ui.model

import android.content.Context
import android.os.SystemClock
import com.mlbb.plus.Diag
import com.mlbb.plus.ui.model.access.DatasetRuntime
import com.mlbb.plus.ui.model.access.InstallOutcome
import com.mlbb.plus.ui.model.access.InstallProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/**
 * One line of the Settings download log.
 *
 * [level] only chooses the line colour; [text] is the finished line, stamp and all
 * ([DownloadTrace] decides its shape), so a copied log can be pasted into a bug report without
 * translation. What may appear in it is bounded by construction: [InstallProgress] carries a path,
 * a size, a duration and a reason, and never a token, a header or a URL.
 */
data class DatasetLogLine(val text: String, val level: Level = Level.INFO) {
    enum class Level { INFO, FILE, SUCCESS, ERROR }
}

/**
 * Downloads the private generation through the authenticated dataset API, and writes down what
 * happened while it does.
 *
 * This object used to fetch every file from GitHub's raw host under a public commit SHA, with no
 * authentication at all (support/docs/temp/temp.rep.1212.md#archive-private-dataset-contract §8.4). That path is gone: there is
 * no public URL, no commit SHA and no unauthenticated request in this file any more -- a guard in
 * `support/scripts/tests/test_sync_cdn_assets.py` fails the build if one reappears. Every byte now comes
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
     * [onLog] receives one line per event — including one per file, which is the part a player
     * actually waits through — so the Settings card can show live progress. Every line is also
     * appended to [DownloadLogStore], because the card's list dies with the screen and the report
     * is written after the failure. [onLog] is invoked from the IO dispatcher, so a UI collector has
     * to hop to the main thread itself.
     */
    suspend fun updateAll(
        context: Context,
        onLog: suspend (DatasetLogLine) -> Unit = {}
    ): List<DatasetVersionStatus> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val coroutineContext = currentCoroutineContext()
        coroutineContext.ensureActive()

        val startedAt = SystemClock.elapsedRealtime()

        /** One line: stamped from the start of this run, written to the ring file, then handed on. */
        suspend fun emit(kind: String, text: String, level: DatasetLogLine.Level) {
            val line = DatasetLogLine(
                text = DownloadTrace.stamp(SystemClock.elapsedRealtime() - startedAt, kind, text),
                level = level
            )
            DownloadLogStore.append(appContext, line)
            onLog(line)
            // The same fact, once, on logcat: it costs nothing, and it is what is left if the ring
            // file cannot be read back. Note it carries the text, not the whole line -- the stamp
            // is for the human reading the file.
            if (level == DatasetLogLine.Level.ERROR) Diag.dataset.w { text } else Diag.dataset.i { text }
        }

        val runtime = DatasetRuntime.get(appContext)
        if (!runtime.isApprovedNow()) {
            emit(DownloadTrace.STOP, "Access is not currently approved; nothing was downloaded.", DatasetLogLine.Level.ERROR)
            throw IllegalStateException("Dataset access is not approved.")
        }

        emit(DownloadTrace.START, "Requesting the active dataset manifest…", DatasetLogLine.Level.INFO)
        val outcome = runtime.installer.update(appContext) { progress ->
            when (progress) {
                is InstallProgress.Started -> emit(
                    DownloadTrace.START,
                    "generation ${progress.generation} · ${progress.files} files · " +
                        DownloadTrace.bytes(progress.bytes),
                    DatasetLogLine.Level.INFO
                )
                is InstallProgress.FileDone -> {
                    val columns = buildString {
                        append("${progress.done}/${progress.total}")
                        append("  ")
                        append(progress.path)
                        append("  ")
                        append(DownloadTrace.bytes(progress.bytes))
                        append("  ")
                        append(DownloadTrace.duration(progress.millis))
                        progress.reason?.let { append("  ").append(it) }
                    }
                    emit(
                        if (progress.reason == null) DownloadTrace.FILE else DownloadTrace.STOP,
                        columns,
                        if (progress.reason == null) DatasetLogLine.Level.FILE else DatasetLogLine.Level.ERROR
                    )
                }
            }
        }
        when (outcome) {
            is InstallOutcome.Installed -> {
                emit(
                    DownloadTrace.DONE,
                    "Installed generation ${outcome.generation} · ${outcome.files} files · " +
                        DownloadTrace.duration(SystemClock.elapsedRealtime() - startedAt),
                    DatasetLogLine.Level.SUCCESS
                )
            }
            is InstallOutcome.Denied -> {
                emit(DownloadTrace.STOP, "The server did not approve this account.", DatasetLogLine.Level.ERROR)
                throw IllegalStateException("Dataset access was refused.")
            }
            is InstallOutcome.Unavailable -> {
                emit(DownloadTrace.STOP, "Could not verify access: ${outcome.reason}", DatasetLogLine.Level.ERROR)
                throw IllegalStateException("Dataset access could not be verified.")
            }
            is InstallOutcome.Failed -> {
                emit(DownloadTrace.STOP, "Download failed: ${outcome.reason}", DatasetLogLine.Level.ERROR)
                throw IllegalStateException("Dataset download failed.")
            }
        }
        DatasetStore.versionStatuses(appContext)
    }
}

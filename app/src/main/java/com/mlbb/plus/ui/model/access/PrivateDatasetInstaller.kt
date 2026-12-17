package com.mlbb.plus.ui.model.access

import android.content.Context
import android.os.SystemClock
import com.mlbb.plus.ui.model.DatasetStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

/** What one private-dataset update did. */
internal sealed interface InstallOutcome {
    data class Installed(val generation: String, val files: Int) : InstallOutcome

    /** Nothing downloaded, or a download failed: the previous complete generation stays active. */
    data class Failed(val reason: String) : InstallOutcome

    /** The server refused this session; the caller locks and, only for revocation, may delete. */
    data class Denied(val revoked: Boolean) : InstallOutcome

    /** A check failed without changing the installed data: locked, retryable. */
    data class Unavailable(val reason: String) : InstallOutcome
}

/**
 * What an install tells its caller while it runs. One fact per event, no formatting: the log shape
 * belongs to whoever writes it down (`DownloadTrace`), not to the download.
 *
 * Deliberately absent: the session token, any URL, any header. A progress event may describe a
 * path, a size, a duration and a reason, and nothing else — this type is the only channel a
 * download has to the outside world, so what it cannot carry cannot leak.
 */
internal sealed interface InstallProgress {
    /** The manifest is pinned and verified, so the work is known: [files] files, [bytes] declared. */
    data class Started(val generation: String, val files: Int, val bytes: Long) : InstallProgress

    /**
     * One file finished: [done] of [total], how long it took, and [reason] when it did not survive
     * verification. Emitted for every file, in manifest order, after its window has completed.
     */
    data class FileDone(
        val done: Int,
        val total: Int,
        val path: String,
        val bytes: Long,
        val millis: Long,
        val reason: String?
    ) : InstallProgress
}

/**
 * Downloads one immutable private generation and installs it atomically (contract §8.1).
 *
 * Order of guarantees:
 *  1. The manifest is fetched and pinned to one generation; every file request carries that same
 *     generation, so a generation cannot change halfway through an update.
 *  2. The manifest must be EXACTLY the app's expected set ([DatasetStore.allPaths]) -- no
 *     missing, extra or duplicate path, valid schema, `g-…` id, sizes and digests.
 *  3. Each file streams straight from the response into an app-private staging file under a byte
 *     budget and is hashed while writing; a short, long, wrong or cancelled transfer is discarded.
 *     No file's bytes are ever held in memory (P2.07: the contract's aggregate ceiling is far larger
 *     than any heap a widget service should claim).
 *  4. Files are fetched in bounded windows ([maxParallelFiles] at a time) instead of one after
 *     another. The whole generation is still staged before anything is promoted, so the window only
 *     changes how long an update takes, not what may be installed; a window that contains a refusal
 *     stops the update before the next window starts.
 *  5. The staged directory is handed to [DatasetStore.installGeneration], which validates it
 *     file by file and switches one atomic pointer only after everything succeeded. A failure
 *     anywhere keeps the previous set.
 *  6. What happened is reported as [InstallProgress], after each window, on the caller's coroutine.
 *     It is a log, not a control channel: reporting cannot change what is installed, and a caller
 *     that ignores it is exactly as safe as one that writes every line down.
 *
 * There is no public fallback: this is the only path that installs protected data.
 */
internal class PrivateDatasetInstaller(
    private val transport: DatasetTransport,
    private val store: DatasetStoreOperations = DatasetStoreBacked(DatasetStore),
    /** Monotonic: a per-file duration must not jump because the phone's clock did. */
    private val now: () -> Long = { SystemClock.elapsedRealtime() },
    /**
     * How many files are in flight at once. A parameter rather than a constant so a test can pin
     * it small enough to observe a window boundary; production leaves the default.
     */
    private val maxParallelFiles: Int = DEFAULT_PARALLEL_FILES
) {
    init {
        require(maxParallelFiles >= 1) { "maxParallelFiles must be positive" }
    }

    /**
     * [progress] is called from this coroutine, never from a worker: one caller, in order, so a
     * writer needs no lock. It is reported after each window completes, because a file's outcome is
     * only known once it has been staged, hashed and matched.
     */
    suspend fun update(
        context: Context,
        progress: suspend (InstallProgress) -> Unit = {}
    ): InstallOutcome = withContext(Dispatchers.IO) {
        val token = sessionToken() ?: return@withContext InstallOutcome.Unavailable("not signed in")
        if (!approvalIsCurrent()) return@withContext InstallOutcome.Failed("approval is not current")
        val manifestResponse = transport.manifest(token)
        val manifest = when (manifestResponse) {
            is ManifestResponse.Ok -> manifestResponse.manifest
            ManifestResponse.NotApproved -> return@withContext InstallOutcome.Denied(revoked = false)
            ManifestResponse.Revoked -> return@withContext InstallOutcome.Denied(revoked = true)
            ManifestResponse.Unauthorized -> return@withContext InstallOutcome.Unavailable("unauthorized")
            ManifestResponse.Unavailable -> return@withContext InstallOutcome.Failed("manifest unavailable")
        }
        val expected = store.expectedPaths()
        try {
            PrivateDatasetContract.requireExactSet(manifest, expected)
        } catch (violation: PrivateDatasetContract.ContractViolation) {
            return@withContext InstallOutcome.Failed(violation.message ?: "manifest does not match the expected set")
        }
        val totalBytes = manifest.entries.sumOf { it.size }
        progress(InstallProgress.Started(manifest.generation, manifest.entries.size, totalBytes))
        val stagingRoot = File(context.filesDir, STAGING_DIR)
        stagingRoot.deleteRecursively()
        val generationDir = File(stagingRoot, manifest.generation)
        if (!generationDir.mkdirs()) return@withContext InstallOutcome.Failed("could not create staging")
        try {
            for ((windowIndex, window) in manifest.entries.chunked(maxParallelFiles).withIndex()) {
                currentCoroutineContext().ensureActive()
                // Checked once per window rather than per file: the predicate is shared state, and
                // one caller is cheaper to reason about than N. The cost is that a window already
                // in flight finishes; the next one never starts, and nothing is installed.
                if (!approvalIsCurrent()) {
                    return@withContext InstallOutcome.Failed("approval expired during the transfer")
                }
                val stopped = fetchWindow(
                    entries = window,
                    token = token,
                    generation = manifest.generation,
                    generationDir = generationDir,
                    first = windowIndex * maxParallelFiles + 1,
                    total = manifest.entries.size,
                    progress = progress
                )
                if (stopped != null) return@withContext stopped
            }
            if (!approvalIsCurrent()) {
                return@withContext InstallOutcome.Failed("approval expired before install")
            }
            store.installGeneration(context, generationDir)
            InstallOutcome.Installed(manifest.generation, manifest.entries.size)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            InstallOutcome.Failed(error.message ?: "install failed")
        } finally {
            stagingRoot.deleteRecursively()
        }
    }

    /**
     * Fetch one window of entries at the same time, report what each file did, and return the
     * outcome that has to stop the update (or null when the window staged cleanly).
     *
     * The failure is chosen by [FileOutcome.rank], not by whichever request happened to finish
     * first, so the same refusal produces the same [InstallOutcome] whether one file or five were
     * in flight. Reporting happens here, on the caller's coroutine, in manifest order: a writer
     * sees a sequence that reads like the log it becomes, not a race.
     */
    private suspend fun fetchWindow(
        entries: List<PrivateDatasetContract.Entry>,
        token: String,
        generation: String,
        generationDir: File,
        first: Int,
        total: Int,
        progress: suspend (InstallProgress) -> Unit
    ): InstallOutcome? = coroutineScope {
        val outcomes = entries
            .map { entry -> async(Dispatchers.IO) { fetchOne(entry, token, generation, generationDir) } }
            .map { it.await() }
        outcomes.forEachIndexed { index, outcome ->
            progress(
                InstallProgress.FileDone(
                    done = first + index,
                    total = total,
                    path = outcome.path,
                    bytes = outcome.bytes,
                    millis = outcome.millis,
                    reason = outcome.reason
                )
            )
        }
        // The rank that decides which failure survives lives on the file's outcome, not on the
        // InstallOutcome it carries: pick the worst-ranked file that failed, then report that.
        outcomes.filter { it.outcome != null }.minByOrNull { it.rank }?.outcome
    }

    /** One file request, staged and verified, with what should be reported and what should stop. */
    private fun fetchOne(
        entry: PrivateDatasetContract.Entry,
        token: String,
        generation: String,
        generationDir: File
    ): FileOutcome {
        val target = File(generationDir, entry.path).apply { parentFile?.mkdirs() }
        val startedAt = now()
        fun finished(outcome: InstallOutcome?, rank: Int, reason: String?): FileOutcome =
            FileOutcome(entry.path, entry.size, now() - startedAt, reason, outcome, rank)
        return when (val file = transport.openFile(token, generation, entry.path, entry.size)) {
            is FileResponse.Bytes ->
                if (writeVerified(file, entry, target)) {
                    finished(outcome = null, rank = 0, reason = null)
                } else {
                    finished(
                        InstallOutcome.Failed("verification failed for ${entry.path}"),
                        RANK_TRANSFER,
                        "did not match the manifest"
                    )
                }
            FileResponse.Unauthorized ->
                finished(InstallOutcome.Unavailable("unauthorized"), RANK_UNAUTHORIZED, "session expired")
            is FileResponse.Denied -> {
                val revoked = file.revoked || wasRevoked(token)
                finished(InstallOutcome.Denied(revoked), RANK_DENIED, "access refused")
            }
            FileResponse.NotFound ->
                finished(InstallOutcome.Failed("missing ${entry.path}"), RANK_MISSING, "not on the server")
            is FileResponse.Unavailable ->
                finished(InstallOutcome.Failed("transfer failed"), RANK_TRANSFER, "transfer failed")
        }
    }

    /**
     * What one file in a window did. [rank] orders refusals: a revocation outranks an unapproved
     * account, which outranks an expired session, a missing file and a bad transfer -- the caller
     * acts on the strongest signal the window produced, not on timing.
     *
     * A staged file carries `outcome = null`; anything else stops the update.
     */
    private data class FileOutcome(
        val path: String,
        val bytes: Long,
        val millis: Long,
        val reason: String?,
        val outcome: InstallOutcome?,
        val rank: Int
    )

    /**
     * Stream one file into [target] under its declared size, hashing as it is written, then check
     * the digest. Nothing is buffered beyond one read block, so a large file costs disk, not heap.
     * A rejected transfer deletes the partial file.
     */
    private fun writeVerified(
        file: FileResponse.Bytes,
        entry: PrivateDatasetContract.Entry,
        target: File
    ): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        var overflowed = false
        file.stream.use { input: InputStream ->
            target.outputStream().use { output ->
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > entry.size || total > PrivateDatasetContract.MAX_FILE_BYTES) {
                        overflowed = true
                        break
                    }
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                }
            }
        }
        if (overflowed || total != entry.size) {
            target.delete()
            return false
        }
        val hex = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
        if (hex != entry.sha256) {
            target.delete()
            return false
        }
        return true
    }

    private fun wasRevoked(token: String): Boolean =
        (transport.access(token) as? AccessResponse.Revoked) != null

    /** Injected by the composition root: the signed-in token and a fresh approval, or nothing. */
    var sessionToken: () -> String? = { null }
        private set
    var approvalIsCurrent: () -> Boolean = { false }
        private set

    fun bindSession(token: () -> String?, approvalIsCurrent: () -> Boolean) {
        this.sessionToken = token
        this.approvalIsCurrent = approvalIsCurrent
    }

    companion object {
        private const val STAGING_DIR = "mlbb-dataset-staging"

        /**
         * Five files in flight: a generation is 75 files, so a window turns 75 serial round trips
         * into 15, and a file that has to be re-read costs at most five abandoned transfers. Each
         * file costs one 64 KiB read block, so the ceiling is heap-free either way.
         */
        private const val DEFAULT_PARALLEL_FILES = 5

        private const val RANK_DENIED = 0
        private const val RANK_UNAUTHORIZED = 1
        private const val RANK_MISSING = 2
        private const val RANK_TRANSFER = 3
    }
}

/**
 * The [DatasetStore] entry points the installer depends on.
 *
 * An interface rather than the object itself so a JVM test can supply a recorder: the real store
 * validates a generation against the bundled assets, which a unit test must not require.
 */
internal interface DatasetStoreOperations {
    /** The exact set a generation must contain, in the order the store lists it. */
    fun expectedPaths(): List<String>

    /**
     * Validates a generation already staged on disk and installs it, consuming the directory.
     * Called only after every file streamed and verified, so no in-memory payload exists here.
     */
    fun installGeneration(context: Context, stagedDirectory: File)
}

/** The production implementation: the app's single [DatasetStore]. */
internal class DatasetStoreBacked(private val store: DatasetStore) : DatasetStoreOperations {
    override fun expectedPaths(): List<String> = store.allPaths

    override fun installGeneration(context: Context, stagedDirectory: File) =
        store.installGeneration(context, stagedDirectory)
}

/** Remove app-owned downloaded generations after a confirmed revocation (contract §8.3). */
internal object PrivateDatasetEraser {
    /**
     * Deletes only app-owned dataset directories and staging, inside `filesDir`. Returns the paths
     * it could not remove. This is not secure erasure and never touches bundled assets.
     */
    fun erase(context: Context): List<String> {
        val failures = mutableListOf<String>()
        listOf("mlbb-datasets", "mlbb-dataset-staging").forEach { name ->
            val directory = File(context.filesDir, name)
            if (directory.exists() && !directory.deleteRecursively()) failures += name
        }
        return failures
    }
}

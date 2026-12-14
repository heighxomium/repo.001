package com.mlbb.plus.ui.model.access

import android.content.Context
import com.mlbb.plus.ui.model.DatasetStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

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
 *  4. The staged directory is handed to [DatasetStore.installGeneration], which validates it
 *     file by file and switches one atomic pointer only after everything succeeded. A failure
 *     anywhere keeps the previous set.
 *
 * There is no public fallback: this is the only path that installs protected data.
 */
internal class PrivateDatasetInstaller(
    private val transport: DatasetTransport,
    private val store: DatasetStoreOperations = DatasetStoreBacked(DatasetStore),
    private val now: () -> Long = System::currentTimeMillis
) {
    suspend fun update(context: Context): InstallOutcome = withContext(Dispatchers.IO) {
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
        val stagingRoot = File(context.filesDir, STAGING_DIR)
        stagingRoot.deleteRecursively()
        val generationDir = File(stagingRoot, manifest.generation)
        if (!generationDir.mkdirs()) return@withContext InstallOutcome.Failed("could not create staging")
        try {
            for (entry in manifest.entries) {
                currentCoroutineContext().ensureActive()
                if (!approvalIsCurrent()) {
                    return@withContext InstallOutcome.Failed("approval expired during the transfer")
                }
                val target = File(generationDir, entry.path).apply { parentFile?.mkdirs() }
                val verified = when (val file = transport.openFile(token, manifest.generation, entry.path, entry.size)) {
                    is FileResponse.Bytes -> writeVerified(file, entry, target)
                    FileResponse.Unauthorized -> return@withContext InstallOutcome.Unavailable("unauthorized")
                    is FileResponse.Denied -> {
                        val revoked = file.revoked || wasRevoked(token)
                        return@withContext InstallOutcome.Denied(revoked)
                    }
                    FileResponse.NotFound -> return@withContext InstallOutcome.Failed("missing ${entry.path}")
                    is FileResponse.Unavailable -> return@withContext InstallOutcome.Failed("transfer failed")
                }
                if (!verified) return@withContext InstallOutcome.Failed("verification failed for ${entry.path}")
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
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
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

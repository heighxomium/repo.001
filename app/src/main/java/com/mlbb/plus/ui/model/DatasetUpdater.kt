package com.mlbb.plus.ui.model

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * One line of the Settings download log.
 *
 * [level] only chooses the line colour; the text itself is plain, so a copied log can be
 * pasted into a bug report without translation.
 */
data class DatasetLogLine(val text: String, val level: Level = Level.INFO) {
    enum class Level { INFO, FILE, SUCCESS, ERROR }
}

object DatasetUpdater {
    private const val DOWNLOAD_ATTEMPTS = 3
    private const val RETRY_DELAY_MS = 500L
    /** The ref payload is ~400 bytes; the guard only exists to reject a runaway response. */
    private const val MAX_REVISION_RESPONSE_BYTES = 64 * 1024

    /**
     * Download, validate and install every dataset as one generation.
     *
     * [onLog] receives one line per step plus one per downloaded file, so the Settings card
     * can show live progress. It is invoked from the IO dispatcher, so a UI collector has to
     * hop to the main thread itself.
     */
    suspend fun updateAll(
        context: Context,
        onLog: suspend (DatasetLogLine) -> Unit = {}
    ): List<DatasetVersionStatus> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val coroutineContext = currentCoroutineContext()
        coroutineContext.ensureActive()

        onLog(DatasetLogLine("Resolving the latest dataset revision…"))
        val sourceCommit = fetchCurrentCommitSha(onLog)
        onLog(DatasetLogLine("Using revision ${sourceCommit.take(7)}"))

        val total = DatasetStore.allPaths.size
        val downloaded = LinkedHashMap<String, ByteArray>(total)
        DatasetStore.allPaths.forEachIndexed { index, path ->
            coroutineContext.ensureActive()
            val bytes = try {
                downloadWithRetry(sourceCommit, path, onLog)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                throw IllegalStateException("Could not download $path: ${error.message}", error)
            }
            downloaded[path] = bytes
            onLog(
                DatasetLogLine(
                    text = "${index + 1}/$total  $path  ${byteLabel(bytes.size)}",
                    level = DatasetLogLine.Level.FILE
                )
            )
        }

        coroutineContext.ensureActive()
        onLog(DatasetLogLine("Checking installed dates…"))
        DatasetStore.requireNotOlderThanInstalled(appContext, downloaded)
        coroutineContext.ensureActive()
        onLog(DatasetLogLine("Installing the downloaded set…"))
        DatasetStore.installGeneration(appContext, downloaded)
        val statuses = DatasetStore.versionStatuses(appContext)
        onLog(DatasetLogLine("Installed $total files.", DatasetLogLine.Level.SUCCESS))
        statuses
    }

    private fun byteLabel(bytes: Int): String =
        if (bytes < 1024) "$bytes B" else "${bytes / 1024} KB"

    /**
     * Resolve the branch to one immutable commit id. Transient I/O failures are retried with
     * a short backoff; rate limits and missing refs fail fast with the reason.
     */
    private suspend fun fetchCurrentCommitSha(onLog: suspend (DatasetLogLine) -> Unit): String {
        var attempt = 1
        while (true) {
            try {
                return fetchRevision()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                if (attempt >= DOWNLOAD_ATTEMPTS) throw error
                onLog(
                    DatasetLogLine(
                        text = "Revision lookup failed (${error.message.orEmpty()}); retrying…",
                        level = DatasetLogLine.Level.ERROR
                    )
                )
                delay(RETRY_DELAY_MS * attempt)
                attempt++
            }
        }
    }

    private fun fetchRevision(): String {
        val connection = URL(DatasetStore.commitRefUrl()).openConnection() as? HttpsURLConnection
            ?: error("Could not open GitHub's secure API connection.")
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        // Pinned API version: GitHub keeps this response shape stable for the named version.
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        connection.setRequestProperty("Cache-Control", "no-cache")
        connection.setRequestProperty("User-Agent", "MLBB-Plus-Android")
        try {
            val responseCode = connection.responseCode
            // 5xx is transient, so the caller's retry budget applies to it.
            if (responseCode in 500..599) throw IOException("GitHub returned HTTP $responseCode.")
            check(responseCode == 200) {
                when (responseCode) {
                    403 -> "GitHub API denied the request or rate limit was reached (HTTP 403). Try again later."
                    429 -> "GitHub API rate limit reached (HTTP 429). Try again later."
                    404 -> "Public dataset repository or branch was not found (HTTP 404)."
                    else -> "GitHub could not resolve the current dataset revision (HTTP $responseCode)."
                }
            }
            val declaredLength = connection.contentLengthLong
            require(declaredLength < 0 || declaredLength <= MAX_REVISION_RESPONSE_BYTES) {
                "GitHub's revision response is unexpectedly large."
            }
            val body = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= MAX_REVISION_RESPONSE_BYTES) {
                        "GitHub's revision response is unexpectedly large."
                    }
                    output.write(buffer, 0, count)
                }
                output.toByteArray().toString(Charsets.UTF_8)
            }
            return DatasetStore.parseCommitSha(body)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Try the CDN first and GitHub's raw host second, [DOWNLOAD_ATTEMPTS] rounds in total.
     * Transient I/O failures (timeouts, resets, HTTP 5xx/404) are retried; deterministic
     * errors (bad payload, untrusted URL, size limits) fail fast. Cancellation always
     * propagates immediately.
     */
    private suspend fun downloadWithRetry(
        commit: String,
        path: String,
        onLog: suspend (DatasetLogLine) -> Unit
    ): ByteArray {
        val mirrors = listOf(
            DatasetStore.rawUrl(commit, path) to DatasetStore.rawUrlPrefix(),
            DatasetStore.githubRawUrl(commit, path) to DatasetStore.githubRawUrlPrefix()
        )
        // Both mirrors' reasons are kept, because a CDN failure and a fallback failure
        // usually need different fixes.
        val failures = LinkedHashSet<String>()
        var attempt = 1
        while (true) {
            for ((address, prefix) in mirrors) {
                try {
                    return download(address, prefix)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: IOException) {
                    failures += error.message.orEmpty().ifBlank { "Download failed." }
                }
            }
            if (attempt >= DOWNLOAD_ATTEMPTS) break
            onLog(
                DatasetLogLine(
                    text = "Retrying $path (attempt ${attempt + 1} of $DOWNLOAD_ATTEMPTS)…",
                    level = DatasetLogLine.Level.ERROR
                )
            )
            delay(RETRY_DELAY_MS * attempt)
            attempt++
        }
        throw IOException(failures.joinToString(" · ").ifBlank { "Could not download $path." })
    }

    private fun download(address: String, allowedPrefix: String): ByteArray {
        require(address.startsWith(allowedPrefix)) { "Untrusted dataset URL." }
        val connection = URL(address).openConnection() as? HttpsURLConnection
            ?: error("Could not open the secure dataset server connection.")
        connection.connectTimeout = 15_000
        connection.readTimeout = 25_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-cache")
        connection.setRequestProperty("User-Agent", "MLBB-Plus-Android")

        try {
            val response = connection.responseCode
            if (response != 200) {
                // IOException marks server failures (5xx/404) as retryable; a persistent
                // 404 still fails the update once the retry budget is exhausted.
                throw IOException("Dataset server returned HTTP $response.")
            }
            val declaredLength = connection.contentLengthLong
            require(declaredLength < 0 || declaredLength <= DatasetStore.maxFileBytes()) {
                "Dataset file is larger than the allowed limit."
            }
            return connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= DatasetStore.maxFileBytes()) { "Dataset file is larger than the allowed limit." }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }
}

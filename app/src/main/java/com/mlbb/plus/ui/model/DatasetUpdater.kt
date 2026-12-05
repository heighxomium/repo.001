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

object DatasetUpdater {
    private const val DOWNLOAD_ATTEMPTS = 3
    private const val RETRY_DELAY_MS = 500L

    suspend fun updateAll(context: Context) = withContext(Dispatchers.IO) {
        val downloaded = LinkedHashMap<String, ByteArray>()
        val coroutineContext = currentCoroutineContext()
        coroutineContext.ensureActive()
        val sourceCommit = fetchCurrentCommitSha()
        DatasetStore.allPaths.forEach { path ->
            coroutineContext.ensureActive()
            downloaded[path] = try {
                downloadWithRetry(sourceCommit, path)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                throw IllegalStateException("Could not download $path: ${error.message}", error)
            }
        }
        coroutineContext.ensureActive()
        DatasetStore.requireNotOlderThanInstalled(context.applicationContext, downloaded)
        DatasetStore.installGeneration(context.applicationContext, downloaded)
        DatasetStore.versionStatuses(context.applicationContext)
    }

    /**
     * Transient I/O failures (timeouts, resets, HTTP 5xx/429) get [DOWNLOAD_ATTEMPTS]
     * attempts with a short backoff; deterministic errors (bad payload, untrusted URL,
     * size limits) fail fast. Cancellation always propagates immediately.
     */
    private suspend fun downloadWithRetry(commit: String, path: String): ByteArray {
        var attempt = 1
        while (true) {
            try {
                return download(DatasetStore.rawUrl(commit, path))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                if (attempt >= DOWNLOAD_ATTEMPTS) throw error
                delay(RETRY_DELAY_MS * attempt)
                attempt++
            }
        }
    }

    private fun fetchCurrentCommitSha(): String {
        val connection = URL(DatasetStore.commitShaUrl()).openConnection() as? HttpsURLConnection
            ?: error("Could not open GitHub's secure API connection.")
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("Cache-Control", "no-cache")
        connection.setRequestProperty("User-Agent", "MLBB-Plus-Android")
        try {
            val responseCode = connection.responseCode
            check(responseCode == 200) {
                when (responseCode) {
                    403 -> "GitHub API denied the request or rate limit was reached (HTTP 403). Try again later."
                    429 -> "GitHub API rate limit reached (HTTP 429). Try again later."
                    404 -> "Public dataset repository or branch was not found (HTTP 404)."
                    else -> "GitHub could not resolve the current dataset revision (HTTP $responseCode)."
                }
            }
            require(connection.contentLengthLong < 0 || connection.contentLengthLong <= 128 * 1024) {
                "GitHub commit response is unexpectedly large."
            }
            val body = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= 128 * 1024) {
                        "GitHub commit response is unexpectedly large."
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

    private fun download(address: String): ByteArray {
        require(address.startsWith(DatasetStore.rawUrlPrefix())) { "Untrusted dataset URL." }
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
                // IOException marks server failures (5xx/429) as retryable; a persistent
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

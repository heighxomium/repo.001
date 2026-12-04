package com.mlbb.plus.ui.model

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.URL
import javax.net.ssl.HttpsURLConnection

object DatasetUpdater {
    suspend fun updateAll(context: Context) = withContext(Dispatchers.IO) {
        val downloaded = LinkedHashMap<String, ByteArray>()
        val coroutineContext = currentCoroutineContext()
        coroutineContext.ensureActive()
        val sourceCommit = fetchCurrentCommitSha()
        DatasetStore.files.forEach { dataset ->
            coroutineContext.ensureActive()
            downloaded[dataset.fileName] = try {
                download(DatasetStore.rawUrl(sourceCommit, dataset.fileName))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                throw IllegalStateException("Could not download ${dataset.fileName}: ${error.message}", error)
            }
        }
        coroutineContext.ensureActive()
        DatasetStore.requireNotOlderThanInstalled(context.applicationContext, downloaded)
        DatasetStore.installGeneration(context.applicationContext, downloaded)
        DatasetStore.versionStatuses(context.applicationContext)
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
            check(connection.responseCode == 200) { "GitHub could not resolve the current dataset revision." }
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
        require(address.startsWith("https://raw.githubusercontent.com/")) { "Untrusted dataset URL." }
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
            check(response == 200) {
                "Dataset server returned HTTP $response."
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

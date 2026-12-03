package com.mlbb.plus.data

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * The HTTP seam the update flow talks through, so the flow can be tested without a
 * network and the transport can be swapped without touching the updater.
 */
interface GameDataHttpClient {
    fun get(url: String): GameDataHttpResponse
}

/** One HTTP answer: the status code and the bytes that came with it. */
data class GameDataHttpResponse(
    val code: Int,
    val body: ByteArray,
    val headers: Map<String, String> = emptyMap()
) {
    val isSuccess: Boolean get() = code in 200..299

    fun text(): String = String(body, Charsets.UTF_8)
}

/**
 * The default client: plain HTTPS with a short connect timeout, a generous read
 * timeout (the catalogue is ~700 KB) and a User-Agent GitHub answers.
 */
class UrlConnectionGameDataHttpClient(
    private val connectTimeoutMs: Int = 20_000,
    private val readTimeoutMs: Int = 60_000
) : GameDataHttpClient {

    override fun get(url: String): GameDataHttpResponse {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.setRequestProperty("User-Agent", "MLBB-Plus")
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { input ->
                val buffer = ByteArray(1 shl 16)
                val out = ByteArrayOutputStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            } ?: ByteArray(0)
            GameDataHttpResponse(code, body)
        } finally {
            connection.disconnect()
        }
    }
}

/** One file as the upstream repository publishes it. */
data class RemoteGameDataFile(
    val name: String,
    val sha: String,
    val size: Long
)

/** Where the refreshable files come from. */
interface GameDataSource {
    /** The files the upstream repository currently publishes. */
    fun manifest(): List<RemoteGameDataFile>

    /** The bytes of one published file. */
    fun download(file: RemoteGameDataFile): ByteArray
}

/** Raised when the upstream repository cannot be read. */
class GameDataSourceException(message: String) : Exception(message)

/**
 * The upstream source: the public GitHub repository that publishes the game data.
 *
 * The repository tree is read in one request, so a check costs a single call and
 * every file's identity (its git blob sha) comes back with it. Only the files whose
 * sha differs from the copy the app already has are downloaded, and each of those is
 * fetched as a blob (base64) with the raw file as a fallback.
 */
class GitHubGameDataSource(
    private val http: GameDataHttpClient,
    private val owner: String = "heighxomium",
    private val repository: String = "repo.001",
    private val branch: String = "main",
    private val assetFolder: String = "app/src/main/assets"
) : GameDataSource {

    private val apiBase = "https://api.github.com/repos/$owner/$repository"
    private val rawBase = "https://raw.githubusercontent.com/$owner/$repository/$branch/$assetFolder"

    override fun manifest(): List<RemoteGameDataFile> {
        val response = http.get("$apiBase/git/trees/$branch?recursive=1")
        if (!response.isSuccess) {
            throw GameDataSourceException("GitHub answered HTTP ${response.code}")
        }
        val tree = try {
            JSONObject(response.text()).optJSONArray("tree")
        } catch (e: Exception) {
            null
        } ?: throw GameDataSourceException("GitHub returned no file tree")

        val files = LinkedHashMap<String, RemoteGameDataFile>()
        for (index in 0 until tree.length()) {
            val entry = tree.optJSONObject(index) ?: continue
            if (entry.optString("type") != "blob") continue
            val path = entry.optString("path")
            if (!path.startsWith("$assetFolder/")) continue
            val name = path.substringAfterLast('/')
            if (name !in GameDataFiles.ALL) continue
            files[name] = RemoteGameDataFile(
                name = name,
                sha = entry.optString("sha"),
                size = entry.optLong("size")
            )
        }
        if (files.isEmpty()) throw GameDataSourceException("GitHub published no game-data files")
        return files.values.toList()
    }

    override fun download(file: RemoteGameDataFile): ByteArray {
        val blob = http.get("$apiBase/git/blobs/${file.sha}")
        if (blob.isSuccess) {
            val decoded = decodeBlob(blob.text())
            if (decoded != null && decoded.isNotEmpty()) return decoded
        }
        // Fall back to the raw file when the blob API is unavailable or changes shape.
        val raw = http.get("$rawBase/${file.name}")
        if (!raw.isSuccess) {
            throw GameDataSourceException("HTTP ${raw.code} downloading ${file.name}")
        }
        return raw.body
    }

    private fun decodeBlob(body: String): ByteArray? = runCatching {
        val json = JSONObject(body)
        if (json.optString("encoding") != "base64") return null
        Base64.getMimeDecoder().decode(json.optString("content"))
    }.getOrNull()
}

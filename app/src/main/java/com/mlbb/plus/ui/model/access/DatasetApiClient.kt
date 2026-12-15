package com.mlbb.plus.ui.model.access

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/** What a single `/access` check learned, with the HTTP status kept for diagnostics. */
internal sealed interface AccessResponse {
    data class Approved(val status: Int) : AccessResponse
    data object NotApproved : AccessResponse
    data object Revoked : AccessResponse
    data object Unauthorized : AccessResponse
    data class Unavailable(val reason: String) : AccessResponse
}

/** A downloaded and hash-verified file, or the reason it was refused. */
internal sealed interface FileResponse {
    data class Bytes(val sha256: String, val size: Long, val stream: InputStream) : FileResponse
    data object Unauthorized : FileResponse
    data class Denied(val revoked: Boolean) : FileResponse
    data object NotFound : FileResponse
    data class Unavailable(val reason: String) : FileResponse
}

/** The one credential-bearing transport. Isolated so tests can substitute it. */
internal interface DatasetTransport {
    fun access(token: String): AccessResponse
    fun manifest(token: String): ManifestResponse
    fun openFile(token: String, generation: String, path: String, expectedSize: Long): FileResponse
}

internal sealed interface ManifestResponse {
    data class Ok(val manifest: PrivateDatasetContract.Manifest, val raw: String) : ManifestResponse
    data object NotApproved : ManifestResponse
    data object Revoked : ManifestResponse
    data object Unauthorized : ManifestResponse
    data object Unavailable : ManifestResponse
}

/**
 * HTTPS client for the private dataset backend (contract §6).
 *
 * Every request: `GET`, `Authorization: Bearer <user token>`, redirects DISABLED (a credential
 * must never follow a 30x to another origin), bounded connect/read timeouts and a bounded body.
 * The token is never placed in a URL, a query string, a log line or an exception message.
 */
internal class DatasetApiClient(
    private val transport: DatasetTransport
) : DatasetAccessApi {

    override fun checkAccess(token: String, identity: SessionIdentity): AccessEvent {
        return when (val response = transport.access(token)) {
            is AccessResponse.Approved -> AccessEvent.Approved(identity)
            is AccessResponse.NotApproved -> AccessEvent.NotApproved
            is AccessResponse.Revoked -> AccessEvent.Revoked
            is AccessResponse.Unauthorized -> AccessEvent.Unauthorized
            is AccessResponse.Unavailable -> AccessEvent.Unavailable(response.reason)
        }
    }

    fun manifest(token: String, generation: String? = null): ManifestResponse = transport.manifest(token)
        .let { response ->
            if (response is ManifestResponse.Ok && generation != null && response.manifest.generation != generation) {
                ManifestResponse.Unavailable
            } else {
                response
            }
        }
}

internal interface DatasetAccessApi {
    fun checkAccess(token: String, identity: SessionIdentity): AccessEvent
}

/**
 * `HttpURLConnection` transport. Chosen over a bundled HTTP stack because the app already ships
 * none, and the security requirements here (no redirects, bounded reads, fixed origin) are small
 * enough to be explicit. A later move to OkHttp or Ktor must keep every guard in this file.
 */
internal class HttpDatasetTransport(
    private val baseUrl: String,
    private val connectTimeoutMillis: Int = 8_000,
    private val readTimeoutMillis: Int = 20_000
) : DatasetTransport {
    private val origin = run {
        val url = URL(baseUrl)
        require(url.protocol == "https") { "The dataset API base must be HTTPS." }
        require(!url.host.isNullOrBlank()) { "The dataset API base must have a host." }
        baseUrl.trimEnd('/')
    }

    override fun access(token: String): AccessResponse = try {
        open(url = "$origin/access", token = token, limit = PrivateDatasetContract.MAX_RESPONSE_BYTES) { status, body ->
            when {
                status == 200 -> AccessResponse.Approved(status)
                status == 401 -> AccessResponse.Unauthorized
                status == 403 -> if (codeIs(body, "access_revoked")) AccessResponse.Revoked else AccessResponse.NotApproved
                else -> AccessResponse.Unavailable("HTTP $status")
            }
        }
    } catch (error: IOException) {
        AccessResponse.Unavailable("network")
    } catch (error: PrivateDatasetContract.ContractViolation) {
        AccessResponse.Unavailable("malformed response")
    }

    override fun manifest(token: String): ManifestResponse = try {
        // The manifest has its own, tighter bound (contract §4): the transport bound is shared
        // with /access, so applying it here would let a manifest four times the legal size through
        // to the parser.
        open(url = "$origin/manifest", token = token, limit = PrivateDatasetContract.MAX_MANIFEST_BYTES) { status, body ->
            when {
                status == 200 -> {
                    val parsed = PrivateDatasetContract.parseManifest(body)
                    ManifestResponse.Ok(parsed, body)
                }
                status == 401 -> ManifestResponse.Unauthorized
                status == 403 -> if (codeIs(body, "access_revoked")) ManifestResponse.Revoked else ManifestResponse.NotApproved
                else -> ManifestResponse.Unavailable
            }
        }
    } catch (error: IOException) {
        ManifestResponse.Unavailable
    } catch (error: PrivateDatasetContract.ContractViolation) {
        ManifestResponse.Unavailable
    }

    override fun openFile(token: String, generation: String, path: String, expectedSize: Long): FileResponse {
        val url = try {
            "$origin/file/${PrivateDatasetContract.validateGeneration(generation)}/" +
                PrivateDatasetContract.validatePath(path).split('/').joinToString("/") { segment -> encode(segment) }
        } catch (error: PrivateDatasetContract.ContractViolation) {
            return FileResponse.NotFound
        }
        val connection = try {
            connect(url, token, streaming = true)
        } catch (error: IOException) {
            return FileResponse.Unavailable("network")
        }
        try {
            val status = connection.responseCode
            if (status == 401) return FileResponse.Unauthorized
            if (status == 403) return FileResponse.Denied(revoked = false)
            if (status == 404) return FileResponse.NotFound
            if (status != 200) return FileResponse.Unavailable("HTTP $status")
            // `Content-Length` describes the transfer, not the file: with `Content-Encoding: gzip`
            // it is the compressed size, so comparing it with the manifest's size would reject
            // every compressed response. Compression is proved by the digest instead, which the
            // installer computes over the decompressed bytes under the manifest's byte budget.
            val encoded = connection.contentEncoding?.trim()?.equals("gzip", ignoreCase = true) == true
            val declared = connection.contentLengthLong
            if (!encoded && declared >= 0 && declared != expectedSize) {
                return FileResponse.Unavailable("length mismatch")
            }
            val stream: InputStream = connection.inputStream.let { body ->
                if (encoded) GZIPInputStream(body) else body
            }
            // Hash the first chunk lazily in the installer; here only the declared shape is
            // checked. The installer owns the exact hashing and the byte budget.
            return FileResponse.Bytes(sha256 = "", size = expectedSize, stream = stream)
        } catch (error: IOException) {
            return FileResponse.Unavailable("network")
        }
    }

    private fun <T> open(url: String, token: String, limit: Int, handle: (Int, String) -> T): T {
        val connection = connect(url, token, streaming = false)
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.let { readBounded(it, limit) } ?: ""
            return handle(status, body)
        } finally {
            connection.disconnect()
        }
    }

    private fun connect(url: String, token: String, streaming: Boolean): HttpURLConnection {
        val connection = URL(url).openConnection() as? HttpURLConnection
            ?: throw IOException("Not an HTTP connection.")
        connection.requestMethod = "GET"
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = connectTimeoutMillis
        connection.readTimeout = readTimeoutMillis
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-store")
        // A small JSON body is read into a bounded buffer that assumes raw bytes, so a proxy must
        // not encode it. A streamed file body is the opposite case: it is decompressed here, and
        // the server compresses only when asked, which is what this request asks for.
        connection.setRequestProperty("Accept-Encoding", if (streaming) "gzip" else "identity")
        return connection
    }

    private fun readBounded(stream: InputStream, limit: Int): String {
        val bytes = readBoundedBytes(stream, limit)
        return bytes.toString(Charsets.UTF_8)
    }

    private fun readBoundedBytes(stream: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        stream.use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > limit) throw IOException("Response exceeded its bound.")
                output.write(buffer, 0, count)
            }
        }
        return output.toByteArray()
    }

    private fun codeIs(body: String, code: String): Boolean =
        runCatching { JSONObject(body).optString("status") == code }.getOrDefault(false)

    private fun encode(segment: String): String =
        java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
}

package com.mlbb.plus.ui.model.access

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** A live session as Supabase Auth reports it. */
internal data class AuthSession(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val issuedAtEpochMillis: Long
) {
    fun expiresAtEpochMillis(): Long = issuedAtEpochMillis + expiresInSeconds * 1000
}

internal sealed interface AuthResult {
    data class Success(val session: AuthSession) : AuthResult
    data object InvalidCredentials : AuthResult
    data object EmailTaken : AuthResult
    data class RateLimited(val retryAfterSeconds: Long?) : AuthResult
    data object SessionExpired : AuthResult
    data class Unavailable(val reason: String) : AuthResult
}

/** The Auth operations the app needs, isolated so the session owner can be tested without a server. */
internal interface DatasetAuthService {
    fun signUp(email: String, password: String): AuthResult
    fun signIn(email: String, password: String): AuthResult
    fun refresh(refreshToken: String): AuthResult
    fun signOut(accessToken: String)
}

/**
 * Supabase GoTrue client for email/password only (contract §8.2).
 *
 * TEST PHASE: sign-up does not require an email confirmation link, so a returned session is
 * immediate. That is the temporary policy, not a verified identity; nothing in the UI may claim
 * an address was verified.
 *
 * Requests are `POST` JSON to two fixed paths, redirects disabled, bodies bounded, and messages
 * are generic: the client never distinguishes "no such user" from "wrong password", and never
 * logs the email, password or token.
 */
internal class SupabaseAuthService(
    private val baseUrl: String,
    private val publishableKey: String,
    private val connectTimeoutMillis: Int = 10_000,
    private val readTimeoutMillis: Int = 20_000
) : DatasetAuthService {
    private val origin = run {
        val url = URL(baseUrl)
        require(url.protocol == "https") { "The auth base must be HTTPS." }
        baseUrl.trimEnd('/')
    }

    override fun signUp(email: String, password: String): AuthResult =
        authenticate("$origin/auth/v1/signup", email, password, signUp = true)

    override fun signIn(email: String, password: String): AuthResult =
        authenticate("$origin/auth/v1/token?grant_type=password", email, password, signUp = false)

    override fun refresh(refreshToken: String): AuthResult {
        val body = JSONObject().put("refresh_token", refreshToken).toString()
        return post("$origin/auth/v1/token?grant_type=refresh_token", body, authenticated = false)
    }

    override fun signOut(accessToken: String) {
        // Best effort: a failed sign-out still clears local credentials at the caller.
        runCatching { post("$origin/auth/v1/logout", "", authenticated = true, token = accessToken) }
    }

    private fun authenticate(url: String, email: String, password: String, signUp: Boolean): AuthResult {
        val body = JSONObject().put("email", email).put("password", password).toString()
        val result = post(url, body, authenticated = false)
        if (signUp && result is AuthResult.SessionExpired) {
            // Some configurations return 200 without a session when confirmation is required.
            return AuthResult.Unavailable("confirmation required")
        }
        return result
    }

    private fun post(url: String, body: String, authenticated: Boolean, token: String? = null): AuthResult {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                instanceFollowRedirects = false
                useCaches = false
                connectTimeout = connectTimeoutMillis
                readTimeout = readTimeoutMillis
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", publishableKey)
                setRequestProperty("Cache-Control", "no-store")
                if (authenticated && token != null) setRequestProperty("Authorization", "Bearer $token")
                doOutput = true
            }
        } catch (error: IOException) {
            return AuthResult.Unavailable("network")
        }
        return try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream: InputStream? = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.let { readBounded(it, MAX_BODY_BYTES) } ?: ""
            when {
                status == 429 -> AuthResult.RateLimited(retryAfter(connection.getHeaderField("Retry-After")))
                status == 400 || status == 401 || status == 422 -> classifyError(text)
                status in 200..299 -> parseSession(text)
                status >= 500 -> AuthResult.Unavailable("server")
                else -> AuthResult.Unavailable("HTTP $status")
            }
        } catch (error: IOException) {
            AuthResult.Unavailable("network")
        } finally {
            connection.disconnect()
        }
    }

    private fun classifyError(body: String): AuthResult {
        val error = runCatching { JSONObject(body) }.getOrNull()?.optString("error_code").orEmpty()
        val message = runCatching { JSONObject(body) }.getOrNull()?.optString("msg").orEmpty()
        return when {
            error.contains("user_already_exists") || message.contains("already registered", ignoreCase = true) ->
                AuthResult.EmailTaken
            error.contains("invalid_credentials") || message.contains("Invalid login", ignoreCase = true) ->
                AuthResult.InvalidCredentials
            else -> AuthResult.InvalidCredentials
        }
    }

    private fun parseSession(body: String): AuthResult {
        val root = runCatching { JSONObject(body) }.getOrElse { return AuthResult.Unavailable("malformed") }
        val access = root.optString("access_token")
        if (access.isBlank()) return AuthResult.SessionExpired
        val refreshToken = root.optString("refresh_token")
        val user = root.optJSONObject("user") ?: return AuthResult.Unavailable("malformed")
        val userId = user.optString("id")
        if (userId.isBlank() || refreshToken.isBlank()) return AuthResult.Unavailable("malformed")
        val expiresIn = root.optLong("expires_in", 3600L)
        return authSession(userId, access, refreshToken, expiresIn)
    }

    private fun authSession(userId: String, access: String, refresh: String, expiresIn: Long): AuthResult =
        AuthResult.Success(
            AuthSession(
                userId = userId,
                accessToken = access,
                refreshToken = refresh,
                expiresInSeconds = expiresIn,
                issuedAtEpochMillis = System.currentTimeMillis()
            )
        )

    private fun retryAfter(value: String?): Long? = value?.trim()?.toLongOrNull()

    private fun readBounded(stream: InputStream, limit: Int): String {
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
        return output.toString(Charsets.UTF_8.name())
    }

    private companion object {
        const val MAX_BODY_BYTES = 64 * 1024
    }
}

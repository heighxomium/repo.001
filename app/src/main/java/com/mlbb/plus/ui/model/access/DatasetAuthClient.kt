package com.mlbb.plus.ui.model.access

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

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
    /** The server took a request that answers with no session (recover, resend, set password). */
    data object Accepted : AuthResult
    data object InvalidCredentials : AuthResult
    data object EmailTaken : AuthResult
    /** The account exists but its address is not confirmed, so sign-in is refused for now. */
    data object EmailNotConfirmed : AuthResult
    data class RateLimited(val retryAfterSeconds: Long?) : AuthResult
    data object SessionExpired : AuthResult
    data class Unavailable(val reason: String) : AuthResult
}

/** The outcome of asking the server to delete the signed-in account (register P2.08). */
internal sealed interface DeletionResult {
    data object Deleted : DeletionResult
    /** The token no longer names an account: nothing was deleted over this request. */
    data object Unauthorized : DeletionResult
    data object Unavailable : DeletionResult
}

/** The Auth operations the app needs, isolated so the session owner can be tested without a server. */
internal interface DatasetAuthService {
    fun signUp(email: String, password: String): AuthResult
    fun signIn(email: String, password: String): AuthResult

    /**
     * Sign in with a Google ID token instead of a password (`grant_type=id_token`).
     *
     * [idToken] is the JWT the device's Google account chooser signed, and [nonce] is the **raw**
     * value this device generated for the attempt: Google received its SHA-256, and the server
     * hashes this one before comparing, so a token captured from another attempt does not verify.
     * The result is an ordinary session -- approval is still the coordinator's question.
     */
    fun signInWithGoogle(idToken: String, nonce: String): AuthResult

    fun refresh(refreshToken: String): AuthResult
    fun signOut(accessToken: String)

    /**
     * Start a password reset. Success is [AuthResult.Accepted]: the request was taken, never that
     * an email arrived. Whether mail is delivered is a mailer question, and the app cannot see it.
     */
    fun recover(email: String): AuthResult

    /** Ask for the confirmation email again; only meaningful where confirmation is enforced. */
    fun resendConfirmation(email: String): AuthResult

    /** Set a new password using the session the recovery link handed back. */
    fun setPassword(accessToken: String, newPassword: String): AuthResult

    /**
     * Delete the account this token belongs to, through the `account` function. The service key
     * that makes deletion possible never leaves the server, so the app cannot over-reach here:
     * the only account it can name is the one its own token proves.
     */
    fun deleteAccount(accessToken: String): DeletionResult
}

/**
 * Supabase GoTrue client for the app's two sign-in paths (contract §8.2): email/password and a
 * Google ID token minted on this device.
 *
 * Sign-up requires the emailed confirmation link (`mailer_autoconfirm` is off): a sign-up
 * answered without a session is an account waiting on its address and maps to
 * [AuthResult.EmailNotConfirmed]. Following the link lands on [recoveryRedirect] with
 * `type=signup`, and the session it hands back is what signs the device in. The account is
 * approved by the server only once the address is confirmed, so nothing in the UI may treat a
 * session alone as proof of identity.
 *
 * Requests are `POST` JSON to two fixed paths, redirects disabled, bodies bounded, and messages
 * are generic: the client never distinguishes "no such user" from "wrong password", and never
 * logs the email, password or token.
 */
internal class SupabaseAuthService(
    private val baseUrl: String,
    private val publishableKey: String,
    /** Where the reset email sends the device; must match the manifest's intent filter. */
    private val recoveryRedirect: String = RECOVERY_REDIRECT,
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

    /**
     * The Google ID-token grant. The token is not inspected here: the server verifies Google's
     * signature, the issuer, the audience and the nonce, and answers with a session or a refusal.
     * Only the raw nonce travels -- the hash Google signed never leaves this device.
     */
    override fun signInWithGoogle(idToken: String, nonce: String): AuthResult {
        val body = JSONObject()
            .put("provider", "google")
            .put("id_token", idToken)
            .put("nonce", nonce)
            .toString()
        return when (val outcome = send("POST", "$origin/auth/v1/token?grant_type=id_token", body)) {
            is Outcome.Ok -> parseSession(outcome.body)
            is Outcome.Rejected -> classifyError(outcome.body)
            is Outcome.Limited -> AuthResult.RateLimited(outcome.retryAfterSeconds)
            Outcome.Network -> AuthResult.Unavailable("network")
            is Outcome.Other -> AuthResult.Unavailable("HTTP ${outcome.status}")
        }
    }

    override fun refresh(refreshToken: String): AuthResult {
        val body = JSONObject().put("refresh_token", refreshToken).toString()
        return when (val outcome = send("POST", "$origin/auth/v1/token?grant_type=refresh_token", body)) {
            is Outcome.Ok -> parseSession(outcome.body)
            is Outcome.Rejected -> classifyError(outcome.body)
            is Outcome.Limited -> AuthResult.RateLimited(outcome.retryAfterSeconds)
            Outcome.Network -> AuthResult.Unavailable("network")
            is Outcome.Other -> AuthResult.Unavailable("HTTP ${outcome.status}")
        }
    }

    override fun signOut(accessToken: String) {
        // Best effort: a failed sign-out still clears local credentials at the caller.
        runCatching { send("POST", "$origin/auth/v1/logout", "", token = accessToken) }
    }

    override fun recover(email: String): AuthResult {
        // The redirect is what brings the device back into the app with a session; it is a fixed
        // constant rather than a user-supplied URL, so this request cannot be pointed elsewhere.
        val body = JSONObject().put("email", email).put("redirect_to", recoveryRedirect).toString()
        return accepted(send("POST", "$origin/auth/v1/recover", body))
    }

    override fun resendConfirmation(email: String): AuthResult {
        val body = JSONObject().put("type", "signup").put("email", email).toString()
        val url = "$origin/auth/v1/resend?redirect_to=${URLEncoder.encode(recoveryRedirect, "UTF-8")}"
        return accepted(send("POST", url, body))
    }

    override fun setPassword(accessToken: String, newPassword: String): AuthResult {
        val body = JSONObject().put("password", newPassword).toString()
        return accepted(send("PUT", "$origin/auth/v1/user", body, token = accessToken))
    }

    override fun deleteAccount(accessToken: String): DeletionResult =
        when (val outcome = send("DELETE", "$origin/functions/v1/account", null, token = accessToken)) {
            is Outcome.Ok -> DeletionResult.Deleted
            // A rejected token, or an account that is already gone (the function answers 401 for a
            // dead token and 200 for an absent user), is not something to retry with the same token.
            is Outcome.Rejected -> DeletionResult.Unauthorized
            is Outcome.Limited -> DeletionResult.Unavailable
            Outcome.Network -> DeletionResult.Unavailable
            is Outcome.Other -> DeletionResult.Unavailable
        }

    private fun authenticate(url: String, email: String, password: String, signUp: Boolean): AuthResult {
        val body = JSONObject().put("email", email).put("password", password).toString()
        // The confirmation mail must land on the same in-app URI as the reset link. Signup takes
        // redirect_to only as a query parameter (a JSON body field is not read for signup/resend),
        // and GoTrue checks it against the project's allow list.
        val target = if (signUp) "$url?redirect_to=${URLEncoder.encode(recoveryRedirect, "UTF-8")}" else url
        return when (val outcome = send("POST", target, body)) {
            is Outcome.Ok -> {
                val session = parseSession(outcome.body)
                // Several configurations answer 200 without a session when confirmation is
                // required. That is an account waiting on its address, not a broken server.
                if (signUp && session == AuthResult.SessionExpired) AuthResult.EmailNotConfirmed else session
            }
            is Outcome.Rejected -> classifyError(outcome.body)
            is Outcome.Limited -> AuthResult.RateLimited(outcome.retryAfterSeconds)
            Outcome.Network -> AuthResult.Unavailable("network")
            is Outcome.Other -> AuthResult.Unavailable("HTTP ${outcome.status}")
        }
    }

    /** One request's transport result, before any operation decides what it means. */
    private sealed interface Outcome {
        data class Ok(val body: String) : Outcome
        /** 400/401/422: the server refused the request and said why in the body. */
        data class Rejected(val body: String) : Outcome
        data class Limited(val retryAfterSeconds: Long?) : Outcome
        data object Network : Outcome
        data class Other(val status: Int) : Outcome
    }

    /**
     * The one place an HTTP request is made. Method, path and body are fixed by the callers above;
     * a null body sends none (a `DELETE` must not carry one). Redirects stay disabled so a
     * redirect cannot silently re-POST a body -- or a token -- to another host.
     */
    private fun send(method: String, url: String, body: String?, token: String? = null): Outcome {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                instanceFollowRedirects = false
                useCaches = false
                connectTimeout = connectTimeoutMillis
                readTimeout = readTimeoutMillis
                setRequestProperty("apikey", publishableKey)
                setRequestProperty("Cache-Control", "no-store")
                if (body != null) setRequestProperty("Content-Type", "application/json")
                if (token != null) setRequestProperty("Authorization", "Bearer $token")
                if (body != null) doOutput = true
            }
        } catch (error: IOException) {
            return Outcome.Network
        }
        return try {
            if (body != null) connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream: InputStream? = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.let { readBounded(it, MAX_BODY_BYTES) } ?: ""
            when {
                status == 429 -> Outcome.Limited(retryAfter(connection.getHeaderField("Retry-After")))
                status == 400 || status == 401 || status == 422 || status == 403 -> Outcome.Rejected(text)
                status in 200..299 -> Outcome.Ok(text)
                else -> Outcome.Other(status)
            }
        } catch (error: IOException) {
            Outcome.Network
        } finally {
            connection.disconnect()
        }
    }

    /** An operation whose success carries no session: accepted, or the same failure mapping. */
    private fun accepted(outcome: Outcome): AuthResult = when (outcome) {
        is Outcome.Ok -> AuthResult.Accepted
        is Outcome.Rejected -> classifyError(outcome.body)
        is Outcome.Limited -> AuthResult.RateLimited(outcome.retryAfterSeconds)
        Outcome.Network -> AuthResult.Unavailable("network")
        is Outcome.Other -> AuthResult.Unavailable("HTTP ${outcome.status}")
    }

    /**
     * Turns a refused request into an [AuthResult].
     *
     * GoTrue answers a refusal in one of three shapes, and which one arrives depends on the
     * endpoint and the project's API version -- not on the app: the legacy
     * `{"code":400,"error_code":…,"msg":…}`, the 2024+ `{"code":"…","message":…}`, and the OAuth
     * `{"error":…,"error_description":…}` the token endpoint uses for an ID-token grant. Any of
     * their codes decides; a message only corroborates, because a message is the part a locale
     * could change. A numeric legacy `code` is the HTTP status, so only string codes are read.
     */
    private fun classifyError(body: String): AuthResult {
        val json = runCatching { JSONObject(body) }.getOrNull()
        val code = listOf("error_code", "code", "error")
            .firstNotNullOfOrNull { key -> json?.opt(key) as? String }
            .orEmpty()
        val message = listOf("msg", "message", "error_description")
            .firstNotNullOfOrNull { key -> (json?.opt(key) as? String)?.takeIf { it.isNotBlank() } }
            .orEmpty()
        return when {
            code.contains("user_already_exists") || code.contains("email_exists") -> AuthResult.EmailTaken
            message.contains("already registered", ignoreCase = true) -> AuthResult.EmailTaken
            // Distinct from wrong credentials: this account exists and needs its address confirmed,
            // which is a mailer problem the user can act on, not a typo to retype. A Google sign-in
            // for an address an unconfirmed password account already claims lands here too.
            code.contains("email_not_confirmed") ||
                code.contains("provider_email_needs_verification") -> AuthResult.EmailNotConfirmed
            message.contains("not confirmed", ignoreCase = true) -> AuthResult.EmailNotConfirmed
            code.contains("invalid_credentials") -> AuthResult.InvalidCredentials
            message.contains("Invalid login", ignoreCase = true) -> AuthResult.InvalidCredentials
            // A refusal this app cannot act on -- a banned account, a closed sign-up -- is reported
            // as unavailable rather than as a wrong password. The code itself is not user-visible.
            code.contains("user_banned") || code.contains("signup_disabled") ->
                AuthResult.Unavailable("refused")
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

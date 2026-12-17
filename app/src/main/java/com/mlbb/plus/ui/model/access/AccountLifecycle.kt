package com.mlbb.plus.ui.model.access

import androidx.annotation.StringRes
import com.mlbb.plus.R

/**
 * The account lifecycle the app itself owns: recovering a password, confirming an address, and
 * deleting the account (register P2.08).
 *
 * Authorization is not decided here. This is the "who is this account" half that the auth client
 * and the session manager already speak; it adds no second source of truth and no client-side
 * privilege. Deletion in particular cannot be granted by the app: the `account` function verifies
 * the caller's token and holds the only credential that can remove a user.
 */

/**
 * Where an account email sends the device: the password reset link and the sign-up confirmation
 * link share it (the project's `site_url` and allow list hold this one value). It must stay
 * identical in three places or a link opens nothing: this constant, the manifest's intent
 * filter, and the project's redirect allow list (`support/docs/main/setup.md`, "Accounts").
 */
internal const val RECOVERY_REDIRECT = "mlbbplus://auth/reset"

/** What a `mlbbplus://auth/reset…` link turned out to carry. */
internal sealed interface RecoveryLink {
    /**
     * The link was exchanged for a session by the server, and the two tokens are what lets the
     * app set a new password. A recovery session is a real session: it is the account's own
     * credential, handed to the device that opened the mail.
     *
     * [fromConfirmation] is true for a sign-up confirmation link (`type=signup`): there the
     * server has just confirmed the address, so the app signs in with the session instead of
     * asking for a new password.
     */
    data class Session(
        val accessToken: String,
        val refreshToken: String,
        val fromConfirmation: Boolean = false
    ) : RecoveryLink

    /** The link was refused (`#error=…`, an expired token). Nothing can be done with it. */
    data class Rejected(val code: String) : RecoveryLink

    /** Not a reset link at all: wrong scheme, host or path, or no usable parameters. */
    data object Unusable : RecoveryLink
}

/**
 * Reads a reset link without Android types, so the parser is testable on the JVM.
 *
 * Parameters are taken from the fragment first and the query second: GoTrue's implicit flow puts
 * them after `#`, and a PKCE-style flow puts a `code` in the query. Only `%XX` escapes are decoded
 * -- a `+` is left alone, because a base64url token is allowed to contain one and form decoding
 * would silently corrupt it into a space.
 */
internal object RecoveryLinks {
    private const val SCHEME = "mlbbplus"
    private const val HOST = "auth"
    private const val PATH = "/reset"

    fun parse(url: String?): RecoveryLink {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return RecoveryLink.Unusable
        val schemeEnd = raw.indexOf("://")
        if (schemeEnd <= 0 || !raw.substring(0, schemeEnd).equals(SCHEME, ignoreCase = true)) {
            return RecoveryLink.Unusable
        }
        val rest = raw.substring(schemeEnd + 3)
        val hostEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
        if (!rest.substring(0, hostEnd).equals(HOST, ignoreCase = true)) return RecoveryLink.Unusable
        val afterHost = rest.substring(hostEnd)
        val fragmentStart = afterHost.indexOf('#')
        val fragment = if (fragmentStart >= 0) afterHost.substring(fragmentStart + 1) else ""
        val beforeFragment = if (fragmentStart >= 0) afterHost.substring(0, fragmentStart) else afterHost
        val queryStart = beforeFragment.indexOf('?')
        val query = if (queryStart >= 0) beforeFragment.substring(queryStart + 1) else ""
        val path = if (queryStart >= 0) beforeFragment.substring(0, queryStart) else beforeFragment
        if (!path.trimEnd('/').equals(PATH, ignoreCase = true)) return RecoveryLink.Unusable

        val fragmentParams = parameters(fragment)
        val queryParams = parameters(query)
        fun parameter(name: String): String =
            fragmentParams[name] ?: queryParams[name] ?: ""

        val error = parameter("error")
        val errorCode = parameter("error_code")
        if (error.isNotBlank() || errorCode.isNotBlank()) {
            return RecoveryLink.Rejected(errorCode.ifBlank { error })
        }
        val access = parameter("access_token")
        val refresh = parameter("refresh_token")
        if (access.isBlank() || refresh.isBlank()) return RecoveryLink.Unusable
        // GoTrue's implicit-flow /verify appends `type` (signup for a confirmation link, recovery
        // for a reset link). A missing or other value stays a reset, the behaviour before this
        // distinction existed.
        val type = parameter("type")
        return RecoveryLink.Session(
            accessToken = access,
            refreshToken = refresh,
            fromConfirmation = type.equals("signup", ignoreCase = true)
        )
    }

    private fun parameters(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val values = LinkedHashMap<String, String>()
        for (pair in raw.split('&')) {
            if (pair.isEmpty()) continue
            val separator = pair.indexOf('=')
            val name = if (separator >= 0) pair.substring(0, separator) else pair
            val value = if (separator >= 0) pair.substring(separator + 1) else ""
            if (name.isBlank()) continue
            // Fragment wins over query for the same name: it is the half the server just wrote.
            values.putIfAbsent(decode(name), decode(value))
        }
        return values
    }

    private fun decode(value: String): String {
        if (!value.contains('%')) return value
        val out = StringBuilder(value.length)
        var index = 0
        while (index < value.length) {
            val c = value[index]
            if (c == '%' && index + 2 < value.length) {
                val code = value.substring(index + 1, index + 3).toIntOrNull(16)
                if (code != null) {
                    out.append(code.toChar())
                    index += 3
                    continue
                }
            }
            out.append(c)
            index++
        }
        return out.toString()
    }
}

/** Why an account action failed, each pointing at its own resource (copy lives in `strings.xml`). */
internal enum class AccountFailure(@StringRes val messageRes: Int) {
    INVALID_EMAIL(R.string.account_error_invalid_email),
    INVALID_PASSWORD(R.string.account_error_invalid_password),
    RATE_LIMITED(R.string.auth_error_rate_limited),
    RECOVERY_UNAVAILABLE(R.string.account_error_recovery_unavailable),
    CONFIRM_UNAVAILABLE(R.string.account_error_confirmation_unavailable),
    RESET_UNAVAILABLE(R.string.account_error_reset_unavailable),
    RESET_LINK_EXPIRED(R.string.account_error_reset_link_expired),
    CONFIRM_LINK_EXPIRED(R.string.account_error_confirm_link_expired),
    CONFIRM_LINK_UNAVAILABLE(R.string.account_error_confirm_link_unavailable),
    DELETE_UNAVAILABLE(R.string.account_error_delete_unavailable),
    DELETE_UNAUTHORIZED(R.string.account_error_delete_unauthorized)
}

/** Which surface explains this failure: the sign-in gate, or the Settings account card. */
internal val AccountFailure.reportedByRecovery: Boolean
    get() = this != AccountFailure.DELETE_UNAVAILABLE && this != AccountFailure.DELETE_UNAUTHORIZED

internal val AccountFailure.reportedByDeletion: Boolean
    get() = !reportedByRecovery

/** Which message the server accepted a request for. Never a delivery claim. */
internal enum class AccountNotice { RECOVERY, CONFIRMATION }

/** What the account surfaces show. Carries no token, password or raw server text. */
internal sealed interface AccountUiState {
    /** Nothing in flight: the account surfaces show their idle copy. */
    data object Idle : AccountUiState

    /** A request is running; the responsible control is disabled, not unmounted. */
    data object Working : AccountUiState

    /**
     * The server took the request for [email]. Deliberately not "the email was sent": whether mail
     * leaves the project is a mailer question, and the app never sees the answer.
     */
    data class Sent(val notice: AccountNotice, val email: String) : AccountUiState

    /** A reset link arrived and its session was adopted; a new password is required to finish. */
    data object AwaitingNewPassword : AccountUiState

    /** The new password was accepted; the session that carried it is now the signed-in one. */
    data object PasswordSaved : AccountUiState

    /** A confirmation link was followed and its session is now being proved and adopted. */
    data object Confirmed : AccountUiState

    /** Deletion is running. The local erase happens only after the server confirms. */
    data object Deleting : AccountUiState

    /** The account is gone on the server and locally; the app is signed out. */
    data object Deleted : AccountUiState

    /**
     * The account is gone on the server and the app is signed out, but deleting local dataset
     * files failed. Tell the player truthfully rather than claiming the device was wiped.
     */
    data object DeletedLocalCleanupFailed : AccountUiState

    data class Failed(val failure: AccountFailure) : AccountUiState
}

/**
 * The account verbs a screen may trigger. The runtime is the only implementation, so a screen
 * cannot reach the auth client, the token or the service key.
 */
internal class AccountActions(
    val requestRecovery: (String) -> Unit = {},
    val resendConfirmation: (String) -> Unit = {},
    val setNewPassword: (String) -> Unit = {},
    val cancelRecovery: () -> Unit = {},
    val deleteAccount: () -> Unit = {}
)

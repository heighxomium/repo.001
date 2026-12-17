package com.mlbb.plus.ui.model.access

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

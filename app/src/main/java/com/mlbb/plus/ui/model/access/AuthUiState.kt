package com.mlbb.plus.ui.model.access

import androidx.annotation.StringRes
import com.mlbb.plus.R
import com.mlbb.plus.ui.state.AccountFailure
import com.mlbb.plus.ui.state.AccountNotice
import com.mlbb.plus.ui.state.AccountUiState

/**
 * The auth failures this app can report, each pointing at its own resource.
 *
 * The copy lives in `res/values/strings.xml`, not here: this layer knows *which* failure happened
 * and the UI knows how to say it (P3.06). Keeping the text out of the model is what lets a future
 * locale cover the sign-in screen at all.
 */
internal enum class AuthFailure(@StringRes val messageRes: Int) {
    /** The pair would not be submitted: not an email address, or a password under six characters. */
    INVALID_INPUT(R.string.auth_error_invalid_input),
    WRONG_CREDENTIALS(R.string.auth_error_wrong_credentials),
    EMAIL_TAKEN(R.string.auth_error_email_taken),
    RATE_LIMITED(R.string.auth_error_rate_limited),
    SIGN_IN_UNAVAILABLE(R.string.auth_error_sign_in_unavailable),
    SIGN_UP_UNAVAILABLE(R.string.auth_error_sign_up_unavailable),
    SESSION_UNVERIFIED(R.string.auth_error_session_unverified),

    /** The account exists but its address is not confirmed, so sign-in is refused for now. */
    EMAIL_UNCONFIRMED(R.string.auth_error_email_not_confirmed),

    /**
     * The device's Google account chooser produced no token -- no Play Services, no account, or a
     * provider that refused. Nothing was sent to Auth, so this is not a credential answer: the
     * email and password form is still the way in.
     */
    GOOGLE_SIGN_IN_UNAVAILABLE(R.string.auth_error_google_sign_in_unavailable)
}

/** What the sign-in / sign-up UI shows. Never contains a token, password or raw server text. */
internal sealed interface AuthUiState {
    data object SignedOut : AuthUiState

    /**
     * A stored session is being read and refreshed, and nothing is known about it yet (P1.01).
     *
     * Restoring is asynchronous because the Keystore read and the refresh are network-bound, so
     * there is a window after launch in which the app cannot yet say whether anyone is signed in.
     * This state fills that window: locked, waiting, and *not* "signed out" -- the gate would
     * otherwise offer the sign-in form to a user who already holds a session, for as long as an
     * offline refresh takes to fail.
     */
    data object Restoring : AuthUiState
    data object Working : AuthUiState
    data class Error(val failure: AuthFailure) : AuthUiState
    data object AwaitingApproval : AuthUiState
}

/** Pure mappings from server auth results to user-facing auth error states. */
internal fun mapSignInFailure(result: AuthResult): AuthUiState = when (result) {
    AuthResult.InvalidCredentials -> AuthUiState.Error(AuthFailure.WRONG_CREDENTIALS)
    AuthResult.EmailNotConfirmed -> AuthUiState.Error(AuthFailure.EMAIL_UNCONFIRMED)
    is AuthResult.RateLimited -> AuthUiState.Error(AuthFailure.RATE_LIMITED)
    else -> AuthUiState.Error(AuthFailure.SIGN_IN_UNAVAILABLE)
}

internal fun mapSignUpFailure(result: AuthResult): AuthUiState = when (result) {
    AuthResult.EmailTaken -> AuthUiState.Error(AuthFailure.EMAIL_TAKEN)
    is AuthResult.RateLimited -> AuthUiState.Error(AuthFailure.RATE_LIMITED)
    AuthResult.EmailNotConfirmed -> AuthUiState.Error(AuthFailure.EMAIL_UNCONFIRMED)
    else -> AuthUiState.Error(AuthFailure.SIGN_UP_UNAVAILABLE)
}

internal fun mapGoogleSignInFailure(result: AuthResult): AuthUiState = when (result) {
    AuthResult.EmailNotConfirmed -> AuthUiState.Error(AuthFailure.EMAIL_UNCONFIRMED)
    AuthResult.EmailTaken -> AuthUiState.Error(AuthFailure.EMAIL_TAKEN)
    is AuthResult.RateLimited -> AuthUiState.Error(AuthFailure.RATE_LIMITED)
    else -> AuthUiState.Error(AuthFailure.SIGN_IN_UNAVAILABLE)
}

/** Pure mappings from server auth results to user-facing account notices/errors. */
internal fun mapRecoveryAuthResult(result: AuthResult, address: String): AccountUiState = when (result) {
    is AuthResult.Accepted -> AccountUiState.Sent(AccountNotice.RECOVERY, address)
    is AuthResult.RateLimited -> AccountUiState.Failed(AccountFailure.RATE_LIMITED)
    else -> AccountUiState.Failed(AccountFailure.RECOVERY_UNAVAILABLE)
}

internal fun mapConfirmationAuthResult(result: AuthResult, address: String): AccountUiState = when (result) {
    is AuthResult.Accepted -> AccountUiState.Sent(AccountNotice.CONFIRMATION, address)
    is AuthResult.RateLimited -> AccountUiState.Failed(AccountFailure.RATE_LIMITED)
    else -> AccountUiState.Failed(AccountFailure.CONFIRM_UNAVAILABLE)
}

internal fun mapConfirmedSessionFailure(result: AuthResult): AccountUiState = when (result) {
    is AuthResult.SessionExpired, is AuthResult.InvalidCredentials ->
        AccountUiState.Failed(AccountFailure.CONFIRM_LINK_EXPIRED)
    is AuthResult.RateLimited -> AccountUiState.Failed(AccountFailure.RATE_LIMITED)
    else -> AccountUiState.Failed(AccountFailure.CONFIRM_LINK_UNAVAILABLE)
}

/** Pure mapping for [DatasetSessionManager.setNewPassword] failure branches. */
internal fun mapPasswordUpdateFailure(result: AuthResult): AccountUiState = when (result) {
    is AuthResult.RateLimited -> AccountUiState.Failed(AccountFailure.RATE_LIMITED)
    is AuthResult.SessionExpired -> AccountUiState.Failed(AccountFailure.RESET_LINK_EXPIRED)
    else -> AccountUiState.Failed(AccountFailure.RESET_UNAVAILABLE)
}

/** Pure mapping for [DatasetSessionManager.deleteAccount] non-success outcomes. */
internal fun mapDeletionFailure(result: DeletionResult): AccountUiState = when (result) {
    DeletionResult.Unauthorized -> AccountUiState.Failed(AccountFailure.DELETE_UNAUTHORIZED)
    else -> AccountUiState.Failed(AccountFailure.DELETE_UNAVAILABLE)
}

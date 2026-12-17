package com.mlbb.plus.ui.state

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.mlbb.plus.R

/**
 * The single state the UI renders for access (contract §8.2).
 *
 * It merges what the coordinator knows (is there a verified, unexpired approval?) with what the
 * session manager knows (is anyone signed in, and is a sign-in in progress?). Keeping one merged
 * value is what prevents the classic bug where the nav graph thinks you are signed in while the
 * access state says otherwise: both screens and the shell read this.
 *
 * [revoked] marks a fresh, explicit server revocation. Only that value may trigger the
 * destructive deletion of downloaded data, and only the session layer acts on it.
 */
@Immutable
internal data class DatasetAccessUiState(
    val phase: Phase,
    val signedIn: Boolean,
    /** Resource id of the auth failure to show, or null. The UI resolves it (P3.06). */
    @StringRes val authMessageRes: Int? = null,
    val authWorking: Boolean = false,
    val revoked: Boolean = false
) {
    enum class Phase {
        /** Locked: no session. */
        SIGNED_OUT,
        /** Locked: someone is signed in and the server has not been asked yet. */
        CHECKING,
        /** Unlocked: a fresh server approval for this session. */
        APPROVED,
        /** Locked: the server said this account may not have the data. */
        DENIED,
        /** Locked: Auth, the database or the network could not answer. Never a revocation. */
        UNAVAILABLE
    }

    val permitsProtectedContent: Boolean get() = phase == Phase.APPROVED

    val requiresSignIn: Boolean get() = phase == Phase.SIGNED_OUT || !signedIn

    /**
     * The short label for this phase. One mapping for every surface that names a phase (the gate's
     * badge and the diagnostics report), so two screens cannot describe the same state differently.
     */
    @get:StringRes
    val labelRes: Int
        get() = when (phase) {
            Phase.SIGNED_OUT -> R.string.access_state_signed_out
            Phase.CHECKING -> R.string.access_state_checking
            Phase.APPROVED -> R.string.access_state_approved
            Phase.DENIED -> R.string.access_state_denied
            Phase.UNAVAILABLE -> R.string.access_state_unavailable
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
@Immutable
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
@Immutable
internal class AccountActions(
    val requestRecovery: (String) -> Unit = {},
    val resendConfirmation: (String) -> Unit = {},
    val setNewPassword: (String) -> Unit = {},
    val cancelRecovery: () -> Unit = {},
    val deleteAccount: () -> Unit = {}
)

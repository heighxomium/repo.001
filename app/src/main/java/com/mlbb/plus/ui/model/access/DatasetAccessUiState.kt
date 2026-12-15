package com.mlbb.plus.ui.model.access

import androidx.annotation.StringRes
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

/**
 * Merge the coordinator's authoritative state with the session/auth flow into the UI value.
 *
 * [authState] is passed whole rather than pre-digested into a boolean and a message: "is the app
 * waiting on the server?" is a question about two sources at once, and answering it at every call
 * site is how the spinner outlived the answer (P3.01).
 */
internal fun mergeAccessUiState(
    access: AccessState,
    signedIn: Boolean,
    authState: AuthUiState
): DatasetAccessUiState {
    // A launch that found a stored session is locked *and* signed in, and it does not know which
    // until the refresh answers (P1.01). That window is shown as CHECKING: the gate must not offer
    // the sign-in form to a user who already holds a session, which is what `requiresSignIn` would
    // do from `signedIn = false` alone. It cannot unlock anything -- only APPROVED does -- and an
    // approval that somehow already exists is never downgraded by it.
    val restoring = authState is AuthUiState.Restoring
    return DatasetAccessUiState(
        phase = if (restoring && access !is AccessState.Approved) {
            DatasetAccessUiState.Phase.CHECKING
        } else {
            phaseOfAccess(access)
        },
        signedIn = signedIn || restoring,
        authMessageRes = (authState as? AuthUiState.Error)?.failure?.messageRes,
        authWorking = authState.isWaiting(access),
        revoked = access is AccessState.Denied && access.reason == AccessState.DenialReason.REVOKED
    )
}

/**
 * True while the app is genuinely waiting on the server for this state.
 *
 * [AuthUiState.Working] is one request in flight. [AuthUiState.AwaitingApproval] is "signed in,
 * approval not answered yet" -- it only counts as waiting while the coordinator is still
 * [AccessState.Checking]; once the answer lands (approved, denied, unavailable) the wait is over,
 * or a DENIED/UNAVAILABLE card keeps a spinner beside the explanation that supersedes it.
 */
private fun AuthUiState.isWaiting(access: AccessState): Boolean = when (this) {
    AuthUiState.Working -> true
    // Restoring a stored session is waiting on the server exactly like a sign-in is (P1.01).
    AuthUiState.Restoring -> true
    AuthUiState.AwaitingApproval -> access is AccessState.Checking
    AuthUiState.SignedOut, is AuthUiState.Error -> false
}

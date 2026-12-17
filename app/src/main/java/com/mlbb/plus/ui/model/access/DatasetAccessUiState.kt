package com.mlbb.plus.ui.model.access

import com.mlbb.plus.ui.state.DatasetAccessUiState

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

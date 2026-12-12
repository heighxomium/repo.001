package com.mlbb.plus.ui.model.access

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
    val authMessage: String? = null,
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
}

/** Merge the coordinator's authoritative state with the session/auth flow into the UI value. */
internal fun mergeAccessUiState(
    access: AccessState,
    signedIn: Boolean,
    authWorking: Boolean,
    authMessage: String?
): DatasetAccessUiState {
    return DatasetAccessUiState(
        phase = phaseOfAccess(access),
        signedIn = signedIn,
        authMessage = authMessage,
        authWorking = authWorking,
        revoked = access is AccessState.Denied && access.reason == AccessState.DenialReason.REVOKED
    )
}

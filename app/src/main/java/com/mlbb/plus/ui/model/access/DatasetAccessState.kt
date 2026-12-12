package com.mlbb.plus.ui.model.access

/**
 * The single account-bound access state the whole app reads (contract §8.2).
 *
 * [signedOut], [checking], [approved], [denied] and [unavailable] are the five states the plan
 * names. [revocation] is deliberately NOT a sixth state: an explicit server-confirmed revocation
 * is an *event* that happens to a locked session, not a thing a session can be "in" while it
 * still holds data. Keeping it separate is what stops a network error from being mistaken for a
 * revocation -- only [AccessEvent.Revoked] carries it.
 */
internal sealed interface AccessState {
    data object SignedOut : AccessState
    data object Checking : AccessState
    data object Approved : AccessState
    data class Denied(val reason: DenialReason) : AccessState
    data class Unavailable(val reason: String) : AccessState

    enum class DenialReason { NOT_APPROVED, REVOKED }

    /** True only in [Approved]. Nothing else -- a local flag, a cached snapshot -- may unlock. */
    val grantsAccess: Boolean get() = this is Approved
}

/** What a check learned. The epoch/session tags that make a late answer safe live in [AccessOutcome]. */
internal sealed interface AccessEvent {
    data class Approved(val identity: SessionIdentity) : AccessEvent
    data object NotApproved : AccessEvent

    /** A freshly authenticated 403 `access_revoked`. Only this may delete downloaded data. */
    data object Revoked : AccessEvent
    data object Unauthorized : AccessEvent
    data class Unavailable(val reason: String) : AccessEvent
}

/** Who a check was for. A response carrying a different identity can never unlock this session. */
internal data class SessionIdentity(val userId: String, val epoch: Long)

/**
 * One in-flight (or completed) check, tagged so a late answer is harmless.
 *
 * [requestEpoch] increases monotonically per coordinator; [session] is the session that was
 * current when the request started. The coordinator accepts an outcome only when BOTH still match
 * the current values, which is what makes an out-of-order response from an old account or an old
 * request unable to unlock, refresh or install anything (contract §8.2).
 */
internal data class AccessOutcome(
    val requestEpoch: Long,
    val session: SessionIdentity?,
    val event: AccessEvent
)

/**
 * A clock reading pair: wall time is for display only, [elapsed] is the authority for freshness.
 * `SystemClock.elapsedRealtime()` keeps counting while the device sleeps and cannot be moved by
 * the user, so a clock change cannot extend freshness.
 */
internal data class ClockReading(val wallMillis: Long, val elapsedMillis: Long)

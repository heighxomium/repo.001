package com.mlbb.plus.ui.model.access

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The one account-bound owner of access state (contract §8.2).
 *
 * Everything that can unlock the app goes through here: the UI, the data installer, the widget
 * service and the boot receiver. The rules that matter, and the test names that pin them:
 *
 *  - A restart, a process death or an unknown state starts [AccessState.Checking] and therefore
 *    locked; a persisted "approved" is never consulted.
 *  - A successful check is fresh for [FRESH_MILLIS] and *forcibly* stale after [STALE_MILLIS].
 *    Freshness is measured on the monotonic elapsed clock, so changing the wall clock cannot
 *    extend it, and [snapshot] reports stale as [AccessState.Unavailable] even if no recheck ran.
 *  - A timeout, transport error, `503`, malformed body or unknown value is
 *    [AccessState.Unavailable] -- locked, but never treated as a revocation.
 *  - Only a fresh, authenticated [AccessEvent.Revoked] for the *current* session raises
 *    [revocation], which is the one signal allowed to delete downloaded data.
 *  - Every accepted outcome advances [AccessState], so a late answer for an older
 *    [SessionIdentity] or an older [AccessOutcome.requestEpoch] is discarded.
 *
 * This class does no IO. [recheck] is the single place a caller may inject a check; production
 * wraps [DatasetAccessApi], and tests drive [submit] directly to exercise ordering.
 */
internal class DatasetAccessCoordinator(
    private val scope: CoroutineScope,
    private val clock: () -> ClockReading = { ClockReading(System.currentTimeMillis(), System.nanoTime() / 1_000_000) },
    private val freshMillis: Long = FRESH_MILLIS,
    private val staleMillis: Long = STALE_MILLIS,
    private val recheckIntervalMillis: Long = RECHECK_INTERVAL_MILLIS,
    private val approvalTtlMillis: Long = APPROVAL_TTL_MILLIS,
    private val unavailableRetryInitialMillis: Long = UNAVAILABLE_RETRY_INITIAL_MILLIS,
    private val unavailableRetryMaxMillis: Long = UNAVAILABLE_RETRY_MAX_MILLIS
) {
    companion object {
        /** A verified approval is "fresh" this long; [snapshot] starts a recheck near the end. */
        const val FRESH_MILLIS = 30_000L
        /** Hard upper bound: past this, [snapshot] reports locked regardless of clock or scheduling. */
        const val STALE_MILLIS = 60_000L
        /** Background recheck cadence while a protected surface or the widget is active. */
        const val RECHECK_INTERVAL_MILLIS = 30_000L
        /** First delay after an unavailable result; doubles up to [UNAVAILABLE_RETRY_MAX_MILLIS]. */
        const val UNAVAILABLE_RETRY_INITIAL_MILLIS = 2_000L
        /** Maximum delay between automatic retries while the server cannot be reached. */
        const val UNAVAILABLE_RETRY_MAX_MILLIS = 15_000L
        /**
         * The backend confirms an approval is still valid for this long after its query. A client
         * that has not rechecked inside this window must not present a download as
         * "just verified"; the installer refuses to start a generation transfer past it.
         */
        const val APPROVAL_TTL_MILLIS = 60_000L
    }

    private val _state = MutableStateFlow<AccessState>(AccessState.SignedOut)
    val state: StateFlow<AccessState> = _state.asStateFlow()

    /** Fires whenever a fresh, authenticated explicit revocation is accepted for this session. */
    private val _revocation = MutableStateFlow(0L)
    val revocation: StateFlow<Long> = _revocation.asStateFlow()

    private var session: SessionIdentity? = null
    private var requestEpoch = 0L
    private var verifiedAt: ClockReading? = null
    private var lastRecheckAt: ClockReading? = null
    private var unavailableAttempts = 0
    private var inFlight: Job? = null

    /** Begin (or replace) a session. Any earlier approval is discarded and the app locks. */
    fun onSessionStarted(userId: String) {
        require(userId.isNotBlank()) { "A session needs a user id." }
        inFlight?.cancel()
        inFlight = null
        requestEpoch += 1
        session = SessionIdentity(userId, requestEpoch)
        verifiedAt = null
        lastRecheckAt = null
        unavailableAttempts = 0
        _state.value = AccessState.Checking
    }

    /** Sign-out, token invalidation or an account switch: lock immediately and keep nothing. */
    fun onSessionEnded() {
        inFlight?.cancel()
        inFlight = null
        requestEpoch += 1
        session = null
        verifiedAt = null
        lastRecheckAt = null
        unavailableAttempts = 0
        _state.value = AccessState.SignedOut
    }

    /**
     * Start a check for the current session: bump the request epoch, note the time, and show
     * [AccessState.Checking] -- but ONLY when there is no live approval to keep showing.
     *
     * A periodic recheck runs every [RECHECK_INTERVAL_MILLIS] while the user is reading the app.
     * If starting it reset the state to [AccessState.Checking], the UI would blank (or lock and
     * re-open) every half minute. An approval that is still inside the backend's confirmation
     * window is therefore kept on screen while the next answer is in flight; it stops being shown
     * the moment [snapshot] finds it stale, or when the answer arrives and is not an approval.
     *
     * Returns the request's ticket, or null when there is no session to check. [submit] drops the
     * answer if the session or epoch has since moved on.
     */
    fun beginCheck(): AccessOutcome? {
        val current = session ?: return null
        requestEpoch += 1
        lastRecheckAt = clock()
        if (!approvalIsCurrent()) {
            _state.value = AccessState.Checking
        }
        inFlight?.cancel()
        inFlight = null
        return AccessOutcome(requestEpoch = requestEpoch, session = current, event = AccessEvent.Unavailable("pending"))
    }

    /**
     * Accept a completed check. The [outcome] is applied only when its request epoch and session
     * still match; anything else is stale (an old account, a superseded request, a sign-out that
     * happened while the request was in flight) and changes nothing.
     */
    fun submit(outcome: AccessOutcome): Boolean {
        val currentSession = session ?: return false
        if (outcome.requestEpoch != requestEpoch) return false
        if (outcome.session != currentSession) return false
        val now = clock()
        when (val event = outcome.event) {
            is AccessEvent.Approved -> {
                // The event's identity must also be this session: a shared singleton cannot be
                // unlocked by a response that names another account.
                if (event.identity != currentSession) return false
                verifiedAt = now
                lastRecheckAt = now
                unavailableAttempts = 0
                _state.value = AccessState.Approved
            }
            AccessEvent.NotApproved -> {
                verifiedAt = null
                unavailableAttempts = 0
                _state.value = AccessState.Denied(AccessState.DenialReason.NOT_APPROVED)
            }
            AccessEvent.Revoked -> {
                verifiedAt = null
                unavailableAttempts = 0
                _state.value = AccessState.Denied(AccessState.DenialReason.REVOKED)
                _revocation.value += 1
            }
            AccessEvent.Unauthorized -> {
                verifiedAt = null
                unavailableAttempts = 0
                _state.value = AccessState.SignedOut
            }
            is AccessEvent.Unavailable -> {
                // A failed check locks but never deletes; the reason is for diagnostics only.
                verifiedAt = null
                unavailableAttempts = (unavailableAttempts + 1).coerceAtMost(10)
                _state.value = AccessState.Unavailable(event.reason)
            }
        }
        return true
    }

    /**
     * The state a caller should act on *now*. Unlike [state] this re-evaluates freshness, so a
     * hung or never-scheduled recheck still locks the UI once [staleMillis] passes, and asks the
     * caller to recheck (see [needsRecheck]) once [freshMillis] passes.
     */
    fun snapshot(): AccessState {
        val stateNow = _state.value
        if (stateNow !is AccessState.Approved) return stateNow
        val since = elapsedSince(verifiedAt) ?: return AccessState.Unavailable("no verification clock")
        return when {
            since >= staleMillis -> AccessState.Unavailable("verification is stale")
            else -> stateNow
        }
    }

    /**
     * True when a check should start now: approved but approaching staleness, or a state that
     * has never been verified. It never returns true for [AccessState.Denied] -- a denial is not
     * retried in a loop -- and never while a check is already in flight.
     */
    fun needsRecheck(): Boolean {
        if (session == null) return false
        if (inFlight?.isActive == true) return false
        val sinceLast = elapsedSince(lastRecheckAt)
        val sinceVerified = elapsedSince(verifiedAt)
        return when (_state.value) {
            AccessState.Approved -> sinceVerified == null || sinceVerified >= freshMillis
            // A session starts in [AccessState.Checking] with nothing in flight. If that state
            // persists (a check that was cancelled, a process that died mid-request, a sign-in
            // whose first check failed to start), the loop must retry it -- otherwise the app
            // sits on "Checking access" for ever. beginCheck() stamps lastRecheckAt, so this is
            // still not a tight loop while a check is actually running.
            AccessState.Checking -> sinceLast == null || sinceLast >= freshMillis
            // A denial is retried on the same cadence, so a re-approval is picked up while the
            // user is looking at the locked screen, but not in a tight loop.
            is AccessState.Denied -> sinceLast == null || sinceLast >= freshMillis
            is AccessState.Unavailable, AccessState.SignedOut -> true
        }
    }

    /** True when the current approval is still inside the backend's confirmation window. */
    fun approvalIsCurrent(): Boolean {
        if (_state.value !is AccessState.Approved) return false
        val since = elapsedSince(verifiedAt) ?: return false
        return since < approvalTtlMillis
    }

    /**
     * Run [check] with the current ticket and submit its result. Production passes a function
     * that calls [DatasetAccessApi]; tests pass a closure driven by their own ordering. The
     * result is tagged before it is awaited, so a re-entrant or late completion is discarded by
     * [submit] rather than applied out of order.
     */
    fun launchCheck(check: suspend (SessionIdentity) -> AccessEvent): Job? {
        val current = session ?: return null
        val ticket = beginCheck() ?: return null
        inFlight = scope.launch(start = CoroutineStart.DEFAULT) {
            val event = check(current)
            submit(ticket.copy(event = event))
        }
        return inFlight
    }

    /**
     * Recheck loop: one check when due, then waits [nextDelayMillis] before checking again.
     * While [AccessState.Unavailable], retries continuously with capped exponential backoff
     * (`2s → 4s → 8s → 15s`) so transient connectivity drops recover quickly without spinning.
     * It deliberately does NOT exit when the session ends: the same loop then covers the next
     * sign-in, and [needsRecheck] keeps it idle while signed out.
     */
    fun startPeriodicRecheck(check: suspend (SessionIdentity) -> AccessEvent): Job {
        return scope.launch {
            while (isActive) {
                if (needsRecheck()) launchCheck(check)?.join()
                delay(nextDelayMillis())
            }
        }
    }

    internal fun nextDelayMillis(): Long {
        if (session == null || _state.value !is AccessState.Unavailable || unavailableAttempts <= 0) {
            return recheckIntervalMillis
        }
        val shift = (unavailableAttempts - 1).coerceIn(0, 6)
        val backoff = (unavailableRetryInitialMillis * (1L shl shift))
            .coerceAtMost(unavailableRetryMaxMillis)
        return backoff.coerceAtMost(recheckIntervalMillis)
    }

    /** Clocks and their arithmetic live in one place so a test can substitute them. */
    private fun elapsedSince(reading: ClockReading?): Long? {
        if (reading == null) return null
        val now = clock().elapsedMillis
        return (now - reading.elapsedMillis).coerceAtLeast(0)
    }
}

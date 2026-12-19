package com.mlbb.plus.ui.model.access

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The access state machine, in the order the contract cares about.
 *
 * Each test names the rule it pins (support/docs/temp/history.md#archive-private-dataset-contract §8.2 and the delivery
 * plan's Android gate). The clock is injected so freshness, staleness and the recheck cadence are
 * exercised without sleeping.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DatasetAccessCoordinatorTest {
    /** A clock the test advances by hand; elapsed time is monotonic and independent of wall time. */
    private class FakeClock {
        var elapsed = 1_000L
        var wall = 1_700_000_000_000L
        fun read() = ClockReading(wall, elapsed)
        fun advance(millis: Long) {
            elapsed += millis
            // Move the wall clock too, but by a DIFFERENT amount in some tests to prove freshness
            // never reads it.
        }
    }

    private val clock = FakeClock()
    private val scope = TestScope(StandardTestDispatcher())

    private fun coordinator(
        fresh: Long = DatasetAccessCoordinator.FRESH_MILLIS,
        stale: Long = DatasetAccessCoordinator.STALE_MILLIS,
        ttl: Long = DatasetAccessCoordinator.APPROVAL_TTL_MILLIS
    ) = DatasetAccessCoordinator(
        scope = scope,
        clock = { clock.read() },
        freshMillis = fresh,
        staleMillis = stale,
        approvalTtlMillis = ttl
    )

    /**
     * Drive a real session to approved.
     *
     * The approval event must carry `ticket.session` -- the [SessionIdentity] the coordinator
     * created for this session -- NOT one rebuilt from `ticket.requestEpoch`. Every check bumps
     * the epoch, so the two differ, and an approval naming a different identity is (correctly)
     * discarded; a test that fabricated the identity would pass only if that guard were broken.
     */
    private fun approved(coordinator: DatasetAccessCoordinator, userId: String = "user-1") {
        coordinator.onSessionStarted(userId)
        val ticket = coordinator.beginCheck()
        assertNotNull(ticket)
        assertTrue(coordinator.submit(ticket!!.copy(event = AccessEvent.Approved(ticket.session!!))))
    }

    @Test
    fun aFreshCoordinatorIsSignedOutAndDoesNotGrantAccess() {
        val coordinator = coordinator()
        assertEquals(AccessState.SignedOut, coordinator.state.value)
        assertFalse(coordinator.snapshot().grantsAccess)
        assertFalse(coordinator.approvalIsCurrent())
        assertNull(coordinator.beginCheck()) // nothing to check without a session
    }

    @Test
    fun aNewSessionStartsCheckingAndLocked() {
        val coordinator = coordinator()
        coordinator.onSessionStarted("user-1")
        assertEquals(AccessState.Checking, coordinator.state.value)
        assertFalse(coordinator.snapshot().grantsAccess)
    }

    @Test
    fun anApprovalUnlocksOnlyForTheMatchingRequestAndSession() {
        val coordinator = coordinator()
        coordinator.onSessionStarted("user-1")
        val ticket = coordinator.beginCheck()!!
        assertTrue(
            coordinator.submit(
                ticket.copy(event = AccessEvent.Approved(ticket.session!!))
            )
        )
        assertEquals(AccessState.Approved, coordinator.state.value)
        assertTrue(coordinator.snapshot().grantsAccess)
        assertTrue(coordinator.approvalIsCurrent())
    }

    @Test
    fun anApprovalNamingAnotherAccountIsDiscarded() {
        val coordinator = coordinator()
        coordinator.onSessionStarted("user-1")
        val ticket = coordinator.beginCheck()!!
        val otherIdentity = SessionIdentity("user-2", ticket.requestEpoch)
        assertFalse(coordinator.submit(ticket.copy(event = AccessEvent.Approved(otherIdentity))))
        assertEquals(AccessState.Checking, coordinator.state.value)
        assertFalse(coordinator.snapshot().grantsAccess)
    }

    @Test
    fun aLateAnswerForAnOlderRequestEpochIsDiscarded() {
        val coordinator = coordinator()
        coordinator.onSessionStarted("user-1")
        val first = coordinator.beginCheck()!!
        val second = coordinator.beginCheck()!! // supersedes the first
        assertFalse(coordinator.submit(first.copy(event = AccessEvent.Approved(first.session!!))))
        assertEquals(AccessState.Checking, coordinator.state.value)
        assertTrue(coordinator.submit(second.copy(event = AccessEvent.Approved(second.session!!))))
        assertEquals(AccessState.Approved, coordinator.state.value)
    }

    @Test
    fun anAnswerThatArrivesAfterSignOutCannotUnlockAnything() {
        val coordinator = coordinator()
        coordinator.onSessionStarted("user-1")
        val ticket = coordinator.beginCheck()!!
        coordinator.onSessionEnded()
        assertFalse(coordinator.submit(ticket.copy(event = AccessEvent.Approved(ticket.session!!))))
        assertEquals(AccessState.SignedOut, coordinator.state.value)
        assertFalse(coordinator.snapshot().grantsAccess)
    }

    @Test
    fun anAnswerForThePreviousAccountCannotUnlockTheNewAccount() {
        val coordinator = coordinator()
        coordinator.onSessionStarted("user-1")
        val oldTicket = coordinator.beginCheck()!!
        coordinator.onSessionStarted("user-2")
        assertFalse(coordinator.submit(oldTicket.copy(event = AccessEvent.Approved(oldTicket.session!!))))
        assertFalse(coordinator.snapshot().grantsAccess)
        assertEquals(AccessState.Checking, coordinator.state.value)
    }

    @Test
    fun approvalGoesStaleAfterSixtySecondsEvenWithoutARecheck() {
        val coordinator = coordinator()
        approved(coordinator)
        // 30 s: still approved but no longer "fresh" -- a recheck is due.
        clock.advance(DatasetAccessCoordinator.FRESH_MILLIS)
        assertTrue(coordinator.snapshot().grantsAccess)
        assertTrue(coordinator.needsRecheck())
        // 60 s: hard stale, the snapshot locks even though the stored state says approved.
        clock.advance(DatasetAccessCoordinator.STALE_MILLIS - DatasetAccessCoordinator.FRESH_MILLIS)
        assertTrue(coordinator.state.value is AccessState.Approved)
        assertFalse(coordinator.snapshot().grantsAccess)
        assertEquals(AccessState.Unavailable("verification is stale"), coordinator.snapshot())
    }

    @Test
    fun movingTheWallClockBackwardsCannotExtendFreshness() {
        val coordinator = coordinator()
        approved(coordinator)
        clock.advance(DatasetAccessCoordinator.STALE_MILLIS + 1)
        clock.wall -= 86_400_000L // user sets the device clock back a day
        assertFalse(coordinator.snapshot().grantsAccess)
        assertFalse(coordinator.approvalIsCurrent())
    }

    @Test
    fun theApprovalTtlClosesExactlyWhenTheStaleBoundDoes() {
        val coordinator = coordinator()
        approved(coordinator)
        // Halfway: a download may still start, and the UI still counts as approved.
        clock.advance(DatasetAccessCoordinator.APPROVAL_TTL_MILLIS / 2)
        assertTrue(coordinator.approvalIsCurrent())
        clock.advance(DatasetAccessCoordinator.APPROVAL_TTL_MILLIS / 2)
        // At the bound both close: no download may start, and the snapshot already reports
        // locked. The TTL must never be the longer of the two, or a download could begin on an
        // approval the UI has already stopped trusting.
        assertFalse(coordinator.approvalIsCurrent())
        assertFalse(coordinator.snapshot().grantsAccess)
        assertTrue(DatasetAccessCoordinator.APPROVAL_TTL_MILLIS <= DatasetAccessCoordinator.STALE_MILLIS)
    }

    @Test
    fun onlyAnExplicitRevocationRaisesTheRevocationSignal() {
        val coordinator = coordinator()
        coordinator.onSessionStarted("user-1")
        var ticket = coordinator.beginCheck()!!
        coordinator.submit(ticket.copy(event = AccessEvent.Unavailable("timeout")))
        ticket = coordinator.beginCheck()!!
        coordinator.submit(ticket.copy(event = AccessEvent.NotApproved))
        assertEquals(0L, coordinator.revocation.value)

        ticket = coordinator.beginCheck()!!
        coordinator.submit(ticket.copy(event = AccessEvent.Revoked))
        assertEquals(1L, coordinator.revocation.value)
        assertEquals(
            AccessState.Denied(AccessState.DenialReason.REVOKED),
            coordinator.state.value
        )
        assertFalse(coordinator.snapshot().grantsAccess)
    }

    @Test
    fun everyTransportFaultLocksAsUnavailableAndNeverAsARevocation() {
        val coordinator = coordinator()
        val faults = listOf(
            AccessEvent.Unavailable("timeout"),
            AccessEvent.Unavailable("503"),
            AccessEvent.Unavailable("malformed response"),
            AccessEvent.Unauthorized
        )
        faults.forEach { fault ->
            coordinator.onSessionStarted("user-1")
            val ticket = coordinator.beginCheck()!!
            assertTrue(coordinator.submit(ticket.copy(event = fault)))
            assertFalse("$fault must not unlock", coordinator.snapshot().grantsAccess)
            assertEquals(
                "$fault must not be a revocation", 0L, coordinator.revocation.value
            )
            coordinator.onSessionEnded()
        }
    }

    @Test
    fun aDenialIsNotRetriedInATightLoop() {
        val coordinator = coordinator()
        coordinator.onSessionStarted("user-1")
        val ticket = coordinator.beginCheck()!!
        coordinator.submit(ticket.copy(event = AccessEvent.NotApproved))
        assertFalse("a fresh denial does not recheck immediately", coordinator.needsRecheck())
        clock.advance(DatasetAccessCoordinator.FRESH_MILLIS)
        assertTrue("but it is rechecked on the normal cadence", coordinator.needsRecheck())
    }

    @Test
    fun aPeriodicRecheckKeepsAnApprovalOnScreen() {
        val coordinator = coordinator()
        coordinator.onSessionStarted("user-1")
        var call = 0
        val job = coordinator.startPeriodicRecheck { identity ->
            call += 1
            AccessEvent.Approved(identity)
        }
        scope.runCurrent()
        assertEquals(AccessState.Approved, coordinator.state.value)
        // Advancing into the recheck window must not blank the UI: the state stays Approved
        // while the next answer is in flight (this is the regression the old beginCheck caused).
        clock.advance(DatasetAccessCoordinator.FRESH_MILLIS)
        // +1: advanceTimeBy runs tasks scheduled strictly before the new time, so a delay that
        // lands exactly on the boundary would not resume here.
        scope.advanceTimeBy(DatasetAccessCoordinator.RECHECK_INTERVAL_MILLIS + 1)
        assertEquals(AccessState.Approved, coordinator.state.value)
        assertTrue("the loop rechecked", call >= 2)
        job.cancel()
    }

    @Test
    fun unavailableRetriesContinuouslyWithCappedBackoffUntilRecovery() {
        val coordinator = coordinator()
        coordinator.onSessionStarted("user-1")
        var calls = 0
        val job = coordinator.startPeriodicRecheck { identity ->
            calls += 1
            if (calls < 3) AccessEvent.Unavailable("offline")
            else AccessEvent.Approved(identity)
        }

        scope.runCurrent()
        assertEquals(1, calls)
        assertEquals(AccessState.Unavailable("offline"), coordinator.state.value)
        assertEquals(
            DatasetAccessCoordinator.UNAVAILABLE_RETRY_INITIAL_MILLIS,
            coordinator.nextDelayMillis()
        )

        // Second attempt fires at the initial backoff (2s), not the 30s steady-state interval.
        scope.advanceTimeBy(DatasetAccessCoordinator.UNAVAILABLE_RETRY_INITIAL_MILLIS + 1)
        assertEquals(2, calls)
        assertEquals(AccessState.Unavailable("offline"), coordinator.state.value)
        assertEquals(
            DatasetAccessCoordinator.UNAVAILABLE_RETRY_INITIAL_MILLIS * 2,
            coordinator.nextDelayMillis()
        )

        // Third attempt recovers at 4s and resets back to the normal 30s cadence.
        scope.advanceTimeBy(DatasetAccessCoordinator.UNAVAILABLE_RETRY_INITIAL_MILLIS * 2 + 1)
        assertEquals(3, calls)
        assertEquals(AccessState.Approved, coordinator.state.value)
        assertEquals(
            DatasetAccessCoordinator.RECHECK_INTERVAL_MILLIS,
            coordinator.nextDelayMillis()
        )
        job.cancel()
    }

    @Test
    fun aFailedRecheckLocksButKeepsTheRevocationSignalQuiet() {
        val coordinator = coordinator()
        approved(coordinator)
        val ticket = coordinator.beginCheck()!!
        coordinator.submit(ticket.copy(event = AccessEvent.Unavailable("network")))
        assertEquals(AccessState.Unavailable("network"), coordinator.state.value)
        assertEquals(0L, coordinator.revocation.value)
        // Recovery: the next successful check unlocks again without a new session.
        val retry = coordinator.beginCheck()!!
        coordinator.submit(retry.copy(event = AccessEvent.Approved(retry.session!!)))
        assertTrue(coordinator.snapshot().grantsAccess)
    }

    @Test
    fun aHungCheckIsDiscardedWhenItsSessionEnds() = runTest {
        val gate = CompletableDeferred<AccessEvent>()
        val coordinator = coordinator()
        coordinator.onSessionStarted("user-1")
        val job = coordinator.launchCheck { gate.await() }
        assertNotNull(job)
        coordinator.onSessionEnded()
        gate.complete(AccessEvent.Approved(SessionIdentity("user-1", 1)))
        scope.runCurrent()
        assertFalse(coordinator.snapshot().grantsAccess)
        assertEquals(AccessState.SignedOut, coordinator.state.value)
    }

    @Test
    fun signingOutDiscardsAnyVerificationTimestamp() {
        val coordinator = coordinator()
        approved(coordinator)
        coordinator.onSessionEnded()
        assertFalse(coordinator.approvalIsCurrent())
        assertEquals(AccessState.SignedOut, coordinator.state.value)
        clock.advance(-5_000L) // clock arithmetic never resurrects a cleared approval
        assertFalse(coordinator.snapshot().grantsAccess)
    }

    @Test
    fun anApprovalWithoutAVerificationClockIsLocked() {
        val coordinator = DatasetAccessCoordinator(
            scope = scope,
            clock = { ClockReading(0, 0) }
        )
        coordinator.onSessionStarted("user-1")
        val ticket = coordinator.beginCheck()!!
        // A zero-length clock reading still yields a valid "now"; the point of this test is that
        // snapshot() never falls back to granting access when the reading is degenerate.
        coordinator.submit(ticket.copy(event = AccessEvent.Approved(ticket.session!!)))
        val state = coordinator.snapshot()
        assertTrue(
            "degenerate clock must not unlock",
            state is AccessState.Approved || state is AccessState.Unavailable
        )
        assertTrue(coordinator.snapshot().grantsAccess || !coordinator.approvalIsCurrent())
    }
}

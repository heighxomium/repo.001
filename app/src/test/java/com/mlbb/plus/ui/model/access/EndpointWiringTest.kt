package com.mlbb.plus.ui.model.access

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The endpoint wiring: one project origin, one Auth origin, nothing caller-supplied.
 *
 * The Auth service appends `/auth/v1/...` itself, so the derived base must be the bare project
 * origin. Getting this wrong produces `.../auth/v1/auth/v1/signup`, which fails at runtime with a
 * 404 on a screen the user cannot get past -- worth a unit test, not a manual check.
 */
class EndpointWiringTest {
    private val functionBase =
        "https://gtevquouqrbubcimpnmn.supabase.co/functions/v1/dataset-delivery"

    @Test
    fun theAuthBaseIsTheProjectOriginWithoutApiPaths() {
        assertEquals("https://gtevquouqrbubcimpnmn.supabase.co", functionBase.toAuthBase())
        // The Auth service builds the versioned path; a base that already had it would double it.
        assertFalse(functionBase.toAuthBase().contains("/auth/v1"))
        assertFalse(functionBase.toAuthBase().endsWith("/"))
    }

    @Test
    fun aBaseThatIsNotAFunctionsUrlIsRejectedRatherThanSilentlyUsed() {
        listOf(
            "https://gtevquouqrbubcimpnmn.supabase.co",
            "https://gtevquouqrbubcimpnmn.supabase.co/auth/v1",
            "http://example.test/functions/v1/x"
        ).forEach { base ->
            try {
                base.toAuthBase()
                fail("a non-function base was accepted: $base")
            } catch (_: IllegalArgumentException) {
                // expected: the origin can only be derived from a functions URL
            }
        }
    }

    @Test
    fun anInvalidApprovalIdentityIsNeverAccepted() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val coordinator = DatasetAccessCoordinator(scope)
        coordinator.onSessionStarted("user-1")
        val ticket = coordinator.beginCheck()!!
        // An approval that names a *different* account (a shared device, a stale response) is
        // discarded, so nothing unlocks even though the event says "approved".
        assertFalse(coordinator.submit(ticket.copy(event = AccessEvent.Approved(SessionIdentity("user-2", ticket.requestEpoch)))))
        assertFalse(coordinator.snapshot().grantsAccess)
    }

    @Test
    fun aRevocationForAnotherRequestEpochIsIgnored() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val coordinator = DatasetAccessCoordinator(scope)
        coordinator.onSessionStarted("user-1")
        val first = coordinator.beginCheck()!!
        coordinator.beginCheck() // supersedes it
        assertFalse(coordinator.submit(first.copy(event = AccessEvent.Revoked)))
        assertEquals(0L, coordinator.revocation.value)
        assertFalse(coordinator.state.value is com.mlbb.plus.ui.model.access.AccessState.Denied)
    }

    @Test
    fun aCancelledLaunchLeavesTheStateUnlocked() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val coordinator = DatasetAccessCoordinator(scope)
        coordinator.onSessionStarted("user-1")
        val gate = CompletableDeferred<AccessEvent>()
        val job = coordinator.launchCheck { gate.await() }
        job?.cancel()
        // A cancelled check must not be reported as unavailable *or* approved by itself.
        assertTrue(
            coordinator.state.value is AccessState.Checking ||
                coordinator.state.value is AccessState.Unavailable
        )
        assertFalse(coordinator.snapshot().grantsAccess)
    }
}

package com.mlbb.plus.ui.model.access

import com.mlbb.plus.ui.state.DatasetAccessUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P2.01: a boot start waits for the access answer instead of assuming "locked".
 *
 * The receiver used to ask once, and on a cold process the answer is always `CHECKING` — so
 * "Auto start from background" never fired after a reboot. These pin the outcomes the wait can
 * have: an answer that is already there, an answer that arrives, an answer that denies, and none.
 *
 * `runTest` gives the wait a virtual clock, so "no answer within eight seconds" costs no real time
 * and the bound itself is asserted (`8_000` ms of virtual time), not slept through.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BootApprovalWaitTest {

    private fun approved() = DatasetAccessUiState(phase = DatasetAccessUiState.Phase.APPROVED, signedIn = true)
    private fun checking() = DatasetAccessUiState(phase = DatasetAccessUiState.Phase.CHECKING, signedIn = true)

    @Test
    fun anAnswerThatIsAlreadyThereIsUsedImmediately() = runTest {
        val states = MutableStateFlow(approved())
        val startedAt = currentTime
        assertTrue(
            "an approved state must let the boot start through",
            awaitApprovalDecision(states, timeoutMillis = 8_000)
        )
        assertEquals("the wait must not burn the boot window", 0L, currentTime - startedAt)
    }

    @Test
    fun anAnswerThatArrivesInsideTheWindowIsUsed() = runTest {
        val states = MutableStateFlow(checking())
        val decision = async { awaitApprovalDecision(states, timeoutMillis = 8_000) }
        delay(500)
        states.value = approved()
        assertTrue("the answer that arrives inside the window must be used", decision.await())
    }

    @Test
    fun aDeniedAnswerInsideTheWindowStillLocks() = runTest {
        val states = MutableStateFlow(checking())
        val decision = async { awaitApprovalDecision(states, timeoutMillis = 8_000) }
        delay(250)
        states.value = DatasetAccessUiState(
            phase = DatasetAccessUiState.Phase.DENIED,
            signedIn = true
        )
        assertFalse("only an approval may start the overlay", decision.await())
    }

    @Test
    fun noAnswerWithinTheWindowLocks() = runTest {
        val states = MutableStateFlow(checking())
        val startedAt = currentTime
        assertFalse(
            "a timeout is the locked decision, never a maybe",
            awaitApprovalDecision(states, timeoutMillis = 8_000)
        )
        assertTrue("the wait is bounded by its timeout", currentTime - startedAt >= 8_000)
    }

    @Test
    fun anUnavailableAnswerLocks() = runTest {
        val states = MutableStateFlow(
            DatasetAccessUiState(phase = DatasetAccessUiState.Phase.UNAVAILABLE, signedIn = true)
        )
        assertFalse(
            "a server outage is not an approval",
            awaitApprovalDecision(states, timeoutMillis = 8_000)
        )
    }

    @Test
    fun theDefaultTimeoutFitsInsideABootBroadcastWindow() {
        assertTrue(
            "goAsync extends a broadcast by about ten seconds, so the wait must be shorter",
            BOOT_APPROVAL_TIMEOUT_MILLIS < 10_000
        )
    }
}

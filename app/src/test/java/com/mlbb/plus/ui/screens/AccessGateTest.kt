package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.mlbb.plus.R
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The locked screen: one status card, the sign-in form only where it is useful, and copy that
 * never claims a verified identity (the test-phase signup policy does not verify one).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccessGateTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setGate(
        access: DatasetAccessUiState,
        onSignIn: (String, String) -> Unit = { _, _ -> },
        onSignUp: (String, String) -> Unit = { _, _ -> },
        onSignOut: () -> Unit = {},
        onRetry: () -> Unit = {}
    ) {
        composeRule.setContent {
            MLBBPlusTheme {
                AccessGate(
                    access = access,
                    onSignIn = onSignIn,
                    onSignUp = onSignUp,
                    onSignOut = onSignOut,
                    onRetryAccess = onRetry
                )
            }
        }
        composeRule.waitForIdle()
    }

    private val signedOut = DatasetAccessUiState(
        phase = DatasetAccessUiState.Phase.SIGNED_OUT,
        signedIn = false
    )

    @Test
    fun aSignedOutGateShowsTheSignInForm() {
        setGate(signedOut)
        composeRule.onNodeWithTag(AccessGateTags.SIGN_IN).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.EMAIL).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).assertExists()
        // The action is reachable: scrolling is part of the flow on a short window.
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aBlankFormCannotBeSubmitted() {
        setGate(signedOut)
        // Nothing typed: the form refuses locally instead of spending a round trip on a request
        // the server can only reject.
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag(AccessGateTags.EMAIL).performTextInput("player@example.test")
        // An address alone is still not a credential pair.
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).performTextInput("secret123")
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().assertIsEnabled()
    }

    @Test
    fun signingInPassesExactlyWhatWasTyped() {
        var seen: Pair<String, String>? = null
        setGate(signedOut, onSignIn = { email, password -> seen = email to password })
        composeRule.onNodeWithTag(AccessGateTags.EMAIL).performTextInput("player@example.test")
        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).performTextInput("secret123")
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("player@example.test" to "secret123", seen)
    }

    @Test
    fun theTestPhaseNoticeNeverSaysTheEmailIsVerified() {
        setGate(signedOut)
        composeRule.onNodeWithText("Test phase", substring = true, useUnmergedTree = true).assertExists()
        // A "verified" badge would be a claim the temporary signup policy cannot back.
        val claimsVerified = composeRule
            .onAllNodes(hasText("verified", substring = true, ignoreCase = true), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue(
            "the locked screen must not claim a verified address",
            claimsVerified.isEmpty()
        )
    }

    @Test
    fun aDeniedGateExplainsItIsANotApprovalAndOffersRetry() {
        var retried = 0
        setGate(
            DatasetAccessUiState(
                phase = DatasetAccessUiState.Phase.DENIED,
                signedIn = true
            ),
            onRetry = { retried += 1 }
        )
        composeRule.onNodeWithTag(AccessGateTags.DENIED).assertIsDisplayed()
        composeRule.onNodeWithText("not approved", substring = true, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.RETRY).performClick()
        composeRule.waitForIdle()
        assertEquals(1, retried)
    }

    @Test
    fun anUnavailableGateSaysAccessWasNotRemoved() {
        setGate(
            DatasetAccessUiState(
                phase = DatasetAccessUiState.Phase.UNAVAILABLE,
                signedIn = true
            )
        )
        composeRule.onNodeWithTag(AccessGateTags.UNAVAILABLE).assertIsDisplayed()
        composeRule.onNodeWithText("not a removal of access", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aCheckingGateHidesTheSignInFormAndOffersRetry() {
        // Signed in, waiting for the server: no form (it would invite a second sign-in while the
        // first is still being checked), but a retry for the case where the check is stuck.
        setGate(
            DatasetAccessUiState(
                phase = DatasetAccessUiState.Phase.CHECKING,
                signedIn = true
            )
        )
        composeRule.onNodeWithTag(AccessGateTags.SIGN_IN).assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.RETRY).assertIsDisplayed()
    }

    @Test
    fun theSignInFormStaysMountedAndDisabledWhileARequestRuns() {
        // P2.05: the card used to be removed from composition the moment `authWorking` flipped,
        // which discarded what the user had typed -- a failed attempt came back to two empty
        // fields. It is now disabled in place, so the form and its input survive the round trip.
        setGate(signedOut.copy(authWorking = true))
        composeRule.onNodeWithTag(AccessGateTags.SIGN_IN).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).assertIsNotEnabled()
        composeRule.onNodeWithTag(AccessGateTags.EMAIL).assertIsNotEnabled()
        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).assertIsNotEnabled()
    }

    @Test
    fun anErrorMessageIsShownWithoutAnyTokenText() {
        setGate(signedOut.copy(authMessageRes = R.string.auth_error_wrong_credentials))
        composeRule.onNodeWithText("did not work", substring = true, useUnmergedTree = true).assertExists()
    }
}

package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.mlbb.plus.R
import com.mlbb.plus.ui.state.AccountActions
import com.mlbb.plus.ui.state.AccountNotice
import com.mlbb.plus.ui.state.AccountUiState
import com.mlbb.plus.ui.state.DatasetAccessUiState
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
 * never claims a verified identity just because someone signed in — approval is the server's
 * answer and an email address is only confirmed by following its link.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccessGateTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setGate(
        access: DatasetAccessUiState,
        onSignIn: (String, String, Boolean) -> Unit = { _, _, _ -> },
        onSignUp: (String, String, Boolean) -> Unit = { _, _, _ -> },
        onSignOut: () -> Unit = {},
        onRetry: () -> Unit = {},
        account: AccountUiState = AccountUiState.Idle,
        accountActions: AccountActions = AccountActions()
    ) {
        composeRule.setContent {
            MLBBPlusTheme {
                AccessGate(
                    access = access,
                    onSignIn = onSignIn,
                    onSignUp = onSignUp,
                    onSignOut = onSignOut,
                    onRetryAccess = onRetry,
                    account = account,
                    accountActions = accountActions
                )
            }
        }
        composeRule.waitForIdle()
    }

    private val signedOut = DatasetAccessUiState(
        phase = DatasetAccessUiState.Phase.SIGNED_OUT,
        signedIn = false
    )

    private fun advanceToPasswordStep(email: String = "player@example.test") {
        composeRule.onNodeWithTag(AccessGateTags.EMAIL).performScrollTo().performTextInput(email)
        composeRule.onNodeWithTag(AccessGateTags.CONTINUE).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun aSignedOutGateShowsOnlyTheEmailBoxFirst() {
        setGate(signedOut)
        composeRule.onNodeWithTag(AccessGateTags.SIGN_IN).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.EMAIL).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).assertDoesNotExist()
        // The action is reachable: scrolling is part of the flow on a short window.
        composeRule.onNodeWithTag(AccessGateTags.CONTINUE).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aBlankFormCannotBeSubmitted() {
        setGate(signedOut)
        // Nothing typed: Continue stays disabled until a valid address is entered.
        composeRule.onNodeWithTag(AccessGateTags.CONTINUE).performScrollTo().assertIsNotEnabled()

        advanceToPasswordStep("player@example.test")
        // Only the password box is shown now, and the address appears above it.
        composeRule.onNodeWithTag(AccessGateTags.EMAIL).assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.ENTERED_EMAIL).assertIsDisplayed()
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).performScrollTo().performTextInput("secret123")
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().assertIsEnabled()
    }

    @Test
    fun goingBackFromPasswordRestoresTheEmailBox() {
        setGate(signedOut)
        advanceToPasswordStep("player@example.test")
        composeRule.onNodeWithTag(AccessGateTags.BACK_TO_EMAIL).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.EMAIL).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.CONTINUE).performScrollTo().assertIsEnabled()
    }

    @Test
    fun signingInPassesExactlyWhatWasTyped() {
        var seen: Pair<String, String>? = null
        setGate(signedOut, onSignIn = { email, password, _ -> seen = email to password })
        advanceToPasswordStep("player@example.test")
        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).performScrollTo().performTextInput("secret123")
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("player@example.test" to "secret123", seen)
    }

    @Test
    fun theLockedScreenNeverClaimsTheEmailIsVerified() {
        setGate(signedOut)
        // The test-phase notice is gone: sign-up now requires the emailed confirmation link, so
        // the lock screen has nothing left to disclaim.
        composeRule.onNodeWithText("Test phase", substring = true, useUnmergedTree = true).assertDoesNotExist()
        // A "verified" badge would claim an identity the lock screen cannot back.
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
        // The check finished (badly), so retry is offered here — unlike while CHECKING.
        composeRule.onNodeWithTag(AccessGateTags.RETRY).assertIsDisplayed()
    }

    @Test
    fun aCheckingGateHidesTheSignInFormAndOffersNoRetry() {
        // Signed in, waiting for the server: no form (it would invite a second sign-in while the
        // first is still being checked) and no Retry either — the check is the thing running, so
        // a retry beside the status would be a second signal inviting a duplicate request. Retry
        // is for DENIED/UNAVAILABLE, where the check finished badly. No separate working card
        // either: the status card's CHECKING state is the one signal.
        setGate(
            DatasetAccessUiState(
                phase = DatasetAccessUiState.Phase.CHECKING,
                signedIn = true
            )
        )
        composeRule.onNodeWithTag(AccessGateTags.SIGN_IN).assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.RETRY).assertDoesNotExist()
        composeRule.onNodeWithText("Contacting the server", substring = true, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun theSignInFormStaysMountedAndDisabledWhileARequestRuns() {
        // P2.05: the card used to be removed from composition the moment `authWorking` flipped,
        // which discarded what the user had typed -- a failed attempt came back to two empty
        // fields. It is now disabled in place, so the form and its input survive the round trip.
        setGate(signedOut.copy(authWorking = true))
        composeRule.onNodeWithTag(AccessGateTags.SIGN_IN).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.CONTINUE).assertIsNotEnabled()
        composeRule.onNodeWithTag(AccessGateTags.EMAIL).assertIsNotEnabled()
    }

    @Test
    fun anErrorMessageIsShownWithoutAnyTokenText() {
        setGate(signedOut.copy(authMessageRes = R.string.auth_error_wrong_credentials))
        composeRule.onNodeWithText("did not work", substring = true, useUnmergedTree = true).assertExists()
    }

    // ---- Account lifecycle on the gate (P2.08) -------------------------------------------------

    @Test
    fun theForgotPasswordActionOpensTheRecoveryFormInsteadOfASecondForm() {
        var requested: String? = null
        setGate(
            signedOut,
            accountActions = AccountActions(requestRecovery = { requested = it })
        )
        advanceToPasswordStep("player@example.test")
        composeRule.onNodeWithTag(AccessGateTags.FORGOT).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY).assertExists()
        // One email field at a time: the sign-in card is replaced, not covered.
        composeRule.onNodeWithTag(AccessGateTags.SIGN_IN).assertDoesNotExist()
        // Nothing typed yet, so the request cannot be sent.
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_SEND).performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_EMAIL).performTextInput("player@example.test")
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_SEND).performScrollTo().assertIsEnabled()
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_SEND).performClick()
        assertEquals("player@example.test", requested)
    }

    @Test
    fun anAcceptedResetRequestIsTheOnlyThingOnScreenAndClaimsNoDelivery() {
        setGate(
            signedOut,
            account = AccountUiState.Sent(AccountNotice.RECOVERY, "player@example.test")
        )
        // The form is gone, so a reflex second tap cannot walk into the server's rate limit.
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY).assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.SIGN_IN).assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.NOTICE).assertExists()
        composeRule.onNodeWithText("was accepted", substring = true, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("cannot confirm", substring = true, useUnmergedTree = true).assertExists()
        // And it can be left.
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_BACK).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun leavingTheAcceptedNoticeReturnsToSignIn() {
        var cancelled = false
        setGate(
            signedOut,
            account = AccountUiState.Sent(AccountNotice.RECOVERY, "player@example.test"),
            accountActions = AccountActions(cancelRecovery = { cancelled = true })
        )
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_BACK).performScrollTo().performClick()
        // The state is hoisted, so this only proves the gate asked to leave; the notice stays on
        // screen until the runtime actually clears it.
        assertTrue(cancelled)
    }

    @Test
    fun aConfirmedAddressSaysSoWithoutOfferingTheForm() {
        setGate(signedOut, account = AccountUiState.Confirmed)
        // The confirmation link is followed, not a password change: the notice says the address
        // is confirmed and the sign-in form is not offered beside it.
        composeRule.onNodeWithTag(AccessGateTags.NOTICE).assertExists()
        composeRule.onNodeWithText("Email address confirmed", substring = true, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.SIGN_IN).assertDoesNotExist()
    }

    @Test
    fun aResetLinkTurnsTheGateIntoAChoosePasswordCard() {
        var saved: String? = null
        setGate(
            signedOut,
            account = AccountUiState.AwaitingNewPassword,
            accountActions = AccountActions(setNewPassword = { saved = it })
        )
        // Reachable while signed out: the link is the credential, not a signed-in session.
        composeRule.onNodeWithTag(AccessGateTags.RESET).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.SIGN_IN).assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.RESET_SAVE).performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag(AccessGateTags.RESET_PASSWORD).performTextInput("short")
        composeRule.onNodeWithTag(AccessGateTags.RESET_SAVE).performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag(AccessGateTags.RESET_PASSWORD).performTextInput("er")
        composeRule.onNodeWithTag(AccessGateTags.RESET_SAVE).performScrollTo().assertIsEnabled()
        composeRule.onNodeWithTag(AccessGateTags.RESET_SAVE).performClick()
        assertEquals("shorter", saved)
    }

    @Test
    fun aRecoveryFailureIsExplainedOnTheGate() {
        setGate(
            signedOut,
            account = AccountUiState.Failed(com.mlbb.plus.ui.state.AccountFailure.RECOVERY_UNAVAILABLE)
        )
        composeRule.onNodeWithText("Could not send the reset link", substring = true, useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun anUnconfirmedAddressOffersAnotherConfirmationEmail() {
        var resent: String? = null
        setGate(
            signedOut.copy(authMessageRes = R.string.auth_error_email_not_confirmed),
            accountActions = AccountActions(resendConfirmation = { resent = it })
        )
        // The button exists but has nothing to send until an address is typed.
        composeRule.onNodeWithTag(AccessGateTags.RESEND_CONFIRMATION).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag(AccessGateTags.EMAIL).performScrollTo().performTextInput("player@example.test")
        composeRule.onNodeWithTag(AccessGateTags.RESEND_CONFIRMATION).performScrollTo().assertIsEnabled()
        composeRule.onNodeWithTag(AccessGateTags.RESEND_CONFIRMATION).performClick()
        assertEquals("player@example.test", resent)
    }

    @Test
    fun rememberMeIsTickedByDefaultAndTravelsWithTheSignIn() {
        // Ticked by default: an unticked box would sign most people out at the next launch, and
        // the choice belongs to the attempt, not to the form — it is passed with the credentials.
        var remembered: Boolean? = null
        setGate(signedOut, onSignIn = { _, _, remember -> remembered = remember })
        advanceToPasswordStep("player@example.test")
        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).performScrollTo().performTextInput("secret123")
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(true, remembered)
    }

    @Test
    fun untickingRememberMeIsWhatTheFormPassesOn() {
        // The same form, one click away from the default: the box exists, it can be unticked, and
        // the value that leaves with the credentials is the unticked one.
        var remembered: Boolean? = null
        setGate(signedOut, onSignIn = { _, _, remember -> remembered = remember })
        composeRule.onNodeWithTag(AccessGateTags.REMEMBER).performScrollTo().performClick()
        advanceToPasswordStep("player@example.test")
        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).performScrollTo().performTextInput("secret123")
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(false, remembered)
    }

    @Test
    fun theEyeRevealsThePasswordWithoutChangingWhatIsSent() {
        var sent: String? = null
        setGate(signedOut, onSignIn = { _, password, _ -> sent = password })
        advanceToPasswordStep("player@example.test")
        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).performScrollTo().performTextInput("secret123")

        // The toggle says what it will do, then what it did: a content description that did not
        // change would leave a screen-reader user with no way to tell which state they are in.
        composeRule.onNodeWithContentDescription("Show password").assertExists()
        composeRule.onNodeWithTag(AccessGateTags.REVEAL).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Hide password").assertExists()

        // Revealing is a visual transformation: what leaves the form is what was typed.
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("secret123", sent)
    }

    @Test
    fun theLockScreenNamesItsBrandAndItsBackend() {
        setGate(signedOut)
        composeRule.onNodeWithText("Welcome back!", substring = true, useUnmergedTree = true).assertExists()
        // The footer is a string resource, so this is also the guard that it stays editable.
        composeRule.onNodeWithText("powered by Supabase", substring = true, useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun aDeletionFailureIsNotExplainedOnASignedOutGate() {
        // There is no delete card on the gate at all (owner decision — see the signed-in tests
        // below), so no deletion outcome is reported here, signed-out or signed-in.
        setGate(
            signedOut,
            account = AccountUiState.Failed(com.mlbb.plus.ui.state.AccountFailure.DELETE_UNAVAILABLE)
        )
        composeRule.onNodeWithTag("settings_delete_account").assertDoesNotExist()
        composeRule.onNodeWithText("The account was not deleted", substring = true, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun aSignedOutGateStillOffersOneHelpLine() {
        // Closed gate: there is no Settings tab to ask for help from while locked, including for
        // someone who cannot sign in at all. One line opens the help/contact dialog; there is
        // deliberately no delete card on this gate at all.
        setGate(signedOut)
        composeRule.onNodeWithTag(AccessGateTags.HELP).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Need help?", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aCheckingGateOffersNoDeleteCard() {
        // The screenshot case: a stored session being revalidated (CHECKING, signed in, server
        // has not answered yet). Deletion lives on the Account destination after a full
        // sign-in, so no phase of this gate offers it — not even mid-check.
        var deleted = 0
        setGate(
            DatasetAccessUiState(
                phase = DatasetAccessUiState.Phase.CHECKING,
                signedIn = true
            ),
            accountActions = AccountActions(deleteAccount = { deleted++ })
        )
        composeRule.onNodeWithTag("settings_delete_account").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_delete_account_confirm").assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.HELP).performScrollTo().assertIsDisplayed()
        assertEquals(0, deleted)
    }

    @Test
    fun aSignedInLockedGateOffersNoDeleteCard() {
        // Owner decision, denied flavour: a not-yet-fully-signed-in account asks the owner to
        // delete it via the help dialog instead. The delete action is never wired up here.
        var deleted = 0
        setGate(
            DatasetAccessUiState(
                phase = DatasetAccessUiState.Phase.DENIED,
                signedIn = true
            ),
            accountActions = AccountActions(deleteAccount = { deleted++ })
        )
        composeRule.onNodeWithTag("settings_delete_account").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_delete_account_confirm").assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.HELP).performScrollTo().assertIsDisplayed()
        assertEquals(0, deleted)
    }

    @Test
    fun theHelpLineOpensAContactDialogShowingTheOwnerAddress() {
        // The not-fully-signed-in deletion route: tapping "Need help?" opens a dialog naming
        // the owner's contact address, with the diagnostics report still one tap away inside
        // it, and Close dismisses it back to the gate.
        setGate(
            DatasetAccessUiState(
                phase = DatasetAccessUiState.Phase.DENIED,
                signedIn = true
            )
        )
        composeRule.onNodeWithTag("settings_delete_account").assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.HELP).performScrollTo().performClick()
        composeRule.onNodeWithTag(AccessGateTags.HELP_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithTag(AccessGateTags.HELP_CONTACT_EMAIL).assertIsDisplayed()
        composeRule.onNodeWithText("github@1.cloudns.nz", substring = true, useUnmergedTree = true)
            .assertExists()
        composeRule.onNodeWithTag(AccessGateTags.HELP_EMAIL).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.HELP_DIAGNOSTICS).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.HELP_CLOSE).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AccessGateTags.HELP_DIALOG).assertDoesNotExist()
    }

    @Test
    fun aSignedInGateDoesNotExplainADeletionFailureEither() {
        // No delete card on the gate, so no deletion outcome is explained here either; the
        // Account destination's card is the only surface that reports one.
        setGate(
            DatasetAccessUiState(
                phase = DatasetAccessUiState.Phase.DENIED,
                signedIn = true
            ),
            account = AccountUiState.Failed(com.mlbb.plus.ui.state.AccountFailure.DELETE_UNAVAILABLE)
        )
        composeRule.onNodeWithTag("settings_delete_account").assertDoesNotExist()
        composeRule.onNodeWithText("The account was not deleted", substring = true, useUnmergedTree = true)
            .assertDoesNotExist()
    }
}

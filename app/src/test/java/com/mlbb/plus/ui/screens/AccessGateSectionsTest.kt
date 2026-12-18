package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.R
import com.mlbb.plus.ui.state.AccountActions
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
 * The account/status sections of the locked screen ([StatusCard], [RecoveryCard],
 * [ResetPasswordCard], [NoticeCard], [NeedHelpLine] and [PoweredByFooter]), which
 * `AccessGateTest` only exercises through the whole gate.
 *
 * The rules pinned here are the ones a player feels: a phase wears one tag so a test can say
 * exactly what it saw, Retry exists only where a finished check failed (never while the check is
 * still running, never after an approval), Send/Save stay disabled until the input is actually
 * submittable, and the help dialog is the locked device's one route to the owner.
 *
 * Every harness scrolls: the default Robolectric window is shorter than some of these cards, and
 * a control the test cannot reach is not a control the test can vouch for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccessGateSectionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun phase(
        phase: DatasetAccessUiState.Phase,
        signedIn: Boolean
    ) = DatasetAccessUiState(phase = phase, signedIn = signedIn)

    // ── StatusCard ─────────────────────────────────────────────────────────────

    @Test
    fun everyPhaseWearsItsOwnStatusTag() {
        var access by mutableStateOf(phase(DatasetAccessUiState.Phase.SIGNED_OUT, signedIn = false))
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    StatusCard(access = access, onRetryAccess = {}, onSignOut = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AccessGateTags.STATUS).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.CHECKING).assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.DENIED).assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.UNAVAILABLE).assertDoesNotExist()

        val wearing: (DatasetAccessUiState.Phase) -> Unit = { next ->
            composeRule.runOnUiThread {
                access = phase(next, signedIn = true)
            }
            composeRule.waitForIdle()
        }

        // APPROVED shares the plain status tag: only the three outcomes a test must tell apart
        // get their own, so a wrong phase cannot pass under the right tag's name.
        wearing(DatasetAccessUiState.Phase.APPROVED)
        composeRule.onNodeWithTag(AccessGateTags.STATUS).assertExists()

        wearing(DatasetAccessUiState.Phase.CHECKING)
        composeRule.onNodeWithTag(AccessGateTags.CHECKING).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.STATUS).assertDoesNotExist()

        wearing(DatasetAccessUiState.Phase.DENIED)
        composeRule.onNodeWithTag(AccessGateTags.DENIED).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.STATUS).assertDoesNotExist()

        wearing(DatasetAccessUiState.Phase.UNAVAILABLE)
        composeRule.onNodeWithTag(AccessGateTags.UNAVAILABLE).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.STATUS).assertDoesNotExist()
    }

    @Test
    fun retryAppearsOnlyWhereAFinishedCheckFailed() {
        var access by mutableStateOf(phase(DatasetAccessUiState.Phase.DENIED, signedIn = true))
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    StatusCard(access = access, onRetryAccess = {}, onSignOut = {})
                }
            }
        }
        composeRule.waitForIdle()

        // DENIED while signed in: the one rule that offers a retry.
        composeRule.onNodeWithTag(AccessGateTags.RETRY).assertExists()

        val wearing: (DatasetAccessUiState.Phase, Boolean) -> Unit = { next, signedIn ->
            composeRule.runOnUiThread {
                access = phase(next, signedIn = signedIn)
            }
            composeRule.waitForIdle()
        }

        // A check in flight must not offer a second signal beside the status.
        wearing(DatasetAccessUiState.Phase.CHECKING, true)
        composeRule.onNodeWithTag(AccessGateTags.RETRY).assertDoesNotExist()

        // Nothing to retry after an approval; nothing to retry without an account.
        wearing(DatasetAccessUiState.Phase.APPROVED, true)
        composeRule.onNodeWithTag(AccessGateTags.RETRY).assertDoesNotExist()

        wearing(DatasetAccessUiState.Phase.DENIED, false)
        composeRule.onNodeWithTag(AccessGateTags.RETRY).assertDoesNotExist()

        // An unavailable answer is a finished, bad check: retry belongs there too.
        wearing(DatasetAccessUiState.Phase.UNAVAILABLE, true)
        composeRule.onNodeWithTag(AccessGateTags.RETRY).assertExists()
    }

    @Test
    fun signOutIsOfferedExactlyWhileSomebodyIsSignedIn() {
        var access by mutableStateOf(phase(DatasetAccessUiState.Phase.DENIED, signedIn = true))
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    StatusCard(access = access, onRetryAccess = {}, onSignOut = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AccessGateTags.SIGN_OUT).assertExists()

        composeRule.runOnUiThread {
            access = phase(DatasetAccessUiState.Phase.SIGNED_OUT, signedIn = false)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AccessGateTags.SIGN_OUT).assertDoesNotExist()
    }

    @Test
    fun retryAndSignOutCallBacksFireWhatTheCardWasGiven() {
        var retried = 0
        var signedOut = 0
        val denied = phase(DatasetAccessUiState.Phase.DENIED, signedIn = true)
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    StatusCard(
                        access = denied,
                        onRetryAccess = { retried++ },
                        onSignOut = { signedOut++ }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Direct semantics actions: the row sits below the fold of the default Robolectric
        // window, and AppButton's fillMaxWidth squeezes the TextButton beside it — the action
        // fires regardless of where (or how small) the node landed.
        composeRule.onNodeWithTag(AccessGateTags.RETRY)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag(AccessGateTags.SIGN_OUT)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(1, retried)
        assertEquals(1, signedOut)
    }

    // ── RecoveryCard ───────────────────────────────────────────────────────────

    @Test
    fun recoverySendStaysDisabledUntilTheAddressIsActuallyValid() {
        var sent: String? = null
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    RecoveryCard(
                        working = false,
                        actions = AccountActions(requestRecovery = { sent = it }),
                        onBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Blank: the form refuses locally rather than spending a round trip the server can only reject.
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_SEND).performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_EMAIL).performScrollTo()
            .performTextInput("not-an-address")
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_SEND).performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_EMAIL).performScrollTo().performTextClearance()
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_EMAIL).performScrollTo()
            .performTextInput("player@example.test")
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_SEND).performScrollTo().assertIsEnabled()

        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_SEND).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("the request must carry exactly what was typed", "player@example.test", sent)
    }

    @Test
    fun recoveryLocksItsOwnFieldsWhileARequestRuns() {
        var backCalled = false
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    RecoveryCard(
                        working = true,
                        actions = AccountActions(requestRecovery = { error("must not fire while working") }),
                        onBack = { backCalled = true }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // The control stays mounted (the player keeps their place) but disabled.
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_EMAIL).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_SEND).performScrollTo().assertIsNotEnabled()

        // Back is the way out of a running request, so it never locks with the fields.
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_BACK).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(backCalled)
    }

    // ── ResetPasswordCard ──────────────────────────────────────────────────────

    @Test
    fun resetSaveGatesOnThePasswordLengthTheAuthApiEnforces() {
        var saved: String? = null
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    ResetPasswordCard(
                        actions = AccountActions(setNewPassword = { saved = it })
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AccessGateTags.RESET_SAVE).performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag(AccessGateTags.RESET_PASSWORD).performScrollTo().performTextInput("abcde")
        composeRule.onNodeWithTag(AccessGateTags.RESET_SAVE).performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag(AccessGateTags.RESET_PASSWORD).performScrollTo().performTextClearance()
        composeRule.onNodeWithTag(AccessGateTags.RESET_PASSWORD).performScrollTo()
            .performTextInput("secret12")
        composeRule.onNodeWithTag(AccessGateTags.RESET_SAVE).performScrollTo().assertIsEnabled()

        composeRule.onNodeWithTag(AccessGateTags.RESET_SAVE).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("secret12", saved)
    }

    // ── NoticeCard ─────────────────────────────────────────────────────────────

    @Test
    fun aNoticeShowsItsCopyAndItsActionOnlyWhenItHasOne() {
        var acted = 0
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    NoticeCard(
                        title = "Recovery requested",
                        text = "The server accepted the request.",
                        actionLabel = "Back to sign in",
                        onAction = { acted++ }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AccessGateTags.NOTICE).assertExists()
        composeRule.onNodeWithText("Recovery requested").assertIsDisplayed()
        composeRule.onNodeWithText("The server accepted the request.").assertIsDisplayed()

        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_BACK).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, acted)
    }

    @Test
    fun aNoticeWithoutAnActionRendersNoButtonAtAll() {
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    NoticeCard(title = null, text = "Password saved.")
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AccessGateTags.NOTICE).assertExists()
        composeRule.onNodeWithText("Password saved.").assertIsDisplayed()
        // No label, no callback: the component must not invent a dead control.
        composeRule.onNodeWithTag(AccessGateTags.RECOVERY_BACK).assertDoesNotExist()
    }

    // ── NeedHelpLine ───────────────────────────────────────────────────────────

    @Test
    fun theHelpLineOpensTheContactDialogWithTheOwnersAddressAndClosesAgain() {
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    NeedHelpLine(accessLabel = "Approved")
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AccessGateTags.HELP_DIALOG).assertDoesNotExist()

        composeRule.onNodeWithTag(AccessGateTags.HELP).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AccessGateTags.HELP_DIALOG).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.HELP_CONTACT_EMAIL)
            .assertExists()
            .assertIsDisplayed()
        val owner = ApplicationProvider.getApplicationContext<android.content.Context>()
            .getString(R.string.access_help_contact_email)
        composeRule.onNodeWithText(owner).assertExists()

        composeRule.onNodeWithTag(AccessGateTags.HELP_CLOSE).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AccessGateTags.HELP_DIALOG).assertDoesNotExist()
    }

    // ── PoweredByFooter ────────────────────────────────────────────────────────

    @Test
    fun theFooterNamesTheBackendInTheStringsNotInTheCode() {
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    PoweredByFooter()
                }
            }
        }
        composeRule.waitForIdle()

        val label = ApplicationProvider.getApplicationContext<android.content.Context>()
            .getString(R.string.access_powered_by)
        composeRule.onNodeWithText(label).assertIsDisplayed()
        // The line lives in one string resource, so swapping the wording is a one-line change.
        assertTrue(label.contains("Supabase"))
    }
}

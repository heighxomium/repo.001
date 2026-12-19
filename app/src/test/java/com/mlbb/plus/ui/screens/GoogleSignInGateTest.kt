package com.mlbb.plus.ui.screens

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.R
import com.mlbb.plus.ui.state.DatasetAccessUiState
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Google sign-in on the locked screen (owner decision, 2026-12-16: it is offered *beside* the
 * email and password form, never instead of it).
 *
 * What is proved here is the gate's half of the contract: the button exists exactly where the
 * password form exists, it starts the platform flow with the user's "Remember me" answer, it
 * cannot start a second request while one is running, and it never says anything about the
 * identity behind the account -- the token is verified by Google and Supabase, not by this screen.
 *
 * The token exchange itself is tested without a device in `GoogleSignInTest` (model layer), and
 * the chooser belongs to the platform: it is Activity code that a JVM test cannot drive.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoogleSignInGateTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setGate(
        access: DatasetAccessUiState,
        onSignInWithGoogle: (Boolean) -> Unit = {}
    ) {
        composeRule.setContent {
            MLBBPlusTheme {
                AccessGate(
                    access = access,
                    onSignIn = { _, _, _ -> },
                    onSignUp = { _, _, _ -> },
                    onSignOut = {},
                    onRetryAccess = {},
                    onSignInWithGoogle = onSignInWithGoogle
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
    fun googleIsOfferedBesideThePasswordFormRatherThanInsteadOfIt() {
        setGate(signedOut)
        // Step 1 shows the email box and Continue beside the Google button.
        composeRule.onNodeWithTag(AccessGateTags.EMAIL).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.CONTINUE).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(AccessGateTags.GOOGLE_SIGN_IN).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).assertDoesNotExist()

        // Entering an email and continuing reveals the password step on the same card.
        composeRule.onNodeWithTag(AccessGateTags.EMAIL).performScrollTo().performTextInput("player@example.test")
        composeRule.onNodeWithTag(AccessGateTags.CONTINUE).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AccessGateTags.ENTERED_EMAIL).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.BACK_TO_EMAIL).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.PASSWORD).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.SUBMIT).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(AccessGateTags.SIGN_UP).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.FORGOT).assertExists()
    }

    @Test
    fun theGoogleButtonNeedsNothingTyped() {
        var asked = 0
        setGate(signedOut, onSignInWithGoogle = { asked += 1 })
        // No email, no password: the credential comes from the device's own Google account, so an
        // empty form is not a reason to refuse it.
        composeRule.onNodeWithTag(AccessGateTags.GOOGLE_SIGN_IN).performScrollTo().assertIsEnabled()
        composeRule.onNodeWithTag(AccessGateTags.GOOGLE_SIGN_IN).performClick()
        composeRule.waitForIdle()
        assertEquals(1, asked)
    }

    @Test
    fun theGoogleButtonReportsTheRememberMeChoice() {
        var remembered: Boolean? = null
        setGate(signedOut, onSignInWithGoogle = { remembered = it })
        // Ticked by default, for the same reason the password form is: the datasets need a session.
        composeRule.onNodeWithTag(AccessGateTags.GOOGLE_SIGN_IN).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(true, remembered)
    }

    @Test
    fun googleCannotStartWhileARequestIsRunning() {
        setGate(signedOut.copy(authWorking = true))
        // One request at a time, like every other action on the card: a second sign-in started
        // underneath a running one would race it for the single session slot.
        composeRule.onNodeWithTag(AccessGateTags.GOOGLE_SIGN_IN).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun theGoogleCopyNamesTheProviderAndClaimsNothingElse() {
        setGate(signedOut)
        // The shipping copy, read from the resource rather than restated here, so a reworded
        // string cannot quietly drift past this test.
        val label = ApplicationProvider.getApplicationContext<Context>()
            .getString(R.string.access_continue_with_google)
        composeRule.onNodeWithText(label, useUnmergedTree = true).assertExists()
        // It names the provider it signs in with...
        assertTrue("the button must say which provider it uses", label.contains("Google"))
        // ...and claims nothing about the account: verification is Google's and the server's
        // answer, and the locked screen never implies one it cannot back.
        assertFalse(
            "the button must not claim the account is verified",
            label.contains("verified", ignoreCase = true)
        )
        // The fallback copy says what to do instead, and also claims nothing.
        val failure = ApplicationProvider.getApplicationContext<Context>()
            .getString(R.string.auth_error_google_sign_in_unavailable)
        assertFalse(failure.contains("verified", ignoreCase = true))
    }
}

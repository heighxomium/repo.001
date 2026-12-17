package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.access.AccountActions
import com.mlbb.plus.ui.model.access.AccountFailure
import com.mlbb.plus.ui.model.access.AccountUiState
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Account destination (Phase 3, P2.08): identity, sign-out, and the two-step delete.
 *
 * The point of the delete tests is the confirm step and the failure copy: deleting an
 * account removes the server row, the approval and every downloaded dataset file, so a
 * single tap must never be enough, and a request that failed must never read like one
 * that succeeded. The identity tests pin the Phase 3 fix: sign-out sits under the phase
 * for every signed-in account, approved included.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccountScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun approvedAccess() = DatasetAccessUiState(
        phase = DatasetAccessUiState.Phase.APPROVED,
        signedIn = true
    )

    private fun setScreen(
        access: DatasetAccessUiState? = approvedAccess(),
        account: AccountUiState = AccountUiState.Idle,
        actions: AccountActions = AccountActions(),
        onSignOut: () -> Unit = {}
    ) {
        composeRule.setContent {
            MLBBPlusTheme {
                AccountScreen(
                    access = access,
                    account = account,
                    accountActions = actions,
                    onSignOut = onSignOut,
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun anApprovedAccountSeesItsPhaseAndCanSignOut() {
        var signedOut = 0
        setScreen(onSignOut = { signedOut++ })

        composeRule.onNodeWithTag("settings_account_identity").assertIsDisplayed()
        composeRule.onNodeWithText("Signed in").assertExists()
        composeRule.onNodeWithText("Approved").assertExists()
        // The Phase 3 gap fix: an approved account can sign out from here.
        composeRule.onNodeWithTag("settings_sign_out_button").performClick()
        assertEquals(1, signedOut)
        // And deletion is still offered below the identity block.
        composeRule.onNodeWithTag("settings_delete_account").assertExists()
    }

    @Test
    fun aDeniedAccountSeesTheLockNoticeWithoutDelete() {
        setScreen(
            access = DatasetAccessUiState(
                phase = DatasetAccessUiState.Phase.DENIED,
                signedIn = true
            )
        )

        composeRule.onNodeWithTag("settings_account_identity").assertIsDisplayed()
        composeRule.onNodeWithText("Access denied").assertExists()
        composeRule.onNodeWithText("not approved", substring = true).assertExists()
        composeRule.onNodeWithTag("settings_sign_out_button").assertExists()
        // Deletion needs a full sign-in (owner decision): a not-yet-approved account gets no
        // delete card here either — its route is the owner contact on the locked gate's help
        // dialog. This destination is normally unreachable in this state at all.
        composeRule.onNodeWithTag("settings_delete_account").assertDoesNotExist()
    }

    @Test
    fun signedOutFailsClosedToTheLockedCard() {
        setScreen(
            access = DatasetAccessUiState(
                phase = DatasetAccessUiState.Phase.SIGNED_OUT,
                signedIn = false
            )
        )

        composeRule.onNodeWithTag("settings_access_locked").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_account_identity").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_delete_account").assertDoesNotExist()
    }

    @Test
    fun aMissingAccessStateFailsClosed() {
        setScreen(access = null)

        composeRule.onNodeWithTag("settings_access_locked").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_delete_account").assertDoesNotExist()
    }

    @Test
    fun deletionIsTwoDeliberateSteps() {
        var deleted = 0
        setScreen(actions = AccountActions(deleteAccount = { deleted++ }))
        // Nothing destructive is offered until the card is asked for it.
        composeRule.onNodeWithTag("settings_delete_account_confirm").assertDoesNotExist()

        // One tap only opens the confirmation; it deletes nothing.
        composeRule.onNodeWithTag("settings_delete_account").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(0, deleted)
        composeRule.onNodeWithTag("settings_delete_account_confirm").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Delete permanently", useUnmergedTree = true).assertExists()

        composeRule.onNodeWithTag("settings_delete_account_confirm").performClick()
        assertEquals(1, deleted)
    }

    @Test
    fun keepingTheAccountClosesTheConfirmationWithoutDeleting() {
        var deleted = 0
        setScreen(actions = AccountActions(deleteAccount = { deleted++ }))
        composeRule.onNodeWithTag("settings_delete_account").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_delete_account_cancel").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_delete_account_confirm").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_delete_account").assertExists()
        assertEquals(0, deleted)
    }

    @Test
    fun aRunningDeletionOffersNoSecondTap() {
        setScreen(account = AccountUiState.Deleting)
        composeRule.onNodeWithTag("settings_delete_account").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Deleting this account", substring = true, useUnmergedTree = true)
            .assertExists()
        composeRule.onNodeWithTag("settings_delete_account_confirm").assertDoesNotExist()
    }

    @Test
    fun aFailedDeletionSaysNothingWasRemoved() {
        setScreen(account = AccountUiState.Failed(AccountFailure.DELETE_UNAVAILABLE))
        composeRule.onNodeWithText("Nothing was removed", substring = true, useUnmergedTree = true)
            .assertExists()
        // The action is still there to retry.
        composeRule.onNodeWithTag("settings_delete_account").performScrollTo().assertIsEnabled()
    }

    @Test
    fun anExpiredSessionIsNotReportedAsADeletion() {
        setScreen(account = AccountUiState.Failed(AccountFailure.DELETE_UNAUTHORIZED))
        composeRule.onNodeWithText("not deleted", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aFinishedDeletionIsStatedPlainly() {
        setScreen(account = AccountUiState.Deleted)
        composeRule.onNodeWithText("Account deleted", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aLocalCleanupFailureAfterDeletionIsReportedTruthfully() {
        setScreen(account = AccountUiState.DeletedLocalCleanupFailed)
        composeRule.onNodeWithTag("settings_delete_account_cleanup_warning").assertExists()
        composeRule.onNodeWithText("could not be removed", substring = true, useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun aRecoveryFailureIsNotShownOnTheAccountScreen() {
        // Recovery is explained on the sign-in gate; this screen must not guess at it.
        setScreen(account = AccountUiState.Failed(AccountFailure.RECOVERY_UNAVAILABLE))
        composeRule.onNodeWithText("Could not send the reset link", substring = true, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun theSupportActionShipsNoAccountDetail() {
        // The report is built from the app version and the access label only. It must not contain
        // an address, a token or a dataset name, so the card's body promises exactly that.
        // (The card itself now lives on Setup & diagnostics, not the Account destination.)
        composeRule.setContent {
            MLBBPlusTheme {
                SupportCard(versionName = "1.2.3", accessLabel = "Approved")
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_support_action").assertIsDisplayed()
        composeRule.onNodeWithText("never your password, tokens or email", substring = true, useUnmergedTree = true)
            .assertExists()
    }
}

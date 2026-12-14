package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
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
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Settings account card (P2.08).
 *
 * The point of these tests is the confirm step and the failure copy. Deleting an account removes
 * the server row, the approval and every downloaded dataset file, so a single tap must never be
 * enough, and a request that failed must never read like one that succeeded.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccountSectionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setCard(
        account: AccountUiState = AccountUiState.Idle,
        actions: AccountActions = AccountActions()
    ) {
        composeRule.setContent {
            MLBBPlusTheme {
                // The card lives inside Settings' scrolling column; the test supplies one so
                // `performScrollTo` behaves the way it does there.
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    AccountSection(
                        account = account,
                        actions = actions,
                        versionName = "1.2.3",
                        accessLabel = "Approved"
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun deletionIsTwoDeliberateSteps() {
        var deleted = 0
        setCard(actions = AccountActions(deleteAccount = { deleted++ }))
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
        setCard(actions = AccountActions(deleteAccount = { deleted++ }))
        composeRule.onNodeWithTag("settings_delete_account").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_delete_account_cancel").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_delete_account_confirm").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_delete_account").assertExists()
        assertEquals(0, deleted)
    }

    @Test
    fun aRunningDeletionOffersNoSecondTap() {
        setCard(account = AccountUiState.Deleting)
        composeRule.onNodeWithTag("settings_delete_account").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Deleting this account", substring = true, useUnmergedTree = true)
            .assertExists()
        composeRule.onNodeWithTag("settings_delete_account_confirm").assertDoesNotExist()
    }

    @Test
    fun aFailedDeletionSaysNothingWasRemoved() {
        setCard(account = AccountUiState.Failed(AccountFailure.DELETE_UNAVAILABLE))
        composeRule.onNodeWithText("Nothing was removed", substring = true, useUnmergedTree = true)
            .assertExists()
        // The action is still there to retry.
        composeRule.onNodeWithTag("settings_delete_account").performScrollTo().assertIsEnabled()
    }

    @Test
    fun anExpiredSessionIsNotReportedAsADeletion() {
        setCard(account = AccountUiState.Failed(AccountFailure.DELETE_UNAUTHORIZED))
        composeRule.onNodeWithText("not deleted", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aFinishedDeletionIsStatedPlainly() {
        setCard(account = AccountUiState.Deleted)
        composeRule.onNodeWithText("Account deleted", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aRecoveryFailureIsNotShownOnTheSettingsCard() {
        // Recovery is explained on the sign-in gate; Settings must not guess at it.
        setCard(account = AccountUiState.Failed(AccountFailure.RECOVERY_UNAVAILABLE))
        composeRule.onNodeWithText("Could not send the reset link", substring = true, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun theSupportActionShipsNoAccountDetail() {
        // The report is built from the app version and the access label only. It must not contain
        // an address, a token or a dataset name, so the card's body promises exactly that.
        setCard()
        composeRule.onNodeWithTag("settings_support_action").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("never your password, tokens or email", substring = true, useUnmergedTree = true)
            .assertExists()
    }
}

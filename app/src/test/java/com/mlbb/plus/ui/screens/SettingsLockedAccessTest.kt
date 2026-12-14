package com.mlbb.plus.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * P2.02: Settings is reachable while locked, and it says only what it may say.
 *
 * The shell has always offered the Settings tab while signed out, denied or unavailable, but the
 * root replaced the whole destination graph with the gate, so the tab led nowhere. Now the graph
 * stays composed and Settings renders a reduced view -- and the dataset-facing cards are gated on
 * an *explicit* approval rather than on "not locked", which is what makes a null access state fail
 * closed instead of exposing the updater and the per-file versions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsLockedAccessTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var accessState by mutableStateOf<DatasetAccessUiState?>(
        DatasetAccessUiState(phase = DatasetAccessUiState.Phase.SIGNED_OUT, signedIn = false)
    )

    private fun setSettings() {
        composeRule.setContent {
            MLBBPlusTheme {
                SettingsScreen(
                    dataSnapshot = GameDataSnapshot(),
                    overlayGranted = false,
                    onOverlayGrantedChange = {},
                    access = accessState
                )
            }
        }
    }

    private fun show(access: DatasetAccessUiState?) {
        composeRule.runOnIdle { accessState = access }
        composeRule.waitForIdle()
    }

    @Test
    fun everyLockedPhaseHidesTheDatasetCardsAndKeepsSupport() {
        setSettings()
        listOf(
            DatasetAccessUiState(phase = DatasetAccessUiState.Phase.SIGNED_OUT, signedIn = false),
            DatasetAccessUiState(phase = DatasetAccessUiState.Phase.CHECKING, signedIn = true),
            DatasetAccessUiState(phase = DatasetAccessUiState.Phase.DENIED, signedIn = true),
            DatasetAccessUiState(phase = DatasetAccessUiState.Phase.UNAVAILABLE, signedIn = true)
        ).forEach { access ->
            show(access)
            composeRule.onNodeWithTag("settings_access_locked").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("settings_data_diagnostics_toggle").assertDoesNotExist()
            composeRule.onNodeWithTag("settings_dataset_update_toggle").assertDoesNotExist()
            // Support and troubleshooting stay available: that is the point of the tab.
            composeRule.onNodeWithTag("settings_floating_guide_card").assertExists()
            composeRule.onNodeWithTag("settings_security_card").assertExists()
            composeRule.onNodeWithTag("settings_knowledge_base_card").assertExists()
        }
    }

    @Test
    fun aMissingAccessStateFailsClosed() {
        setSettings()
        show(null)
        composeRule.onNodeWithTag("settings_access_locked").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_data_diagnostics_toggle").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_dataset_update_toggle").assertDoesNotExist()
    }

    @Test
    fun anApprovedSessionGetsTheDatasetCardsBack() {
        setSettings()
        show(DatasetAccessUiState(phase = DatasetAccessUiState.Phase.APPROVED, signedIn = true))
        composeRule.onNodeWithTag("settings_data_diagnostics_toggle").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_dataset_update_toggle").assertExists()
        composeRule.onNodeWithTag("settings_access_locked").assertDoesNotExist()
    }
}

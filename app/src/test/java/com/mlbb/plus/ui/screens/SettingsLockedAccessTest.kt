package com.mlbb.plus.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * P2.02 at the list level: Settings is reachable while locked, and it shows only what it
 * may. The Datasets row exists only for an *explicit* approval — a missing access state
 * fails closed — while every other row stays: the account row carries the phase, and
 * floating guide, security, setup & diagnostics and the knowledge base remain reachable,
 * because support and troubleshooting are the point of the tab.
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
                    overlayGranted = false,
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
    fun everyLockedPhaseHidesTheDatasetsRowAndKeepsTheRest() {
        setSettings()
        listOf(
            DatasetAccessUiState(phase = DatasetAccessUiState.Phase.SIGNED_OUT, signedIn = false),
            DatasetAccessUiState(phase = DatasetAccessUiState.Phase.CHECKING, signedIn = true),
            DatasetAccessUiState(phase = DatasetAccessUiState.Phase.DENIED, signedIn = true),
            DatasetAccessUiState(phase = DatasetAccessUiState.Phase.UNAVAILABLE, signedIn = true)
        ).forEach { access ->
            show(access)
            composeRule.onNodeWithTag("settings_row_datasets").assertDoesNotExist()
            // Support and troubleshooting stay available: that is the point of the tab.
            composeRule.onNodeWithTag("settings_row_account").assertExists()
            composeRule.onNodeWithTag("settings_row_floating_guide").assertExists()
            composeRule.onNodeWithTag("settings_row_security").assertExists()
            composeRule.onNodeWithTag("settings_row_setup").assertExists()
            composeRule.onNodeWithTag("settings_knowledge_base_card").assertExists()
        }
    }

    @Test
    fun aMissingAccessStateFailsClosed() {
        setSettings()
        show(null)
        composeRule.onNodeWithTag("settings_row_datasets").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_row_account").assertExists()
    }

    @Test
    fun anApprovedSessionGetsTheDatasetsRowBack() {
        setSettings()
        show(DatasetAccessUiState(phase = DatasetAccessUiState.Phase.APPROVED, signedIn = true))
        composeRule.onNodeWithTag("settings_row_datasets").performScrollTo().assertExists()
    }
}

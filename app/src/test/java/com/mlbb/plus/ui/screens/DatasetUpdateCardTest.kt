package com.mlbb.plus.ui.screens

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.mlbb.plus.ui.model.DatasetLogLine
import com.mlbb.plus.ui.model.DatasetUpdateState
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The GAME DATASETS card shows which dataset generation is installed and updates it. It used to
 * carry the provider credit as well; the credit is now consolidated in the Data status &
 * troubleshooting section further down the same screen (owner decision 2026-12-11,
 * support/docs/main/links.md §4), so this card names no provider in either state.
 *
 * The card is a *view* of [com.mlbb.plus.ui.model.DatasetUpdateRunner] since the download moved out
 * of the composition -- it used to be cancelled by navigating away from Settings. These tests feed
 * it a state directly, so what is pinned here is what the card draws for a run in flight, for one
 * that finished, and for one that failed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatasetUpdateCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val state = MutableStateFlow(DatasetUpdateState())

    private fun setCard(
        updateState: StateFlow<DatasetUpdateState> = state,
        onUpdate: (Context) -> Unit = {}
    ) {
        composeRule.setContent {
            MLBBPlusTheme {
                DatasetUpdateCard(updateStateFlow = updateState, onUpdate = onUpdate)
            }
        }
    }

    @Test
    fun theCollapsedHeaderNamesNoProvider() {
        setCard()

        composeRule.onNodeWithTag("settings_dataset_update_toggle").assertExists()
        composeRule.onNodeWithText("Rone", substring = true).assertDoesNotExist()
    }

    @Test
    fun expandingTheCardShowsTheUpdateControlsAndStillNamesNoProvider() {
        setCard()

        composeRule.onNodeWithTag("settings_dataset_update_toggle").performClick()

        composeRule.onNodeWithTag("settings_update_all_datasets_button").assertExists()
        composeRule.onNodeWithText("Rone", substring = true).assertDoesNotExist()
    }

    @Test
    fun aRunInFlightDrawsItsProgressAndItsButtonSaysSo() {
        // A run started on this screen, left for Home, and come back to: the same progress is
        // still there because the run, not the composition, owns it. The run's log lines are
        // drawn by the Advanced section now (see theLogSectionDrawsTheRunLines).
        state.value = DatasetUpdateState(
            running = true,
            message = "Downloading and validating all datasets…",
            lines = listOf(
                DatasetLogLine("00:01  start  requesting the active dataset manifest…"),
                DatasetLogLine("00:02  3/75  catalog/heroes.json  120 KB  0.4s")
            )
        )
        setCard()
        composeRule.onNodeWithTag("settings_dataset_update_toggle").performClick()

        composeRule.onNodeWithText("Updating datasets…").assertExists()
        composeRule.onNodeWithTag("settings_dataset_update_log", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("settings_update_all_datasets_button").assertIsNotEnabled()
    }

    @Test
    fun theLogSectionDrawsTheRunLinesAndOffersCopy() {
        // The log lives under Settings -> Advanced now; the section reads the same runner
        // state, so a run in flight draws its lines there with the copy action attached.
        state.value = DatasetUpdateState(
            running = true,
            lines = listOf(
                DatasetLogLine("00:01  start  requesting the active dataset manifest…"),
                DatasetLogLine("00:02  3/75  catalog/heroes.json  120 KB  0.4s")
            )
        )
        composeRule.setContent {
            MLBBPlusTheme {
                DatasetDownloadLogSection(updateStateFlow = state)
            }
        }

        composeRule.onNodeWithText("3/75", substring = true).assertExists()
        composeRule.onNodeWithTag("settings_dataset_copy_log").assertExists()
        composeRule.onNodeWithTag("settings_dataset_update_log").assertExists()
    }

    @Test
    fun aFinishedRunOffersToApplyTheGeneration() {
        state.value = DatasetUpdateState(succeeded = true, message = "All datasets updated.")
        setCard()
        composeRule.onNodeWithTag("settings_dataset_update_toggle").performClick()

        composeRule.onNodeWithTag("settings_apply_datasets_button").assertExists()
        composeRule.onNodeWithText("All datasets updated.", substring = true).assertExists()
    }

    @Test
    fun aFailedRunSaysWhyAndKeepsTheButtonUsable() {
        state.value = DatasetUpdateState(
            message = "Update failed; your installed datasets were kept. Dataset download failed."
        )
        setCard()
        composeRule.onNodeWithTag("settings_dataset_update_toggle").performClick()

        composeRule.onNodeWithText("kept", substring = true).assertExists()
        composeRule.onNodeWithTag("settings_apply_datasets_button").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_update_all_datasets_button").assertIsEnabled()
    }

    @Test
    fun theButtonAsksTheRunnerForARunRatherThanStartingOne() {
        // The tap must reach the runner (which owns the scope), not a coroutine of this screen.
        var asked = 0
        setCard(onUpdate = { asked += 1 })
        composeRule.onNodeWithTag("settings_dataset_update_toggle").performClick()
        // The button's own click action, not a tap at its coordinates: the expanded card is taller
        // than the Robolectric window once the real version rows load, and this test is about what
        // the handler does, not about whether a finger can reach it.
        composeRule.onNodeWithTag("settings_update_all_datasets_button")
            .performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(1, asked)
    }
}

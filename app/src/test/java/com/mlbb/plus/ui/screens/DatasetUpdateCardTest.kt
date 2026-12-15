package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mlbb.plus.ui.theme.MLBBPlusTheme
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
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatasetUpdateCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setCard() {
        composeRule.setContent {
            MLBBPlusTheme {
                DatasetUpdateCard()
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
}

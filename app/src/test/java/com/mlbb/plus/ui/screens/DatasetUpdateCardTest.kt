package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.assertDoesNotExist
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
 * The GAME DATASETS card is where the app shows which dataset generation is installed —
 * Rone-derived data — so the credit its hosted-API terms require belongs inside the card
 * (docs/main/links.md §4). The collapsed header names no data at all, so the credit is
 * part of the expanded content and appears with it.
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
    fun theCollapsedHeaderShowsNoCreditBecauseItShowsNoData() {
        setCard()

        composeRule.onNodeWithTag("settings_dataset_update_toggle").assertExists()
        composeRule.onNodeWithTag("dataset_card_attribution").assertDoesNotExist()
    }

    @Test
    fun expandingTheCardShowsThePrescribedProviderCredit() {
        setCard()

        composeRule.onNodeWithTag("settings_dataset_update_toggle").performClick()

        composeRule.onNodeWithTag("dataset_card_attribution").assertExists()
        // The three elements the terms prescribe: provider, domain, Moonton's copyright.
        composeRule.onNodeWithText(
            "Dataset contents: data from Rone Arena API (arena.rone.dev). Game data \u00a9 Moonton."
        ).assertExists()
    }
}

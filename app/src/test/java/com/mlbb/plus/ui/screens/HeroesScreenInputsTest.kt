package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HeroesScreenInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun screenRendersTheProvidedCatalogueAndPatchWithoutGlobalGameData() {
        val hero = Hero(id = 991, name = "Injected Hero")

        composeRule.setContent {
            MLBBPlusTheme {
                HeroesScreen(
                    heroes = listOf(hero),
                    patchVersion = "fixture-patch"
                )
            }
        }

        composeRule.onNodeWithTag("hero_card_991").assertExists()
        // The subtitle is a plural resource, so one hero reads as a singular (P3.06). Before the
        // migration this asserted the old glued-suffix text: "1 heroes".
        composeRule.onNodeWithText("Patch fixture-patch • 1 hero").assertExists()
    }

    /**
     * This screen is built from provider data in both layouts — the tier list, plus the measured
     * rates in List — so the pointer to the credit sits above the results, not at the end of a
     * scroll nobody may reach. The credit itself is consolidated in Settings → Data status &
     * troubleshooting (owner decision 2026-12-11, support/docs/main/links.md §4): the screen names no
     * provider, and tapping the link asks for that section.
     */
    @Test
    fun screenLinksToTheConsolidatedCreditInsteadOfPrintingOne() {
        var opened = 0
        composeRule.setContent {
            MLBBPlusTheme {
                HeroesScreen(
                    heroes = listOf(Hero(id = 991, name = "Injected Hero")),
                    patchVersion = "fixture-patch",
                    onOpenDataStatus = { opened += 1 }
                )
            }
        }

        composeRule.onNodeWithTag("heroes_api_source").assertExists()
        composeRule.onNodeWithText("API source").assertExists()
        composeRule.onNodeWithText("Rone", substring = true).assertDoesNotExist()

        composeRule.onNodeWithTag("heroes_api_source").performClick()
        assertEquals(1, opened)
    }
}

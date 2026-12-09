package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.theme.MLBBPlusTheme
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
        composeRule.onNodeWithText("Patch fixture-patch • 1 heroes").assertExists()
    }

    /**
     * Rone's hosted-API terms require a visible credit wherever its data is shown
     * (docs/main/links.md §4), and this screen is built from Rone data in both layouts:
     * the tier list, plus the measured rates in List. The credit therefore sits above the
     * results, not at the end of a scroll nobody may reach, and carries all three elements
     * the terms prescribe — provider, domain and Moonton's copyright in the game data.
     */
    @Test
    fun screenCreditsTheProviderBehindTheTierListAndTheMeasuredRates() {
        composeRule.setContent {
            MLBBPlusTheme {
                HeroesScreen(
                    heroes = listOf(Hero(id = 991, name = "Injected Hero")),
                    patchVersion = "fixture-patch"
                )
            }
        }

        composeRule.onNodeWithTag("heroes_provenance").assertExists()
        composeRule.onNodeWithText(
            "Tier list and measured rates: data from Rone Arena API (arena.rone.dev). Game data \u00a9 Moonton."
        ).assertExists()
    }
}

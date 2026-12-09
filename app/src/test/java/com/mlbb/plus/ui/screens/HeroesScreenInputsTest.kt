package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.assertExists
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
}

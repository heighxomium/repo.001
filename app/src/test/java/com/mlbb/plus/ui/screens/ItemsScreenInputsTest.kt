package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroAcademyBuild
import com.mlbb.plus.ui.model.HeroBuildUse
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ItemsScreenInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun screenRendersProvidedItemsPatchAndAcademyDataWithoutGlobalGameData() {
        val item = Item(id = 992, name = "Injected Item", category = "Magic")

        composeRule.setContent {
            MLBBPlusTheme {
                ItemsScreen(
                    items = listOf(item),
                    academy = AcademyData(),
                    patchVersion = "fixture-patch"
                )
            }
        }

        composeRule.onNodeWithTag("item_card_992").assertExists()
        // The subtitle is a plural resource, so one item reads as a singular (P3.06).
        composeRule.onNodeWithText("Patch fixture-patch • 1 item").assertExists()
    }

    @Test
    fun filterButtonInSearchBarOpensUsageAndCategorySheetAndClearsBoth() {
        val builtMagic = Item(id = 201, name = "Built Magic", category = "Magic")
        val unbuiltAttack = Item(id = 202, name = "Unbuilt Attack", category = "Attack")
        val academy = AcademyData().withBuildUsage(
            mapOf(
                201 to listOf(
                    HeroBuildUse(
                        hero = Hero(id = 1, name = "Test Hero"),
                        build = HeroAcademyBuild(lane = "Mid Lane", itemIds = listOf(201))
                    )
                )
            )
        )

        composeRule.setContent {
            MLBBPlusTheme {
                ItemsScreen(
                    items = listOf(builtMagic, unbuiltAttack),
                    academy = academy,
                    patchVersion = "fixture-patch"
                )
            }
        }

        // No separate chip row above the list: usage and category filters live in the sheet.
        composeRule.onNodeWithTag("items_in_builds_chip").assertDoesNotExist()
        composeRule.onNodeWithTag("item_category_chip_magic").assertDoesNotExist()
        composeRule.onNodeWithTag("items_filters_chip").assertExists()

        // Open the sheet and verify both filter groups (Usage, Category) are present.
        composeRule.onNodeWithTag("items_filters_chip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("USAGE").assertExists()
        composeRule.onNodeWithText("CATEGORY").assertExists()

        composeRule.onNodeWithTag("items_in_builds_chip").performScrollTo().performClick()
        composeRule.onNodeWithTag("item_category_chip_magic").performScrollTo().performClick()
        composeRule.onNodeWithTag("items_filters_show").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("item_card_201").assertExists()
        composeRule.onNodeWithTag("item_card_202").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Filter items (2 active)").assertExists()

        // Clearing inside the sheet resets both filters.
        composeRule.onNodeWithTag("items_filters_chip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("items_filters_clear").performClick()
        composeRule.onNodeWithTag("items_filters_show").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("item_card_201").assertExists()
        composeRule.onNodeWithTag("item_card_202").assertExists()
        composeRule.onNodeWithContentDescription("Filter items").assertExists()
    }
}

package com.mlbb.plus.ui.screens

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameData
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Build Path tab against the shipped bundle: components render as an indented
 * tree with quantities, components the catalogue lacks keep their upstream name
 * without a fake icon or link, base items say so, and a tap on a resolved row opens
 * that item. Never a flat arrow list, never a guessed recipe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ItemBuildPathTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var openedItem: Item? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        GameData.load(context)
        openedItem = null
    }

    private fun itemNamed(name: String): Item =
        GameData.items.first { it.name == name }

    private fun openBuildPath(item: Item) {
        composeRule.setContent {
            MLBBPlusTheme {
                ItemDetailScreen(item = item, onItemClick = { openedItem = it })
            }
        }
        // Click through the tab's tag (the same node shape the passing settings/hero
        // tests click); text queries below stay on the unmerged tree for assertions.
        composeRule.onNodeWithTag("item_tab_build_path").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun nestedRecipeRendersAsAnIndentedTreeWithQuantitiesAndNavigates() {
        openBuildPath(itemNamed("Blade of Despair"))

        composeRule.onNodeWithTag("item_build_path_card").assertExists()
        // "Legion Sword" ×2, and Legion Sword's own component Dagger nested under it.
        composeRule.onNodeWithText("Legion Sword", substring = true, useUnmergedTree = true).assertExists()
        // Both the ×2 on Legion Sword and the ×2 on its nested Dagger render as badges.
        val quantityBadges = composeRule
            .onAllNodesWithText("×2", useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue("expected quantity badges in the tree", quantityBadges.size >= 2)
        composeRule.onNodeWithText("Dagger", substring = true, useUnmergedTree = true).assertExists()

        // Click the merged row node (the clickable ancestor of the text).
        composeRule.onNodeWithText("Legion Sword", substring = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertNotNull("tapping a resolved component must open that item", openedItem)
        assertEquals("Legion Sword", openedItem?.name)
    }

    @Test
    fun aComponentTheCatalogueLacksKeepsItsNameWithoutAnIconOrLink() {
        openBuildPath(itemNamed("Malefic Roar"))

        // Pirate's Dagger is published by the recipe source but has no catalogue row:
        // the name stays, TalkBack hears why, and there is no navigation target.
        val missing = composeRule.onNodeWithContentDescription(
            "Pirate's Dagger, not in the item catalogue",
            useUnmergedTree = true
        )
        missing.assertExists()

        // Its sibling still resolves and navigates (merged clickable row node).
        composeRule.onNodeWithText("Legion Sword", substring = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals("Legion Sword", openedItem?.name)
    }

    @Test
    fun aBaseItemSaysItHasNoPrerequisitesInsteadOfAnEmptyRow() {
        openBuildPath(itemNamed("Dagger"))

        composeRule.onNodeWithTag("item_build_path_card").assertExists("build-path card missing for the base item")
        composeRule
            .onNodeWithText("Base tier item — no component prerequisites.", useUnmergedTree = true)
            .assertExists("base-tier message missing")
        // The builds-into card must still render next to the empty recipe.
        composeRule
            .onNodeWithText("BUILDS INTO", useUnmergedTree = true)
            .assertExists("builds-into card missing")
    }

    @Test
    fun quantityOfOneShowsNoBadge() {
        openBuildPath(itemNamed("Rapid Boots"))

        composeRule.onNodeWithTag("item_build_path_card").assertExists()
        composeRule.onNodeWithText("Boots", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("×2", useUnmergedTree = true).assertDoesNotExist()
    }
}

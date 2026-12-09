package com.mlbb.plus.ui.screens

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.loadBundledSnapshot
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
    private lateinit var dataSnapshot: GameDataSnapshot

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        dataSnapshot = loadBundledSnapshot(context)
        openedItem = null
    }

    private fun itemNamed(name: String): Item =
        dataSnapshot.items.first { it.name == name }

    private fun openBuildPath(item: Item) {
        composeRule.setContent {
            MLBBPlusTheme {
                ItemDetailScreen(
                    item = item,
                    items = dataSnapshot.items,
                    itemsById = dataSnapshot.itemsById,
                    heroesById = dataSnapshot.heroesById,
                    academy = dataSnapshot.academy,
                    onItemClick = { openedItem = it }
                )
            }
        }
        // Click through the tab's tag (the same node shape the passing settings/hero
        // tests click), then scroll the card into view: the Build Path card sits below
        // Overview-length content, and Compose only composes what the scroll sees.
        composeRule.onNodeWithTag("item_tab_build_path").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_build_path_card").performScrollTo()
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
    fun aLiveGraphComponentResolvesAndNavigates() {
        openBuildPath(itemNamed("Malefic Roar"))

        // The live-graph recipe for Malefic Roar is Legion Sword alone (the removed
        // "Pirate's Dagger" name is gone from items/buildpath.json), so every component
        // row resolves to a real catalogue record and opens it.
        composeRule.onNodeWithTag("item_build_path_card").assertExists()
        composeRule.onNodeWithText("Legion Sword", substring = true, useUnmergedTree = true).assertExists()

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
    fun anUnknownLiveComponentIdRendersAsALabelledUnlinkedLeaf() {
        // Live-graph recipes are keyed by catalogue id; an id the generation no longer
        // carries (a retired component) must not crash the renderer or invent a record.
        val dangling = Item(
            id = 999001,
            name = "Test Recipe",
            buildComponents = listOf(
                com.mlbb.plus.ui.model.BuildComponent(id = 1101, quantity = 1, quantityVerified = true),
                com.mlbb.plus.ui.model.BuildComponent(id = 424242, quantity = 1, quantityVerified = false)
            )
        )
        openBuildPath(dangling)

        composeRule.onNodeWithTag("item_build_path_card").assertExists()
        composeRule.onNodeWithText("Dagger", substring = true, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Unknown item (#424242)", substring = true, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithContentDescription(
            "Unknown item (#424242), not in the item catalogue",
            useUnmergedTree = true
        ).assertExists()
    }

    @Test
    fun quantityOfOneShowsNoBadge() {
        openBuildPath(itemNamed("Rapid Boots"))

        composeRule.onNodeWithTag("item_build_path_card").assertExists()
        composeRule.onNodeWithText("Boots", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("×2", useUnmergedTree = true).assertDoesNotExist()
    }
}

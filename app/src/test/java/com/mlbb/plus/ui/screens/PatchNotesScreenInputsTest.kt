package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.model.PatchData
import com.mlbb.plus.ui.model.PatchHeroChange
import com.mlbb.plus.ui.model.PatchItemChange
import com.mlbb.plus.ui.model.PatchNotesFile
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PatchNotesScreenInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersInjectedPatchAndResolvesHeroAndItemActionsFromProvidedIndexes() {
        val hero = Hero(id = 991, name = "Injected Hero")
        val item = Item(id = 992, name = "Injected Item")
        val metaHero = Hero(id = 993, name = "Injected meta hero", lane = "Mid Lane", isMeta = true)
        val guide = GuideFile(
            role = "Roam",
            assetName = "roam_guide.json",
            patch = "9.8.7-build",
            types = listOf(GuideType(id = "initiator", label = "Initiator"))
        )
        val notes = PatchNotesFile(
            updated = "fixture date",
            originalServer = PatchData(
                version = "9.8.7",
                title = "Injected patch title",
                summary = "Injected patch summary",
                heroChanges = listOf(
                    PatchHeroChange(heroId = hero.id, heroName = hero.name, type = "buff", changes = listOf("Injected hero change"))
                ),
                itemChanges = listOf(
                    PatchItemChange(itemId = item.id, itemName = item.name, type = "nerf", changes = listOf("Injected item change"))
                )
            )
        )
        val clickedHeroes = mutableListOf<Int>()
        val clickedItems = mutableListOf<Int>()

        composeRule.setContent {
            MLBBPlusTheme {
                PatchNotesScreen(
                    notes = notes,
                    heroesById = mapOf(hero.id to hero),
                    itemsById = mapOf(item.id to item),
                    liveHeroes = listOf(metaHero),
                    guides = mapOf(guide.role to guide),
                    onHeroClick = { clickedHeroes += it },
                    onItemClick = { clickedItems += it }
                )
            }
        }

        composeRule.onNodeWithText("Updated fixture date • Patch 9.8.7").assertExists()
        // Cards start expanded behind their 48dp expand rows, so the notes open complete.
        composeRule.onNodeWithText("Injected patch summary").assertExists()
        composeRule.onNodeWithText("Mid Lane: Injected meta hero").assertExists()
        composeRule.onNodeWithText("Roam: 1 types • patch 9.8.7-build").assertExists()
        composeRule.onNodeWithText("Injected hero change", substring = true).assertExists()

        // The header row is the toggle: tapping the title collapses the card's body.
        composeRule.onNodeWithTag("patch_hero_991").performScrollTo()
        composeRule.onNodeWithText("Injected Hero").performClick()
        composeRule.onNodeWithText("Injected hero change", substring = true).assertDoesNotExist()

        // Navigation lives on the header's inspect chip, visible in either state.
        composeRule.onNodeWithTag("patch_hero_991_inspect").performClick()
        composeRule.onNodeWithTag("patch_item_992_inspect").performScrollTo().performClick()

        assertEquals(listOf(hero.id), clickedHeroes)
        assertEquals(listOf(item.id), clickedItems)
    }
}

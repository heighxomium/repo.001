package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.width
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
import org.junit.Assert.assertTrue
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
        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_hero_991"))
        composeRule.onNodeWithText("Injected hero change", substring = true).assertExists()

        // The header row is the toggle: tapping the title collapses the card's body.
        composeRule.onNodeWithText("Injected Hero").performClick()
        composeRule.onNodeWithText("Injected hero change", substring = true).assertDoesNotExist()

        // Navigation lives on the header's inspect chip, visible in either state.
        composeRule.onNodeWithTag("patch_hero_991_inspect").performClick()
        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_item_992"))
        composeRule.onNodeWithTag("patch_item_992_inspect").performClick()

        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasText("Mid Lane: Injected meta hero"))
        composeRule.onNodeWithText("Mid Lane: Injected meta hero").assertExists()
        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasText("Roam: 1 types • patch 9.8.7-build"))
        composeRule.onNodeWithText("Roam: 1 types • patch 9.8.7-build").assertExists()
        assertEquals(listOf(hero.id), clickedHeroes)
        assertEquals(listOf(item.id), clickedItems)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
    fun heroTitleKeepsComfortableWidthBesidePortraitAndAccentBar() {
        val hero = Hero(id = 12, name = "Freya")
        val notes = PatchNotesFile(
            updated = "2026-11-11",
            originalServer = PatchData(
                version = "2.2.23",
                season = "Season 42",
                heroChanges = listOf(
                    PatchHeroChange(
                        heroId = hero.id,
                        heroName = hero.name,
                        type = "BUFF+NERF",
                        changes = listOf("Passive: Orb consumption now heals.")
                    ),
                    PatchHeroChange(
                        heroId = 999,
                        heroName = "Unknown Future Hero",
                        type = "VISUAL",
                        changes = listOf("Updated skill effects.")
                    )
                )
            )
        )

        composeRule.setContent {
            MLBBPlusTheme {
                PatchNotesScreen(
                    notes = notes,
                    heroesById = mapOf(hero.id to hero),
                    itemsById = emptyMap(),
                    liveHeroes = emptyList(),
                    guides = emptyMap()
                )
            }
        }

        // Concise top bar subtitle avoids clipping "Season 4..." on narrow phones.
        composeRule.onNodeWithText("Patch 2.2.23 • Season 42 • Nov 11").assertExists()

        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_hero_12"))
        val card = composeRule.onNodeWithTag("patch_hero_12").getBoundsInRoot()
        val title = composeRule.onNodeWithText("Freya", useUnmergedTree = true).getBoundsInRoot()
        val inspect = composeRule.onNodeWithTag("patch_hero_12_inspect").getBoundsInRoot()

        // Accounts for 3 dp accent bar + 48 dp portrait + 18 dp chevron on a 360 dp phone.
        assertTrue(
            "Expected hero title (${title.width}) to span at least 55% of card (${card.width})",
            title.width >= card.width * 0.55f
        )
        assertTrue(
            "Expected inspect link (top=${inspect.top}) below title (bottom=${title.bottom})",
            inspect.top >= title.bottom
        )

        // Unknown hero ID renders gracefully without an inspect chip.
        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_hero_999"))
        composeRule.onNodeWithText("Unknown Future Hero").assertExists()
        composeRule.onNodeWithTag("patch_hero_999_inspect").assertDoesNotExist()
    }
}

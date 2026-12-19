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
import com.mlbb.plus.ui.model.HeroSkill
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
    fun rendersInjectedPatchAndResolvesHeroItemMetaAndSkillActions() {
        val hero = Hero(
            id = 991,
            name = "Injected Hero",
            lane = "Gold Lane",
            skills = listOf(HeroSkill(name = "Popol's Surprise", type = "Skill 3", skillId = 9430))
        )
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
                    PatchHeroChange(
                        heroId = hero.id,
                        heroName = hero.name,
                        type = "buff",
                        changes = listOf("Damage: 100 -> 120"),
                        skillsAffected = listOf("Ultimate: Popol's Surprise")
                    )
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
        composeRule.onNodeWithText("Injected patch summary").assertExists()
        composeRule.onNodeWithText("At a Glance").assertExists()

        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_hero_991"))
        composeRule.onNodeWithText("Damage: 100 → 120").assertExists()
        composeRule.onNodeWithText("Popol's Surprise").assertExists()

        // The header row toggles the card body.
        composeRule.onNodeWithText("Injected Hero").performClick()
        composeRule.onNodeWithText("Damage: 100 → 120").assertDoesNotExist()

        // Navigation lives on the header's inspect chip, visible in either state.
        composeRule.onNodeWithTag("patch_hero_991_inspect").performClick()
        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_item_992"))
        composeRule.onNodeWithTag("patch_item_992_inspect").performClick()

        // Meta heroes by lane renders tappable hero portrait pills.
        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_meta_hero_993"))
        composeRule.onNodeWithText("Mid Lane").assertExists()
        composeRule.onNodeWithTag("patch_meta_hero_993").performClick()

        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasText("Roam: 1 types • patch 9.8.7-build"))
        composeRule.onNodeWithText("Roam: 1 types • patch 9.8.7-build").assertExists()

        assertEquals(listOf(hero.id, metaHero.id), clickedHeroes)
        assertEquals(listOf(item.id), clickedItems)
    }

    @Test
    fun supportsBulkToggleFilterChipsQuickJumpAutoExpandAndEmptyState() {
        val h1 = Hero(id = 1, name = "Alpha")
        val h2 = Hero(id = 2, name = "Beta")
        val h3 = Hero(id = 3, name = "Gamma")
        val notes = PatchNotesFile(
            updated = "2026-11-11",
            originalServer = PatchData(
                version = "2.2.23",
                season = "Season 42",
                heroChanges = listOf(
                    PatchHeroChange(heroId = 1, heroName = "Alpha", type = "buff", changes = listOf("Alpha change")),
                    PatchHeroChange(heroId = 2, heroName = "Beta", type = "nerf", changes = listOf("Beta change")),
                    PatchHeroChange(heroId = 3, heroName = "Gamma", type = "buff", changes = listOf("Gamma change"))
                )
            ),
            nov01OriginalEvent = listOf("Event note only")
        )

        composeRule.setContent {
            MLBBPlusTheme {
                PatchNotesScreen(
                    notes = notes,
                    heroesById = mapOf(1 to h1, 2 to h2, 3 to h3),
                    itemsById = emptyMap(),
                    liveHeroes = emptyList(),
                    guides = emptyMap()
                )
            }
        }

        // Bulk collapse hides hero bodies; quick-jump portrait auto-expands the target card.
        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_bulk_toggle"))
        composeRule.onNodeWithTag("patch_bulk_toggle").performClick()
        composeRule.onNodeWithText("Expand all").assertExists()
        composeRule.onNodeWithText("Alpha change").assertDoesNotExist()

        // Filter to NERF only, then tap Alpha quick-jump portrait to clear filter & expand Alpha.
        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_filter_nerf"))
        composeRule.onNodeWithTag("patch_filter_nerf").performClick()
        composeRule.onNodeWithTag("patch_hero_1").assertDoesNotExist()

        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_jump_CURRENT:hero:1"))
        composeRule.onNodeWithTag("patch_jump_CURRENT:hero:1").performClick()
        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_hero_1"))
        composeRule.onNodeWithText("Alpha change").assertExists()

        // Event-only tab renders clean empty state when no hero/item balance rows exist.
        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_tab_nov01"))
        composeRule.onNodeWithTag("patch_tab_nov01").performClick()
        composeRule.onNodeWithText("No hero or item balance changes listed for this tab.").assertExists()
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

    @Test
    fun roamGuideCardIsRemovedAndSourceFooterIsCollapsedByDefault() {
        val notes = PatchNotesFile(
            updated = "2026-11-11",
            originalServer = PatchData(
                version = "2.2.23",
                roamGuideLink = "See roam_guide.json for updated routes.",
                source = "MLBB Plus local data fixture source.",
                previousPatch = "2.2.16a"
            )
        )

        composeRule.setContent {
            MLBBPlusTheme {
                PatchNotesScreen(
                    notes = notes,
                    heroesById = emptyMap(),
                    itemsById = emptyMap(),
                    liveHeroes = emptyList(),
                    guides = emptyMap()
                )
            }
        }

        composeRule.onNodeWithText("Roam Guide").assertDoesNotExist()
        composeRule.onNodeWithText("See roam_guide.json for updated routes.").assertDoesNotExist()

        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_source_card"))
        composeRule.onNodeWithText("Source & notes").assertExists()
        composeRule.onNodeWithText("MLBB Plus local data fixture source.", substring = true).assertDoesNotExist()

        composeRule.onNodeWithText("Source & notes").performClick()
        composeRule.onNodeWithText("MLBB Plus local data fixture source.", substring = true).assertExists()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
    fun firstCardIsPatchHighlightRankedByHierarchyAndJumpsToItsSource() {
        val newHero = Hero(id = 501, name = "Fresh Hero", lane = "Mid Lane")
        val revampHero = Hero(id = 502, name = "Reworked Hero", lane = "EXP Lane")
        val notes = PatchNotesFile(
            updated = "2026-11-11",
            originalServer = PatchData(
                version = "2.2.23",
                title = "Injected patch title",
                summary = "Injected patch summary",
                heroChanges = listOf(
                    PatchHeroChange(
                        heroId = revampHero.id,
                        heroName = revampHero.name,
                        type = "revamp",
                        changes = listOf("Reworked kit")
                    ),
                    PatchHeroChange(
                        heroId = newHero.id,
                        heroName = newHero.name,
                        type = "new",
                        changes = listOf("Release kit")
                    )
                ),
                itemChanges = listOf(
                    PatchItemChange(itemId = 901, itemName = "Shiny Item", type = "new", changes = listOf("New item stats"))
                ),
                battlefieldChanges = listOf("Jungle rework: camps respawn faster"),
                highlights = listOf("Top story bullet", "Second bullet")
            )
        )

        composeRule.setContent {
            MLBBPlusTheme {
                PatchNotesScreen(
                    notes = notes,
                    heroesById = mapOf(newHero.id to newHero, revampHero.id to revampHero),
                    itemsById = emptyMap(),
                    liveHeroes = emptyList(),
                    guides = emptyMap()
                )
            }
        }

        // First card is the highlight; the new hero outranks the new item, the revamp
        // and the mechanics line (unit-tested exhaustively in PatchHighlightTest).
        composeRule.onNodeWithTag("patch_highlight").assertExists()
        composeRule.onNodeWithText("NEW HERO").assertExists()
        composeRule.onNodeWithText("1 new hero").assertExists()
        composeRule.onNodeWithText("1 new item").assertExists()

        // It renders above the summary card.
        val highlightTop = composeRule.onNodeWithTag("patch_highlight").getBoundsInRoot().top
        val summaryTop = composeRule.onNodeWithText("Injected patch summary").getBoundsInRoot().top
        assertTrue(
            "Expected highlight (top=$highlightTop) above summary (top=$summaryTop)",
            highlightTop < summaryTop
        )

        // "View change" jumps to the highlighted hero's card.
        composeRule.onNodeWithTag("patch_highlight_jump").performClick()
        composeRule.onNodeWithTag("patch_notes_list").performScrollToNode(hasTestTag("patch_hero_501"))
        composeRule.onNodeWithTag("patch_hero_501").assertExists()
    }
}

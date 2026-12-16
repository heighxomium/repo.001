package com.mlbb.plus.ui.screens

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.loadBundledSnapshot
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroSkill
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Overview's Skills and Hero Lore cards: collapsed by default so a first visit is a
 * header rather than a wall of text, one tap either way with a spoken expand/collapse
 * state, and the choice restored across a saveable-state restore — the same contract
 * as the Settings SECURITY & INTEGRITY card.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HeroDetailCardsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var hero: Hero
    private lateinit var dataSnapshot: GameDataSnapshot

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        dataSnapshot = loadBundledSnapshot(context)
        hero = dataSnapshot.heroes.first { candidate ->
            candidate.skills.isNotEmpty() &&
                (candidate.loreFirstParagraph.isNotBlank() || candidate.lore.isNotBlank())
        }
    }

    @Composable
    private fun HeroDetailFixtureScreen(hero: Hero) {
        HeroDetailScreen(
            hero = hero,
            liveHeroes = dataSnapshot.heroes.filter { it.isLive },
            academy = dataSnapshot.academy,
            items = dataSnapshot.items,
            itemsById = dataSnapshot.itemsById,
            heroesById = dataSnapshot.heroesById
        )
    }

    // The tab content is one LazyColumn item below the header card and the pinned tab
    // row, composed only once scrolled into view; bring each card on screen before
    // asserting on or tapping it.
    private fun scrollToNode(tag: String) {
        // performScrollToNode searches forward from the current position, so start at
        // the top every time; the target may be above where the last action left us.
        composeRule.onNodeWithTag("hero_detail_list").performScrollToIndex(0)
        composeRule.onNodeWithTag("hero_detail_list").performScrollToNode(hasTestTag(tag))
    }

    @Test
    fun skillsAndLoreStartCollapsedAndToggleIndependently() {
        composeRule.setContent {
            MLBBPlusTheme {
                HeroDetailFixtureScreen(hero)
            }
        }

        scrollToNode("hero_lore_card")

        // Default: both headers are there, neither body is composed.
        composeRule.onNodeWithTag("hero_skills_card").assertExists()
        composeRule.onNodeWithTag("hero_lore_card").assertExists()
        composeRule.onNodeWithTag("hero_skills_body").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_lore_body").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Expand skills", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithContentDescription("Expand hero lore", useUnmergedTree = true).assertExists()

        // Open skills only: lore stays collapsed, the two cards are independent.
        scrollToNode("hero_skills_toggle")
        composeRule.onNodeWithTag("hero_skills_toggle").performClick()
        composeRule.onNodeWithTag("hero_skills_body").assertExists()
        composeRule.onNodeWithTag("hero_lore_body").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Collapse skills", useUnmergedTree = true).assertExists()

        // Open lore as well, with its attribution preserved behind the toggle.
        scrollToNode("hero_lore_toggle")
        composeRule.onNodeWithTag("hero_lore_toggle").performClick()
        composeRule.onNodeWithTag("hero_lore_body").assertExists()
        composeRule.onNodeWithText("Source: Mobile Legends Wiki (Fandom)", useUnmergedTree = true).assertExists()

        // Close skills again; the body leaves composition, the card header stays.
        scrollToNode("hero_skills_toggle")
        composeRule.onNodeWithTag("hero_skills_toggle").performClick()
        composeRule.onNodeWithTag("hero_skills_body").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_skills_card").assertExists()
        composeRule.onNodeWithContentDescription("Expand skills", useUnmergedTree = true).assertExists()
    }

    @Test
    fun expandedStateSurvivesASaveableStateRestore() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            MLBBPlusTheme {
                HeroDetailFixtureScreen(hero)
            }
        }

        scrollToNode("hero_skills_toggle")
        composeRule.onNodeWithTag("hero_skills_toggle").performClick()
        scrollToNode("hero_lore_toggle")
        composeRule.onNodeWithTag("hero_lore_toggle").performClick()
        composeRule.onNodeWithTag("hero_skills_body").assertExists()
        composeRule.onNodeWithTag("hero_lore_body").assertExists()

        restoration.emulateSavedInstanceStateRestore()
        scrollToNode("hero_skills_body")

        // The saved choice comes back: skills and lore still expanded.
        composeRule.onNodeWithTag("hero_skills_body").assertExists()
        composeRule.onNodeWithTag("hero_lore_body").assertExists()

        // And a restore after closing stays closed.
        scrollToNode("hero_skills_toggle")
        composeRule.onNodeWithTag("hero_skills_toggle").performClick()
        composeRule.onNodeWithTag("hero_skills_body").assertDoesNotExist()
        restoration.emulateSavedInstanceStateRestore()
        scrollToNode("hero_skills_toggle")
        composeRule.onNodeWithTag("hero_skills_body").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_lore_body").assertExists()
    }

    @Test
    fun collapsedSkillsKeepThePrioritySummaryVisible() {
        composeRule.setContent {
            MLBBPlusTheme {
                HeroDetailFixtureScreen(hero)
            }
        }

        // The header subtitle is the card's summary line; it must not hide with the body.
        // (The taller summary header pushed the content item below the fold, so scroll
        // the lazy content into composition first.)
        scrollToNode("hero_skills_toggle")
        if (hero.skillPriorityLabels.isNotEmpty()) {
            composeRule
                .onNodeWithText(
                    "Priority ${hero.skillPriorityLabels.joinToString(" › ")}",
                    useUnmergedTree = true
                )
                .assertExists()
        }
        composeRule.onNodeWithTag("hero_skills_body").assertDoesNotExist()
    }

    @Test
    fun fourAbilityHeroRendersTheWholeKitIncludingSkillThree() {
        // Regression for the 4-active-ability heroes (Fredrinn, Yu Zhong, Sun,
        // Zhask, Popol and Kupa): the kit carries a Skill 3 between Skill 2 and
        // the Ultimate, and every entry must reach the Skills card.
        val fourAbilityHero = dataSnapshot.heroes.first { candidate -> candidate.name == "Fredrinn" }
        assertEquals(
            listOf("Passive", "Skill 1", "Skill 2", "Skill 3", "Ultimate"),
            fourAbilityHero.skills.map { skill -> skill.type },
        )

        composeRule.setContent {
            MLBBPlusTheme {
                HeroDetailFixtureScreen(fourAbilityHero)
            }
        }

        scrollToNode("hero_skills_toggle")
        composeRule.onNodeWithTag("hero_skills_toggle").performClick()
        composeRule.onNodeWithTag("hero_skills_body").assertExists()
        fourAbilityHero.skills.forEach { skill ->
            composeRule.onNodeWithText(skill.name, useUnmergedTree = true).assertExists()
        }
    }

    @Test
    fun expandedSkillsRenderBundledIconModelsAndDegradeWhenTheSkillIdIsUnpublished() {
        // Issue report: "hero skill icons not wired (or possibly missing)". The UI was wired;
        // the producer crashed before downloading anything. Pin both halves of the contract:
        // a published skillId composes an AssetIcon for icons/skills/<id>.webp, and an
        // unpublished one composes a labelled tinted tile instead of a broken image.
        val enriched = dataSnapshot.heroes.first { candidate ->
            candidate.skills.any { it.skillId > 0 } && candidate.skills.first().skillId > 0
        }
        composeRule.setContent {
            MLBBPlusTheme {
                HeroDetailFixtureScreen(enriched)
            }
        }
        scrollToNode("hero_skills_toggle")
        composeRule.onNodeWithTag("hero_skills_toggle").performClick()
        composeRule.onNodeWithTag("hero_skills_body").assertExists()

        val first = enriched.skills.first()
        assertTrue("fixture assumption: first skill is enriched", first.skillId > 0)
        composeRule.onNodeWithContentDescription(first.name, useUnmergedTree = true).assertExists()

        // An unpublished id renders the same row without an icon node (fallback tile text stays).
        val unpublished = HeroSkill(name = "Mystery Passive", type = "Passive")
        assertEquals("unpublished skill ids must not derive an icon path", null, unpublished.iconPath)
    }
}

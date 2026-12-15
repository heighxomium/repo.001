package com.mlbb.plus.ui.screens

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.loadBundledSnapshot
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Hero Detail's provider pointers.
 *
 * Every card on this screen that shows measured or Academy data used to print its own credit or
 * source line — the combos card, META STANDING, the measured rates, the 7-day trend, the builds,
 * the emblem and talent notes, the Academy footer and the matchups tab. Those lines are replaced
 * by one small "API source" link per card, which asks for Settings → Data status & troubleshooting
 * where the credit is consolidated (owner decision 2026-12-11, support/docs/main/links.md §4).
 *
 * The fixture is the bundled generation, so these run against real records: the hero picked in
 * [setUp] has tracked rates, a trend series, enriched skills, recorded combos and Academy builds.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HeroDetailApiSourceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var dataSnapshot: GameDataSnapshot
    private lateinit var hero: Hero
    private var opened = 0

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        dataSnapshot = loadBundledSnapshot(context)
        hero = dataSnapshot.heroes.first { candidate ->
            candidate.hasTrackedData &&
                candidate.trendDays.isNotEmpty() &&
                candidate.combos.isNotEmpty() &&
                candidate.academyBuilds.isNotEmpty() &&
                candidate.skills.any { it.tags.isNotEmpty() }
        }
        opened = 0
    }

    private fun setHero() {
        composeRule.setContent {
            MLBBPlusTheme {
                HeroDetailScreen(
                    hero = hero,
                    liveHeroes = dataSnapshot.heroes.filter { it.isLive },
                    academy = dataSnapshot.academy,
                    items = dataSnapshot.items,
                    itemsById = dataSnapshot.itemsById,
                    heroesById = dataSnapshot.heroesById,
                    onOpenDataStatus = { opened += 1 }
                )
            }
        }
    }

    private fun openTab(tab: String) {
        composeRule.onNodeWithTag("hero_tab_$tab").performScrollTo().performClick()
    }

    // The tab content is one LazyColumn item below the header card and the pinned tab
    // row, composed only once scrolled into view; bring each link on screen before
    // asserting on or tapping it.
    private fun scrollToNode(tag: String) {
        // performScrollToNode searches forward from the current position, so start at
        // the top every time; the target may be above where the last action left us.
        composeRule.onNodeWithTag("hero_detail_list").performScrollToIndex(0)
        composeRule.onNodeWithTag("hero_detail_list").performScrollToNode(hasTestTag(tag))
    }

    private fun assertLink(tag: String) {
        scrollToNode(tag)
        composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertExists()
    }

    @Test
    fun overviewLinksFromTheCombosAndSkillsCardsAndNamesNoProvider() {
        setHero()

        assertLink("hero_combos_api_source")
        scrollToNode("hero_skills_toggle")
        composeRule.onNodeWithTag("hero_skills_toggle").performClick()
        assertLink("hero_skills_api_source")
        composeRule.onNodeWithText("Rone", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun statsLinksFromMetaStandingTheRatesAndTheTrendInsteadOfPrintingScopeAndProvider() {
        setHero()
        openTab("stats")

        assertLink("hero_meta_api_source")
        assertLink("hero_rates_api_source")
        assertLink("hero_trend_api_source")
        // The rank scope, the trailing window and the snapshot date travelled with the credit.
        composeRule.onNodeWithText("all ranks", substring = true, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("Rone", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun buildsLinksFromTheAcademyBuildsAndTheAcademyFooter() {
        setHero()
        openTab("builds")

        assertLink("hero_builds_api_source")
        assertLink("hero_academy_api_source")
        composeRule.onNodeWithText("Rone", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun everyTapAsksForTheDataStatusSectionOnce() {
        setHero()

        scrollToNode("hero_combos_api_source")
        composeRule.onNodeWithTag("hero_combos_api_source", useUnmergedTree = true).performClick()
        assertEquals(1, opened)

        openTab("stats")
        scrollToNode("hero_meta_api_source")
        composeRule.onNodeWithTag("hero_meta_api_source", useUnmergedTree = true).performClick()
        assertEquals(2, opened)
    }
}

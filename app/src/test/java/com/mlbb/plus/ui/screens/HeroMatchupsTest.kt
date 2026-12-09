package com.mlbb.plus.ui.screens

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.loadBundledSnapshot
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Hero detail's Matchups tab: the Counters and Synergies tabs collapsed into one tab
 * whose three groups follow the official hero API's relation shape — assist
 * ("works well with"), strong ("counters") and weak ("countered by") — each with the
 * published reason when the dataset has one, one provenance line for all three, and
 * the shared empty state when nothing is measured.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HeroMatchupsTest {

    @get:Rule
    val composeRule = createComposeRule()
    private lateinit var dataSnapshot: GameDataSnapshot

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        dataSnapshot = loadBundledSnapshot(context)
    }

    private fun setHero(hero: Hero) {
        composeRule.setContent {
            MLBBPlusTheme {
                HeroDetailScreen(
                    hero = hero,
                    liveHeroes = dataSnapshot.heroes.filter { it.isLive },
                    academy = dataSnapshot.academy,
                    items = dataSnapshot.items,
                    itemsById = dataSnapshot.itemsById,
                    heroesById = dataSnapshot.heroesById
                )
            }
        }
    }

    private fun openMatchups() {
        composeRule.onNodeWithTag("hero_tab_matchups").performScrollTo().performClick()
    }

    @Test
    fun tabRowIsFourTabsWithMatchupsReplacingCountersAndSynergies() {
        val hero = dataSnapshot.heroes.first()
        setHero(hero)

        composeRule.onNodeWithTag("hero_tab_overview").assertExists()
        composeRule.onNodeWithTag("hero_tab_stats").assertExists()
        composeRule.onNodeWithTag("hero_tab_builds").assertExists()
        composeRule.onNodeWithTag("hero_tab_matchups").assertExists()
        composeRule.onNodeWithTag("hero_tab_counters").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_tab_synergies").assertDoesNotExist()
    }

    @Test
    fun matchupsTabRendersAllThreeRelationGroups() {
        val hero = dataSnapshot.heroes.first { candidate -> candidate.id == 95 }
        assertTrue(
            "fixture: Yu Zhong ships every relation group",
            hero.goodWith.isNotEmpty() && hero.goodAgainst.isNotEmpty() && hero.badAgainst.isNotEmpty()
        )
        setHero(hero)
        openMatchups()

        // The API's assist / strong / weak groups, in API order.
        composeRule.onNodeWithText("GOOD WITH", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("COUNTERS", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("COUNTERED BY", useUnmergedTree = true).assertExists()

        // The old split-tab headings are gone with the tabs.
        composeRule.onNodeWithText("WORKS AGAINST", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("BEST PARTNERS", useUnmergedTree = true).assertDoesNotExist()

        // One provenance line covers the whole tab.
        if (hero.matchupDataSource.isNotBlank()) {
            val expected = listOfNotNull(
                hero.matchupDataSource,
                hero.matchupDataRank.takeIf { it.isNotBlank() },
                hero.matchupDataWindow.takeIf { it.isNotBlank() },
                hero.matchupDataUpdated.takeIf { it.isNotBlank() }?.let { "updated $it" }
            ).joinToString(" • ")
            composeRule.onNodeWithText(expected, useUnmergedTree = true).assertExists()
        }

        // Tiles come from the bundle: the first partner of each group is on screen.
        val firstPartner = dataSnapshot.heroesById[hero.goodWith.first()]
        if (firstPartner != null) {
            composeRule.onNodeWithText(firstPartner.name, useUnmergedTree = true).assertExists()
        }
    }

    @Test
    fun countersReasonIsShownUnderTheCountersGroup() {
        val hero = dataSnapshot.heroes.first { candidate -> candidate.countersReason.isNotBlank() }
        setHero(hero)
        openMatchups()

        composeRule
            .onNodeWithText(hero.countersReason, substring = true, useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun aHeroWithoutMeasuredPairingsGetsTheEmptyState() {
        setHero(Hero(id = 999_999, name = "Dataless Hero"))
        openMatchups()

        composeRule.onNodeWithText("No matchups yet", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("GOOD WITH", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("COUNTERS", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("COUNTERED BY", useUnmergedTree = true).assertDoesNotExist()
    }
}

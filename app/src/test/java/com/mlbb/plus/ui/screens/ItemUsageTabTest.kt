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
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Usage tab must never crash on duplicate `LazyRow` keys.
 *
 * Reported symptom: selecting an item and opening Usage crashed the app. Root cause:
 * the row keyed tiles by `"<lane>:<hero.id>"` while the Academy publishes up to three
 * builds per hero per lane, so one hero could contribute several tiles under one key
 * (`Glowing Wand · Mid Lane`: 61 uses, 27 heroes). Compose rejects duplicate keys during
 * composition with `IllegalArgumentException: Key ... was already used`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ItemUsageTabTest {

    @get:Rule
    val composeRule = createComposeRule()
    private lateinit var dataSnapshot: GameDataSnapshot

    @Before
    fun setUp() {
        dataSnapshot = loadBundledSnapshot(ApplicationProvider.getApplicationContext<Context>())
    }

    private fun itemNamed(name: String): Item = dataSnapshot.items.first { it.name == name }

    private fun openUsage(item: Item) {
        composeRule.setContent {
            MLBBPlusTheme {
                ItemDetailScreen(
                    item = item,
                    items = dataSnapshot.items,
                    itemsById = dataSnapshot.itemsById,
                    heroesById = dataSnapshot.heroesById,
                    academy = dataSnapshot.academy
                )
            }
        }
        composeRule.onNodeWithTag("item_tab_usage").performClick()
        composeRule.waitForIdle()
        // The tab content scrolls; compose it before asserting on nodes below the fold.
        composeRule.onNodeWithTag("item_usage_summary").performScrollTo()
        composeRule.waitForIdle()
    }

    @Test
    fun glowingWandUsageRendersEveryLaneBandWithoutDuplicateKeyCrash() {
        // The exact reported repro: Glowing Wand's Mid Lane band holds 61 uses across
        // 27 heroes. Before the fix the first band threw during composition.
        openUsage(itemNamed("Glowing Wand"))

        composeRule.onNodeWithTag("item_usage_summary").assertExists()
        // Summary rows are LabelValueRow ("Builds" / "Heroes"); the lane band is a SectionHeader.
        composeRule.onNodeWithText("Heroes", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("BUILT BY • MID LANE", useUnmergedTree = true).assertExists()

        // One tile per hero per lane: 27 Mid Lane heroes, not 61 duplicate tiles.
        val midLaneHeroes = dataSnapshot.academy
            .buildsUsing(itemNamed("Glowing Wand").id)
            .filter { it.build.lane.trim() == "Mid Lane" }
            .map { it.hero.id }
            .distinct()
        assertTrue("expected a multi-hero Mid Lane band", midLaneHeroes.size > 1)
        // The row is lazy: only the composed tiles can be asserted, so check the first few
        // hero ids exist as unique tiles rather than every off-screen tile.
        midLaneHeroes.take(3).forEach { heroId ->
            composeRule.onNodeWithTag("item_usage_hero_$heroId", useUnmergedTree = true).assertExists()
        }
    }

    @Test
    fun usageSummaryCountsBuildsAndHeroesSeparately() {
        openUsage(itemNamed("Glowing Wand"))

        val uses = dataSnapshot.academy.buildsUsing(itemNamed("Glowing Wand").id)
        val heroCount = uses.map { it.hero.id }.distinct().size
        // Both counts are labelled explicitly: "Builds" counts measured builds, "Heroes"
        // counts the grouped tiles. They differ whenever a hero runs several builds.
        composeRule.onNodeWithText("Builds", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(heroCount.toString(), useUnmergedTree = true).assertExists()
        assertTrue("bundled fixture must have more builds than heroes", uses.size > heroCount)
    }

    @Test
    fun itemWithNoMeasuredBuildsKeepsTheEmptyState() {
        // Dagger is a Tier-1 component no measured final build contains: the Usage tab must
        // render the empty state, not an empty row or a crash.
        val dagger = itemNamed("Dagger")
        assertTrue(
            "fixture assumption: Dagger has no measured builds",
            dataSnapshot.academy.buildsUsing(dagger.id).isEmpty()
        )
        composeRule.setContent {
            MLBBPlusTheme {
                ItemDetailScreen(
                    item = dagger,
                    items = dataSnapshot.items,
                    itemsById = dataSnapshot.itemsById,
                    heroesById = dataSnapshot.heroesById,
                    academy = dataSnapshot.academy
                )
            }
        }
        composeRule.onNodeWithTag("item_tab_usage").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Nothing here yet", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("item_usage_summary").assertDoesNotExist()
    }
}

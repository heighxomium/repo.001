package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroTier
import com.mlbb.plus.ui.model.HeroTrendDay
import com.mlbb.plus.ui.model.TierBand
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Hero Explorer's list sections, rendered directly against injected heroes.
 *
 * These are the seams the split out of `HeroesScreen.kt` created: tier banding, the trend maths and
 * one row/tile/header each, without driving the whole screen through its filters.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HeroesListSectionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bandingKeepsFirstEncounterOrderAndCountsEveryHeroOnce() {
        val entries = groupedHeroEntries(
            listOf(
                Hero(id = 1, name = "Meta hero", tier = "S+"),
                Hero(id = 2, name = "Solid hero", tier = "A"),
                Hero(id = 3, name = "Second meta hero", tier = "S+"),
                Hero(id = 4, name = "Niche hero", tier = "unpublished")
            )
        )

        val sections = entries.filterIsInstance<HeroListEntry.Section>()
        assertEquals(listOf("S+", "A", "UNPUBLISHED"), sections.map { it.tier.display })
        assertEquals(listOf(2, 1, 1), sections.map { it.count })
        // Rows follow their band (1 and 3 are both S+), which is what the grouped list renders.
        assertEquals(
            listOf(1, 3, 2, 4),
            entries.filterIsInstance<HeroListEntry.Row>().map { it.hero.id }
        )
        assertEquals(4 + sections.size, entries.size)
    }

    @Test
    fun anEmptyListHasNoBands() {
        assertEquals(emptyList<HeroListEntry>(), groupedHeroEntries(emptyList()))
    }

    @Test
    fun theTrendIsTheWinRateChangeAcrossThePublishedDays() {
        val rising = Hero(
            id = 5,
            name = "Rising",
            trendDays = listOf(
                HeroTrendDay(date = "2026-12-01", winRate = 0.50f),
                HeroTrendDay(date = "2026-12-02", winRate = 0.52f),
                HeroTrendDay(date = "2026-12-03", winRate = 0.55f)
            )
        )
        assertEquals(5f, trendPoints(rising)!!, 0.01f)

        val falling = rising.copy(
            trendDays = listOf(
                HeroTrendDay(date = "2026-12-01", winRate = 0.55f),
                HeroTrendDay(date = "2026-12-02", winRate = 0.50f)
            )
        )
        assertEquals(-5f, trendPoints(falling)!!, 0.01f)

        // One day is not a trend, and neither is no data: the arrow stays hidden.
        assertNull(trendPoints(rising.copy(trendDays = rising.trendDays.take(1))))
        assertNull(trendPoints(Hero(id = 6, name = "Untracked")))
    }

    @Test
    fun aSectionHeaderShowsTheBandLabelAndItsSize() {
        setHeader(HeroTier.parse("S+"), count = 3)

        // JUnit assertions rather than the Compose ones: their message is one line, so a CI
        // annotation carries what was actually rendered instead of "Failed: assertExists."
        val tree = renderedTree()
        assertTrue("expected the S+ band tag; tree=$tree", tree.contains("heroes_section_s+"))
        assertTrue("expected the S+ badge label; tree=$tree", tree.contains("S+"))
        assertTrue("expected the band size; tree=$tree", tree.contains("3 heroes"))
    }

    @Test
    fun aSectionHeaderSingularisesOneHero() {
        setHeader(HeroTier.parse("C"), count = 1)

        composeRule.onNodeWithTag("heroes_section_c").assertExists()
        composeRule.onNodeWithText("1 hero").assertExists()
    }

    private fun setHeader(tier: HeroTier, count: Int) {
        composeRule.setContent {
            MLBBPlusTheme {
                HeroSectionHeader(HeroListEntry.Section(tier, count))
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * The rendered semantics tree on one line, so a failure message says what was actually there:
     * CI reports only the first line of an assertion message, and the Compose matchers put their
     * reason on later lines.
     */
    private fun renderedTree(): String =
        composeRule.onRoot()
            .printToString(maxDepth = 20)
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" | ")
            .take(1500)

    @Test
    fun aListRowRendersTheInjectedHeroAndEmitsItOnClick() {
        val hero = Hero(id = 7, name = "Injected row hero", tier = "S", role = "Tank")
        var clicked: Hero? = null

        composeRule.setContent {
            MLBBPlusTheme {
                HeroListRow(hero = hero, onClick = { clicked = hero })
            }
        }

        composeRule.onNodeWithText("Injected row hero").performClick()
        assertEquals(hero, clicked)
    }

    @Test
    fun aGridTileKeepsTheCardTagTheScreenNavigatesFrom() {
        val hero = Hero(id = 8, name = "Injected tile hero", tier = "A")
        var clicked: Hero? = null

        composeRule.setContent {
            MLBBPlusTheme {
                HeroGridTile(hero = hero, onClick = { clicked = hero })
            }
        }

        composeRule.onNodeWithTag("hero_card_8").assertExists()
        composeRule.onNodeWithTag("hero_card_8").performClick()
        assertEquals(hero, clicked)
    }

    @Test
    fun everyPublishedBandHasAFilterChipLabel() {
        // The sheet's tier chips are built from the bands; a band without a label would render
        // an empty chip and a filter that can never be selected.
        TierBand.published.forEach { band ->
            assertEquals(band, HeroTier.parse(band.label).band)
        }
        assertEquals(5, TierBand.published.size)
    }
}

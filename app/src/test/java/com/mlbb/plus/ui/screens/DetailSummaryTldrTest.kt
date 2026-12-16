package com.mlbb.plus.ui.screens

import android.content.Context
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroTrendDay
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.model.loadBundledSnapshot
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Hero and Item Detail summaries: the header's large numbers and the Overview TLDRs. Both are
 * derivations over fields that already exist (skill priority, the daily trend series, tracked
 * rates; item stats, passive, measured builds, price), so the pure selections are pinned here
 * along with one full-screen pass over the bundled generation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DetailSummaryTldrTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun trackedHero(
        skillOrder: List<Int> = emptyList(),
        trendDays: List<HeroTrendDay> = emptyList(),
        compositeRank: Int = 0
    ) = Hero(
        id = 901,
        name = "Summary subject",
        winRate = 0.537f,
        pickRate = 0.081f,
        banRate = 0.124f,
        skillOrder = skillOrder,
        trendDays = trendDays,
        compositeRank = compositeRank,
        hasTrackedData = true
    )

    @Test
    fun heroTldrLeadsWithSkillPriorityThenTrendThenStanding() {
        val hero = trackedHero(
            skillOrder = listOf(3, 1, 2, 3),
            trendDays = listOf(
                HeroTrendDay(winRate = 0.50f),
                HeroTrendDay(winRate = 0.51f),
                HeroTrendDay(winRate = 0.53f),
                HeroTrendDay(winRate = 0.55f)
            ),
            compositeRank = 4
        )

        assertEquals(
            listOf(
                "Priority Ultimate › Skill 1 › Skill 2",
                "Win rate trending up over the last 7 days",
                "53.7% win rate · Meta #4"
            ),
            heroTldrBullets(hero)
        )
    }

    @Test
    fun heroTldrSkipsAFlatTrendAndUntrackedStandings() {
        // A flat week says nothing: no trend bullet is invented from noise.
        val flat = trackedHero(
            trendDays = listOf(HeroTrendDay(winRate = 0.53f), HeroTrendDay(winRate = 0.531f))
        )
        assertEquals(listOf("53.7% win rate"), heroTldrBullets(flat))

        assertTrue(heroTldrBullets(Hero(id = 902, name = "Bare")).isEmpty())
    }

    @Test
    fun heroTldrCardRendersItsBullets() {
        val hero = trackedHero(skillOrder = listOf(2, 1))
        composeRule.setContent {
            MLBBPlusTheme {
                HeroTldrCard(hero = hero)
            }
        }

        composeRule.onNodeWithTag("hero_tldr_card").assertExists()
        composeRule.onNodeWithText("• Priority Skill 2 › Skill 1").assertExists()
        composeRule.onNodeWithText("• 53.7% win rate").assertExists()
    }

    @Test
    fun itemSummaryStatsShowOnlyWhatIsMeasured() {
        val item = Item(id = 903, name = "Summary item", price = 2150)

        assertEquals(
            listOf("WIN RATE" to "54.0%", "IN BUILDS" to "12", "PRICE" to "2150 Gold"),
            itemSummaryStats(item, buildWinRate = 0.54f, buildCount = 12)
        )
        // No measured builds and no price: no invented pick/ban numbers.
        assertTrue(itemSummaryStats(Item(id = 904, name = "Bare"), null, 0).isEmpty())
    }

    @Test
    fun itemTldrDerivesStatsPassiveAndBuildPresence() {
        val item = Item(
            id = 905,
            name = "TLDR item",
            price = 700,
            stats = listOf("+45 Attack Damage", "+10% Cooldown Reduction", "+5% Movement Speed"),
            passiveName = "Bravery"
        )

        assertEquals(
            listOf(
                "+45 Attack Damage · +10% Cooldown Reduction",
                "Passive: Bravery",
                "In 1 measured build · 52.5% average win rate"
            ),
            itemTldrBullets(item, buildWinRate = 0.525f, buildCount = 1)
        )
    }

    @Test
    fun itemTldrCardRendersItsBullets() {
        val item = Item(
            id = 906,
            name = "Card item",
            price = 700,
            stats = listOf("+45 Attack Damage")
        )
        composeRule.setContent {
            MLBBPlusTheme {
                ItemTldrCard(item = item, buildWinRate = 0.525f, buildCount = 3)
            }
        }

        composeRule.onNodeWithTag("item_tldr_card").assertExists()
        composeRule.onNodeWithText("• +45 Attack Damage").assertExists()
        composeRule.onNodeWithText("• In 3 measured builds · 52.5% average win rate").assertExists()
    }

    @Test
    fun trackedHeroDetailShowsTheSummaryRowAndOverviewTldr() {
        // The bundled generation carries a tracked hero with a trend series (the same fixture
        // family HeroDetailApiSourceTest relies on); the header summary is composed at the top
        // and the TLDR sits inside the lazy Overview content, so scroll it into view by tag.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val snapshot: GameDataSnapshot = loadBundledSnapshot(context)
        val hero = snapshot.heroes.first { candidate ->
            candidate.hasTrackedData && candidate.trendDays.isNotEmpty()
        }

        composeRule.setContent {
            MLBBPlusTheme {
                HeroDetailScreen(
                    hero = hero,
                    liveHeroes = snapshot.heroes.filter { it.isLive },
                    academy = snapshot.academy,
                    items = snapshot.items,
                    itemsById = snapshot.itemsById,
                    heroesById = snapshot.heroesById
                )
            }
        }

        composeRule.onNodeWithTag("hero_summary_stats").assertExists()
        composeRule.onNodeWithText("WIN RATE", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("PICK RATE", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("BAN RATE", useUnmergedTree = true).assertExists()

        composeRule.onNodeWithTag("hero_detail_list").performScrollToIndex(0)
        composeRule.onNodeWithTag("hero_detail_list")
            .performScrollToNode(hasTestTag("hero_tldr_card"))
        composeRule.onNodeWithTag("hero_tldr_card").assertExists()
    }
}

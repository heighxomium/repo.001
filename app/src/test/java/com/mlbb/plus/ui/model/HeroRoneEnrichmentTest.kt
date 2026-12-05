package com.mlbb.plus.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the Rone enrichment surface on [Hero]: the measured-rate signal that
 * replaces the old placeholder sniffing, and the optional keys that must stay
 * absent-safe so a generation downloaded before the enrichment producer ran
 * still loads.
 */
class HeroRoneEnrichmentTest {

    @Test
    fun `a measured hero reports live stats even at the placeholder values`() {
        // 50.00% / 3% / 3% is exactly what the catalogue writes for untracked heroes, so a
        // real measured row that happens to land on those numbers must not read as "no data".
        val hero = Hero(
            id = 1,
            name = "Measured",
            winRate = 0.50f,
            pickRate = 0.03f,
            banRate = 0.03f,
            hasTrackedData = true
        )

        assertTrue(hero.hasLiveStats)
    }

    @Test
    fun `an untracked hero without a rankings row still hides placeholder rates`() {
        val hero = Hero(id = 2, name = "Untracked", winRate = 0.50f, pickRate = 0.03f, banRate = 0.03f)

        assertFalse(hero.hasLiveStats)
    }

    @Test
    fun `a tracked hero with real rates reports live stats as before`() {
        val hero = Hero(id = 3, name = "Tracked", winRate = 0.512f)

        assertTrue(hero.hasLiveStats)
    }

    @Test
    fun `win rate deltas are keyed by hero id and absent when unpublished`() {
        val hero = Hero(id = 4, name = "Deltas", winRateDelta = mapOf(34 to 0.041764f, 24 to -0.04112f))

        assertEquals(0.041764f, requireNotNull(hero.winRateDeltaFor(34)), 1e-6f)
        assertEquals(-0.04112f, requireNotNull(hero.winRateDeltaFor(24)), 1e-6f)
        assertNull(hero.winRateDeltaFor(999))
    }

    @Test
    fun `enrichment keys default to absent so older generations still parse`() {
        val hero = Hero(id = 5, name = "Legacy")

        assertTrue(hero.combos.isEmpty())
        assertTrue(hero.skillOrder.isEmpty())
        assertTrue(hero.trendDays.isEmpty())
        assertTrue(hero.winRateDelta.isEmpty())
        assertEquals(0, hero.compositeRank)
        assertEquals(0, hero.winRateRank)
        assertEquals(0f, hero.metaScore, 0f)
        assertFalse(hero.lowSample)
    }

    @Test
    fun `combo and trend records keep their published values`() {
        val hero = Hero(
            id = 6,
            name = "Nolan",
            combos = listOf(HeroCombo(title = "LANING COMBOS", description = "Trade with skill 1.", skillIds = listOf(2, 1))),
            skillOrder = listOf(1, 2, 3),
            trendDays = listOf(
                HeroTrendDay(date = "2026-12-04", winRate = 0.502417f, pickRate = 0.017945f, banRate = 0.376807f)
            )
        )

        assertEquals(listOf(2, 1), hero.combos.single().skillIds)
        assertEquals(listOf(1, 2, 3), hero.skillOrder)
        assertEquals(0.502417f, hero.trendDays.single().winRate, 1e-6f)
    }

    @Test
    fun `skill metadata defaults keep existing skill lists readable`() {
        val hero = Hero(id = 7, name = "Skills", skills = listOf(HeroSkill(name = "Gauge", type = "Skill 2")))

        assertEquals(0, hero.skills.single().skillId)
        assertEquals("", hero.skills.single().cdCost)
        assertTrue(hero.skills.single().tags.isEmpty())
        assertTrue(hero.hasFullProfile.not())
    }

    @Test
    fun `skill priority labels follow the level up order, collapse repeats and drop unknown slots`() {
        // recommendlevel "3-1-1-2" means Ultimate first, then Skill 1 (repeated per level), then Skill 2.
        val hero = Hero(id = 3, name = "Priority", skillOrder = listOf(3, 1, 1, 2))

        assertEquals(listOf("Ultimate", "Skill 1", "Skill 2"), hero.skillPriorityLabels)
    }

    @Test
    fun `skill priority is empty when unpublished or only unknown slots`() {
        assertTrue(Hero(id = 4, name = "Bare").skillPriorityLabels.isEmpty())
        assertTrue(Hero(id = 5, name = "Odd", skillOrder = listOf(0, 7, -1)).skillPriorityLabels.isEmpty())
    }
}

package com.mlbb.plus.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the Academy surface: the optional per-hero keys on [Hero] (heroes/academy.json), the
 * reference/equipment lookups (academy/reference.json, academy/equipment.json) and the build-item
 * resolution rule that joins the
 * API's equipment ids to the catalogue. Everything here must stay absent-safe so a generation
 * built before scripts/build_academy_assets.py ran still loads.
 */
class HeroAcademyEnrichmentTest {

    private val reference = AcademyReference(
        version = "academy-2026-12-05",
        gameVersion = "2.1.18",
        spells = listOf(AcademySpell(id = 20100, name = "Flicker", shortDescription = "Mobility", description = "Blink.")),
        talents = listOf(AcademyTalent(id = 63020, name = "Swift", description = "Gain 10% extra Attack Speed.", tier = 1)),
        roles = listOf(AcademyRole(id = 20005, name = "Assassin", attributes = listOf("+14 Adaptive Penetration")))
    )

    private val catalogue = AcademyCatalogue(
        version = "academy-2026-12-05",
        equipment = listOf(
            AcademyEquipment(id = 3009, name = "Chastise Pauldron", typeName = "Defense", stats = listOf("+15 Physical Defense")),
            AcademyEquipment(id = 3573, name = "Demon Boots - Favor", type = "5", typeName = "Roam"),
            AcademyEquipment(id = 3561, name = "Rapid Boots- Conceal", type = "5", typeName = "Roam")
        )
    )

    private val items = listOf(
        Item(id = 3001, name = "Blade Armor"),
        Item(id = 4001, name = "Tough Boots"),
        // Same number as an Academy id for a different item: the id fallback must not run when the
        // Academy table knows the id, or this would be labelled as the build's item.
        Item(id = 3009, name = "Unrelated Thing")
    )

    @Test
    fun `academy keys default to absent so older generations still parse`() {
        val hero = Hero(id = 1, name = "Legacy")

        assertTrue(hero.academyLanes.isEmpty())
        assertTrue(hero.academyBuilds.isEmpty())
        assertTrue(hero.durationWinRate.isEmpty())
        assertNull(hero.durationTotalWinRate)
        assertEquals("", hero.durationLane)
    }

    @Test
    fun `hasLane also matches lanes published by the academy endpoint`() {
        val hero = Hero(id = 2, name = "Flex", lane = "Mid Lane", academyLanes = listOf("Jungle"))

        assertTrue(hero.hasLane("mid lane"))
        assertTrue(hero.hasLane("jungle"))
        assertFalse(hero.hasLane("Roam"))
    }

    @Test
    fun `builds carry rates and flag whether any were published`() {
        val rated = HeroAcademyBuild(lane = "Jungle", itemIds = listOf(3009), pickRate = 0.18f, winRate = 0.52f)
        val bare = HeroAcademyBuild(lane = "Jungle")

        assertTrue(rated.hasRates)
        assertFalse(bare.hasRates)
    }

    @Test
    fun `duration buckets label their window and the open ended last bucket`() {
        assertEquals("10-12m", HeroDurationBucket(minutesFrom = 10, minutesTo = 12, winRate = 0.55f).label)
        assertEquals("20m+", HeroDurationBucket(minutesFrom = 20, winRate = 0.49f).label)
    }

    @Test
    fun `reference lookups are by name ignoring case and by emblem id`() {
        assertEquals(20100, reference.spell("flicker")?.id)
        assertNull(reference.spell("Absorb"))
        assertEquals(63020, reference.talent(" Swift ")?.id)
        assertEquals(listOf("+14 Adaptive Penetration"), reference.role("assassin")?.attributes)
        assertEquals("Assassin", reference.role(20005)?.name)
        assertNull(reference.role(1))
        assertTrue(reference.isLoaded)
        assertFalse(AcademyReference().isLoaded)
    }

    @Test
    fun `catalogue lookups ignore case spaces and punctuation in names`() {
        assertEquals("Demon Boots - Favor", catalogue[3573]?.name)
        assertNull(catalogue[1])
        assertEquals(3561, catalogue.named("rapid boots - conceal")?.id)
        assertTrue(catalogue[3009]?.hasDetails == true)
        assertFalse(catalogue[3573]?.hasDetails == true)
    }

    @Test
    fun `build items resolve by the academy name first and by id only when the table lacks the id`() {
        val data = AcademyData(reference, catalogue, items)

        // 3009 is in the Academy table, so only its published name may match: nothing in the
        // catalogue is called "Chastise Pauldron", so it stays unresolved (never "Unrelated Thing").
        assertNull(data.catalogItemFor(3009))
        assertEquals("Chastise Pauldron", data.itemNameFor(3009))
        // 3001 is absent from the table: regular shop items share the game's numbering, so the id matches.
        assertEquals("Blade Armor", data.catalogItemFor(3001)?.name)
        assertEquals("Blade Armor", data.itemNameFor(3001))
        // Roam variants are named but never catalogue items.
        assertNull(data.catalogItemFor(3573))
        assertEquals("Demon Boots - Favor", data.itemNameFor(3573))
        assertNull(data.itemNameFor(424242))
    }

    @Test
    fun `build usage is keyed by catalogue item, most picked first, and averages only rated builds`() {
        val nolan = Hero(id = 122, name = "Nolan")
        val miya = Hero(id = 1, name = "Miya")
        val popular = HeroAcademyBuild(lane = "Jungle", itemIds = listOf(3001), pickRate = 0.30f, winRate = 0.52f)
        val niche = HeroAcademyBuild(lane = "Gold Lane", itemIds = listOf(3001), pickRate = 0.05f, winRate = 0.56f)
        val unrated = HeroAcademyBuild(lane = "Jungle", itemIds = listOf(3001), pickRate = 0.10f)
        val data = AcademyData(reference, catalogue, items).withBuildUsage(
            mapOf(3001 to listOf(HeroBuildUse(nolan, popular), HeroBuildUse(miya, niche), HeroBuildUse(miya, unrated)))
        )

        assertEquals(listOf("Nolan", "Miya", "Miya"), data.buildsUsing(3001).map { it.hero.name })
        assertEquals(0.54f, requireNotNull(data.buildWinRate(3001)), 1e-6f)
        assertTrue(data.buildsUsing(4001).isEmpty())
        assertNull(data.buildWinRate(4001))
        assertNotNull(data.catalogue[3573])
    }
}

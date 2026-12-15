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
 * built before support/scripts/datasets/build_academy_assets.py ran still loads.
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
    fun `build items resolve by the academy name only and never by a colliding catalogue id`() {
        val data = AcademyData(reference, catalogue, items)

        // 3009 is in the Academy table, so only its published name may match: nothing in the
        // catalogue is called "Chastise Pauldron", so it stays unresolved (never "Unrelated Thing").
        assertNull(data.catalogItemFor(3009))
        assertEquals("Chastise Pauldron", data.itemNameFor(3009))
        // 3001 is absent from the table. The id spaces are separate (academy 3001 is Malefic
        // Roar, catalogue 3001 is Blade Armor), so the number alone must resolve to nothing —
        // the old id fallback is what put Ice Queen Wand on Hanabi and a tank build on Bruno.
        assertNull(data.catalogItemFor(3001))
        assertNull(data.itemNameFor(3001))
        // Roam variants are named but never catalogue items.
        assertNull(data.catalogItemFor(3573))
        assertEquals("Demon Boots - Favor", data.itemNameFor(3573))
        assertNull(data.itemNameFor(424242))
    }

    @Test
    fun `an academy id that collides with a catalogue id resolves to the table's published item`() {
        // The reported failure shape: academy 2008 is Corrosion Scythe (a marksman item),
        // catalogue 2008 is Ice Queen Wand. The name join must win over the shared number.
        val academy = AcademyCatalogue(
            equipment = listOf(AcademyEquipment(id = 2008, name = "Corrosion Scythe"))
        )
        val items = listOf(
            Item(id = 1011, name = "Corrosion Scythe"),
            Item(id = 2008, name = "Ice Queen Wand")
        )
        val data = AcademyData(reference, academy, items)

        assertEquals(1011, data.catalogItemFor(2008)?.id)
        assertEquals("Corrosion Scythe", data.itemNameFor(2008))
        // A colliding catalogue row that no table publishes stays out of the resolution entirely.
        assertNull(AcademyData(reference, AcademyCatalogue(), items).catalogItemFor(2008))
    }

    @Test
    fun `a published catalogId wins over the name join so renames resolve to active rows`() {
        // `academy/equipment.json` carries the reviewed `catalogId` join (built once by
        // support/scripts/datasets/build_academy_assets.py). It exists so a rename upstream — Athena's Shield ->
        // Valkyrie's Shield, Floryn's Lanterns — still resolves without re-teaching the name map.
        val academy = AcademyCatalogue(
            equipment = listOf(
                AcademyEquipment(id = 3205, name = "Athena's Shield", catalogId = 3015),
                AcademyEquipment(id = 2303, name = "Magic Boots", catalogId = 5004),
                // Verified catalogId pointing at a name that differs from the catalogue row.
                AcademyEquipment(id = 10001, name = "Lantern of Hope", catalogId = 5201)
            )
        )
        val items = listOf(
            Item(id = 3015, name = "Valkyrie's Shield"),
            Item(id = 5004, name = "Magic Shoes"),
            Item(id = 5201, name = "Lantern of Hope"),
            // The stale pre-rename name must not shadow the catalogueId join.
            Item(id = 9999, name = "Athena's Shield")
        )
        val data = AcademyData(reference, academy, items)

        assertEquals(3015, data.catalogItemFor(3205)?.id)
        assertEquals(5004, data.catalogItemFor(2303)?.id)
        assertEquals(5201, data.catalogItemFor(10001)?.id)
        // Retired rows stay out of the join even when catalogId names them.
        val retired = listOf(Item(id = 3015, name = "Valkyrie's Shield", status = "retired"))
        assertNull(AcademyData(reference, academy, retired).catalogItemFor(3205))
        // The reverse lookup the item screens use resolves the same way.
        assertEquals(2303, data.equipmentFor(Item(id = 5004, name = "Magic Shoes"))?.id)
        assertNull(data.equipmentFor(Item(id = 424242, name = "Nope")))
    }

    @Test
    fun `name matching folds possessives and a standalone the`() {
        // Verified upstream spellings: the API publishes "Haas' Claws" where the wiki catalogue
        // has "Haas's Claws", and "Blade of the Heptaseas" vs "Blade of Heptaseas".
        val academy = AcademyCatalogue(
            equipment = listOf(
                AcademyEquipment(id = 3002, name = "Haas' Claws"),
                AcademyEquipment(id = 3007, name = "Blade of the Heptaseas")
            )
        )
        val items = listOf(
            Item(id = 1013, name = "Haas's Claws"),
            Item(id = 1006, name = "Blade of Heptaseas"),
            // Distinct items must not collapse into each other through the looser key.
            Item(id = 3010, name = "Queen's Wings")
        )
        val data = AcademyData(reference, academy, items)

        assertEquals(1013, data.catalogItemFor(3002)?.id)
        assertEquals(1006, data.catalogItemFor(3007)?.id)
        // The fold strips the possessive "'s" (so "Haas's" matches the API's "Haas'")…
        assertEquals(normalizeAcademyName("Haas' Claws"), normalizeAcademyName("Haas's Claws"))
        // …and a standalone "the"…
        assertEquals(normalizeAcademyName("Blade of Heptaseas"), normalizeAcademyName("Blade of the Heptaseas"))
        // …without ever merging distinct items: a different key still misses the table lookup.
        assertNull(data.catalogItemFor(3010))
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

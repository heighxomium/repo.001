package com.mlbb.plus.ui.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The typed tier/status/recipe contracts (`HeroTier.kt`, `CatalogStatus.kt`).
 *
 * Two things must hold: the typed values reproduce the string rules the screens have always
 * applied (labels, sort order, the S+ meta rule, `active` availability, the T1/T2/T3 badge), and
 * the bundled generation still parses to the same meaningful records — no tier invented, no
 * retired item promoted to active.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TypedDataContractTest {

    private lateinit var context: Context
    private lateinit var snapshot: GameDataSnapshot

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        snapshot = loadBundledSnapshot(context)
    }

    @Test
    fun heroTierKeepsThePublishedBandsTheirOrderAndTheMetaRule() {
        assertEquals(TierBand.S_PLUS, HeroTier.parse("S+").band)
        assertEquals(TierBand.S, HeroTier.parse(" s ").band)
        assertEquals("S+", HeroTier.parse("s+").display)

        assertEquals(listOf(0, 1, 2, 3, 4), TierBand.published.map { it.sortRank })
        assertEquals(
            listOf("S+", "S", "A", "B", "C"),
            TierBand.published.map { it.label }
        )

        assertTrue("isMeta is exactly the S+ band", HeroTier.parse("S+").isMeta)
        assertFalse(HeroTier.parse("S").isMeta)
        assertFalse(HeroTier.parse("A").isMeta)
    }

    @Test
    fun anUnpublishableTierLabelKeepsItsTextAndSortsLast() {
        val odd = HeroTier.parse("unknown")
        assertEquals(TierBand.UNPUBLISHED, odd.band)
        assertEquals("UNKNOWN", odd.display)
        assertEquals(5, odd.sortRank)
        assertFalse(odd.isPublished)
        assertFalse(odd.isMeta)

        // A prefix of a real band still lands in that band, as the old string rules did.
        assertEquals(TierBand.S, HeroTier.parse("SS").band)
        assertEquals(TierBand.A, HeroTier.parse("A+").band)
        assertEquals(HeroTier.DEFAULT, HeroTier.parse("A"))
    }

    @Test
    fun heroStatusKeepsTheDocumentedLiveRule() {
        assertTrue("the default status is live", Hero(id = 1, name = "Default").isLive)
        assertEquals(HeroStatusKind.LIVE, HeroStatus.parse("live").kind)

        val advanced = Hero(id = 2, name = "Advanced", status = "advanced-server-only")
        assertFalse(advanced.isLive)
        assertTrue(advanced.statusValue.isAdvancedServerOnly)

        // No case folding is applied to hero status, so an odd spelling stays visible as
        // unrecognised — and stays live, exactly as the old `!= "advanced-server-only"` did.
        val odd = Hero(id = 3, name = "Odd", status = "Advanced-Server-Only")
        assertEquals(HeroStatusKind.UNRECOGNISED, odd.statusValue.kind)
        assertTrue(odd.isLive)
        assertEquals("Advanced-Server-Only", odd.statusValue.raw)
    }

    @Test
    fun itemStatusOnlyTreatsAnExplicitActiveRowAsAvailable() {
        assertTrue(ItemStatus.parse("active").isAvailable)
        assertTrue(ItemStatus.parse("retired").isRetired)
        assertFalse(ItemStatus.parse("retired").isAvailable)
        assertFalse("an unrecognised status is not a published active row", ItemStatus.parse("").isAvailable)
        assertEquals(ItemStatusKind.UNRECOGNISED, ItemStatus.parse("stocked").kind)

        assertTrue(Item(id = 1, name = "Default").isActive)
        assertFalse(Item(id = 2, name = "Retired", status = "retired").isActive)
    }

    @Test
    fun recipeTierCarriesTheBadgeTheLabelAndTheSortRank() {
        assertEquals(RecipeTier.INTERMEDIATE, Item(id = 1, name = "Boots", tier = "Tier 2").recipeTierValue)
        assertEquals("T2", Item(id = 1, name = "Boots", tier = "Tier 2").recipeTierBadge)
        assertEquals("Tier 2", Item(id = 1, name = "Boots", tier = "Tier 2").recipeTierText)

        assertEquals(RecipeTier.FINISHED, Item(id = 2, name = "Legend", tier = "A").recipeTierValue)
        assertEquals("T3", Item(id = 2, name = "Legend", tier = "A").recipeTierBadge)

        assertEquals(RecipeTier.BASE, Item(id = 3, name = "Dagger", recipeTier = 1).recipeTierValue)
        assertEquals("T1", Item(id = 3, name = "Dagger", recipeTier = 1).recipeTierBadge)

        // Blessings, specials and consumables are untiered: no badge, and they sort last.
        assertEquals(RecipeTier.UNTIERED, Item(id = 4, name = "Blessing", tier = "Blessing").recipeTierValue)
        assertEquals(RecipeTier.UNTIERED, Item(id = 5, name = "Special", tier = "Special").recipeTierValue)
        assertEquals(
            RecipeTier.UNTIERED,
            Item(id = 6, name = "Potion", category = "Consumable", tier = "A").recipeTierValue
        )
        assertNull(Item(id = 4, name = "Blessing", tier = "Blessing").recipeTierBadge)
        assertNull(Item(id = 4, name = "Blessing", tier = "Blessing").recipeTierText)

        assertEquals(listOf(1, 2, 3, 4), listOf(RecipeTier.BASE, RecipeTier.INTERMEDIATE, RecipeTier.FINISHED, RecipeTier.UNTIERED).map { it.sortRank })
        // A level outside 0..3 (an absent -1 from an older generation) reads as untiered.
        assertEquals(RecipeTier.UNTIERED, RecipeTier.of(-1))
        assertEquals(RecipeTier.UNTIERED, RecipeTier.of(9))
    }

    @Test
    fun everyBundledHeroCarriesAPublishedTierAndTheSameTextTheScreensAlwaysShowed() {
        assertTrue(snapshot.heroes.isNotEmpty())
        snapshot.heroes.forEach { hero ->
            assertTrue("${hero.name}: unpublished tier '${hero.tier}'", hero.tierValue.isPublished)
            assertEquals(hero.tier.trim().uppercase(), hero.tierValue.display)
            assertEquals(hero.tier == "S+", hero.tierValue.isMeta)
            // Parity with the two string rules the Heroes list applied before the band existed.
            assertEquals(legacyNormalizedTier(hero.tier), hero.tierValue.display)
            assertEquals(legacyTierRank(hero.tier), hero.tierValue.sortRank)
        }
        // The producer's vocabulary is exactly the five bands the filter offers.
        assertTrue(
            snapshot.heroes.map { it.tierValue.band }.toSet()
                .all { it in TierBand.published }
        )
    }

    @Test
    fun typedBandsReproduceTheStringRulesForEdgeCaseLabels() {
        listOf("", " ", "s+", "S-", "SS", "a", "B+", "c", "D", "S+", "unpublished").forEach { label ->
            val typed = HeroTier.parse(label)
            assertEquals("display for '$label'", legacyNormalizedTier(label), typed.display)
            assertEquals("sort rank for '$label'", legacyTierRank(label), typed.sortRank)
        }
    }

    @Test
    fun everyBundledItemKeepsItsCatalogueAvailability() {
        assertTrue(snapshot.items.isNotEmpty())
        snapshot.items.forEach { item ->
            assertEquals(item.status == "active", item.isActive)
            assertEquals(item.status == "retired", item.statusValue.isRetired)
            // The badge stays the shop chevron, never a hero-style grade: same text as the
            // resolved level produced before RecipeTier existed.
            assertEquals("${item.name} badge", legacyBadge(item), item.recipeTierBadge)
            assertEquals("${item.name} label", legacyLabel(item), item.recipeTierText)
            assertTrue("${item.name}: ${item.recipeTierValue}", item.recipeTierValue.level in 0..3)
        }
        // Retired rows stay in the catalogue for id stability but are not available.
        assertTrue(snapshot.items.any { it.statusValue.isRetired })
        assertTrue(snapshot.items.none { it.statusValue.kind == ItemStatusKind.UNRECOGNISED })
    }

    /** The string rule the Heroes list used to group tiers into bands. */
    private fun legacyNormalizedTier(tier: String): String {
        val t = tier.trim().uppercase()
        return when {
            t.startsWith("S+") -> "S+"
            t.startsWith("S") -> "S"
            t.startsWith("A") -> "A"
            t.startsWith("B") -> "B"
            t.startsWith("C") -> "C"
            else -> t
        }
    }

    /** The string rule the Heroes list used to sort tiers. */
    private fun legacyTierRank(tier: String): Int {
        val t = tier.trim().uppercase()
        return when {
            t.startsWith("S+") -> 0
            t.startsWith("S") -> 1
            t.startsWith("A") -> 2
            t.startsWith("B") -> 3
            t.startsWith("C") -> 4
            else -> 5
        }
    }

    /** The badge text the resolved recipe level produced before [RecipeTier] existed. */
    private fun legacyBadge(item: Item): String? =
        item.resolvedRecipeTier.takeIf { it in 1..3 }?.let { "T$it" }

    private fun legacyLabel(item: Item): String? =
        item.resolvedRecipeTier.takeIf { it in 1..3 }?.let { "Tier $it" }

    @Test
    fun liveHeroListsReadTheTypedStatus() {
        val live = snapshot.heroes.filter { it.isLive }
        assertEquals(live, snapshot.heroes.filter { it.statusValue.isLive })
        assertEquals(
            snapshot.heroes.filter { it.statusValue.isAdvancedServerOnly },
            snapshot.heroes.filterNot { it.isLive }
        )
    }
}

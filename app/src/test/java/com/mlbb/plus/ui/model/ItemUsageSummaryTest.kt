package com.mlbb.plus.ui.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Usage tab's grouping contract (`ItemUsageSummary.kt`).
 *
 * The Academy publishes up to three builds per hero per lane, so `buildsUsing(itemId)` holds
 * several [HeroBuildUse] entries for the same `(lane, hero.id)`. The pre-fix screen keyed its
 * `LazyRow` by `"<lane>:<hero.id>"`, which made Compose throw
 * `IllegalArgumentException: Key "<lane>:<heroId>" was already used` on 119 item/lane bands
 * (Glowing Wand · Mid Lane: 61 uses, 27 heroes). Grouping guarantees the key is unique.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ItemUsageSummaryTest {

    @Before
    fun loadBundle() {
        GameData.load(ApplicationProvider.getApplicationContext<Context>())
    }

    private fun hero(id: Int, name: String = "Hero $id") = Hero(id = id, name = name)

    private fun build(
        lane: String,
        itemIds: List<Int> = emptyList(),
        pickRate: Float = 0f,
        winRate: Float = 0f
    ) = HeroAcademyBuild(lane = lane, itemIds = itemIds, pickRate = pickRate, winRate = winRate)

    private fun use(heroId: Int, lane: String, pickRate: Float = 0f, winRate: Float = 0f) =
        HeroBuildUse(
            hero = hero(heroId),
            build = build(lane = lane, pickRate = pickRate, winRate = winRate)
        )

    private fun keysOf(grouped: Map<String, List<HeroLaneBuildSummary>>): List<String> =
        grouped.flatMap { (lane, summaries) -> summaries.map { "$lane:${it.hero.id}" } }

    @Test
    fun `duplicate hero lane uses collapse into one summary so the lazy row key is unique`() {
        // Three same-lane builds for one hero containing the item — the exact shape that
        // crashed the pre-fix screen (each use contributed its own tile under one key).
        val uses = listOf(
            use(heroId = 7, lane = "Mid Lane", pickRate = 0.10f, winRate = 0.52f),
            use(heroId = 7, lane = "Mid Lane", pickRate = 0.05f, winRate = 0.48f),
            use(heroId = 7, lane = "Mid Lane", pickRate = 0.02f, winRate = 0.44f)
        )

        val grouped = groupBuildUsesByLane(uses)
        val keys = keysOf(grouped)

        assertEquals(listOf("Mid Lane:7"), keys)
        assertEquals(keys.size, keys.distinct().size)
        val summary = grouped.getValue("Mid Lane").single()
        assertEquals(3, summary.builds.size)
        assertEquals(0.10f, summary.topPickRate, 0.0001f)
    }

    @Test
    fun `every lane band of the shipped bundle yields distinct keys`() {
        // Regression for the reported crash: 119+ (item, lane) bands carried duplicate
        // keys on the bundled generation. The grouping invariant must hold for all of them.
        val duplicateBands = mutableListOf<Pair<String, Int>>()
        GameData.items
            .filter { it.status == "active" }
            .forEach { item ->
                val uses = GameData.academy.buildsUsing(item.id)
                if (uses.isEmpty()) return@forEach
                val keys = keysOf(groupBuildUsesByLane(uses))
                if (keys.size != keys.distinct().size) duplicateBands += item.name to item.id
            }

        assertTrue(
            "duplicate LazyRow keys would crash Compose for: $duplicateBands",
            duplicateBands.isEmpty()
        )
    }

    @Test
    fun `a hero's builds group per lane and lanes sort alphabetically with any lane last`() {
        val uses = listOf(
            use(1, "Roam"),
            use(1, "Mid Lane"),
            use(2, "Mid Lane"),
            use(3, "   ") // blank upstream lane groups under "Any lane"
        )

        assertEquals(
            listOf("Any lane", "Mid Lane", "Roam"),
            groupBuildUsesByLane(uses).keys.toList()
        )
        // Within a lane: highest top pick rate first, ties by hero id for determinism.
        assertEquals(listOf(1, 2), groupBuildUsesByLane(uses).getValue("Mid Lane").map { it.hero.id })
    }

    @Test
    fun `tiles order by the hero's best build pick rate`() {
        val uses = listOf(
            use(heroId = 1, lane = "Mid Lane", pickRate = 0.02f),
            use(heroId = 2, lane = "Mid Lane", pickRate = 0.20f),
            use(heroId = 3, lane = "Mid Lane", pickRate = 0.05f)
        )

        assertEquals(
            listOf(2, 3, 1),
            groupBuildUsesByLane(uses).getValue("Mid Lane").map { it.hero.id }
        )
    }

    @Test
    fun `win rate is weighted by pick rate and skips unrated builds`() {
        val rated = listOf(
            build(lane = "Mid Lane", pickRate = 0.30f, winRate = 0.60f),
            build(lane = "Mid Lane", pickRate = 0.10f, winRate = 0.40f)
        )
        // 0.30*0.60 + 0.10*0.40 = 0.22 over 0.40 weight -> 0.55
        assertEquals(0.55f, pickWeightedWinRate(rated)!!, 0.0001f)

        val withUnrated = rated + build(lane = "Mid Lane", pickRate = 0.90f, winRate = 0f)
        assertEquals(0.55f, pickWeightedWinRate(withUnrated)!!, 0.0001f)

        assertNull(pickWeightedWinRate(listOf(build(lane = "Mid Lane"))))
        assertNull(pickWeightedWinRate(emptyList()))
    }

    @Test
    fun `zero pick rates fall back to the simple mean`() {
        val unweighted = listOf(
            build(lane = "Mid Lane", winRate = 0.60f),
            build(lane = "Mid Lane", winRate = 0.40f)
        )
        assertEquals(0.50f, pickWeightedWinRate(unweighted)!!, 0.0001f)
    }
}

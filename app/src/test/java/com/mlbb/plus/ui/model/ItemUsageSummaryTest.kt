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

    private lateinit var dataSnapshot: GameDataSnapshot

    @Before
    fun loadBundle() {
        dataSnapshot = loadBundledSnapshot(ApplicationProvider.getApplicationContext<Context>())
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
    fun `multiple same lane builds per hero collapse into one tile across the whole bundle`() {
        // Regression for the reported crash. The Academy really does publish several builds
        // per hero per lane — e.g. hero 95's three EXP-lane builds all contain 2013/2208 —
        // so `buildsUsing` holds repeated `(lane, hero.id)` pairs on 120 item/lane bands.
        //
        // Grouping must collapse those into ONE tile per hero per lane: that is what makes
        // the `LazyRow` key unique. It must also never drop a use while doing it, so every
        // item's build total is preserved exactly. (An item whose build total equals its key
        // count simply had no duplicates to collapse — also fine.)
        val itemsWithRepeats = mutableListOf<Int>()
        val duplicateKeys = mutableListOf<Pair<String, Int>>()
        val lostUses = mutableListOf<Pair<String, Int>>()
        dataSnapshot.items
            .filter { it.status == "active" }
            .forEach { item ->
                val uses = dataSnapshot.academy.buildsUsing(item.id)
                if (uses.isEmpty()) return@forEach
                if (uses.size > uses.map { usageLaneLabel(it.build.lane) to it.hero.id }.distinct().size) {
                    itemsWithRepeats += item.id
                }
                val keys = keysOf(groupBuildUsesByLane(uses))
                if (keys.size != keys.distinct().size) duplicateKeys += item.name to item.id
                val groupedBuilds = groupBuildUsesByLane(uses).values.sumOf { summaries ->
                    summaries.sumOf { it.builds.size }
                }
                if (groupedBuilds != uses.size) lostUses += item.name to item.id
            }

        assertTrue(
            "fixture assumption: the bundled generation must contain a hero with several " +
                "same-lane builds containing one item",
            itemsWithRepeats.isNotEmpty()
        )
        assertTrue("duplicate LazyRow keys would crash Compose for: $duplicateKeys", duplicateKeys.isEmpty())
        assertTrue("grouping must not drop a measured use: $lostUses", lostUses.isEmpty())
    }

    @Test
    fun `repeats collapse one tile per hero without changing the build total`() {
        // Two Mid Lane builds for hero 7, one each for heroes 1 (Mid Lane) and 2 (Roam).
        val uses = listOf(
            use(heroId = 7, lane = "Mid Lane", pickRate = 0.10f, winRate = 0.52f),
            use(heroId = 7, lane = "Mid Lane", pickRate = 0.05f, winRate = 0.48f),
            use(heroId = 1, lane = "Mid Lane", pickRate = 0.20f, winRate = 0.50f),
            use(heroId = 2, lane = "Roam", pickRate = 0.03f, winRate = 0.47f)
        )

        val grouped = groupBuildUsesByLane(uses)

        // Four uses across three distinct (lane, hero) keys: exactly one collapse, no loss.
        assertEquals(3, keysOf(grouped).size)
        assertEquals(uses.size, grouped.values.sumOf { lane -> lane.sumOf { it.builds.size } })
        assertEquals(2, grouped.getValue("Mid Lane").size)
        assertEquals(2, grouped.getValue("Mid Lane").first { it.hero.id == 7 }.builds.size)
    }

    @Test
    fun `a hero's builds group per lane and lanes sort alphabetically with any lane last`() {
        val uses = listOf(
            use(1, "Roam"),
            use(1, "Mid Lane"),
            use(2, "Mid Lane"),
            use(3, "   ") // blank upstream lane groups under "Any lane"
        )

        // Normal lanes alphabetically, then the blank-lane bucket.
        assertEquals(
            listOf("Mid Lane", "Roam", "Any lane"),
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

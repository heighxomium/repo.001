package com.mlbb.plus.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameData
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The bundled hero catalogue is the one file a machine writes, and the app
// reads several invariants out of it. These tests hold the app to the same
// rules the refresh pipeline holds the file to, so a bad refresh fails here
// rather than showing a hero without numbers or a "meta heroes" card that
// disagrees with the tiers.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HeroMetaSnapshotTest {

    private lateinit var context: Context
    private lateinit var root: JSONObject

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        GameData.load(context)
        root = JSONObject(context.assets.open("heroes.json").bufferedReader().use { it.readText() })
    }

    @Test
    fun `every hero carries measured rates`() {
        val heroes = GameData.heroes
        assertTrue("Expected bundled heroes", heroes.isNotEmpty())
        val unmeasured = heroes.filter { !it.hasLiveStats }.map { it.name }
        assertTrue("Heroes without measured rates: $unmeasured", unmeasured.isEmpty())
    }

    @Test
    fun `the meta flag follows the S plus tier`() {
        GameData.heroes.forEach { hero ->
            if (hero.tier == "S+") {
                assertTrue("${hero.name} is S+ and should be a meta hero", hero.isMeta)
            } else {
                assertFalse("${hero.name} is ${hero.tier} and should not be a meta hero", hero.isMeta)
            }
        }
    }

    @Test
    fun `the tier distribution matches the snapshot that was published`() {
        val declared = root.getJSONObject("tierSnapshot").getJSONObject("counts")
        val actual = GameData.heroes.groupingBy { it.tier }.eachCount()
        var declaredCount = 0
        declared.keys().asSequence().forEach { tier ->
            assertEquals(
                "Tier $tier count",
                declared.getInt(tier),
                actual[tier] ?: 0
            )
            declaredCount += declared.getInt(tier)
        }
        assertEquals("Heroes counted", declaredCount, GameData.heroes.size)
    }

    @Test
    fun `the catalogue carries the credit and the non affiliation line`() {
        val source = root.getString("source")
        assertTrue(
            "The data credit is missing from the catalogue source",
            source.contains("Data from Rone Arena API. Game data © Moonton.")
        )
        assertTrue(
            "The non-affiliation line is missing from the catalogue source",
            source.contains("not affiliated with")
        )
    }

    @Test
    fun `the snapshot declares when it was measured`() {
        val meta = root.getJSONObject("_meta")
        assertTrue("The snapshot has no data version", meta.getString("dataVersion").isNotBlank())
        assertEquals("2.2.23", meta.getString("gamePatch"))
    }
}

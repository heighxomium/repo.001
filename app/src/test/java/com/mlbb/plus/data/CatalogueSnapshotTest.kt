package com.mlbb.plus.data

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameData
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.widgets.loadGuide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The catalogue is read as one value and published in one write. These tests check that the
 * lookups agree with the lists they come from, that a publish from a background thread lands
 * on the main thread, and that the two guide parsers read the bundled guides the same way.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CatalogueSnapshotTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // Start from the files on disk now, not from whatever an earlier test left behind.
        GameData.publish(GameData.prepare(context))
    }

    @Test
    fun `a prepared catalogue agrees with its own lists`() {
        val catalogue = GameData.prepare(context)

        assertTrue("Expected bundled heroes", catalogue.heroes.isNotEmpty())
        assertEquals(catalogue.heroes.size, catalogue.heroesById.size)
        assertEquals(catalogue.items.size, catalogue.itemsById.size)
        assertTrue(catalogue.heroes.all { catalogue.heroesById[it.id] != null })
        assertTrue(catalogue.loaded)
    }

    @Test
    fun `the guide index covers every bundled guide pick`() {
        var picks = 0
        for (role in RoleTypes.roles) {
            GameData.guides[role]?.types?.forEach { type ->
                type.heroes.mapNotNull { it.heroId }.forEach { heroId ->
                    picks++
                    assertTrue(
                        "Hero $heroId is picked in $role but has no guide reference",
                        GameData.guideRefsForHero(heroId).isNotEmpty()
                    )
                }
            }
        }
        assertTrue("Expected at least one linked guide pick", picks > 0)
    }

    @Test
    fun `a publish from a background thread lands on the main thread`() {
        val catalogue = GameData.prepare(context)

        val worker = Thread { GameData.publish(catalogue) }
        worker.start()
        worker.join()
        shadowOf(Looper.getMainLooper()).idle()

        assertSame(catalogue.heroes, GameData.heroes)
        assertSame(catalogue.heroesById, GameData.heroesById)
    }

    @Test
    fun `a reload replaces the catalogue and bumps the revision`() {
        val before = GameData.revision
        GameData.reload(context)

        assertEquals(before + 1, GameData.revision)
        assertTrue(GameData.isLoaded)
    }

    @Test
    fun `the screen and overlay guide parsers list the same types for every role`() {
        for (role in RoleTypes.roles) {
            val overlay = loadGuide(context, role)
            val screen = GameData.guides[role]
            assertNotNull("No screen guide for $role", screen)
            assertTrue("No overlay plans for $role", overlay.plans.isNotEmpty())
            assertEquals(
                "Guide types differ for $role",
                screen!!.types.map { it.id },
                overlay.plans.map { it.id }
            )
        }
    }
}

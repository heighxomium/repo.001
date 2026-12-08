package com.mlbb.plus.ui.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GameDataSnapshotTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun publishedSnapshotKeepsRecordsAndDerivedIndexesTogether() {
        GameData.load(context)
        val snapshot = GameData.snapshot

        assertTrue(snapshot.isLoaded)
        assertSame(snapshot.heroes, GameData.heroes)
        assertSame(snapshot.items, GameData.items)
        assertEquals(snapshot.heroes.map { it.id }.toSet(), snapshot.heroesById.keys)
        assertEquals(snapshot.items.map { it.id }.toSet(), snapshot.itemsById.keys)
        snapshot.heroes.forEach { hero ->
            assertSame(hero, snapshot.heroesById[hero.id])
        }
        snapshot.items.forEach { item ->
            assertSame(item, snapshot.itemsById[item.id])
        }
        snapshot.heroesByCoreItem.forEach { (itemId, heroes) ->
            heroes.forEach { hero ->
                assertTrue("${hero.name} must index item $itemId", hero.coreItems.any { it.itemId == itemId })
            }
        }
    }

    @Test
    fun loadIsIdempotentAfterPublishingACompleteSnapshot() {
        GameData.load(context)
        val published = GameData.snapshot

        GameData.load(context)

        assertSame(published, GameData.snapshot)
    }
}

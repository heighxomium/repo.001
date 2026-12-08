package com.mlbb.plus.ui.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun repositoryPublishesRecordsAndDerivedIndexesTogether() {
        val repository: GameDataRepository = AssetGameDataRepository()
        repository.load(context)
        val snapshot = repository.snapshot

        assertTrue(snapshot.isLoaded)
        assertSame(snapshot.heroes, repository.snapshot.heroes)
        assertSame(snapshot.items, repository.snapshot.items)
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
        val repository = AssetGameDataRepository()
        repository.load(context)
        val published = repository.snapshot

        repository.load(context)

        assertSame(published, repository.snapshot)
    }

    @Test
    fun repositoryInstancesDoNotSharePublishedState() {
        val loadedRepository = AssetGameDataRepository()
        val untouchedRepository = AssetGameDataRepository()

        loadedRepository.load(context)

        assertTrue(loadedRepository.snapshot.isLoaded)
        assertFalse(untouchedRepository.snapshot.isLoaded)
    }

    @Test
    fun compatibilityFacadeDelegatesToItsDefaultRepository() {
        GameData.load(context)
        val snapshot = GameData.snapshot

        assertTrue(snapshot.isLoaded)
        assertSame(snapshot.heroes, GameData.heroes)
        assertSame(snapshot.items, GameData.items)
    }
}

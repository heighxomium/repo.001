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
import com.mlbb.plus.ui.widgets.defaultPlanId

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
    fun guideSnapshotIncludesOverlayTimelineObjectivesTimersAndSpellDefaults() {
        val repository: GameDataRepository = AssetGameDataRepository()
        repository.load(context)
        val roam = repository.snapshot.guides.getValue("Roam")
        val initiator = roam.type("initiator") ?: error("Roam initiator type missing")

        assertEquals("initiator", defaultPlanId(roam, "initiator"))
        assertEquals("initiator", defaultPlanId(roam, "Initiator"))
        assertTrue(initiator.steps.isNotEmpty())
        assertEquals(0, initiator.steps.first().startSeconds)
        assertTrue(initiator.steps.first().description.isNotBlank())
        assertTrue(initiator.steps.first().objectiveContest.isNotBlank())
        assertTrue(initiator.objectiveTemplates.turtleContest.isNotBlank())
        assertTrue(initiator.objectiveTemplates.lordTrade.isNotBlank())
        assertEquals(4, roam.objectiveTimers.turtleMax)
        assertEquals(480, roam.objectiveTimers.convertAt)
        assertEquals("Flicker", roam.spellDefaults["ROAM"])
        assertTrue(roam.spells.any { it.name == "Flicker" && it.cooldownSeconds > 0 })
    }

    /**
     * The Turtle cap, the objective timers and the battle-spell table are facts about the
     * map and the game, not about a lane — and the overlay reads them per lane, so a drift
     * changes what the tracker counts depending on the role the player picked. Four lanes
     * carried the pre-audit cap of 3 against Roam's audited 4 until 2026-12-09. This is the
     * app-side twin of the guide shared-facts rule in support/scripts/validation/validate_assets.py.
     */
    @Test
    fun everyLaneGuideAgreesOnTheSharedObjectiveAndSpellFacts() {
        val repository: GameDataRepository = AssetGameDataRepository()
        repository.load(context)
        val guides = repository.snapshot.guides
        assertEquals(5, guides.size)

        val roam = guides.getValue("Roam")
        val roamCooldowns = roam.spells.map { it.name to it.cooldownSeconds }
        guides.forEach { (role, guide) ->
            assertEquals("$role turtle cap", roam.objectiveTimers.turtleMax, guide.objectiveTimers.turtleMax)
            assertEquals("$role turtle first spawn", roam.objectiveTimers.turtleFirst, guide.objectiveTimers.turtleFirst)
            assertEquals("$role turtle respawn", roam.objectiveTimers.turtleRespawn, guide.objectiveTimers.turtleRespawn)
            assertEquals("$role no new turtle after", roam.objectiveTimers.noNewTurtleAfter, guide.objectiveTimers.noNewTurtleAfter)
            assertEquals("$role convert at", roam.objectiveTimers.convertAt, guide.objectiveTimers.convertAt)
            assertEquals("$role lord respawn early", roam.objectiveTimers.lordRespawnEarly, guide.objectiveTimers.lordRespawnEarly)
            assertEquals("$role lord respawn late", roam.objectiveTimers.lordRespawnLate, guide.objectiveTimers.lordRespawnLate)
            assertEquals("$role lord evolves at", roam.objectiveTimers.lordEvolveAt, guide.objectiveTimers.lordEvolveAt)
            assertEquals("$role spell cooldowns", roamCooldowns, guide.spells.map { it.name to it.cooldownSeconds })
            assertEquals("$role spell defaults", roam.spellDefaults, guide.spellDefaults)
        }
        assertEquals(4, roam.objectiveTimers.turtleMax)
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
        assertSame(snapshot.guides, GameData.currentGuides())
    }
}

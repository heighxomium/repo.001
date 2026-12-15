package com.mlbb.plus.ui.model

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The dataset has to *appear*, not merely be on disk.
 *
 * Both halves of that were broken in the same way: the app composed a snapshot value that could
 * not change under it. `MainActivity` defers the load to the first approved access emission, so the
 * frame that sees the approval is composed while the parse is still running; the composition had
 * taken an empty snapshot and memoised it against `access`, which never changes again. Home then
 * drew its "no data" states -- on a fresh launch, after signing in, and after applying a newly
 * installed generation -- with a complete dataset sitting in `assets/` or `filesDir/`.
 *
 * These tests put a composition in front of the real classes and move them the way production
 * does: unlock first, publish second.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SnapshotObservationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val loaded = GameDataSnapshot(
        heroes = listOf(Hero(id = 1, name = "Test Hero"), Hero(id = 2, name = "Second Hero")),
        items = listOf(Item(id = 1, name = "Test Item")),
        isLoaded = true
    )

    @Test
    fun aCompositionFollowsTheLoadThatFinishesAfterTheUnlock() {
        val repository = AssetGameDataRepository()
        val gate = GameDataSnapshotGate { repository.snapshot }
        composeRule.setContent {
            Text("heroes=${gate.snapshotForComposition().heroes.size}")
        }
        // Locked: an empty snapshot, exactly what a screen composes before the server answers.
        composeRule.onNodeWithText("heroes=0").assertExists()

        // The approval lands. The load starts here and has not finished, so the number must not
        // change yet -- but the composition must be listening now.
        composeRule.runOnIdle { gate.setUnlocked(true) }
        composeRule.onNodeWithText("heroes=0").assertExists()

        // The parse finishes and publishes. This is the frame that used to stay empty forever.
        composeRule.runOnIdle { repository.publish(loaded) }
        composeRule.onNodeWithText("heroes=2").assertExists()
    }

    @Test
    fun applyingAGenerationReplacesWhatTheCompositionIsShowing() {
        // The "apply now" path: invalidate drops the published snapshot, the reload publishes the
        // new generation, and the screens follow without a restart.
        val repository = AssetGameDataRepository()
        val gate = GameDataSnapshotGate { repository.snapshot }
        gate.setUnlocked(true)
        repository.publish(loaded)
        composeRule.setContent {
            Text("heroes=${gate.snapshotForComposition().heroes.size}")
        }
        composeRule.onNodeWithText("heroes=2").assertExists()

        composeRule.runOnIdle {
            repository.invalidate()
            gate.setUnlocked(true)
        }
        composeRule.onNodeWithText("heroes=0").assertExists()

        composeRule.runOnIdle {
            repository.publish(loaded.copy(heroes = loaded.heroes + Hero(id = 3, name = "Third Hero")))
        }
        composeRule.onNodeWithText("heroes=3").assertExists()
    }

    @Test
    fun theDocumentedContractStillHoldsForReadersOutsideAComposition() {
        // The observers above must not change what a plain reader sees: locked hands out the empty
        // value, unlocked hands out the live one, and the module-level empty snapshot stays the
        // same object a never-loaded app compares against.
        val repository = AssetGameDataRepository()
        val gate = GameDataSnapshotGate { repository.snapshot }
        assertFalse(gate.mayRenderDatasetContent())
        assertEquals(EmptyGameDataSnapshot, gate.snapshotForComposition())

        gate.setUnlocked(true)
        assertTrue(gate.mayRenderDatasetContent())
        assertFalse("nothing has been loaded yet", gate.snapshotForComposition().isLoaded)

        repository.publish(loaded)
        assertTrue(gate.mayRenderDatasetContent())
        assertEquals(2, gate.liveSnapshot().heroes.size)
        assertEquals(2, gate.snapshotForComposition().heroes.size)
    }
}

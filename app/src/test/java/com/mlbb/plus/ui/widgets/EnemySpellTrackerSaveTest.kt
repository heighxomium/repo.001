package com.mlbb.plus.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The battle-spell tracker keeps its state in a Bundle across rotation and process death.
 * [restoreTrackedSpells] is the only reader of that storage, so it is the only place a
 * bad row can turn into a crash inside composition.
 *
 * Rows are encoding loosely on purpose: `listOf<Any?>` is spelled out at every call site
 * because a mixed list otherwise infers `List<Comparable<*>?>` and stops being the thing
 * under test.
 */
class EnemySpellTrackerSaveTest {

    private fun encode(lanes: List<TrackedLaneSpell>): List<Any?> = lanes.flatMap {
        listOf<Any?>(it.lane, it.spell.name, it.spell.cooldownSeconds, it.usedAtSeconds ?: -1)
    }

    @Test
    fun roundTripsThroughTheSaveFormat() {
        val original = listOf(
            TrackedLaneSpell("EXP Lane", TrackedSpell("Flicker", 120), usedAtSeconds = 30),
            TrackedLaneSpell("Roam", TrackedSpell("Aegis", 75), usedAtSeconds = null)
        )

        assertEquals(original, restoreTrackedSpells(encode(original)))
    }

    @Test
    fun notUsedYetIsRestoredAsNull() {
        val restored = restoreTrackedSpells(listOf<Any?>("Mid Lane", "Flameshot", 50, -1))

        assertEquals(1, restored.size)
        assertEquals(null, restored.first().usedAtSeconds)
    }

    @Test
    fun usedAtZeroIsKept() {
        // 0 is a real timestamp for a spell fired at match start; only -1 means "unused".
        val restored = restoreTrackedSpells(listOf<Any?>("Jungle", "Retribution", 35, 0))

        assertEquals(0, restored.first().usedAtSeconds)
    }

    @Test
    fun wrongTypesAreDroppedInsteadOfThrown() {
        // A row saved by an older build, or a mangled Bundle, must not reach a cast.
        assertEquals(
            emptyList<TrackedLaneSpell>(),
            restoreTrackedSpells(listOf<Any?>(42, 43, 44, 45))
        )
        assertEquals(
            emptyList<TrackedLaneSpell>(),
            restoreTrackedSpells(listOf<Any?>("Roam", null, 75, -1))
        )
        assertEquals(
            emptyList<TrackedLaneSpell>(),
            restoreTrackedSpells(listOf<Any?>("Roam", "Aegis", "75", -1))
        )
    }

    @Test
    fun truncatedRowIsDroppedAndGoodRowsSurvive() {
        val saved = listOf<Any?>(
            "EXP Lane", "Flicker", 120, 30,
            "Roam", "Aegis" // truncated by a partial write
        )

        val restored = restoreTrackedSpells(saved)

        assertEquals(1, restored.size)
        assertEquals("Flicker", restored.first().spell.name)
    }

    @Test
    fun emptyAndJunkInputRestoreToNothing() {
        assertTrue(restoreTrackedSpells(emptyList()).isEmpty())
        assertTrue(restoreTrackedSpells(listOf<Any?>("only", "four", "is", "a", "row")).isEmpty())
    }
}

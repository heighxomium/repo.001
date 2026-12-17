package com.mlbb.plus.ui.widgets

import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideObjectiveTimers
import java.util.Locale

// Low-distraction knobs: tweak these first.
internal const val IDLE_FADE_MS = 4_000L       // no touch for this long -> fade
internal const val EXPANDED_IDLE_MS = 10_000L  // longer grace when you expanded to read
internal const val IDLE_ALPHA = 0.35f          // idle alpha for the card chrome, controls and guide text; the two timers and the spell cells never dim
internal const val URGENT_SECONDS = 10         // objective turns gold/red + wakes at <= this
internal const val GAME_CLOCK_MAX_SECONDS = 18 * 60  // the overlay timer stops at 18:00

// Role -> display/log label only; guide data itself comes from the repository snapshot.
internal fun guideAssetFor(role: String): String = "${role.lowercase(Locale.ROOT)}_guide.json"

// Launcher passes the guide TYPE ID; older launches may still carry the visible short label.
internal fun defaultPlanId(guide: GuideFile?, roleType: String): String =
    guide?.types?.firstOrNull { it.id.equals(roleType, ignoreCase = true) }?.id
        ?: guide?.types?.firstOrNull { it.shortLabel.equals(roleType, ignoreCase = true) }?.id
        ?: guide?.types?.firstOrNull()?.id.orEmpty()

internal enum class ObjectiveType { TURTLE, LORD }

internal data class ObjectiveStatus(
    val type: ObjectiveType,
    val count: Int,
    val isAlive: Boolean,
    val secondsUntil: Int
) {
    val label: String get() = if (type == ObjectiveType.TURTLE) "Turtle" else "Lord"
}

internal data class ObjectiveSnapshot(
    val turtleSlain: Int,
    val lordSlain: Int,
    val lastSlainAt: Int?,
    val lastSlainWasLord: Boolean
)

internal fun formatGameTime(seconds: Int): String {
    val safeSeconds = seconds.coerceAtLeast(0)
    return "%02d:%02d".format(Locale.ROOT, safeSeconds / 60, safeSeconds % 60)
}

/**
 * Computes the next objective using game time and manually recorded slain events.
 * Before the first Turtle kill, the known schedule is used; subsequent objective
 * respawns are based on the time the player marked the last objective slain.
 * All numbers come from the guide's meta.objective_timers (see [GuideObjectiveTimers]).
 */
internal fun computeObjective(
    elapsedSeconds: Int,
    turtleSlain: Int,
    lordSlain: Int,
    lastSlainAt: Int?,
    // Redundant by invariant, kept for call-site clarity: the slain button sets
    // `lastSlainWasLord = !isTurtle` and increments `lordSlain` in the same click
    // (and undo/reset restore both together), so lastSlainWasLord == true always
    // implies lordSlain > 0 — which is handled by the first branch below and never
    // needs this flag. It IS used for the slain label ("Lord slain" vs "Turtle
    // slain"). Do not add a branch here that reads it without re-checking that
    // invariant.
    @Suppress("UnusedParameter")
    lastSlainWasLord: Boolean = false,
    timers: GuideObjectiveTimers = GuideObjectiveTimers()
): ObjectiveStatus {
    // Wiki: "First Lord will appear exactly 2 min after last Turtle slain.
    // E.g. last Turtle 7:45 -> Lord 9:45." + "Turtle not slain after 8:00
    // turns into Lord if no damage for 5s." + "No Turtle if last slain after 6:00."
    // So: Turtle 7:30 -> Lord 9:30, NOT 8:00. Lord only at 8:00 if Turtle
    // was never killed / still alive at 8:00 (it converts).
    if (lordSlain > 0) {
        // Lord already slain once: respawn 180s before the evolve time (18:00), 120s after it.
        val slainAt = lastSlainAt ?: elapsedSeconds
        val nextSpawn = slainAt + if (slainAt < timers.lordEvolveAt) timers.lordRespawnEarly else timers.lordRespawnLate
        return ObjectiveStatus(
            type = ObjectiveType.LORD,
            count = lordSlain + 1,
            isAlive = elapsedSeconds >= nextSpawn,
            secondsUntil = (nextSpawn - elapsedSeconds).coerceAtLeast(0)
        )
    }
    if (elapsedSeconds < timers.turtleFirst && turtleSlain == 0) {
        return ObjectiveStatus(ObjectiveType.TURTLE, 1, false, timers.turtleFirst - elapsedSeconds)
    }
    // All Turtles done -> Lord = last slain + 120 (6:00 -> 8:00, 6:30 -> 8:30).
    if (turtleSlain >= timers.turtleMax) {
        val lordSpawn = (lastSlainAt ?: timers.noNewTurtleAfter) + timers.lordAfterTurtle
        return ObjectiveStatus(ObjectiveType.LORD, 1, elapsedSeconds >= lordSpawn, (lordSpawn - elapsedSeconds).coerceAtLeast(0))
    }
    // Slain after 6:00 -> no more Turtle, next is Lord at slain + 120.
    if (lastSlainAt != null && lastSlainAt > timers.noNewTurtleAfter) {
        val lordSpawn = lastSlainAt + timers.lordAfterTurtle
        return ObjectiveStatus(ObjectiveType.LORD, 1, elapsedSeconds >= lordSpawn, (lordSpawn - elapsedSeconds).coerceAtLeast(0))
    }
    // Turtle still alive / never slain at 8:00 -> it converts to Lord once nobody damages it for
    // 5s (guide: "delayed up to 9:00"). Count the 5s instead of showing Lord UP at exactly 8:00.
    if (elapsedSeconds >= timers.convertAt) {
        val lordSpawn = timers.convertAt + timers.convertDelay
        return ObjectiveStatus(ObjectiveType.LORD, 1, elapsedSeconds >= lordSpawn, (lordSpawn - elapsedSeconds).coerceAtLeast(0))
    }
    // Otherwise next Turtle = last slain + respawn, or the first spawn if none.
    val nextTurtle = lastSlainAt?.plus(timers.turtleRespawn) ?: timers.turtleFirst
    return ObjectiveStatus(
        type = ObjectiveType.TURTLE,
        count = turtleSlain + 1,
        isAlive = elapsedSeconds >= nextTurtle,
        secondsUntil = (nextTurtle - elapsedSeconds).coerceAtLeast(0)
    )
}

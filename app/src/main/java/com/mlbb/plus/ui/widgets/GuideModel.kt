package com.mlbb.plus.ui.widgets

/* Guide JSON model, parsing, objective timers and the step-to-speech mapping. See OverlayWidgets.kt for the file map. */

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.mlbb.plus.data.GameDataAssets
import com.mlbb.plus.tts.SpokenStep
import org.json.JSONArray
import org.json.JSONObject

// Low-distraction knobs: tweak these first.
internal const val IDLE_FADE_MS = 4_000L       // no touch for this long -> fade
internal const val EXPANDED_IDLE_MS = 10_000L  // longer grace when you expanded to read
internal const val IDLE_ALPHA = 0.35f          // idle alpha for the card chrome, controls and guide text; the two timers and the spell cells never dim
internal const val URGENT_SECONDS = 10         // objective turns gold/red + wakes at <= this
internal const val GAME_CLOCK_MAX_SECONDS = 18 * 60  // the overlay timer stops at 18:00

internal data class GuideStep(
    val startSeconds: Int,
    val endSeconds: Int,
    val description: String,
    val timeLabel: String,
    val phase: String,
    val callout: String,
    val checklist: List<String>,
    val vision: String,
    val decision: String,
    val dont: String,
    // per-step text the widget used to ignore.
    val compact: String = "",
    val objectiveContest: String = "",
    val objectiveTrade: String = ""
)

internal data class GuideBlessing(
    val id: String,
    val name: String,
    val effect: String,
    val cooldown: String = "",
    val unlock: String = ""
)

// Turtle / Lord rules. Defaults = patch 2.2.23 values; every guide's meta.objective_timers overrides them.
internal data class ObjectiveTimers(
    val turtleFirst: Int = 120,
    val turtleRespawn: Int = 120,
    val turtleMax: Int = 3,
    val noNewTurtleAfter: Int = 360,
    val convertAt: Int = 480,
    val convertDelay: Int = 5,
    val lordAfterTurtle: Int = 120,
    val lordRespawnEarly: Int = 180,
    val lordRespawnLate: Int = 120,
    val lordEvolveAt: Int = 1080
)

internal data class GuidePlan(
    val id: String,
    val label: String,
    val blessing: String,
    val blessingId: String,
    val heroes: List<String>,
    val emblem: String,
    val steps: List<GuideStep>,
    val turtleContest: String,
    val turtleTrade: String,
    val lordContest: String,
    val lordTrade: String,
    // role-level fields the widget used to ignore.
    val winCondition: String = "",
    val loseCondition: String = "",
    val battleSpells: List<String> = emptyList(),
    val coreItems: List<String> = emptyList(),
    val blessingAlt: String = ""
)

internal data class GuideData(
    val patch: String = "",
    val blessings: List<GuideBlessing> = emptyList(),
    val plans: List<GuidePlan> = emptyList(),
    val retributions: List<GuideBlessing> = emptyList(),
    val globalRules: List<String> = emptyList(),
    val timers: ObjectiveTimers = ObjectiveTimers(),
    val spells: List<TrackedSpell> = emptyList(),
    val spellDefaults: Map<String, String> = emptyMap()
)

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

private fun JSONObject.stringList(key: String): List<String> {
    val values = optJSONArray(key) ?: return emptyList()
    return buildList {
        for (index in 0 until values.length()) {
            values.optString(index).takeIf(String::isNotBlank)?.let(::add)
        }
    }
}

private fun parseStep(json: JSONObject): GuideStep {
    val description = json.optString("instruction").takeIf(String::isNotBlank)
        ?: json.optString("description")
    return GuideStep(
        startSeconds = json.optInt("startSeconds").coerceAtLeast(0),
        endSeconds = json.optInt("endSeconds").coerceAtLeast(0),
        description = description,
        timeLabel = json.optString("timeLabel"),
        phase = json.optString("phase"),
        callout = json.optString("callout").ifBlank { json.optString("objective") },
        checklist = json.stringList("checklist"),
        vision = json.optString("vision"),
        decision = json.optString("decision"),
        dont = json.optString("dont"),
        compact = json.optString("compact"),
        objectiveContest = json.optString("objective_contest"),
        objectiveTrade = json.optString("objective_trade")
    )
}

private fun parsePlan(json: JSONObject): GuidePlan {
    val stepArray = json.optJSONArray("steps") ?: JSONArray()
    val steps = buildList {
        for (index in 0 until stepArray.length()) {
            val step = stepArray.optJSONObject(index) ?: continue
            add(parseStep(step))
        }
    }.sortedBy(GuideStep::startSeconds)
    val templates = json.optJSONObject("objective_templates")
    val heroesArray = json.optJSONArray("heroes")
    val heroes = if (heroesArray != null) {
        buildList {
            for (index in 0 until heroesArray.length()) {
                val entry = heroesArray.optJSONObject(index)
                if (entry != null) entry.optString("name").takeIf(String::isNotBlank)?.let(::add)
                else heroesArray.optString(index).takeIf(String::isNotBlank)?.let(::add)
            }
        }
    } else {
        json.optString("heroes").split(',').map(String::trim).filter(String::isNotEmpty)
    }

    return GuidePlan(
        id = json.optString("id"),
        label = json.optString("label").ifBlank { json.optString("id") },
        blessing = json.optString("blessing"),
        blessingId = json.optString("blessing_id"),
        heroes = heroes,
        emblem = json.optString("emblem"),
        steps = steps,
        turtleContest = templates?.optString("turtle_contest").orEmpty(),
        turtleTrade = templates?.optString("turtle_trade").orEmpty(),
        lordContest = templates?.optString("lord_contest").orEmpty(),
        lordTrade = templates?.optString("lord_trade").orEmpty(),
        winCondition = json.optString("win_condition"),
        loseCondition = json.optString("lose_condition"),
        battleSpells = json.stringList("battle_spells"),
        coreItems = json.stringList("core_items"),
        blessingAlt = json.optString("blessing_alt")
    )
}

// Role -> asset file: Roam -> roam_guide.json, Jungle -> jungle_guide.json, EXP -> exp_guide.json ...
internal fun guideAssetFor(role: String): String = "${role.lowercase()}_guide.json"

// Starting type for a role. The launcher passes the guide TYPE ID ("initiator", "crit", "tank_exp").
// Older launches / saved state may still carry a label ("Support", "Tank"), so fall back to the
// short label, then to the first type.
internal fun defaultPlanId(guide: GuideData, roleType: String): String =
    guide.plans.firstOrNull { it.id.equals(roleType, ignoreCase = true) }?.id
        ?: guide.plans.firstOrNull { it.label.substringBefore(" - ").trim().equals(roleType, ignoreCase = true) }?.id
        ?: guide.plans.firstOrNull()?.id.orEmpty()

private fun parseTimers(meta: JSONObject?): ObjectiveTimers {
    val d = ObjectiveTimers()
    val t = meta?.optJSONObject("objective_timers") ?: return d
    val turtle = t.optJSONObject("turtle")
    val lord = t.optJSONObject("lord")
    return ObjectiveTimers(
        turtleFirst = turtle?.optInt("first_spawn_seconds", d.turtleFirst) ?: d.turtleFirst,
        turtleRespawn = turtle?.optInt("respawn_seconds", d.turtleRespawn) ?: d.turtleRespawn,
        turtleMax = turtle?.optInt("max_per_game", d.turtleMax) ?: d.turtleMax,
        noNewTurtleAfter = turtle?.optInt("no_new_turtle_if_last_slain_after_seconds", d.noNewTurtleAfter) ?: d.noNewTurtleAfter,
        convertAt = turtle?.optInt("auto_convert_to_lord_at_seconds", d.convertAt) ?: d.convertAt,
        convertDelay = turtle?.optInt("auto_convert_delay_if_no_damage_seconds", d.convertDelay) ?: d.convertDelay,
        // The "120s after the last Turtle" rule is prose in the JSON (lord.first_spawn_rule), so it stays a constant.
        lordAfterTurtle = d.lordAfterTurtle,
        lordRespawnEarly = lord?.optInt("respawn_seconds_before_18min", d.lordRespawnEarly) ?: d.lordRespawnEarly,
        lordRespawnLate = lord?.optInt("respawn_seconds_after_18min", d.lordRespawnLate) ?: d.lordRespawnLate,
        lordEvolveAt = lord?.optInt("evolves_at_seconds", d.lordEvolveAt) ?: d.lordEvolveAt
    )
}

private fun parseBuffList(array: JSONArray?): List<GuideBlessing> {
    if (array == null) return emptyList()
    return buildList {
        for (index in 0 until array.length()) {
            val o = array.optJSONObject(index) ?: continue
            add(
                GuideBlessing(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    effect = o.optString("effect"),
                    cooldown = o.optString("cooldown"),
                    unlock = o.optString("unlock")
                )
            )
        }
    }
}

/**
 * The guide of one role for the overlay: the downloaded copy when there is one, the
 * bundled file otherwise.
 *
 * This is the overlay's own parser, and it reads the same way [GuideLoader] does, so
 * an installed update reaches the overlay and the screens alike. A download that
 * cannot be parsed falls back to the bundle instead of leaving the guide empty.
 */
internal fun loadGuide(context: Context, role: String): GuideData {
    val assetName = guideAssetFor(role)
    val downloaded = GameDataAssets.overlayText(context, assetName)
    if (downloaded != null) {
        val parsed = runCatching { parseGuide(downloaded) }.getOrNull()
        if (parsed != null && parsed.plans.isNotEmpty()) return parsed
        android.util.Log.w("RoamGuideWidget", "Could not read the downloaded $assetName; using the bundled file")
    }
    return runCatching { parseGuide(GameDataAssets.bundledText(context, assetName)) }
        .getOrElse { e ->
            android.util.Log.w("RoamGuideWidget", "Could not load $assetName: ${e.message}")
            GuideData()
        }
}

private fun parseGuide(source: String): GuideData {
    val root = JSONObject(source)
    val roles = root.optJSONArray("roles") ?: root.optJSONArray("plans") ?: root.optJSONArray("types") ?: JSONArray()
    val plans = buildList {
        for (index in 0 until roles.length()) {
            val entry = roles.optJSONObject(index) ?: continue
            parsePlan(entry).takeIf { it.steps.isNotEmpty() }?.let(::add)
        }
    }
    val meta = root.optJSONObject("meta")
    val battleSpells = root.optJSONObject("battle_spells")
    val spellArray = battleSpells?.optJSONArray("spells")
    val spells = buildList {
        if (spellArray != null) {
            for (index in 0 until spellArray.length()) {
                val o = spellArray.optJSONObject(index) ?: continue
                val name = o.optString("name")
                val cooldown = o.optInt("cooldown_seconds", 0)
                if (name.isNotBlank() && cooldown > 0) add(TrackedSpell(name, cooldown))
            }
        }
    }
    val defaults = buildMap<String, String> {
        val d = battleSpells?.optJSONObject("defaults")
        if (d != null) {
            val keys = d.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k.uppercase(), d.optString(k))
            }
        }
    }
    val globalRules = meta?.optJSONArray("global_rules")?.let { rules ->
        buildList {
            for (index in 0 until rules.length()) {
                rules.optString(index).takeIf(String::isNotBlank)?.let(::add)
            }
        }
    }.orEmpty()
    return GuideData(
        patch = meta?.optString("patch").orEmpty(),
        blessings = parseBuffList(root.optJSONArray("blessings")),
        plans = plans,
        retributions = parseBuffList(root.optJSONArray("retribution_types")),
        globalRules = globalRules,
        timers = parseTimers(meta),
        spells = spells,
        spellDefaults = defaults
    )
}

internal fun formatGameTime(seconds: Int): String {
    val safeSeconds = seconds.coerceAtLeast(0)
    return "%02d:%02d".format(safeSeconds / 60, safeSeconds % 60)
}

/**
 * Computes the next objective using game time and manually recorded slain events.
 * Before the first Turtle kill, the known schedule is used; subsequent objective
 * respawns are based on the time the player marked the last objective slain.
 * All numbers come from the guide's meta.objective_timers (see [ObjectiveTimers]).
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
    timers: ObjectiveTimers = ObjectiveTimers()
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

internal fun GuideStep.toSpoken(planId: String, index: Int): SpokenStep = SpokenStep(
    key = "$planId#$index#$startSeconds",
    startSeconds = startSeconds,
    fragments = listOf(phase, callout, description.ifBlank { compact })
        .map { it.trim() }
        .filter { it.isNotBlank() }
)

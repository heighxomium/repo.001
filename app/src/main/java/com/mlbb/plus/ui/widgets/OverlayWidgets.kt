package com.mlbb.plus.ui.widgets

/*
 * The in-game roam widget: timer, objective tracker, enemy battle-spell cooldowns and the
 * role/type guide, plus the optional Voice Guide controls. The overlay engine lives in JetOverlay.kt.
 *
 * Roles: the header selector opens Role -> Type menus. The role loads
 * assets/<role>_guide.json; its type is one entry of that file's "roles" array. A role whose
 * file is missing or invalid still gets the timer, objective and spell tracker.
 * Schema and how to add a role: docs/main/overview.md ("What the widget reads").
 */

// ── SINGLE SOURCE OF TRUTH ────────────────────────────────────────────────────
// This is the ONLY file that may declare Roam* / Tracker* / Guide* types.
// Do NOT keep RoamGuideWidget.kt, EnemySpellTrackerWidget.kt, or an older
// RoamOverlayWidgets.kt alongside it — Kotlin treats top-level declarations
// in the same package as redeclarations even when they are `private`.
// If you want split files again, you must delete this file first and make
// TrackedLaneSpell `internal` (not `private`) so the other file can see it.

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mlbb.plus.R
import com.mlbb.plus.tts.SpokenStep
import com.mlbb.plus.tts.VoiceGuideManager
import com.mlbb.plus.ui.FloatingGuideSettings
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.theme.MLBBPlusColors
import com.mlbb.plus.ui.icons.AppIcons
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.mlbb.plus.ui.icons.AppIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.json.JSONArray
import org.json.JSONObject

private val GuideBackground = MLBBPlusColors.GithubBg.copy(alpha = 0.42f)
private val GuideSurface = MLBBPlusColors.GithubCard.copy(alpha = 0.46f)
private val GuideBorder = MLBBPlusColors.GithubBorder.copy(alpha = 0.48f)
private val GuideAccent = MLBBPlusColors.Blue
private val GuideText = MLBBPlusColors.GithubText
private val GuideMuted = MLBBPlusColors.GithubSecondary
private val GuideGold = MLBBPlusColors.Gold
private val GuideRed = MLBBPlusColors.Red

// --- Widget width (landscape only; portrait shows just the bubble) ---
// The expanded header holds the timer, controls and five spell cells.
private const val WIDGET_WIDTH_FRACTION_LANDSCAPE = 0.70f
private const val WIDGET_MIN_WIDTH_DP = 300f
// Card width while the spell tracker is hidden: fits the header row, which has no spell cells.
internal const val HEADER_COMPACT_WIDTH_DP = 360f

// --- Mini mode sizes (FloatingGuideSettings.MODE_MINI) ---
// The mock's pentagon: five lane circles on a 43 dp circumradius, centre control in the middle.
// 44 dp is the tap floor the app already holds itself to, and the cluster box is a 67 dp-radius
// circle — 65 needed (43 + 22) and 67 given — so the cluster is the SAME SHAPE as the bubble it
// folds back to, a little over twice the size. The emblem inside a cell is 28 dp; the card's
// tracker cells are 22 dp with a 20 dp emblem, but those sit in a row with other things in them.
private val MINI_LANE_SIZE = 44.dp
private val MINI_CENTER_SIZE = 36.dp
private val MINI_CLUSTER_SIZE = 134.dp
private const val MINI_PENTAGON_RADIUS_DP = 43f
// The emblem inside a lane circle: the card's own 20 dp, so one tile size serves both shapes. It
// used to be 28 dp, which was the room the lane name now occupies — a 44 dp circle is a 31 dp
// inscribed square, and 20 dp of art plus a 7 sp line is 28 dp of that.
private val MINI_LANE_ICON_SIZE = 20.dp
// The lane's name under the emblem or the seconds, so which lane a number belongs to is never a
// matter of remembering the pentagon's clock positions.
private val MINI_LANE_LABEL_SIZE = 7.sp
// The same names on the bubble's ring band. 6 sp is the pick, not the limit: at the band's centre
// radius a 66° sector offers ~27 dp of arc and 9 dp of thickness, and "ROAM" at 6 sp needs ~15 x 4.
// 7 sp still fits and 5 sp fits easily; 6 is where four capitals stop looking like a smudge.
private val RING_BAND_LABEL_SIZE = 6.sp

/** Card width in dp for a landscape screen of [screenWidthDp]. */
internal fun landscapeWidgetWidthDp(screenWidthDp: Float): Float =
    (screenWidthDp * WIDGET_WIDTH_FRACTION_LANDSCAPE)
        .coerceAtLeast(WIDGET_MIN_WIDTH_DP)
        .coerceAtMost(screenWidthDp - 8)

/**
 * The one place the three [FloatingGuideSettings] display modes are turned into layout
 * decisions. Pure (no Compose, no Context) so [RoamGuideWidget] stays a thin renderer and the
 * rules are testable on their own — see WidgetModeLayoutTest.
 */
internal data class WidgetModeLayout(
    /** Row 2: the step description, the clock corrections, and the −/+ that folds them. */
    val showsGuideRow: Boolean,
    /** The −/+ button itself. Off in simplified, where there is no Row 2 to fold. */
    val showsGuideFold: Boolean,
    /** The On / Off control in the header. Mini has none, but the global Voice Guide
     *  setting still announces spell cooldown taps there — it only loses the toggle. */
    val showsVoiceControl: Boolean,
    /** Mini's five lane circles + the return control, in place of the whole card. */
    val showsMiniCluster: Boolean,
    /** Mini starts the game clock as soon as the widget opens, so cooldowns keep counting. */
    val autoStartsTimer: Boolean
)

/** Full shows everything; simplified drops Row 2 and its fold button; mini drops the card. */
internal fun widgetModeLayout(mode: String): WidgetModeLayout = when (mode) {
    FloatingGuideSettings.MODE_SIMPLIFIED -> WidgetModeLayout(
        showsGuideRow = false,
        showsGuideFold = false,
        showsVoiceControl = true,
        showsMiniCluster = false,
        autoStartsTimer = false
    )

    FloatingGuideSettings.MODE_MINI -> WidgetModeLayout(
        showsGuideRow = false,
        showsGuideFold = false,
        showsVoiceControl = false,
        showsMiniCluster = true,
        autoStartsTimer = true
    )

    // An unrecognised mode never reaches here (FloatingGuideSettings sanitises it to full),
    // and the `else` keeps that true by construction rather than by trust.
    else -> WidgetModeLayout(
        showsGuideRow = true,
        showsGuideFold = true,
        showsVoiceControl = true,
        showsMiniCluster = false,
        autoStartsTimer = false
    )
}

// Low-distraction knobs: tweak these first.
private const val IDLE_FADE_MS = 4_000L       // no touch for this long -> fade
private const val EXPANDED_IDLE_MS = 10_000L  // longer grace when you expanded to read
private const val IDLE_ALPHA = 0.35f          // idle alpha for the card chrome, controls and guide text; the two timers and the spell cells never dim
private const val URGENT_SECONDS = 10         // objective turns gold/red + wakes at <= this
private const val GAME_CLOCK_MAX_SECONDS = 18 * 60  // the overlay timer stops at 18:00

private data class GuideStep(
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

private data class GuideBlessing(
    val id: String,
    val name: String,
    val effect: String,
    val cooldown: String = "",
    val unlock: String = ""
)

// Turtle / Lord rules. Defaults = patch 2.2.23 values; every guide's meta.objective_timers overrides them.
private data class ObjectiveTimers(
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

private data class GuidePlan(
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

private data class GuideData(
    val patch: String = "",
    val blessings: List<GuideBlessing> = emptyList(),
    val plans: List<GuidePlan> = emptyList(),
    val retributions: List<GuideBlessing> = emptyList(),
    val globalRules: List<String> = emptyList(),
    val timers: ObjectiveTimers = ObjectiveTimers(),
    val spells: List<TrackedSpell> = emptyList(),
    val spellDefaults: Map<String, String> = emptyMap()
)

private enum class ObjectiveType { TURTLE, LORD }

private data class ObjectiveStatus(
    val type: ObjectiveType,
    val count: Int,
    val isAlive: Boolean,
    val secondsUntil: Int
) {
    val label: String get() = if (type == ObjectiveType.TURTLE) "Turtle" else "Lord"
}

private data class ObjectiveSnapshot(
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
private fun guideAssetFor(role: String): String = "${role.lowercase()}_guide.json"

// Starting type for a role. The launcher passes the guide TYPE ID ("initiator", "crit", "tank_exp").
// Older launches / saved state may still carry a label ("Support", "Tank"), so fall back to the
// short label, then to the first type.
private fun defaultPlanId(guide: GuideData, roleType: String): String =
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

private fun loadGuide(context: Context, role: String): GuideData = runCatching {
    val source = context.assets.open(guideAssetFor(role)).bufferedReader().use { it.readText() }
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
    GuideData(
        patch = meta?.optString("patch").orEmpty(),
        blessings = parseBuffList(root.optJSONArray("blessings")),
        plans = plans,
        retributions = parseBuffList(root.optJSONArray("retribution_types")),
        globalRules = meta?.let { m ->
            val a = m.optJSONArray("global_rules")
            if (a == null) emptyList() else buildList { for (i in 0 until a.length()) a.optString(i).takeIf(String::isNotBlank)?.let(::add) }
        }.orEmpty(),
        timers = parseTimers(meta),
        spells = spells,
        spellDefaults = defaults
    )
}.getOrElse { e ->
    android.util.Log.w("RoamGuideWidget", "Could not load ${guideAssetFor(role)}: ${e.message}")
    GuideData()
}

private fun formatGameTime(seconds: Int): String {
    val safeSeconds = seconds.coerceAtLeast(0)
    return "%02d:%02d".format(safeSeconds / 60, safeSeconds % 60)
}

/**
 * Computes the next objective using game time and manually recorded slain events.
 * Before the first Turtle kill, the known schedule is used; subsequent objective
 * respawns are based on the time the player marked the last objective slain.
 * All numbers come from the guide's meta.objective_timers (see [ObjectiveTimers]).
 */
private fun computeObjective(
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

/**
 * The roam guide card, in two rows.
 *
 * What it draws depends on [FloatingGuideSettings.widgetDisplayMode], read here as
 * [widgetModeLayout] and recomposed live through [FloatingGuideSettings.revision]:
 * **full** is the whole card described below, **simplified** is Row 1 alone (no −/+, no Row 2),
 * and **mini** swaps the card for [MiniSpellCluster] and starts the game clock by itself.
 *
 * Row 1, the header: < back to bubble | timer | role and plan (e.g. "E4") | turtle or lord
 * timer ("T 00:23") | guide + / - | voice On / Off | > spell tracker.
 *
 * The idle fade dims the card, the controls and the guide text, but the two timers (game
 * clock and objective) and the spell tracker cells never join it: they are the glanceable
 * readouts and always draw at full opacity.
 * The spell tracker is hidden by default. Opening it widens the card sideways to 70% of the screen;
 * it never makes the card taller.
 *
 * Row 2, the guide: the current step, shown while the guide is open (the + / - button).
 *
 * There are no voice transport controls. The coach reads each step once, automatically, when the
 * step begins, so there is nothing to replay, pause or skip.
 *
 * Width comes from [screenWidthDp] (the live overlay window), not from LocalConfiguration.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoamGuideWidget(
    role: String = "Roam",
    roleType: String = "",
    // Voice Guide coach. Null (the default) keeps previews and existing callers working,
    // and hides the On / Off control.
    voice: VoiceGuideManager? = null,
    // Width of the screen in dp. Defaults to the live overlay window (JetOverlay); tests pass a fixed value.
    screenWidthDp: Float = JetOverlay.screenWidthDp,
    spellsOpen: Boolean? = null,
    onSpellsOpenChange: (Boolean) -> Unit = {},
    // Collapse the whole guide back to the floating bubble. Handled by FloatingGuide
    // (it flips its own `expanded` flag); defaults to doing nothing for other callers.
    onCollapseToBubble: () -> Unit = {}
) {
    val context = LocalContext.current
    // The bubble reads the ring through LaneRing, so it must not outlive the widget that feeds it.
    DisposableEffect(Unit) {
        onDispose { LaneRing.publish(null) }
    }
    // Which of the three display modes Settings asks for. `revision` is snapshot state, so
    // flipping the mode in Settings recomposes this widget on the spot — the running game clock,
    // objective counts and spell cooldowns are hoisted below and survive the switch.
    val settingsRevision = FloatingGuideSettings.revision
    val displayMode = remember(settingsRevision, context) { FloatingGuideSettings.widgetDisplayMode(context) }
    val layout = remember(displayMode) { widgetModeLayout(displayMode) }

    // Dynamic roles: each role's JSON is parsed once and cached for the overlay's lifetime.
    val guideCache = remember { HashMap<String, GuideData>() }
    val guideFor: (String) -> GuideData = { r -> guideCache.getOrPut(r) { loadGuide(context, r) } }
    // Which <role>_guide.json files actually exist (menu marks the missing ones).
    val assetNames = remember(context) { runCatching { context.assets.list("")?.toSet() }.getOrNull().orEmpty() }
    // The launcher's role/type is only the START state; the in-widget selector changes it afterwards.
    val startRole = if (role in RoleTypes.roles) role else "Roam"
    var activeRole by remember { mutableStateOf(startRole) }
    var selectedPlanId by rememberSaveable { mutableStateOf(defaultPlanId(guideFor(startRole), roleType)) }
    LaunchedEffect(role, roleType) {
        // Re-launching from the app with another role/type re-targets the widget.
        activeRole = startRole
        selectedPlanId = defaultPlanId(guideFor(startRole), roleType)
    }
    val guide = guideFor(activeRole)
    val plans = guide.plans
    var elapsedSeconds by rememberSaveable { mutableIntStateOf(0) }
    var isRunning by rememberSaveable { mutableStateOf(false) }
    // Selector menu: 0 = closed, 1 = role list, 2 = type list for pendingRole.
    var menuStage by remember { mutableIntStateOf(0) }
    var pendingRole by remember { mutableStateOf(startRole) }
    // Row 2 (the guide) is open by default. The + / - button folds it. In simplified there is
    // no Row 2 at all, so the fold is skipped whatever the flag says (see widgetModeLayout).
    var guideOpen by rememberSaveable { mutableStateOf(true) }
    val guideRowVisible = layout.showsGuideRow && guideOpen
    var localSpellsOpen by rememberSaveable { mutableStateOf(false) }
    val trackerOpen = spellsOpen ?: localSpellsOpen
    // Enemy battle-spell cooldowns. The list lives here, not inside the tracker, so the card's
    // tracker and mini's lane cluster share one set of taps, and so switching display mode in
    // mid-game keeps every cooldown already running.
    val availableSpells = if (guide.spells.isEmpty()) fallbackSpells else guide.spells
    var trackedSpells by rememberSaveable(stateSaver = trackedSpellsSaver) {
        mutableStateOf(initialTrackedSpells(availableSpells, guide.spellDefaults))
    }
    var turtleSlain by rememberSaveable { mutableIntStateOf(0) }
    var lordSlain by rememberSaveable { mutableIntStateOf(0) }
    var lastSlainAt by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastSlainWasLord by rememberSaveable { mutableStateOf(false) }
    var previousObjective by remember { mutableStateOf<ObjectiveSnapshot?>(null) }

    // idle fade. Any touch on the overlay window bumps JetOverlay.touchTick;
    // we wake, then fade again after the idle delay. snapshotFlow reads the tick
    // outside composition so drags don't recompose the widget.
    var awake by remember { mutableStateOf(true) }
    val guideRowVisibleNow by rememberUpdatedState(guideRowVisible)
    val menuOpenNow by rememberUpdatedState(menuStage != 0)
    LaunchedEffect(Unit) {
        snapshotFlow { JetOverlay.touchTick.longValue }.collectLatest {
            awake = true
            delay(if (guideRowVisibleNow) EXPANDED_IDLE_MS else IDLE_FADE_MS)
            if (!menuOpenNow) awake = false
        }
    }
    // Menus are separate windows (touches in them never reach the overlay), so wake on
    // open and again on close to restart the idle timer.
    LaunchedEffect(menuStage) { JetOverlay.wake() }
    val fadeAlpha by animateFloatAsState(
        targetValue = if (awake) 1f else IDLE_ALPHA,
        animationSpec = tween(durationMillis = if (awake) 150 else 900),
        label = "idleFade"
    )

    // Width: compact while the spell tracker is hidden, 70% of the screen once it is open.
    // Only the width changes; the card height depends on the guide row alone.
    val expandedWidth = landscapeWidgetWidthDp(screenWidthDp)
    val compactWidth = minOf(HEADER_COMPACT_WIDTH_DP, expandedWidth)
    val cardWidth by animateDpAsState(
        targetValue = (if (trackerOpen) expandedWidth else compactWidth).dp,
        animationSpec = tween(durationMillis = 180),
        label = "cardWidth"
    )

    val selectedPlan = plans.firstOrNull { it.id == selectedPlanId } ?: plans.firstOrNull()
    // Plan number is 1-based within the role: "E4" is EXP, plan 4.
    val planNumber = selectedPlan?.let { plans.indexOf(it) + 1 } ?: 1
    val selectorLabel = "${roleLetter(activeRole)}$planNumber ▾"
    LaunchedEffect(isRunning) {
        while (isRunning) {
            delay(1_000L)
            if (elapsedSeconds < GAME_CLOCK_MAX_SECONDS) elapsedSeconds += 1 else isRunning = false
        }
    }
    // Mini has no timer cell to tap, so the clock starts when the widget opens: that is what
    // keeps the enemy spell cooldowns counting down while only the lane circles are on screen —
    // and while the widget is collapsed back to the bubble, since this composable stays
    // composed across a collapse. Nothing stops it: leaving mini is enough to reach the timer.
    LaunchedEffect(layout.autoStartsTimer) {
        if (layout.autoStartsTimer && !isRunning && elapsedSeconds < GAME_CLOCK_MAX_SECONDS) {
            isRunning = true
        }
    }

    // The step index drives both the displayed step and the auto-speak key.
    // Semantics: first step whose window contains the clock, else the last one.
    val currentStepIndex = selectedPlan?.steps?.indexOfFirst {
        elapsedSeconds >= it.startSeconds && elapsedSeconds < it.endSeconds
    }?.takeIf { it >= 0 } ?: (selectedPlan?.steps?.lastIndex ?: -1)
    val currentStep = selectedPlan?.steps?.getOrNull(currentStepIndex)
    val hasGuide = selectedPlan != null && currentStep != null

    // ---------------- Voice Guide (floating TTS coach) ----------------
    // Inert unless the service handed us a manager AND the player switched the feature on.
    // `voice` is null until the overlay host attaches a manager (and in previews), so
    // voiceOn proves both voiceState and voice are non-null.
    val voiceState = voice?.state
    val voiceOn = voiceState?.enabled == true
    val spokenSteps = remember(selectedPlan) {
        selectedPlan?.steps?.mapIndexed { index, step -> step.toSpoken(selectedPlan.id, index) }
            ?: emptyList()
    }
    val currentSpoken = spokenSteps.getOrNull(currentStepIndex)
    val coachIsSpeakingThisStep = voiceOn &&
        voiceState.phase == VoiceGuideManager.Phase.SPEAKING &&
        voiceState.speakingKey == currentSpoken?.key
    // Auto-speak once per step change. The key carries the plan id, the index
    // and the start time, so a recomposition or a 1 Hz clock tick cannot
    // re-trigger it, and switching plan or role always does.
    LaunchedEffect(currentSpoken?.key) {
        val step = currentSpoken ?: return@LaunchedEffect
        // Always register, even while the feature is off: the notification's
        // Play action then has a current step the moment the player turns it on.
        voice?.setCurrentStep(step)
        if (voiceOn) voice.onStepAdvanced(step)
    }

    val objective = computeObjective(elapsedSeconds, turtleSlain, lordSlain, lastSlainAt, lastSlainWasLord, guide.timers)
    val isTurtle = objective.type == ObjectiveType.TURTLE
    // "T 00:23" counts down to the turtle; "T UP" while it is alive (tap to mark it slain).
    val objectiveLetter = if (isTurtle) "T" else "L"
    val objectiveText = if (objective.isAlive) {
        "$objectiveLetter UP"
    } else {
        "$objectiveLetter ${formatGameTime(objective.secondsUntil)}"
    }
    // muted unless the objective is up or about to be. Gold/red now MEAN something.
    val urgent = objective.isAlive || objective.secondsUntil <= URGENT_SECONDS
    val objectiveColor = when {
        !urgent -> GuideMuted
        isTurtle -> GuideGold
        else -> GuideRed
    }
    // One gentle wake when the objective becomes urgent (not a constant glow).
    LaunchedEffect(objective.type, objective.count, urgent) {
        if (urgent) JetOverlay.wake()
    }
    // The step's own objective_contest is written for that moment of the game ("Second Turtle"),
    // so prefer it when the step is about the objective that is up. Otherwise use the role template.
    val stepAboutObjective = currentStep != null && currentStep.phase.contains(objective.label, ignoreCase = true)
    val contestText = (if (stepAboutObjective) currentStep.objectiveContest else null).takeUnless { it.isNullOrBlank() }
        ?: if (isTurtle) selectedPlan?.turtleContest.orEmpty() else selectedPlan?.lordContest.orEmpty()
    // The slain label names the LAST slain objective, not the next one.
    val objectiveDescription = if (!hasGuide) {
        "No guide data for $activeRole (${guideAssetFor(activeRole)} missing or invalid). " +
            "Timer, objective and spells still work."
    } else when {
        objective.isAlive -> contestText
        // countdown lives in the pill; no per-second text churn
        lastSlainAt != null -> "${if (lastSlainWasLord) "Lord" else "Turtle"} slain. " +
            "Next: ${objective.label}. Push, farm, or reset."
        else -> currentStep.description
    }
    // Width is set by spellsOpen only (see cardWidth above), not by the text length.
    // Step progress for timer background. Fixed value, no fillMaxHeight.
    val stepProgress = if (currentStep != null) {
        val span = (currentStep.endSeconds - currentStep.startSeconds).coerceAtLeast(1)
        ((elapsedSeconds - currentStep.startSeconds).toFloat() / span).coerceIn(0f, 1f)
    } else 0f

    // ---- Mini mode: the lane cluster in place of the card ----
    // Everything above — the game clock, the objective countdown, the shared cooldown list and
    // the voice coach — keeps running; only the pixels change. Returning early means the card is
    // never composed in mini, which is the point of the mode.
    if (layout.showsMiniCluster) {
        // The bubble out there is the rest state of this widget, so it gets the same countdowns:
        // one snapshot, rebuilt whenever a tap or a tick changes them. A publication rather than a
        // move, so RoamGuideWidget stays the single owner of `trackedSpells` (see LaneRing).
        val ringSnapshot = remember(trackedSpells, elapsedSeconds, availableSpells) {
            LaneRingSnapshot(laneRingSectors(availableSpells, trackedSpells, elapsedSeconds))
        }
        SideEffect { LaneRing.publish(ringSnapshot) }
        MiniSpellCluster(
            elapsedSeconds = elapsedSeconds,
            availableSpells = availableSpells,
            trackedSpells = trackedSpells,
            onTrackedSpellsChange = { trackedSpells = it },
            fadeAlpha = fadeAlpha,
            returnLabel = stringResource(R.string.guide_mini_return),
            onSpellUsed = { spellName, cooldownSeconds ->
                if (voiceOn) voice?.announceSpell(spellName, cooldownSeconds)
            },
            onReturnToBubble = onCollapseToBubble
        )
        return
    }
    // Card modes: the bubble goes back to being a plain shield, and the ring stops being painted.
    SideEffect { LaneRing.publish(null) }

    // Gap between the two widgets = exactly 1 physical pixel.
    // 1.dp is NOT 1px (at 3x density 1.dp = 3px), so convert 1px -> dp.
    val onePx = with(LocalDensity.current) { 1.toDp() }
    // The idle fade is applied per element from here on, not to this column: the two timers
    // and the spell cells must stay at full opacity while everything else dims (IDLE_ALPHA).
    Column(
        modifier = Modifier.width(cardWidth),
        verticalArrangement = Arrangement.spacedBy(onePx)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("overlay_card")
                .clip(RoundedCornerShape(12.dp))
                // The card chrome still fades when idle, but as colour alphas rather
                // than a layer alpha: a layer here would dim the timers and the spell
                // cells along with it, and those must stay at full opacity.
                .background(GuideBackground.copy(alpha = GuideBackground.alpha * fadeAlpha))
                .border(1.dp, GuideBorder.copy(alpha = GuideBorder.alpha * fadeAlpha), RoundedCornerShape(12.dp))
                .animateContentSize(animationSpec = tween(durationMillis = 180))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // ---- Row 1: the header ----
            // Fixed-width controls must fit the compact 360dp card's 344dp content area
            // (311dp of children + gaps today); the trailing spacer absorbs the slack and
            // keeps the 42dp accent spell toggle pinned to the right edge.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("overlay_header"),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // <: collapse the guide back to the floating bubble (chevron).
                // Parked beside the game timer, ahead of the role selector: | < | 00:01 | R2 | ...
                GuideControl(
                    "",
                    GuideMuted,
                    Modifier
                        .width(24.dp)
                        .testTag("overlay_collapse_button")
                        .graphicsLayer { alpha = fadeAlpha },
                    icon = AppIcons.ChevronLeft,
                    compact = true,
                    contentDescription = "Collapse the guide to the floating bubble",
                    onClick = onCollapseToBubble
                )

                // Timer: tap to start or pause the game clock. Always active: the game clock
                // never joins the idle fade, so it stays readable while everything else dims.
                val timerProgressWidth by animateFloatAsState(
                    targetValue = stepProgress,
                    animationSpec = tween(durationMillis = 250),
                    label = "timerProgress"
                )
                Box(
                    modifier = Modifier
                        .width(58.dp)
                        .height(26.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(GuideSurface)
                        .border(
                            1.dp,
                            if (isRunning) GuideAccent.copy(alpha = 0.65f) else GuideBorder,
                            RoundedCornerShape(9.dp)
                        )
                        .clickable { isRunning = !isRunning && elapsedSeconds < GAME_CLOCK_MAX_SECONDS }
                        .semantics { contentDescription = "Start or pause timer" }
                        .testTag("overlay_timer_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(timerProgressWidth)
                            .height(26.dp)
                            .background(GuideAccent.copy(alpha = 0.28f))
                            .align(Alignment.CenterStart)
                    )
                    OutlinedText(
                        text = formatGameTime(elapsedSeconds),
                        color = if (isRunning) GuideText else GuideMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }

                // Role and plan: "R1" roam plan 1, "E4" EXP plan 4. Tap to change.
                Box(
                    modifier = Modifier
                        .width(54.dp)
                        .graphicsLayer { alpha = fadeAlpha }
                ) {
                    GuideControl(
                        selectorLabel,
                        if (hasGuide) GuideAccent else GuideMuted,
                        Modifier
                            .fillMaxWidth()
                            .testTag("overlay_role_selector"),
                        maxLines = 1,
                        fontSize = 10.sp,
                        contentDescription = "Change role and plan: $activeRole ${selectedPlan?.label.orEmpty()}",
                        compact = true,
                        onClick = { menuStage = 1 }
                    )
                    DropdownMenu(
                        expanded = menuStage != 0,
                        onDismissRequest = { menuStage = 0 }
                    ) {
                        if (menuStage == 1) {
                            RoleTypes.roles.forEach { r ->
                                val hasFile = guideAssetFor(r) in assetNames
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (r == activeRole) {
                                                AppIcon(AppIcons.Check, contentDescription = null, tint = GuideAccent, size = 12.dp)
                                            }
                                            Text(
                                                text = r + (if (hasFile) "" else " · no guide"),
                                                color = if (hasFile) GuideText else GuideMuted,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    },
                                    onClick = {
                                        if (guideFor(r).plans.isEmpty()) {
                                            activeRole = r
                                            selectedPlanId = ""
                                            menuStage = 0
                                        } else {
                                            pendingRole = r
                                            menuStage = 2
                                        }
                                    }
                                )
                            }
                        } else if (menuStage == 2) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "‹ $pendingRole · pick plan",
                                        color = GuideMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                },
                                onClick = { menuStage = 1 }
                            )
                            guideFor(pendingRole).plans.forEach { plan ->
                                val isCurrent = pendingRole == activeRole && plan.id == selectedPlan?.id
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (isCurrent) {
                                                AppIcon(AppIcons.Check, contentDescription = null, tint = GuideAccent, size = 12.dp)
                                            }
                                            Text(
                                                text = plan.label,
                                                color = GuideText,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    },
                                    onClick = {
                                        activeRole = pendingRole
                                        selectedPlanId = plan.id
                                        menuStage = 0
                                    }
                                )
                            }
                        }
                    }
                }

                // Turtle or lord timer. Tap while it is up to mark it slain. Always active:
                // like the game clock, the objective countdown never joins the idle fade.
                val animatedObjColor by animateColorAsState(
                    targetValue = objectiveColor,
                    animationSpec = tween(durationMillis = 220),
                    label = "objectiveColor"
                )
                GuideControl(
                    objectiveText,
                    animatedObjColor,
                    modifier = Modifier
                        .width(56.dp)
                        .testTag("overlay_objective_button"),
                    background = animatedObjColor.copy(alpha = if (objective.isAlive) 0.24f else if (urgent) 0.16f else 0.08f),
                    borderColor = animatedObjColor.copy(alpha = if (urgent) 0.72f else 0.35f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    compact = true,
                    onClick = {
                        if (objective.isAlive) {
                            previousObjective = ObjectiveSnapshot(
                                turtleSlain,
                                lordSlain,
                                lastSlainAt,
                                lastSlainWasLord
                            )
                            lastSlainWasLord = !isTurtle
                            if (isTurtle) turtleSlain += 1 else lordSlain += 1
                            lastSlainAt = elapsedSeconds
                        }
                    },
                    contentDescription = if (objective.isAlive) {
                        "Mark ${objective.label} as slain"
                    } else {
                        "${objective.label} in ${formatGameTime(objective.secondsUntil)}"
                    }
                )

                // + / -: fold or open the guide (row 2). Simplified has no Row 2, so it has no
                // fold either — nothing here would know how to reopen a row that never exists.
                if (layout.showsGuideFold) {
                    GuideControl(
                        if (guideOpen) "−" else "+",
                        GuideMuted,
                        modifier = Modifier
                            .width(24.dp)
                            .testTag("overlay_guide_toggle")
                            .graphicsLayer { alpha = fadeAlpha },
                        fontSize = 14.sp,
                        compact = true,
                        contentDescription = if (guideOpen) "Collapse the guide" else "Expand the guide"
                    ) {
                        guideOpen = !guideOpen
                    }
                }

                // Voice mode On / Off. Turning it on downloads the selected voice once, as before.
                // Mini drops the control, not the feature: the global setting still speaks.
                if (voice != null && layout.showsVoiceControl) {
                    GuideControl(
                        if (voiceOn) "On" else "Off",
                        if (voiceOn) GuideAccent else GuideMuted,
                        Modifier
                            .width(32.dp)
                            .testTag("overlay_voice_toggle")
                            .graphicsLayer { alpha = fadeAlpha },
                        fontSize = 10.sp,
                        compact = true,
                        contentDescription = if (voiceOn) {
                            "Voice guide is on. Tap to turn it off."
                        } else {
                            "Voice guide is off. Tap to turn it on."
                        }
                    ) {
                        voice.setEnabled(!voiceOn)
                    }
                }

                // x exit is gone: the bubble is dismissed by dragging it onto the trash
                // target at the bottom of the screen (see FloatingGuide / JetOverlay).

                // Spell tracker. It stays composed while hidden, so its cooldowns survive
                // the toggle; only its slot is zero-width while closed. The cells are the
                // other always-active readout: they never join the idle fade.
                Box(
                    modifier = (if (trackerOpen) Modifier.weight(1f) else Modifier.width(0.dp))
                        .clipToBounds()
                ) {
                    EnemySpellTrackerWidget(
                        elapsedSeconds = elapsedSeconds,
                        spells = availableSpells,
                        trackedSpells = trackedSpells,
                        onTrackedSpellsChange = { trackedSpells = it },
                        onSpellUsed = { spellName, cooldownSeconds ->
                            if (voiceOn) voice.announceSpell(spellName, cooldownSeconds)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // While the tracker is closed its slot collapses, so this spacer takes the
                // slack and keeps the spell toggle pinned to the card's right edge.
                if (!trackerOpen) {
                    Spacer(modifier = Modifier.weight(1f))
                }

                // Chevron opens the spell tracker, the other way closes it. This is the
                // card's one accent-tinted pill so the expand affordance is obvious at a
                // glance, and it is 42dp wide so it is easy to hit with a thumb. Stays
                // compact so the header row height (and folded card height) is unchanged.
                GuideControl(
                    "",
                    GuideAccent,
                    Modifier
                        .width(42.dp)
                        .testTag("overlay_spell_toggle")
                        .graphicsLayer { alpha = fadeAlpha },
                    icon = if (trackerOpen) AppIcons.ChevronLeft else AppIcons.ChevronRight,
                    iconSize = 15.dp,
                    background = GuideAccent.copy(alpha = if (trackerOpen) 0.12f else 0.18f),
                    borderColor = GuideAccent.copy(alpha = 0.55f),
                    compact = true,
                    contentDescription = if (trackerOpen) "Hide spell tracker" else "Show spell tracker"
                ) {
                    localSpellsOpen = !trackerOpen
                    onSpellsOpenChange(!trackerOpen)
                }
            }

            // ---- Row 2: the guide (open by default; the + / - button folds it) ----
            // The whole row joins the idle fade; only the header's timers and spell cells
            // stay lit (see Row 1). Simplified never renders it at all (see widgetModeLayout).
            if (guideRowVisible) {
                if (objectiveDescription.isNotBlank()) {
                    OutlinedText(
                        text = objectiveDescription,
                        color = if (coachIsSpeakingThisStep) GuideGold else GuideText,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("overlay_guide_text")
                            .graphicsLayer { alpha = fadeAlpha }
                    )
                }
                // Clock corrections, kept small and only while the guide is open.
                FlowRow(
                    modifier = Modifier
                        .graphicsLayer { alpha = fadeAlpha }
                        .testTag("overlay_clock_row"),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    GuideControl("−10s", GuideMuted, compact = true) {
                        elapsedSeconds = (elapsedSeconds - 10).coerceAtLeast(0)
                    }
                    GuideControl("+10s", GuideMuted, compact = true) {
                        elapsedSeconds = (elapsedSeconds + 10).coerceAtMost(GAME_CLOCK_MAX_SECONDS)
                    }
                    GuideControl("Reset", GuideMuted, compact = true) {
                        elapsedSeconds = 0
                        isRunning = false
                        turtleSlain = 0
                        lordSlain = 0
                        lastSlainAt = null
                        lastSlainWasLord = false
                        previousObjective = null
                    }
                    if (previousObjective != null) {
                        GuideControl("Undo slain", GuideGold, compact = true, onClick = {
                            previousObjective?.let { snapshot ->
                                turtleSlain = snapshot.turtleSlain
                                lordSlain = snapshot.lordSlain
                                lastSlainAt = snapshot.lastSlainAt
                                lastSlainWasLord = snapshot.lastSlainWasLord
                            }
                            previousObjective = null
                        })
                    }
                }
            }
        }
    }
}

/** Role letter used in the selector: R, J, M, G or E. */
private fun roleLetter(role: String): String = when (role) {
    "Roam" -> "R"
    "Jungle" -> "J"
    "Mid" -> "M"
    "Gold" -> "G"
    "EXP" -> "E"
    else -> role.take(1).uppercase()
}

private val TrackerSurface = MLBBPlusColors.GithubCard.copy(alpha = 0.46f)
private val TrackerSurfaceCooling = Color(0x663A2E0D)
private val TrackerBorder = MLBBPlusColors.GithubBorder.copy(alpha = 0.50f)
private val TrackerGold = MLBBPlusColors.Gold
private val TrackerMuted = MLBBPlusColors.GithubSecondary

private data class TrackedSpell(val name: String, val cooldownSeconds: Int)
private data class TrackedLaneSpell(
    val lane: String,
    val spell: TrackedSpell,
    val usedAtSeconds: Int? = null
)

// Save only Bundle-compatible primitives; the lane and spell data classes are not Parcelable.
private val trackedSpellsSaver = listSaver<List<TrackedLaneSpell>, Any>(
    save = { lanes -> lanes.flatMap { listOf(it.lane, it.spell.name, it.spell.cooldownSeconds, it.usedAtSeconds ?: -1) } },
    restore = { values -> values.chunked(4).map { lane ->
        TrackedLaneSpell(lane[0] as String, TrackedSpell(lane[1] as String, lane[2] as Int),
            (lane[3] as Int).takeIf { it >= 0 })
    } }
)

// FALLBACK only: used when a guide file has no battle_spells block. The live values come from
// <role>_guide.json -> battle_spells.spells (Sprint went 100s -> 75s in 2.2.23; this table said 100).
private val fallbackSpells = listOf(
    TrackedSpell("Aegis", 75),
    TrackedSpell("Arrival", 75),
    TrackedSpell("Execute", 90),
    TrackedSpell("Flicker", 120),
    TrackedSpell("Flameshot", 50),
    TrackedSpell("Inspire", 75),
    TrackedSpell("Petrify", 75),
    TrackedSpell("Purify", 90),
    TrackedSpell("Retribution", 35),
    TrackedSpell("Revitalize", 75),
    TrackedSpell("Sprint", 75),
    TrackedSpell("Vengeance", 75)
)


/** Seconds left as a short label that fits a 26 dp cell: always plain seconds ("108", "42"). */
private fun shortCooldown(seconds: Int): String = seconds.toString()

/** The enemy lane key ("EXP", "JG", "MID", "GOLD", "ROAM") as its one-letter label. */
private fun laneLetter(lane: String): String = when (lane) {
    "EXP" -> "E"
    "JG" -> "J"
    "MID" -> "M"
    "GOLD" -> "G"
    "ROAM" -> "R"
    else -> lane.take(1)
}

/**
 * Lane key -> the bundled lane emblem under assets/lanes/ (no extension). Internal, and paired with
 * `LaneRingTest.miniAndTheCardResolveTheSameFiveEmblems` plus the emblem check in
 * `scripts/validate_assets.py`: this mapping is how BOTH the card's tracker row and mini's pentagon
 * find their art, so a typo here quietly downgrades ten cells to letters.
 */
internal fun laneAssetName(lane: String): String = when (lane) {
    "EXP" -> "exp"
    "JG" -> "jungle"
    "MID" -> "mid"
    "GOLD" -> "gold"
    "ROAM" -> "roam"
    else -> lane.lowercase()
}

/**
 * The lane's MLBB emblem (assets/lanes/<lane>.webp) from the community achedon12/mlbb
 * lane visuals, quality-enhanced to 200x200 (4x Lanczos + unsharp) so the ~60px cell
 * rendering downsamples instead of upscales - sharp, not blurry. The emblems carry
 * their own dark rounded tile, so they render untinted inside the 22 dp cell. If the
 * asset is missing or fails to decode, the one-letter fallback keeps the cell legible.
 * Rendered by two shapes at the same 20 dp: the card's 22 dp tracker cell and mini's lane circle
 * inside a 44 dp circle (where a 7 sp lane name took the room a bigger tile used to have). One box
 * size is why the letter fallback needs no per-shape tuning. Decorative either way: the enclosing
 * cell already carries the lane's semantics.
 */
@Composable
private fun LaneIcon(
    lane: String,
    fallbackLetter: String,
    modifier: Modifier = Modifier
) {
    var failed by remember(lane) { mutableStateOf(false) }
    if (failed) {
        OutlinedText(
            text = fallbackLetter,
            color = TrackerMuted,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = modifier
        )
    } else {
        AsyncImage(
            model = "file:///android_asset/lanes/${laneAssetName(lane)}.webp",
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = modifier,
            onState = { state -> failed = state is AsyncImagePainter.State.Error }
        )
    }
}

private fun initialTrackedSpells(spells: List<TrackedSpell>, defaults: Map<String, String>) =
    listOf("EXP", "JG", "MID", "GOLD", "ROAM").map { lane ->
        val wanted = defaults[lane] ?: if (lane == "JG") "Retribution" else "Flicker"
        TrackedLaneSpell(lane, spells.firstOrNull { it.name == wanted } ?: spells.first())
    }

private fun formatCooldown(seconds: Int): String = "$seconds seconds"

/**
 * Seconds left on a lane's battle spell, 0 once it is ready again. Derived from game time
 * rather than wall-clock time, so pausing or correcting the game clock stays coherent.
 * Pure, and shared by the card's tracker row and mini's lane cluster.
 */
internal fun laneCooldownRemaining(cooldownSeconds: Int, usedAtSeconds: Int?, elapsedSeconds: Int): Int {
    val usedAt = usedAtSeconds ?: return 0
    return (cooldownSeconds - (elapsedSeconds - usedAt).coerceAtLeast(0)).coerceAtLeast(0)
}

/** Fraction of the cooldown already gone, for the cell's progress bar. 0f when ready. */
internal fun laneCooldownProgress(cooldownSeconds: Int, usedAtSeconds: Int?, elapsedSeconds: Int): Float {
    if (cooldownSeconds <= 0 || usedAtSeconds == null) return 0f
    return ((elapsedSeconds - usedAtSeconds).toFloat() / cooldownSeconds).coerceIn(0f, 1f)
}

/**
 * The five bubble-ring sectors, in [LANE_RING_ORDER] order, built from exactly the numbers the
 * cluster is drawing. Lives here rather than in LaneRing.kt because the lane spell types are private
 * to this file, and because reading them through the same two helpers the card reads them through
 * is what keeps the ring and the seconds from ever disagreeing.
 */
private fun laneRingSectors(
    availableSpells: List<TrackedSpell>,
    trackedSpells: List<TrackedLaneSpell>,
    elapsedSeconds: Int
): List<LaneRingSector> = LANE_RING_ORDER.mapNotNull { lane ->
    val laneSpell = trackedSpells.firstOrNull { it.lane == lane } ?: return@mapNotNull null
    val spell = availableSpells.firstOrNull { it.name == laneSpell.spell.name } ?: laneSpell.spell
    val remaining = laneCooldownRemaining(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds)
    LaneRingSector(
        lane = lane,
        charge = laneRingCharge(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds),
        ready = laneRingIsReady(remaining),
        urgent = remaining in 1..LANE_RING_URGENT_SECONDS
    )
}

/**
 * Mini's bubble: the five lane names printed on the ring band, so a sector's clock position is not
 * the only thing saying which lane it is. Drawn as real text over the painted ring rather than as
 * part of the arc, because the arc is stroked geometry in [Modifier.laneRing] and text needs a
 * typeface, a shadow and a font scale — all of which OutlinedText already handles for the seconds.
 *
 * Only ever composed while the ring is up (see [showsLaneRing]), and positioned by the same
 * [lanePentagonOffsets] the pentagon uses, at the band's own centre radius: the two shapes put a
 * lane on the same angle on purpose, so they share the maths that says where that is.
 */
@Composable
internal fun LaneRingBandLabels(sectors: List<LaneRingSector>, modifier: Modifier = Modifier) {
    val radiusDp = (LANE_RING_SIZE / 2 - LANE_RING_BAND / 2).value
    val offsets = lanePentagonOffsets(radiusDp)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        sectors.forEach { sector ->
            val index = laneRingPositionIndex(sector.lane) ?: return@forEach
            val (offsetXDp, offsetYDp) = offsets[index]
            OutlinedText(
                text = laneShortLabel(sector.lane),
                // One ink for every state: the shadow is what separates it from the gold band and
                // from the game behind it, so the label does not need a colour of its own.
                color = GuideText,
                fontSize = RING_BAND_LABEL_SIZE,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.sp,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .offset(offsetXDp.dp, offsetYDp.dp)
                    .clearAndSetSemantics { }
            )
        }
    }
}

/** The lane cell for TalkBack, worded the same in the tracker row and in mini's cluster. */
private fun laneSpellDescription(lane: String, spellName: String, remainingSeconds: Int): String =
    if (remainingSeconds > 0) {
        "$lane, $spellName, ${formatCooldown(remainingSeconds)} remaining. Tap to cancel cooldown; long-press to change spell."
    } else {
        "$lane, $spellName ready. Tap when used; long-press to change spell."
    }

/**
 * Compact enemy battle-spell cooldown tracker, one cell per lane. Tap a lane when its
 * enemy uses the selected spell; long-press to change spell. The cooldown is
 * derived from game time, so pausing or adjusting the game clock stays coherent.
 *
 * Width: this composable is intentionally width-agnostic — it fills whatever
 * its parent gives it. [RoamGuideWidget] places it in the header card (70% of
 * screen width in landscape), so each of the 5 cells is about one fifth of that.
 *
 * Stateless apart from its open menu: [trackedSpells] belongs to [RoamGuideWidget] so mini's
 * [MiniSpellCluster] counts down the same taps, and the two shapes can trade over a mode change
 * without dropping a running cooldown.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EnemySpellTrackerWidget(
    elapsedSeconds: Int,
    spells: List<TrackedSpell>,
    trackedSpells: List<TrackedLaneSpell>,
    onTrackedSpellsChange: (List<TrackedLaneSpell>) -> Unit,
    modifier: Modifier = Modifier,
    onSpellUsed: ((spellName: String, cooldownSeconds: Int) -> Unit)? = null
) {
    var openPickerLane by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // ENEMY / "Tap = used · Hold = change" header REMOVED.
        // Moved to ? help menu in Roam header. Saves one row + no clipping.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            trackedSpells.forEach { laneSpell ->
                // Cooldown always from the CURRENT guide's table (saved state may hold an older value).
                val spell = spells.firstOrNull { it.name == laneSpell.spell.name } ?: laneSpell.spell
                val remaining = laneCooldownRemaining(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds)
                val isCoolingDown = remaining > 0
                val progress = laneCooldownProgress(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds)

                Box(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (isCoolingDown) TrackerSurfaceCooling else TrackerSurface)
                            .border(
                                1.dp,
                                if (isCoolingDown) TrackerGold.copy(alpha = 0.55f) else TrackerBorder,
                                RoundedCornerShape(9.dp)
                            )
                            .combinedClickable(
                                onClick = {
                                    if (!isCoolingDown) {
                                        onSpellUsed?.invoke(spell.name, spell.cooldownSeconds)
                                    }
                                    onTrackedSpellsChange(
                                        trackedSpells.map { current ->
                                            if (current.lane == laneSpell.lane) {
                                                current.copy(usedAtSeconds = if (isCoolingDown) null else elapsedSeconds)
                                            } else current
                                        }
                                    )
                                },
                                onLongClick = { openPickerLane = laneSpell.lane },
                                onLongClickLabel = "Change ${laneSpell.lane} battle spell"
                            )
                            .semantics {
                                contentDescription = laneSpellDescription(laneSpell.lane, spell.name, remaining)
                            }
                            .testTag("overlay_spell_${laneSpell.lane.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        // One line per cell: while a cooldown runs, the seconds left replace
                        // the lane emblem (the gold border + progress bar already say
                        // "cooling"), so the row stays 22 dp tall. When ready, the lane's
                        // MLBB emblem (assets/lanes/<lane>.webp) identifies it. The bundled
                        // emblems are 200x200 quality-enhanced versions of the community
                        // lane visuals, so they stay sharp at cell density (no upscale).
                        if (isCoolingDown) {
                            OutlinedText(
                                text = shortCooldown(remaining),
                                color = TrackerGold.copy(alpha = 0.95f),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.3.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                        } else {
                            LaneIcon(
                                lane = laneSpell.lane,
                                fallbackLetter = laneLetter(laneSpell.lane),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (isCoolingDown) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .height(3.dp)
                                    .background(TrackerGold, RoundedCornerShape(2.dp))
                                    .align(Alignment.BottomStart)
                            )
                        }
                    }

                    LaneSpellPickerMenu(
                        expanded = openPickerLane == laneSpell.lane,
                        spells = spells,
                        selectedName = laneSpell.spell.name,
                        onDismiss = { openPickerLane = null },
                        onPick = { picked ->
                            onTrackedSpellsChange(
                                trackedSpells.map { current ->
                                    if (current.lane == laneSpell.lane) current.copy(spell = picked, usedAtSeconds = null)
                                    else current
                                }
                            )
                        }
                    )
                }
            }
        }
    }
}

/**
 * A menu's order is a presentation choice, not the data's: the roster ships spells in the order the
 * guide happens to list them, which makes a five-item picker a memory test. So pickers go A→Z by
 * name, case-insensitively, because "Flicker" must not jump above "Arrow" on a capital letter. Ties
 * keep their input order, since the sort is stable.
 */
internal fun <T> inPickerOrder(items: List<T>, nameOf: (T) -> String): List<T> =
    items.sortedBy { nameOf(it).lowercase() }

/**
 * The long-press menu that changes a lane's battle spell. Shared by the card's tracker row and
 * mini's lane cluster, so both shapes offer the same list from the same guide table, in the same
 * order — the alphabetical one [inPickerOrder] gives.
 */
@Composable
private fun LaneSpellPickerMenu(
    expanded: Boolean,
    spells: List<TrackedSpell>,
    selectedName: String,
    onDismiss: () -> Unit,
    onPick: (TrackedSpell) -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        inPickerOrder(spells) { it.name }.forEach { spell ->
            val isSelected = spell.name == selectedName
            DropdownMenuItem(
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isSelected) {
                            AppIcon(AppIcons.Check, contentDescription = null, tint = TrackerGold, size = 12.dp)
                        }
                        Text(
                            text = "${spell.name} · ${spell.cooldownSeconds}s",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) TrackerGold else Color.Unspecified
                        )
                    }
                },
                onClick = {
                    onPick(spell)
                    onDismiss()
                }
            )
        }
    }
}

/**
 * Mini mode's whole widget: the five enemy lanes as 44 dp circles at the points of a pentagon, each
 * carrying its lane emblem, with one control in the dead centre that folds the widget back to the bubble.
 *
 * The geometry is the mock's, measured in design-canvas/mini-mode-03.html: a 43 dp circumradius, so
 * the cluster is a circle 134 dp across — the same *shape* as the bubble it collapses to, a little over
 * twice the size. The lane order is [LANE_RING_ORDER] (ROAM at 12 o'clock, then JG, EXP, GOLD, MID
 * clockwise), which is the order the bubble's ring paints: a gold sector at 2 o'clock and the JG circle
 * at 2 o'clock are the same lane, and that is what makes the ring readable without opening this.
 *
 * Same taps as the card's tracker — tap marks the lane's spell used, tap again cancels the cooldown,
 * long-press switches spell — over the same hoisted [trackedSpells], so switching display mode never
 * resets a running countdown. There is no timer, no role selector and no guide row here: in mini the
 * game clock starts on its own (see [widgetModeLayout]), which is what keeps the seconds on these
 * circles moving while the widget is open or collapsed.
 *
 * Dragging is deliberately NOT the centre control's job. The container around the whole overlay takes
 * the gesture past the touch slop, so you can already drag from anywhere and a tap still lands; making
 * the centre the only drag surface would be a regression. The centre does one thing — collapse — which
 * also keeps the trash target's rule intact: dismissal stays "collapse, then drag onto the trash".
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiniSpellCluster(
    elapsedSeconds: Int,
    availableSpells: List<TrackedSpell>,
    trackedSpells: List<TrackedLaneSpell>,
    onTrackedSpellsChange: (List<TrackedLaneSpell>) -> Unit,
    fadeAlpha: Float,
    returnLabel: String,
    onSpellUsed: (spellName: String, cooldownSeconds: Int) -> Unit,
    onReturnToBubble: () -> Unit,
    modifier: Modifier = Modifier
) {
    var openPickerLane by remember { mutableStateOf<String?>(null) }
    val offsets = lanePentagonOffsets(MINI_PENTAGON_RADIUS_DP)
    Box(
        modifier = modifier
            .testTag("overlay_mini_cluster")
            .size(MINI_CLUSTER_SIZE)
            .clip(CircleShape)
            // The card's idle fade, in colour alphas rather than a layer alpha, for the same reason:
            // the lane circles are the readout and must stay at full opacity.
            .background(GuideBackground.copy(alpha = GuideBackground.alpha * fadeAlpha))
            .border(1.dp, GuideBorder.copy(alpha = GuideBorder.alpha * fadeAlpha), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        LANE_RING_ORDER.forEachIndexed { index, lane ->
            val laneSpell = trackedSpells.firstOrNull { it.lane == lane } ?: return@forEachIndexed
            val spell = availableSpells.firstOrNull { it.name == laneSpell.spell.name } ?: laneSpell.spell
            val remaining = laneCooldownRemaining(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds)
            val isCoolingDown = remaining > 0
            val urgent = remaining in 1..LANE_RING_URGENT_SECONDS
            val charge = laneRingCharge(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds)
            val (offsetXDp, offsetYDp) = offsets.getOrElse(index) { 0f to 0f }

            Box(
                modifier = Modifier
                    .size(MINI_LANE_SIZE)
                    .offset(offsetXDp.dp, offsetYDp.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(CircleShape)
                        .background(if (isCoolingDown) TrackerSurfaceCooling else TrackerSurface)
                        .border(
                            1.dp,
                            if (isCoolingDown) TrackerGold.copy(alpha = 0.72f) else TrackerBorder,
                            CircleShape
                        )
                        // The lane's own charge, on the inside of its border: the same fraction the
                        // bubble is painting, so one number is drawn twice rather than twice measured.
                        // Full gold is what "he still has it" looks like — laneRingCharge is 1f for a
                        // spell that was never used and for one that just came back, so no branch here
                        // is needed for the resting state, and none is allowed to disagree.
                        .drawBehind {
                            val inset = 2.5.dp.toPx()
                            drawArc(
                                color = if (urgent) GuideRed else TrackerGold,
                                startAngle = -90f,
                                sweepAngle = 360f * charge,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - inset * 2f, size.height - inset * 2f),
                                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        .combinedClickable(
                            onClick = {
                                if (!isCoolingDown) onSpellUsed(spell.name, spell.cooldownSeconds)
                                onTrackedSpellsChange(
                                    trackedSpells.map { current ->
                                        if (current.lane == lane) {
                                            current.copy(usedAtSeconds = if (isCoolingDown) null else elapsedSeconds)
                                        } else current
                                    }
                                )
                            },
                            onLongClick = { openPickerLane = lane },
                            onLongClickLabel = "Change $lane battle spell"
                        )
                        .semantics {
                            contentDescription = laneSpellDescription(lane, spell.name, remaining)
                        }
                        .testTag("overlay_mini_lane_${lane.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    // Two lines rather than one swap: the lane's name stays put while the slot above
                    // it holds the emblem, then the seconds left from the moment he uses it. The name
                    // is what makes a 20 dp tile unambiguous at a glance, and it keeps a number
                    // attached to a lane when the ring is on the other side of the screen.
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (isCoolingDown) {
                            OutlinedText(
                                text = shortCooldown(remaining),
                                color = if (urgent) GuideRed else TrackerGold.copy(alpha = 0.95f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            // The same emblem the card's tracker renders, from the achedon12/mlbb lane
                            // set bundled at 200x200, at the card's own size. Mini was drawn with
                            // vector glyphs first; the real art won.
                            LaneIcon(
                                lane = lane,
                                fallbackLetter = laneLetter(lane),
                                modifier = Modifier.size(MINI_LANE_ICON_SIZE)
                            )
                        }
                        OutlinedText(
                            text = laneShortLabel(lane),
                            color = GuideText,
                            fontSize = MINI_LANE_LABEL_SIZE,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.3.sp,
                            maxLines = 1,
                            // A large system font scale is the one way this stops fitting: the tile
                            // is dp, the label is sp, so at 200% the word outgrows the circle. Truncate
                            // rather than spill sideways over the neighbouring lane's cell.
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            // Decorative: the cell's own sentence already names the lane, the spell and
                            // the seconds, so reading the name twice to TalkBack is a worse UX.
                            modifier = Modifier.clearAndSetSemantics { }
                        )
                    }
                }

                LaneSpellPickerMenu(
                    expanded = openPickerLane == lane,
                    spells = availableSpells,
                    selectedName = laneSpell.spell.name,
                    onDismiss = { openPickerLane = null },
                    onPick = { picked ->
                        onTrackedSpellsChange(
                            trackedSpells.map { current ->
                                if (current.lane == lane) current.copy(spell = picked, usedAtSeconds = null)
                                else current
                            }
                        )
                    }
                )
            }
        }

        // The way out, in the dead centre where the mock puts it. One job: collapse to the bubble,
        // which keeps the clock and every cooldown alive — and the bubble is where the ring carries
        // on painting them, so nothing about a running countdown is lost by leaving this screen.
        Box(
            modifier = Modifier
                .size(MINI_CENTER_SIZE)
                .clip(CircleShape)
                .background(GuideSurface)
                .border(1.dp, GuideBorder, CircleShape)
                .clickable(onClick = onReturnToBubble)
                .semantics { contentDescription = returnLabel }
                .testTag("overlay_mini_return"),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(
                icon = AppIcons.ChevronLeft,
                contentDescription = null,
                tint = GuideMuted,
                size = 13.dp
            )
        }
    }
}

@Composable
private fun OutlinedText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight = FontWeight.Normal,
    fontFamily: FontFamily = FontFamily.SansSerif,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    letterSpacing: TextUnit = TextUnit.Unspecified
) {
    Box(
        modifier = modifier,
        contentAlignment = when (textAlign) {
            TextAlign.Center -> Alignment.Center
            TextAlign.End -> Alignment.CenterEnd
            else -> Alignment.CenterStart
        }
    ) {
        androidx.compose.material3.Text(
            text = text,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            maxLines = maxLines,
            overflow = overflow,
            textAlign = textAlign,
            lineHeight = lineHeight,
            letterSpacing = letterSpacing,
            style = TextStyle(
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.9f),
                    offset = Offset(0f, 1f),
                    blurRadius = 3f
                )
            )
        )
    }
}

/** The step as the coach reads it: a stable key for auto-speak, and the text fragments. */
private fun GuideStep.toSpoken(planId: String, index: Int): SpokenStep = SpokenStep(
    key = "$planId#$index#$startSeconds",
    startSeconds = startSeconds,
    fragments = listOf(phase, callout, description.ifBlank { compact })
        .map { it.trim() }
        .filter { it.isNotBlank() }
)

@Composable
private fun GuideControl(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    contentDescription: String = label,
    background: Color = GuideSurface,
    borderColor: Color = GuideBorder,
    fontWeight: FontWeight = FontWeight.SemiBold,
    fontSize: TextUnit = 10.sp,
    // When [icon] is set it is drawn instead of the [label] text (chevron controls).
    icon: ImageVector? = null,
    iconSize: Dp = 14.dp,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = if (compact) 24.dp else 30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(background)
            .border(1.dp, borderColor, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 5.dp else 7.dp, vertical = if (compact) 2.dp else 4.dp)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            AppIcon(
                icon = icon,
                contentDescription = null,
                tint = color,
                size = iconSize
            )
        } else {
            OutlinedText(
                text = label,
                color = color,
                fontSize = fontSize,
                lineHeight = if (compact) 14.sp else 16.sp,
                fontWeight = fontWeight,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

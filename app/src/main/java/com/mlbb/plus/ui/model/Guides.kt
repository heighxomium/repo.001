package com.mlbb.plus.ui.model

import androidx.compose.runtime.Immutable
import android.content.Context
import com.mlbb.plus.Diag
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

// ============================================================
// plus/ui/model/Guides.kt  ->  NEW
// ------------------------------------------------------------
// Shared typed model for the guides consumed by screens and the in-game overlay.
// Loaded once by AssetGameDataRepository AFTER heroes, so picks link to heroes.json
// ids while the timeline, objective rules and spell data remain in the same snapshot.
// HeroPick/GuideType names are shared by every consumer; do not add a parallel widget parser.
// ============================================================

@Immutable
data class GuideSpell(val name: String, val cooldownSeconds: Int, val note: String = "")

/** Blessing (roam), Retribution type (jungle) or Emblem entry (mid / gold / exp). */
@Immutable
data class GuideBuff(
    val id: String = "",
    val name: String = "",
    val type: String = "",
    val effect: String = "",
    val cooldown: String = "",
    val bestFor: List<String> = emptyList(),
    val unlock: String = ""
)

@Immutable
data class GuideNote(val title: String, val text: String)

@Immutable
data class HeroPick(
    val name: String,
    val archetype: String = "",
    val note: String = "",
    /** id in heroes.json, or null when the name is not in heroes.json. */
    val heroId: Int? = null
)

@Immutable
data class GuideTimelineStep(
    val startSeconds: Int = 0,
    val endSeconds: Int = 0,
    val description: String = "",
    val timeLabel: String = "",
    val phase: String = "",
    val callout: String = "",
    val checklist: List<String> = emptyList(),
    val vision: String = "",
    val decision: String = "",
    val dont: String = "",
    val compact: String = "",
    val objectiveContest: String = "",
    val objectiveTrade: String = ""
)

@Immutable
data class GuideObjectiveTemplates(
    val turtleContest: String = "",
    val turtleTrade: String = "",
    val lordContest: String = "",
    val lordTrade: String = ""
)

@Immutable
data class GuideObjectiveTimers(
    val turtleFirst: Int = 120,
    val turtleRespawn: Int = 120,
    /**
     * Maximum Turtles per game, and the count at which the overlay's Turtle tracker stops
     * (`GuideModel`). Four is what the Roam guide's 2026-12-04 source audit established
     * from consulted map sources; the fallback has to match the audited guides rather than
     * the pre-audit three, or a guide that omits the field silently under-counts.
     */
    val turtleMax: Int = 4,
    val noNewTurtleAfter: Int = 360,
    val convertAt: Int = 480,
    val convertDelay: Int = 5,
    val lordAfterTurtle: Int = 120,
    val lordRespawnEarly: Int = 180,
    val lordRespawnLate: Int = 120,
    val lordEvolveAt: Int = 1080
)

@Immutable
data class GuideType(
    val id: String,
    val label: String,
    val playstyle: String = "",
    val heroes: List<HeroPick> = emptyList(),
    val battleSpells: List<String> = emptyList(),
    val emblem: String = "",
    val coreItems: List<String> = emptyList(),
    val strengths: List<String> = emptyList(),
    val weaknesses: List<String> = emptyList(),
    val winCondition: String = "",
    val loseCondition: String = "",
    val blessing: String = "",
    val blessingId: String = "",
    val blessingAlt: String = "",
    val steps: List<GuideTimelineStep> = emptyList(),
    val objectiveTemplates: GuideObjectiveTemplates = GuideObjectiveTemplates(),
    /** One-line archetype blurb from <role>_types_verified.mapping (may be blank). */
    val blurb: String = ""
) {
    val stepCount: Int get() = steps.size
    /** "Initiator - Start Fight" -> "Initiator" (what the widget header and dropdowns show). */
    val shortLabel: String get() = label.substringBefore(" - ").trim().ifBlank { id }
}

@Immutable
data class GuideFile(
    val role: String,
    val assetName: String,
    val title: String = "",
    val version: String = "",
    val patch: String = "",
    val latest: Boolean = false,
    val season: String = "",
    val updated: String = "",
    val mechanics: List<GuideNote> = emptyList(),
    val globalRules: List<String> = emptyList(),
    val heroPoolRule: String = "",
    /** Blessings (roam) or Retribution types (jungle); empty for the other roles. */
    val buffs: List<GuideBuff> = emptyList(),
    val buffsLabel: String = "",
    val emblemGuide: List<GuideBuff> = emptyList(),
    val spells: List<GuideSpell> = emptyList(),
    val spellDefaults: Map<String, String> = emptyMap(),
    val objectiveTimers: GuideObjectiveTimers = GuideObjectiveTimers(),
    val types: List<GuideType> = emptyList()
) {
    val stepCount: Int get() = types.sumOf { it.stepCount }
    fun type(id: String): GuideType? = types.firstOrNull { it.id.equals(id, ignoreCase = true) }
}

/** "This hero is a pick in <role> guide, <type>". */
@Immutable
data class HeroGuideRef(val role: String, val typeId: String, val typeLabel: String, val note: String)

/** "This item is a core item in <role> guide, <type>". */
@Immutable
data class ItemGuideRef(val role: String, val typeId: String, val typeLabel: String)

// ---------- loader ----------

private fun JSONArray?.toStrings(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { i ->
        runCatching {
            val v = get(i)
            if (v == JSONObject.NULL) null else v.toString().trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }
}

private fun JSONObject.str(key: String): String =
    if (has(key) && !isNull(key)) optString(key).trim() else ""

private fun titleCase(key: String): String =
    key.split('_').filter { it.isNotEmpty() }.joinToString(" ") { part -> part.replaceFirstChar { it.uppercase(Locale.ROOT) } }

object GuideLoader {

    /** Display name of the guide asset; the data itself lives under guides/<role>/. */
    fun assetNameFor(role: String): String = "${role.lowercase(Locale.ROOT)}_guide.json"

    /**
     * Rebuild the legacy single-file guide shape from guides/<role>/:
     * meta.json carries meta/battle_spells/blessings/… plus the ordered "types" index; each type
     * directory contributes profile.json (identity, picks, conditions) and steps.json (timeline).
     */
    internal fun loadGuideRoot(context: Context, role: String): JSONObject {
        val key = role.lowercase(Locale.ROOT)
        val root = JSONObject(DatasetStore.open(context, "guides/$key/meta.json").bufferedReader().use { it.readText() })
        val types = root.optJSONArray("types") ?: error("guides/$key/meta.json is missing the 'types' index.")
        val roles = JSONArray()
        for (index in 0 until types.length()) {
            val typeId = types.optString(index)
            if (typeId.isBlank()) continue
            val profile = JSONObject(
                DatasetStore.open(context, "guides/$key/$typeId/profile.json").bufferedReader().use { it.readText() }
            )
            val stepsRoot = JSONObject(
                DatasetStore.open(context, "guides/$key/$typeId/steps.json").bufferedReader().use { it.readText() }
            )
            profile.put("steps", stepsRoot.optJSONArray("steps") ?: JSONArray())
            roles.put(profile)
        }
        root.put("roles", roles)
        return root
    }

    internal fun loadAll(
        context: Context,
        heroes: List<Hero>,
        diagnostics: DatasetDiagnosticsCollector = DatasetDiagnosticsCollector.DISCARD
    ): Map<String, GuideFile> {
        val byName = heroes.associateBy { it.name.trim().lowercase(Locale.ROOT) }
        val out = LinkedHashMap<String, GuideFile>()
        for (role in RoleTypes.roles) {
            load(context, role, byName, diagnostics)?.let { out[role] = it }
        }
        return out
    }

    private fun parseBuff(o: JSONObject) = GuideBuff(
        id = o.str("id"), name = o.str("name"), type = o.str("type"), effect = o.str("effect"),
        cooldown = o.str("cooldown"), bestFor = o.optJSONArray("best_for").toStrings(), unlock = o.str("unlock")
    )

    private fun parseBuffs(arr: JSONArray?): List<GuideBuff> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { parseBuff(it) } }
    }

    private fun parseObjectiveTimers(meta: JSONObject): GuideObjectiveTimers {
        val defaults = GuideObjectiveTimers()
        val timers = meta.optJSONObject("objective_timers") ?: return defaults
        val turtle = timers.optJSONObject("turtle")
        val lord = timers.optJSONObject("lord")
        return GuideObjectiveTimers(
            turtleFirst = turtle?.optInt("first_spawn_seconds", defaults.turtleFirst) ?: defaults.turtleFirst,
            turtleRespawn = turtle?.optInt("respawn_seconds", defaults.turtleRespawn) ?: defaults.turtleRespawn,
            turtleMax = turtle?.optInt("max_per_game", defaults.turtleMax) ?: defaults.turtleMax,
            noNewTurtleAfter = turtle?.optInt("no_new_turtle_if_last_slain_after_seconds", defaults.noNewTurtleAfter) ?: defaults.noNewTurtleAfter,
            convertAt = turtle?.optInt("auto_convert_to_lord_at_seconds", defaults.convertAt) ?: defaults.convertAt,
            convertDelay = turtle?.optInt("auto_convert_delay_if_no_damage_seconds", defaults.convertDelay) ?: defaults.convertDelay,
            lordAfterTurtle = defaults.lordAfterTurtle,
            lordRespawnEarly = lord?.optInt("respawn_seconds_before_18min", defaults.lordRespawnEarly) ?: defaults.lordRespawnEarly,
            lordRespawnLate = lord?.optInt("respawn_seconds_after_18min", defaults.lordRespawnLate) ?: defaults.lordRespawnLate,
            lordEvolveAt = lord?.optInt("evolves_at_seconds", defaults.lordEvolveAt) ?: defaults.lordEvolveAt
        )
    }

    private fun load(
        context: Context,
        role: String,
        heroesByName: Map<String, Hero>,
        diagnostics: DatasetDiagnosticsCollector
    ): GuideFile? = runCatching {
        val assetName = assetNameFor(role)
        val root = loadGuideRoot(context, role)
        val meta = root.optJSONObject("meta") ?: JSONObject()
        val key = role.lowercase(Locale.ROOT)

        val mechanics = buildList {
            val m = meta.optJSONObject("${key}_mechanics")
            if (m != null) {
                val iter = m.keys()
                while (iter.hasNext()) {
                    val k = iter.next()
                    val text = m.str(k)
                    if (text.isNotBlank()) add(GuideNote(titleCase(k), text))
                }
            }
        }

        val blurbs = buildMap<String, String> {
            val mapping = meta.optJSONObject("${key}_types_verified")?.optJSONObject("mapping")
            if (mapping != null) {
                val iter = mapping.keys()
                while (iter.hasNext()) {
                    val k = iter.next()
                    put(k, mapping.str(k))
                }
            }
        }
        // Mapping keys are the archetype ("burst"); type ids carry a lane suffix ("burst_gold").
        fun blurbFor(typeId: String): String = blurbs.entries
            .filter { typeId == it.key || typeId.startsWith(it.key + "_") }
            .maxByOrNull { it.key.length }?.value.orEmpty()

        val rolesArr = root.optJSONArray("roles") ?: root.optJSONArray("plans") ?: root.optJSONArray("types") ?: JSONArray()
        val types = buildList {
            for (i in 0 until rolesArr.length()) {
                val o = rolesArr.optJSONObject(i) ?: continue
                val stepArray = o.optJSONArray("steps")
                val steps = buildList {
                    if (stepArray != null) {
                        for (j in 0 until stepArray.length()) {
                            val step = stepArray.optJSONObject(j) ?: continue
                            add(
                                GuideTimelineStep(
                                    startSeconds = step.optInt("startSeconds").coerceAtLeast(0),
                                    endSeconds = step.optInt("endSeconds").coerceAtLeast(0),
                                    description = step.str("instruction").ifBlank { step.str("description") },
                                    timeLabel = step.str("timeLabel"),
                                    phase = step.str("phase"),
                                    callout = step.str("callout").ifBlank { step.str("objective") },
                                    checklist = step.optJSONArray("checklist").toStrings(),
                                    vision = step.str("vision"),
                                    decision = step.str("decision"),
                                    dont = step.str("dont"),
                                    compact = step.str("compact"),
                                    objectiveContest = step.str("objective_contest"),
                                    objectiveTrade = step.str("objective_trade")
                                )
                            )
                        }
                    }
                }.sortedBy { it.startSeconds }
                if (steps.isEmpty()) continue // the widget skips types without steps too
                val id = o.str("id")
                val templates = o.optJSONObject("objective_templates")
                val heroArr = o.optJSONArray("heroes")
                val picks = buildList {
                    if (heroArr != null) {
                        for (j in 0 until heroArr.length()) {
                            val entry = heroArr.optJSONObject(j)
                            val name = entry?.str("name") ?: heroArr.optString(j).trim()
                            if (name.isBlank()) continue
                            add(
                                HeroPick(
                                    name = name,
                                    archetype = entry?.str("archetype").orEmpty(),
                                    note = entry?.str("note").orEmpty(),
                                    heroId = heroesByName[name.lowercase(Locale.ROOT)]?.id
                                )
                            )
                        }
                    }
                }
                val coreArr = o.optJSONArray("core_items")
                val core = buildList {
                    if (coreArr != null) {
                        for (j in 0 until coreArr.length()) {
                            val entry = coreArr.optJSONObject(j)
                            val name = entry?.str("name") ?: coreArr.optString(j).trim()
                            if (name.isNotBlank()) add(name)
                        }
                    }
                }
                add(
                    GuideType(
                        id = id,
                        label = o.str("label").ifBlank { id },
                        playstyle = o.str("playstyle"),
                        heroes = picks,
                        battleSpells = o.optJSONArray("battle_spells").toStrings(),
                        emblem = o.str("emblem"),
                        coreItems = core,
                        strengths = o.optJSONArray("strengths").toStrings(),
                        weaknesses = o.optJSONArray("weaknesses").toStrings(),
                        winCondition = o.str("win_condition"),
                        loseCondition = o.str("lose_condition"),
                        blessing = o.str("blessing"),
                        blessingId = o.str("blessing_id"),
                        blessingAlt = o.str("blessing_alt"),
                        steps = steps,
                        objectiveTemplates = GuideObjectiveTemplates(
                            turtleContest = templates?.str("turtle_contest").orEmpty(),
                            turtleTrade = templates?.str("turtle_trade").orEmpty(),
                            lordContest = templates?.str("lord_contest").orEmpty(),
                            lordTrade = templates?.str("lord_trade").orEmpty()
                        ),
                        blurb = blurbFor(id)
                    )
                )
            }
        }
        if (types.isEmpty()) return@runCatching null

        val bs = root.optJSONObject("battle_spells")
        val spellsArr = bs?.optJSONArray("spells")
        val spells = buildList {
            if (spellsArr != null) {
                for (i in 0 until spellsArr.length()) {
                    val s = spellsArr.optJSONObject(i) ?: continue
                    val name = s.str("name")
                    val cd = s.optInt("cooldown_seconds", 0)
                    if (name.isNotBlank() && cd > 0) add(GuideSpell(name, cd, s.str("note")))
                }
            }
        }
        val defaults = buildMap<String, String> {
            val d = bs?.optJSONObject("defaults")
            if (d != null) {
                val iter = d.keys()
                while (iter.hasNext()) {
                    val k = iter.next()
                    put(k.uppercase(Locale.ROOT), d.str(k))
                }
            }
        }
        val timers = parseObjectiveTimers(meta)
        val blessings = parseBuffs(root.optJSONArray("blessings"))
        val retributions = parseBuffs(root.optJSONArray("retribution_types"))

        GuideFile(
            role = role,
            assetName = assetName,
            title = meta.str("title"),
            version = meta.str("version"),
            patch = meta.str("patch"),
            latest = meta.optBoolean("latest", root.optBoolean("latest", false)),
            season = meta.str("season"),
            updated = meta.str("updated"),
            mechanics = mechanics,
            globalRules = meta.optJSONArray("global_rules").toStrings(),
            heroPoolRule = meta.optJSONObject("hero_pool_rule")?.str("rule").orEmpty(),
            buffs = blessings.ifEmpty { retributions },
            buffsLabel = if (blessings.isNotEmpty()) "Blessings" else if (retributions.isNotEmpty()) "Retribution" else "",
            emblemGuide = parseBuffs(root.optJSONArray("emblem_guide")),
            spells = spells,
            spellDefaults = defaults,
            objectiveTimers = timers,
            types = types
        )
    }.onFailure { failure ->
        // Never crash on a bad guide asset, but never lose the reason either: a corrupt
        // guides/<role>/ file drops the whole role, and without this the Home card says "missing"
        // while Settings diagnostics and logcat stay silent (P3.04).
        val path = "guides/${role.lowercase(Locale.ROOT)}"
        Diag.data.e(failure) { "$path parse failed" }
        diagnostics.recordFileFailure(path, failure)
    }.getOrNull()
}

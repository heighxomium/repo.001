package com.mlbb.plus.ui.model

import androidx.compose.runtime.Immutable

/**
 * Data model for the bundled JSON assets: heroes, items, patch notes and the Academy tables.
 *
 * Split on the 2026-12-06 quality sweep, which found this file at 1,366 lines. The tolerant
 * parser now lives in `JsonLoader.kt`; `GameData.kt` is a compatibility facade over the
 * repository-backed `GameDataSnapshot` store.
 *
 * Parsing is tolerant by design: one malformed entry is skipped, never the whole list, and
 * a missing key or JSON `null` falls back to the documented default. A skip is reported through
 * `DatasetDiagnostics.kt`; the tier/status/recipe vocabulary is typed in `HeroTier.kt` and
 * `CatalogStatus.kt`, and the raw source strings below are preserved beside them.
 */

const val FALLBACK_PATCH_VERSION = "2.2.23"
const val FALLBACK_ADVANCED_PATCH_VERSION = "2.2.32"

// Single source of truth for Role -> Type. The ROLES are fixed; the TYPES are whatever
// the role's <role>_guide.json declares in its "roles" array (ids like "initiator",
// "crit", "tank_exp"). Before this was a hardcoded list ("Tank"/"Support" for Roam,
// "Marksman"/"Mage" for Gold, ...) that did not match the guide ids, so the launcher
// could only ever start the widget on the first type of most roles.
// The launcher stores / passes the type ID; callers pass one loaded guide map to these pure helpers.
object RoleTypes {
    val roles = listOf("Roam", "Jungle", "Mid", "Gold", "EXP")

    /** Type ids for a role, in guide-file order. Empty when the role has no guide file. */
    fun typesFor(role: String, guides: Map<String, GuideFile>): List<String> =
        guides[role]?.types?.map { it.id }.orEmpty()

    /** Short display label ("Initiator") for a type id; falls back to the id itself. */
    fun labelFor(role: String, typeId: String, guides: Map<String, GuideFile>): String =
        guides[role]?.type(typeId)?.shortLabel ?: typeId

    fun defaultTypeFor(role: String, guides: Map<String, GuideFile>): String =
        typesFor(role, guides).firstOrNull().orEmpty()
}

// ---------- HERO ----------

/** Media-dataset icon path (support/docs/main/data.md "Media datasets"): ids map to
 *  `icons/<family>/<id>.webp`; an unpublished id (0) maps to null and the UI
 *  falls back to its tinted tile. Produced by support/scripts/datasets/build_image_assets.py. */
fun mediaIconPath(family: String, id: Int): String? = if (id > 0) "icons/$family/$id.webp" else null

/** Default-skin landscape hero wallpaper (`heroes/wallpapers/{heroId}.webp`), or null when
 *  the hero id is unpublished. Optional like icon families: absent files fall back cleanly. */
fun heroWallpaperPath(heroId: Int): String? = if (heroId > 0) "heroes/wallpapers/$heroId.webp" else null

@Immutable
data class HeroSkill(
    val name: String = "",
    val type: String = "",
    val description: String = "",
    // Rone enrichment (heroes/skills.json). Optional keys: a generation built
    // before support/scripts/datasets/build_hero_enrichment.py ran leaves these at their defaults.
    val skillId: Int = 0,
    val cdCost: String = "",
    val tags: List<String> = emptyList()
) {
    /** Bundled skill icon; null when the skill id is unpublished. */
    val iconPath: String? get() = mediaIconPath("skills", skillId)
}

/** A recorded skill sequence for one hero, e.g. "LANING COMBOS". */
@Immutable
data class HeroCombo(
    val title: String = "",
    val description: String = "",
    val skillIds: List<Int> = emptyList()
)

/** One day of the published win/pick/ban series (heroes/ranking.json `trendDays`). */
@Immutable
data class HeroTrendDay(
    val date: String = "",
    val winRate: Float = 0f,
    val pickRate: Float = 0f,
    val banRate: Float = 0f
)

@Immutable
data class EmblemInfo(
    val emblem: String = "",
    val talents: List<String> = emptyList()
)

@Immutable
data class HeroStats(
    val hp: Int = 2500,
    val hpGrowth: Int = 150,
    val attack: Int = 110,
    val attackGrowth: Int = 9,
    val defense: Int = 18,
    val magicDefense: Int = 15,
    val attackSpeed: Double = 0.82,
    val movementSpeed: Int = 260
)

@Immutable
data class Hero(
    val id: Int,
    val name: String,
    val slug: String = "",
    val title: String = "",
    val role: String = "",
    val secondaryRole: String? = null,
    val lane: String = "Gold Lane",
    val lanes: List<String> = emptyList(),
    val tier: String = "A",
    val difficulty: Int = 5,
    val specialty: List<String> = emptyList(),
    // CONFIRMED: winRate / pickRate / banRate / patchTrend are 0..1
    // fractions (0.50 = 50%). UI does winRate * 100. Do NOT store 0..100.
    val winRate: Float = 0.50f,
    val pickRate: Float = 0.03f,
    val banRate: Float = 0.03f,
    val patchTrend: Float = 0f,
    val isOP: Boolean = false,
    val isMeta: Boolean = false,
    val releaseYear: Int = 2016,
    val image: String = "",
    val portrait: String = "",
    val description: String = "",
    val patchNotes: String = "",
    val skills: List<HeroSkill> = emptyList(),
    val recommendedSpells: List<String> = emptyList(),
    val recommendedEmblem: EmblemInfo = EmblemInfo(),
    val coreItems: List<BuildItem> = emptyList(),
    // One canonical spelling per relation (support/docs/main/data.md §3). A generation that still
    // uses the legacy list spellings — goodAgainst / badAgainst / goodWith / bestPartners —
    // is folded into these three at load, so no relation is stored twice and no caller has
    // to know which spelling a file happened to use.
    val counteredBy: List<Int> = emptyList(),
    val counters: List<Int> = emptyList(),
    val synergies: List<Int> = emptyList(),
    val countersReason: String = "",
    // Provenance for the current matchup snapshot. Empty means no verified matchup data is shown.
    val matchupDataSource: String = "",
    val matchupDataUpdated: String = "",
    val matchupDataWindow: String = "",
    val matchupDataRank: String = "",
    val lore: String = "",
    val loreFirstParagraph: String = "",
    val tierUpdated: String = "",
    val tierSource: String = "",
    val stats: HeroStats = HeroStats(),
    val tags: List<String> = emptyList(),
    val patchVersion: String = FALLBACK_PATCH_VERSION,
    val status: String = "live",
    // Rone enrichment: every field below is optional and defaults to "absent", so a
    // generation built before support/scripts/datasets/build_hero_enrichment.py ran still parses.
    val combos: List<HeroCombo> = emptyList(),
    val skillOrder: List<Int> = emptyList(),
    /** Measured win-rate delta per listed hero ID, as a signed fraction (+0.039 = +3.9 pp). */
    val winRateDelta: Map<Int, Float> = emptyMap(),
    val trendDays: List<HeroTrendDay> = emptyList(),
    // From the generated Rone rankings block in heroes/ranking.json (`rankings.heroes[]`),
    // which is refreshed by support/scripts/datasets/build_hero_rankings.py and overlays the tier snapshot.
    val compositeRank: Int = 0,
    val winRateRank: Int = 0,
    val metaScore: Float = 0f,
    val adjustedScore: Float = 0f,
    val lowSample: Boolean = false,
    /** True when the loaded dataset carries measured rates for this hero. */
    val hasTrackedData: Boolean = false,
    // Academy enrichment (heroes/academy.json, support/scripts/datasets/build_academy_assets.py). Every field is
    // optional and defaults to absent, so a generation built before that producer ran still parses.
    /** Lanes published by the Academy lane endpoint, as display labels ("Jungle"). */
    val academyLanes: List<String> = emptyList(),
    /** Measured recommended builds, most-picked first, each tagged with its lane. */
    val academyBuilds: List<HeroAcademyBuild> = emptyList(),
    /** Win rate by match length, in ascending minute buckets; empty when not published. */
    val durationWinRate: List<HeroDurationBucket> = emptyList(),
    /** The hero's overall win rate over the duration series' window, or null when unpublished. */
    val durationTotalWinRate: Float? = null,
    /** Lane the duration series was measured on. */
    val durationLane: String = ""
) {
    /**
     * Typed tier for the raw [tier] label: the published band (S+ / S / A / B / C) plus the
     * source text. Filters, sorting and tinting read the band; nothing re-parses the string.
     */
    val tierValue: HeroTier get() = HeroTier.parse(tier)

    /** Typed publication state for the raw [status] text; the text itself is preserved. */
    val statusValue: HeroStatus get() = HeroStatus.parse(status)

    val isLive: Boolean get() = statusValue.isLive
    fun hasLane(target: String): Boolean =
        (lanes.ifEmpty { listOf(lane) } + academyLanes).any { it.equals(target, ignoreCase = true) }
    // A tracked row from the Rone rankings block is authoritative: the hero has real
    // measured rates. Only when that block is absent (an older downloaded generation) do
    // we fall back to sniffing the catalogue's "no data" placeholder values.
    val hasLiveStats: Boolean get() = hasTrackedData || !matchesPlaceholderRates
    private val matchesPlaceholderRates: Boolean get() =
        kotlin.math.abs(winRate - 0.50f) <= 0.0005f &&
            kotlin.math.abs(pickRate - 0.03f) <= 0.0005f &&
            kotlin.math.abs(banRate - 0.03f) <= 0.0005f &&
            kotlin.math.abs(patchTrend) <= 0.0005f
    /** Signed measured win-rate delta against [otherHeroId], or null when none was published. */
    fun winRateDeltaFor(otherHeroId: Int): Float? = winRateDelta[otherHeroId]
    /**
     * The level-up priority published as `skillOrder` (from the detail endpoint's `recommendlevel`,
     * e.g. [3, 1, 2]), as slot labels in priority order with repeats collapsed: "Ultimate › Skill 1 › Skill 2".
     * Empty on generations built before the enrichment ran. The slot numbers follow the producer's
     * map (1 = Skill 1, 2 = Skill 2, 3 = Ultimate); anything else is dropped rather than guessed.
     */
    val skillPriorityLabels: List<String>
        get() = skillOrder.mapNotNull { level ->
            when (level) {
                1 -> "Skill 1"
                2 -> "Skill 2"
                3 -> "Ultimate"
                else -> null
            }
        }.distinct()
    // True when the hero has the rich profile (skills / build / counters), not just a name + lane.
    val hasFullProfile: Boolean get() = skills.isNotEmpty() && (coreItems.isNotEmpty() || skills.size >= 3)
    /** Bundled default-skin landscape wallpaper; null when the hero id is unpublished. */
    val wallpaperPath: String? get() = heroWallpaperPath(id)
    val displayRole: String get() = if (secondaryRole != null) "$role / $secondaryRole" else role
}

@Immutable
data class BuildItem(
    val itemId: Int = 0,
    val name: String = "",
    val priority: Int = 1
)

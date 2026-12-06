package com.mlbb.plus.ui.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Data model for the bundled JSON assets (heroes, items, patch notes) and the
 * process-wide [GameData] store the screens and the overlay read from.
 *
 * Parsing is tolerant by design: one malformed entry is skipped, never the whole list.
 * Missing keys and JSON `null` both fall back to the documented default.
 */

const val FALLBACK_PATCH_VERSION = "2.2.23"
const val FALLBACK_ADVANCED_PATCH_VERSION = "2.2.32"

// Single source of truth for Role -> Type. The ROLES are fixed; the TYPES are whatever
// the role's <role>_guide.json declares in its "roles" array (ids like "initiator",
// "crit", "tank_exp"). Before this was a hardcoded list ("Tank"/"Support" for Roam,
// "Marksman"/"Mage" for Gold, ...) that did not match the guide ids, so the launcher
// could only ever start the widget on the first type of most roles.
// The launcher stores / passes the type ID; use labelFor() to show it.
object RoleTypes {
    val roles = listOf("Roam", "Jungle", "Mid", "Gold", "EXP")

    /** Type ids for a role, in guide-file order. Empty when the role has no guide file. */
    fun typesFor(role: String): List<String> =
        GameData.guides[role]?.types?.map { it.id }.orEmpty()

    /** Short display label ("Initiator") for a type id; falls back to the id itself. */
    fun labelFor(role: String, typeId: String): String =
        GameData.guides[role]?.type(typeId)?.shortLabel ?: typeId

    fun defaultTypeFor(role: String): String = typesFor(role).firstOrNull().orEmpty()
}

// ---------- HERO ----------

/** Media-dataset icon path (docs/main/data.md "Media datasets"): ids map to
 *  `icons/<family>/<id>.webp`; an unpublished id (0) maps to null and the UI
 *  falls back to its tinted tile. Produced by scripts/build_image_assets.py. */
fun mediaIconPath(family: String, id: Int): String? = if (id > 0) "icons/$family/$id.webp" else null

data class HeroSkill(
    val name: String = "",
    val type: String = "",
    val description: String = "",
    // Rone enrichment (heroes/skills.json). Optional keys: a generation built
    // before scripts/build_hero_enrichment.py ran leaves these at their defaults.
    val skillId: Int = 0,
    val cdCost: String = "",
    val tags: List<String> = emptyList()
) {
    /** Bundled skill icon; null when the skill id is unpublished. */
    val iconPath: String? get() = mediaIconPath("skills", skillId)
}

/** A recorded skill sequence for one hero, e.g. "LANING COMBOS". */
data class HeroCombo(
    val title: String = "",
    val description: String = "",
    val skillIds: List<Int> = emptyList()
)

/** One day of the published win/pick/ban series (heroes/ranking.json `trendDays`). */
data class HeroTrendDay(
    val date: String = "",
    val winRate: Float = 0f,
    val pickRate: Float = 0f,
    val banRate: Float = 0f
)

data class EmblemInfo(
    val emblem: String = "",
    val talents: List<String> = emptyList()
)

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
    val counteredBy: List<Int> = emptyList(),
    val counters: List<Int> = emptyList(),
    val synergies: List<Int> = emptyList(),
    val countersReason: String = "",
    // bestPartners is a list of hero IDs (heroes.json sends numbers), like counters and synergies.
    val bestPartners: List<Int> = emptyList(),
    // Provenance for the current matchup snapshot. Empty means no verified matchup data is shown.
    val matchupDataSource: String = "",
    val matchupDataUpdated: String = "",
    val matchupDataWindow: String = "",
    val matchupDataRank: String = "",
    val lore: String = "",
    val loreFirstParagraph: String = "",
    val goodAgainst: List<Int> = emptyList(),
    val badAgainst: List<Int> = emptyList(),
    val goodWith: List<Int> = emptyList(),
    val tierUpdated: String = "",
    val tierSource: String = "",
    val stats: HeroStats = HeroStats(),
    val tags: List<String> = emptyList(),
    val patchVersion: String = FALLBACK_PATCH_VERSION,
    val status: String = "live",
    // Rone enrichment: every field below is optional and defaults to "absent", so a
    // generation built before scripts/build_hero_enrichment.py ran still parses.
    val combos: List<HeroCombo> = emptyList(),
    val skillOrder: List<Int> = emptyList(),
    /** Measured win-rate delta per listed hero ID, as a signed fraction (+0.039 = +3.9 pp). */
    val winRateDelta: Map<Int, Float> = emptyMap(),
    val trendDays: List<HeroTrendDay> = emptyList(),
    // From the generated Rone rankings block in heroes/ranking.json (`rankings.heroes[]`),
    // which is refreshed by scripts/build_hero_rankings.py and overlays the tier snapshot.
    val compositeRank: Int = 0,
    val winRateRank: Int = 0,
    val metaScore: Float = 0f,
    val adjustedScore: Float = 0f,
    val lowSample: Boolean = false,
    /** True when the loaded dataset carries measured rates for this hero. */
    val hasTrackedData: Boolean = false,
    // Academy enrichment (heroes/academy.json, scripts/build_academy_assets.py). Every field is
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
    val isLive: Boolean get() = status != "advanced-server-only"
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
    val displayRole: String get() = if (secondaryRole != null) "$role / $secondaryRole" else role
}

data class BuildItem(
    val itemId: Int = 0,
    val name: String = "",
    val priority: Int = 1
)

// ---------- ACADEMY (reference + equipment tables) ----------

/** Battle spell from academy/reference.json; joined to hero recommendations by name. */
data class AcademySpell(
    val id: Int = 0,
    val name: String = "",
    val shortDescription: String = "",
    val description: String = ""
) {
    /** Bundled spell icon; null when the spell id is unpublished. */
    val iconPath: String? get() = mediaIconPath("spells", id)
}

/** Emblem talent from academy/reference.json; joined to hero recommendations by name. */
data class AcademyTalent(
    val id: Int = 0,
    val name: String = "",
    val description: String = "",
    val tier: Int = 0
) {
    /** Bundled talent icon; null when the talent id is unpublished. */
    val iconPath: String? get() = mediaIconPath("talents", id)
}

/** One emblem/role (Tank, Assassin, ...) with the attributes its emblem grants. */
data class AcademyRole(
    val id: Int = 0,
    val name: String = "",
    val attributes: List<String> = emptyList()
) {
    /** Bundled emblem-set icon; null when the emblem id is unpublished. */
    val iconPath: String? get() = mediaIconPath("emblems", id)
}

/** Equipment entry from academy/equipment.json; stats/passives are empty on name-only rows. */
data class AcademyEquipment(
    val id: Int = 0,
    val name: String = "",
    val type: String = "",
    val typeName: String = "",
    val stats: List<String> = emptyList(),
    val passives: List<String> = emptyList(),
    val buildsFromId: Int = 0,
    /** Every component this item upgrades from (the derived reverse edge of `targetequipid`). */
    val buildsFromIds: List<Int> = emptyList(),
    /** Every item this one builds into (the published `targetequipid` list). */
    val buildsIntoIds: List<Int> = emptyList(),
    /** The app's catalogue item id this row name-joins to; 0 when unresolved. */
    val catalogId: Int = 0
) {
    val hasDetails: Boolean get() = stats.isNotEmpty() || passives.isNotEmpty()
    /** Bundled Academy-id equipment icon (`icons/equipment/{id}.webp`); null when id is 0. */
    val iconPath: String? get() = mediaIconPath("equipment", id)
}

class AcademyReference(
    val version: String = "",
    val updated: String = "",
    val gameVersion: String = "",
    val attribution: String = "",
    val spells: List<AcademySpell> = emptyList(),
    val talents: List<AcademyTalent> = emptyList(),
    val roles: List<AcademyRole> = emptyList()
) {
    private val spellsByName = spells.associateBy { normalizeAcademyName(it.name) }
    private val talentsByName = talents.associateBy { normalizeAcademyName(it.name) }
    private val rolesByName = roles.associateBy { normalizeAcademyName(it.name) }
    private val rolesById = roles.associateBy { it.id }

    val isLoaded: Boolean get() = spells.isNotEmpty() || talents.isNotEmpty() || roles.isNotEmpty()
    /** Case-insensitive name lookup, e.g. hero.recommendedSpells entries against the spell table. */
    fun spell(named: String): AcademySpell? = spellsByName[normalizeAcademyName(named)]
    fun talent(named: String): AcademyTalent? = talentsByName[normalizeAcademyName(named)]
    fun role(named: String): AcademyRole? = rolesByName[normalizeAcademyName(named)]
    fun role(emblemId: Int): AcademyRole? = rolesById[emblemId]
}

class AcademyCatalogue(
    val version: String = "",
    val updated: String = "",
    val attribution: String = "",
    val equipment: List<AcademyEquipment> = emptyList()
) {
    private val byId = equipment.associateBy { it.id }
    private val byName = equipment.associateBy { normalizeAcademyName(it.name) }
    private val byCatalogId = equipment.filter { it.catalogId > 0 }.associateBy { it.catalogId }

    val isLoaded: Boolean get() = equipment.isNotEmpty()
    /** Academy equipment id -> entry (ids are the API's own numbering, not the catalogue's). */
    operator fun get(academyId: Int): AcademyEquipment? = byId[academyId]
    fun named(name: String): AcademyEquipment? = byName[normalizeAcademyName(name)]
    /** Catalogue item -> Academy row via verified `catalogId` first (handles renames), then name. */
    fun forCatalogItem(itemId: Int, name: String): AcademyEquipment? = byCatalogId[itemId] ?: named(name)
}

/**
 * Case-, punctuation- and article-insensitive name key for the Academy ↔ catalogue join.
 *
 * Beyond folding case and dropping punctuation ("Rapid Boots- Conceal" vs "Rapid Boots - Conceal"),
 * two upstream spelling habits are normalised because they describe the same published item:
 * a possessive suffix ("Haas's Claws" vs the API's "Haas' Claws") and a standalone "the"
 * ("Blade of Heptaseas" vs "Blade of the Heptaseas"). Everything else must match verbatim —
 * a looser key would start joining items that only look alike.
 */
internal fun normalizeAcademyName(value: String): String =
    value.trim().lowercase()
        .replace(Regex("'s(?![\\p{L}\\p{N}])"), "")
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.isNotEmpty() && it != "the" }
        .joinToString("")

// ---------- ACADEMY (per hero) ----------

/**
 * A measured recommended build for one lane. [itemIds] are Academy equipment ids, resolved to
 * catalogue items through [AcademyData.catalogItemFor]. [talentIds] are opaque: no Academy
 * endpoint names that id space, so they are carried for a future mapping and never shown.
 */
data class HeroAcademyBuild(
    val lane: String = "",
    val itemIds: List<Int> = emptyList(),
    val emblemId: Int = 0,
    val emblemName: String = "",
    val emblemAttributes: List<String> = emptyList(),
    val talentIds: List<Int> = emptyList(),
    val spellId: Int = 0,
    val spellName: String = "",
    val pickRate: Float = 0f,
    val winRate: Float = 0f
) {
    val hasRates: Boolean get() = pickRate > 0f || winRate > 0f
}

/** Win rate inside one match-length window; [minutesTo] is null for the open-ended last bucket. */
data class HeroDurationBucket(
    val minutesFrom: Int = 0,
    val minutesTo: Int? = null,
    val winRate: Float = 0f
) {
    val label: String get() = if (minutesTo == null) "${minutesFrom}m+" else "${minutesFrom}-${minutesTo}m"
}

/** A measured build of [hero] that contains a given catalogue item. */
data class HeroBuildUse(val hero: Hero, val build: HeroAcademyBuild)

/**
 * Everything the Academy datasets publish, assembled once in [GameData.load].
 *
 * Build item ids are Academy equipment ids — a different id space from the
 * catalogue's, overlapping numerically but meaning different items (Academy
 * `2008` is Corrosion Scythe, catalogue `2008` is Ice Queen Wand). They resolve
 * ONLY through the equipment table's published name joined to the catalogue by
 * [normalizeAcademyName]; an id the table lacks stays unresolved and renders as
 * an unknown-item chip, never as whichever catalogue row shares its number.
 * Nothing here falls back to `itemsById`.
 */
class AcademyData(
    val reference: AcademyReference = AcademyReference(),
    val catalogue: AcademyCatalogue = AcademyCatalogue(),
    items: List<Item> = emptyList(),
    private val buildUsage: Map<Int, List<HeroBuildUse>> = emptyMap()
) {
    private val itemsById = items.associateBy { it.id }
    private val itemsByName = items.associateBy { normalizeAcademyName(it.name) }

    /**
     * The active catalogue item an Academy equipment id resolves to: its verified `catalogId`
     * first (covers renames such as Athena's Shield -> Valkyrie's Shield and Floryn's Lantern),
     * then the published-name join for generations written before `catalogId` existed.
     * Never falls back to matching the numeric id across the two id spaces, and never returns
     * a retired record.
     */
    fun catalogItemFor(academyItemId: Int): Item? {
        val entry = catalogue[academyItemId] ?: return null
        if (entry.catalogId > 0) {
            itemsById[entry.catalogId]?.takeIf { it.status == "active" }?.let { return it }
        }
        val published = entry.name.takeIf { it.isNotBlank() } ?: return null
        return itemsByName[normalizeAcademyName(published)]?.takeIf { it.status == "active" }
    }

    /** The Academy equipment row joined to a catalogue item (by `catalogId`, else name). */
    fun equipmentFor(item: Item): AcademyEquipment? = catalogue.forCatalogItem(item.id, item.name)

    /** Display name for an Academy equipment id: the table's name, else the catalogue item's, else null. */
    fun itemNameFor(academyItemId: Int): String? =
        catalogue[academyItemId]?.name?.takeIf { it.isNotBlank() } ?: catalogItemFor(academyItemId)?.name

    /** Measured builds (across heroes) containing a catalogue item, most-picked first. */
    fun buildsUsing(catalogItemId: Int): List<HeroBuildUse> = buildUsage[catalogItemId].orEmpty()

    /** Mean win rate of the measured builds containing a catalogue item, or null when none do. */
    fun buildWinRate(catalogItemId: Int): Float? {
        val rated = buildsUsing(catalogItemId).filter { it.build.winRate > 0f }
        return if (rated.isEmpty()) null else rated.map { it.build.winRate }.average().toFloat()
    }

    /** The same tables with the build-usage index attached; called once during [GameData.load]. */
    fun withBuildUsage(usage: Map<Int, List<HeroBuildUse>>): AcademyData =
        AcademyData(reference, catalogue, itemsById.values.toList(), usage)
}

// ---------- ITEM ----------

data class ItemStat(val stat: String = "", val value: String = "")

/**
 * One direct component in an item's live recipe (`items/buildpath.json` `buildComponents`).
 * [id] is a **catalogue** item id. [quantityVerified] is true only when a reviewed override
 * or an unchanged prior component set verified the count; unverified counts stay 1 and the
 * UI shows no `xN` badge rather than inventing one.
 */
data class BuildComponent(
    val id: Int = 0,
    val quantity: Int = 1,
    val quantityVerified: Boolean = false
)

data class Item(
    val id: Int,
    val name: String,
    val slug: String = "",
    val category: String = "",
    val tier: String = "A",
    val price: Int = 0,
    val sellPrice: Int = 0,
    val stats: List<String> = emptyList(),
    val statsDetailed: List<ItemStat> = emptyList(),
    val passiveName: String? = null,
    val passiveDescription: String? = null,
    val activeName: String? = null,
    val activeDescription: String? = null,
    val description: String = "",
    val lore: String? = null,
    val buildPath: List<String> = emptyList(),
    val buildPathIds: List<Int> = emptyList(),
    val buildsInto: List<Int> = emptyList(),
    val goodAgainstItemIds: List<Int> = emptyList(),
    val badAgainstItemIds: List<Int> = emptyList(),
    val goodAgainstHeroes: List<Int> = emptyList(),
    val badAgainstHeroes: List<Int> = emptyList(),
    val goodWithHeroes: List<Int> = emptyList(),
    val priceType: String = "shop",
    val priceNote: String = "",
    val counteredBy: List<Int> = emptyList(),
    val counters: List<Int> = emptyList(),
    val synergiesHeroes: List<Int> = emptyList(),
    val worksAgainstHeroes: List<Int> = emptyList(),
    val recommendedFor: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val image: String = "",
    val portrait: String = "",
    /** active items appear in the catalog; retired entries remain for guide text and id stability. */
    val status: String = "active",
    /** Live ID-based recipe from `items/buildpath.json`; empty on pre-livegraph generations. */
    val buildComponents: List<BuildComponent> = emptyList(),
    /**
     * Shop recipe tier from `items/buildpath.json`: 1 = base, 2 = intermediate/upgraded boots,
     * 3 = finished, 0 = untiered (consumable / special / retired). Negative means absent
     * (older generation), in which case [resolvedRecipeTier] maps the legacy [tier] string.
     */
    val recipeTier: Int = -1
) {
    /** Recipe tier 0..3, reading [recipeTier] when published and mapping legacy [tier] otherwise. */
    val resolvedRecipeTier: Int
        get() = if (recipeTier >= 0) recipeTier else when {
            tier.equals("Blessing", ignoreCase = true) || tier.equals("Special", ignoreCase = true) -> 0
            category.equals("Consumable", ignoreCase = true) -> 0
            else -> Regex("\\d+").find(tier)?.value?.toIntOrNull()?.takeIf { it in 1..3 } ?: 3
        }

    /** Compact shop-chevron badge ("T1"/"T2"/"T3"), or null for untiered items. Never a hero S/A grade. */
    val recipeTierBadge: String? get() = resolvedRecipeTier.takeIf { it in 1..3 }?.let { "T$it" }

    /** Spoken/header tier label ("Tier 1"), or null for untiered items. */
    val recipeTierText: String? get() = resolvedRecipeTier.takeIf { it in 1..3 }?.let { "Tier $it" }

    /** Price for list/detail rows; never prints "0 Gold" when upstream publishes no price. */
    fun priceLabel(short: Boolean = false): String = when {
        priceType == "granted" -> "Granted"
        price > 0 -> if (short) "${price}g" else "$price Gold"
        else -> "Price n/a"
    }
}

// ---------- PATCH NOTES ----------

data class PatchHeroChange(
    val heroId: Int = 0,
    val heroName: String = "",
    val type: String = "",
    val title: String = "",
    val changes: List<String> = emptyList(),
    val skillsAffected: List<String> = emptyList(),
    val impact: String = "",
    val tierChange: String = "",
    val isMeta: Boolean = false
)

data class PatchItemChange(
    val itemId: Int = 0,
    val itemName: String = "",
    val type: String = "",
    val changes: List<String> = emptyList()
)

data class PatchData(
    val version: String = "",
    val date: String = "",
    val server: String = "",
    val season: String = "",
    val title: String = "",
    val summary: String = "",
    val highlights: List<String> = emptyList(),
    val heroChanges: List<PatchHeroChange> = emptyList(),
    val itemChanges: List<PatchItemChange> = emptyList(),
    val battlefieldChanges: List<String> = emptyList(),
    val systemChanges: List<String> = emptyList(),
    val equipmentChanges: List<String> = emptyList(),
    val metaNotes: String = "",
    val warning: String = "",
    // patch_notes.json (flat 2.2.23 layout) also carries these:
    val source: String = "",
    val roamGuideLink: String = "",
    val previousPatch: String = ""
) {
    /** True when this block has anything worth a tab (a version, a summary or changes). */
    val hasContent: Boolean get() = version.isNotBlank() || summary.isNotBlank() || heroChanges.isNotEmpty() ||
        itemChanges.isNotEmpty() || highlights.isNotEmpty()
}

data class PatchNotesFile(
    val version: String = "",
    val latest: Boolean = false,
    val updated: String = "",
    val originalServer: PatchData = PatchData(),
    val advancedServer: PatchData = PatchData(),
    val nov01OriginalEvent: List<String> = emptyList(),
    val nov01Advanced: PatchData = PatchData(),
    val nov01LivePatch: String = ""
) {
    // NOTE: heroes.json is the authoritative patch manifest, so `version` can carry a
    // data-stamp suffix, e.g. "2.2.23-tier-2026-11-23". Use this for fallbacks/labels
    // that may show the full stamp, and `shortVersion` whenever a bare patch number is
    // meant (headers, and every guide.patch comparison).
    val displayVersion: String get() = originalServer.version.ifBlank { FALLBACK_PATCH_VERSION }

    // Bare patch number: "2.2.23-tier-2026-11-23" -> "2.2.23".
    // Consolidates the substringBefore("-") rule that HomeScreen, HeroesScreen and
    // ItemsScreen each duplicated, and fixes the sites that compared a guide's
    // "2.2.23" against the stamped version and therefore reported every guide as stale
    // (PatchNotesScreen coverage card and the in-match overlay patch label).
    val shortVersion: String get() = displayVersion.substringBefore("-").ifBlank { displayVersion }
    // Same fallback for the Advanced server, so no screen hard-codes the version.
    val advancedDisplayVersion: String get() = advancedServer.version.ifBlank { FALLBACK_ADVANCED_PATCH_VERSION }
}

// ---------- LOADER ----------

// Null receivers (missing key or JSON null) yield an empty list, never an exception.
private fun JSONArray?.toStringList(): List<String> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val v = array.get(i)
            if (v == JSONObject.NULL) null else v.toString()
        }.getOrNull()
    }
}

/** Object entries of an array; non-object entries are dropped rather than thrown. */
private fun JSONArray?.toObjects(): List<JSONObject> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i) }
}

private fun JSONArray?.toIntList(): List<Int> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            when (val v = array.get(i)) {
                is Number -> v.toInt()
                is String -> v.trim().toIntOrNull()
                else -> null
            }
        }.getOrNull()
    }
}

// Same null-safe contract as the helpers above: a missing or malformed entry is
// dropped, never thrown, so one bad record cannot take the whole catalogue down.
private fun JSONArray?.toCombos(): List<HeroCombo> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val combo = array.getJSONObject(i)
            val title = combo.optStr("title")
            if (title.isBlank()) null
            else HeroCombo(
                title = title,
                description = combo.optStr("description"),
                skillIds = combo.optJSONArray("skillIds").toIntList()
            )
        }.getOrNull()
    }
}

private fun JSONArray?.toTrendDays(): List<HeroTrendDay> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val day = array.getJSONObject(i)
            val date = day.optStr("date")
            if (date.isBlank()) null
            else HeroTrendDay(
                date = date,
                winRate = day.optDouble("winRate", 0.0).toFloat(),
                pickRate = day.optDouble("pickRate", 0.0).toFloat(),
                banRate = day.optDouble("banRate", 0.0).toFloat()
            )
        }.getOrNull()
    }
}

// JSON object keys are strings; the winRateDelta map is keyed by hero ID.
private fun JSONObject?.toFloatMap(): Map<Int, Float> {
    val obj = this ?: return emptyMap()
    val out = LinkedHashMap<Int, Float>(obj.length())
    for (key in obj.keys()) {
        val heroId = key.toIntOrNull() ?: continue
        val value = obj.optDouble(key, Double.NaN)
        if (value.isNaN()) continue
        out[heroId] = value.toFloat()
    }
    return out
}

// Academy per-hero keys. Same contract as the helpers above: a missing or malformed
// entry is dropped, never thrown.
private fun JSONArray?.toAcademyBuilds(): List<HeroAcademyBuild> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val build = array.getJSONObject(i)
            val lane = build.optStr("lane")
            if (lane.isBlank()) null
            else HeroAcademyBuild(
                lane = lane,
                itemIds = build.optJSONArray("itemIds").toIntList(),
                emblemId = build.optInt("emblemId", 0),
                emblemName = build.optStr("emblemName"),
                emblemAttributes = build.optJSONArray("emblemAttributes").toStringList(),
                talentIds = build.optJSONArray("talentIds").toIntList(),
                spellId = build.optInt("spellId", 0),
                spellName = build.optStr("spellName"),
                pickRate = build.optDouble("pickRate", 0.0).toFloat(),
                winRate = build.optDouble("winRate", 0.0).toFloat()
            )
        }.getOrNull()
    }
}

private fun JSONArray?.toDurationBuckets(): List<HeroDurationBucket> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val point = array.getJSONObject(i)
            val minutesFrom = point.optInt("minutesFrom", -1)
            if (minutesFrom < 0) null
            else HeroDurationBucket(
                minutesFrom = minutesFrom,
                // The open-ended last bucket omits minutesTo entirely.
                minutesTo = if (point.has("minutesTo") && !point.isNull("minutesTo")) point.optInt("minutesTo") else null,
                winRate = point.optDouble("winRate", 0.0).toFloat()
            )
        }.getOrNull()
    }
}

private fun JSONArray?.toBuildComponents(): List<BuildComponent> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        val entry = array.optJSONObject(i) ?: return@mapNotNull null
        val id = entry.optInt("id", 0)
        if (id <= 0) return@mapNotNull null
        BuildComponent(
            id = id,
            quantity = entry.optInt("quantity", 1).coerceAtLeast(1),
            quantityVerified = entry.optBoolean("quantityVerified", false)
        )
    }
}

// JSONObject.getString throws on numbers: items/stats.json `statsDetailed[].value` mixes
// 65 (number) and "35%" (string), which silently dropped 138 stat rows inside runCatching.
// Scalars coerce to text; objects/arrays fall back to the default.
private fun JSONObject.optStr(key: String, def: String = ""): String {
    if (!has(key) || isNull(key)) return def
    return when (val value = opt(key)) {
        is String -> value
        is Number, is Boolean -> value.toString()
        else -> def
    }
}

private fun JSONObject.optStrNonBlank(key: String, def: String): String =
    optStr(key, def).ifBlank { def }

object JsonLoader {

    /**
     * The catalogs' `latest` flags, captured while [mergedRecords] parses the catalog the first
     * time. `GameData.load` used to re-parse each whole catalog JSON just for these booleans
     * (≈160 KB of heroes.json read twice per load).
     */
    @Volatile
    var heroesCatalogLatest: Boolean = false
        private set

    @Volatile
    var itemsCatalogLatest: Boolean = false
        private set

    /**
     * Overlay concern sidecars (ranking/lore/skills/…) onto the catalog records by id so the
     * parse loop below keeps reading one flat hero object per entry.
     */
    private fun mergedRecords(context: Context, catalogPath: String, sidecarPaths: List<String>, container: String): JSONArray {
        val catalog = JSONObject(DatasetStore.open(context, catalogPath).bufferedReader().use { it.readText() })
        when (catalogPath) {
            "catalog/heroes.json" -> heroesCatalogLatest = catalog.optBoolean("latest", false)
            "catalog/items.json" -> itemsCatalogLatest = catalog.optBoolean("latest", false)
        }
        val merged = LinkedHashMap<Int, JSONObject>()
        val arr = catalog.getJSONArray(container)
        for (i in 0 until arr.length()) {
            val record = arr.getJSONObject(i)
            merged[record.optInt("id", -1)] = record
        }
        for (path in sidecarPaths) {
            val sidecar = JSONObject(DatasetStore.open(context, path).bufferedReader().use { it.readText() })
            // Schema v2 (canvas.12062026.md): row-level provenance moved into document-level
            // `*Meta` blocks. Copy the blocks' keys onto rows as defaults (a row's own key wins),
            // so the row-level reads below keep working unchanged; `{id}` templates in values
            // resolve to the row's hero id (matchupDataSourceUrl is written as a template).
            val metaDefaults = JSONObject()
            val metaNames = sidecar.keys().asSequence().filter { it.endsWith("Meta") }.toList()
            for (metaName in metaNames) {
                val block = sidecar.optJSONObject(metaName) ?: continue
                val blockKeys = block.keys()
                while (blockKeys.hasNext()) {
                    val key = blockKeys.next()
                    if (!metaDefaults.has(key)) metaDefaults.put(key, block.get(key))
                }
            }
            val records = sidecar.optJSONArray(container) ?: JSONArray()
            for (i in 0 until records.length()) {
                val record = records.getJSONObject(i)
                val target = merged[record.optInt("id", -1)]
                if (target == null) {
                    // Install-time validation enforces id parity, so a straggler here means a
                    // mixed read (stale override beside a newer bundle). Skip it — one missing
                    // overlay must not blank the whole list the way `error(...)` would.
                    android.util.Log.w("GameData", "$path: skipping unknown $container id ${record.optInt("id")}")
                    continue
                }
                val keys = record.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key != "id") target.put(key, record.get(key))
                }
                if (metaDefaults.length() > 0) {
                    val rowId = target.optInt("id", -1)
                    val metaKeys = metaDefaults.keys()
                    while (metaKeys.hasNext()) {
                        val key = metaKeys.next()
                        if (target.has(key)) continue
                        val value = metaDefaults.get(key)
                        target.put(
                            key,
                            if (value is String && value.contains("{id}")) value.replace("{id}", rowId.toString()) else value
                        )
                    }
                }
            }
        }
        return JSONArray().also { out -> merged.values.forEach { out.put(it) } }
    }

    /** The generated Rone rankings block, keyed by hero ID, plus its provenance. */
    private data class RoneRankings(
        val rows: Map<Int, JSONObject> = emptyMap(),
        val generatedAt: String = ""
    )

    /** Provenance line shown for values that come from the generated Rone rankings block. */
    private const val RONE_RANKING_TIER_SOURCE =
        "Rone Arena API, all ranks / trailing 7 days (win rate + 0.25 x ban rate)"

    /**
     * Read `heroes/ranking.json` -> `rankings.heroes[]`. Returns an empty block when the file
     * has no rankings (a generation produced before scripts/build_hero_rankings.py ran) or when
     * it cannot be parsed: the tier snapshot parsed by [loadHeroes] then stays authoritative,
     * which is the documented fallback rather than a crash. Since schema v2 the producer folds
     * the block's rows into the snapshot's `heroes[]`, so a block with `generatedAt` but no
     * `heroes` array is the normal merged shape (rank fields already parsed from the rows).
     */
    private fun loadRoneRankings(context: Context): RoneRankings {
        val root = runCatching {
            JSONObject(DatasetStore.open(context, "heroes/ranking.json").bufferedReader().use { it.readText() })
        }.getOrNull() ?: return RoneRankings()
        val rankings = root.optJSONObject("rankings") ?: return RoneRankings()
        val rows = rankings.optJSONArray("heroes")
            ?: return RoneRankings(generatedAt = rankings.optString("generatedAt"))
        val byId = HashMap<Int, JSONObject>(rows.length())
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val heroId = row.optInt("heroId", 0)
            if (heroId > 0) byId[heroId] = row
        }
        return RoneRankings(rows = byId, generatedAt = rankings.optString("generatedAt"))
    }

    /**
     * Overlay one measured rankings row onto a hero parsed from the tier snapshot.
     * Rates stay 0..1 fractions and the tier vocabulary is the same S+/S/A/B/C, so screens
     * need no changes; `isMeta` keeps the snapshot's documented rule (true exactly when S+).
     */
    private fun applyRoneRanking(hero: Hero, row: JSONObject, rankings: RoneRankings): Hero {
        val tier = row.optString("tier").trim().uppercase()
        if (tier.isBlank()) return hero
        return hero.copy(
            tier = tier,
            winRate = row.optDouble("winRate", hero.winRate.toDouble()).toFloat(),
            pickRate = row.optDouble("pickRate", hero.pickRate.toDouble()).toFloat(),
            banRate = row.optDouble("banRate", hero.banRate.toDouble()).toFloat(),
            metaScore = row.optDouble("score", 0.0).toFloat(),
            adjustedScore = row.optDouble("adjustedScore", 0.0).toFloat(),
            compositeRank = row.optInt("compositeRank", 0),
            winRateRank = row.optInt("winRateRank", 0),
            lowSample = row.optBoolean("lowSample", false),
            isMeta = tier == "S+",
            tierUpdated = rankings.generatedAt.take(10).ifBlank { hero.tierUpdated },
            tierSource = RONE_RANKING_TIER_SOURCE,
            hasTrackedData = true
        )
    }

    private val heroSidecars: List<String> = DatasetStore.heroSidecarPaths
    private val itemSidecars: List<String> = DatasetStore.itemSidecarPaths

    fun loadHeroes(context: Context): List<Hero> {
        return try {
            val arr = mergedRecords(context, "catalog/heroes.json", heroSidecars, "heroes")
            val out = mutableListOf<Hero>()
            for (i in 0 until arr.length()) {
                // Per-item catch: one bad hero does not drop the other 132.
                runCatching {
                    val o = arr.getJSONObject(i)
                    val id = o.optInt("id", 0)
                    val name = o.optStr("name")
                    if (id == 0 || name.isBlank()) return@runCatching
                    val coreArr = if (o.has("coreBuild")) o.optJSONArray("coreBuild") ?: JSONArray() else JSONArray()
                    // heroes.json 2.2.23 stores coreBuild as item-ID numbers (not objects).
                    // Accept both formats so older exports remain backward-compatible.
                    val core = (0 until coreArr.length()).mapNotNull { j ->
                        runCatching {
                            when (val entry = coreArr.get(j)) {
                                is Number -> entry.toInt().takeIf { it > 0 }?.let { BuildItem(itemId = it, priority = j + 1) }
                                is JSONObject -> entry.optInt("itemId", 0).takeIf { it > 0 }?.let {
                                    BuildItem(itemId = it, name = entry.optStr("name"), priority = entry.optInt("priority", j + 1))
                                }
                                is String -> entry.trim().toIntOrNull()?.takeIf { it > 0 }?.let { BuildItem(itemId = it, priority = j + 1) }
                                else -> null
                            }
                        }.getOrNull()
                    }
                    val coreIds = if (o.has("coreItems")) o.optJSONArray("coreItems").toIntList() else emptyList()
                    val finalCore = if (core.isNotEmpty()) core else coreIds.mapIndexed { idx, id2 ->
                        BuildItem(itemId = id2, priority = idx + 1)
                    }.filter { it.itemId != 0 }
                    val skillsArr = o.optJSONArray("skills") ?: JSONArray()
                    val skills = (0 until skillsArr.length()).mapNotNull { j ->
                        runCatching {
                            val s = skillsArr.getJSONObject(j)
                            HeroSkill(
                                name = s.optStr("name"), type = s.optStr("type"), description = s.optStr("description"),
                                skillId = s.optInt("skillId", 0),
                                cdCost = s.optStr("cdCost"),
                                tags = if (s.has("tags")) s.optJSONArray("tags").toStringList() else emptyList()
                            )
                        }.getOrNull()
                    }
                    val emblemObj = o.optJSONObject("recommendedEmblem") ?: JSONObject()
                    val statsObj = o.optJSONObject("stats") ?: JSONObject()
                    val lane = o.optStrNonBlank("lane", "Gold Lane")
                    out.add(
                        Hero(
                            id = id, name = name, slug = o.optStr("slug"),
                            title = o.optStr("title"), role = o.optStr("role"),
                            secondaryRole = o.optStr("secondaryRole").takeIf { it.isNotBlank() },
                            lane = lane,
                            lanes = if (o.has("lanes")) o.optJSONArray("lanes").toStringList().filter { it.isNotBlank() }.ifEmpty { listOf(lane) } else listOf(lane),
                            tier = o.optStrNonBlank("tier", "A").uppercase().trim(),
                            difficulty = o.optInt("difficulty", 5),
                            specialty = if (o.has("specialty")) o.optJSONArray("specialty").toStringList() else emptyList(),
                            winRate = o.optDouble("winRate", 0.5).toFloat(),
                            pickRate = o.optDouble("pickRate", 0.03).toFloat(),
                            banRate = o.optDouble("banRate", 0.03).toFloat(),
                            patchTrend = o.optDouble("patchTrend", 0.0).toFloat(),
                            isOP = o.optBoolean("isOP", false), isMeta = o.optBoolean("isMeta", false),
                            releaseYear = o.optInt("releaseYear", 2016), image = o.optStrNonBlank("image", o.optStr("portrait")),
                            portrait = o.optStr("portrait"), description = o.optStr("description"), patchNotes = o.optStr("patchNotes"),
                            skills = skills,
                            recommendedSpells = if (o.has("recommendedSpells")) o.optJSONArray("recommendedSpells").toStringList() else emptyList(),
                            recommendedEmblem = EmblemInfo(
                                emblem = emblemObj.optStr("emblem"),
                                talents = if (emblemObj.has("talents")) emblemObj.optJSONArray("talents").toStringList() else emptyList()
                            ),
                            coreItems = finalCore,
                            counteredBy = if (o.has("counteredBy")) o.optJSONArray("counteredBy").toIntList() else emptyList(),
                            counters = if (o.has("counters")) o.optJSONArray("counters").toIntList() else emptyList(),
                            synergies = if (o.has("synergies")) o.optJSONArray("synergies").toIntList() else emptyList(),
                            countersReason = o.optStr("countersReason"),
                            // Parsed as IDs. Legacy name strings are dropped, since synergies covers that case.
                            bestPartners = if (o.has("bestPartners")) o.optJSONArray("bestPartners").toIntList() else if (o.has("synergies")) o.optJSONArray("synergies").toIntList() else emptyList(),
                            matchupDataSource = o.optStr("matchupDataSource"),
                            matchupDataUpdated = o.optStr("matchupDataUpdated"),
                            matchupDataWindow = o.optStr("matchupDataWindow"),
                            matchupDataRank = o.optStr("matchupDataRank"),
                            lore = o.optStr("lore"),
                            loreFirstParagraph = o.optStrNonBlank("loreFirstParagraph", o.optStr("lore")),
                            goodAgainst = if (o.has("goodAgainst")) o.optJSONArray("goodAgainst").toIntList() else if (o.has("counters")) o.optJSONArray("counters").toIntList() else emptyList(),
                            badAgainst = if (o.has("badAgainst")) o.optJSONArray("badAgainst").toIntList() else if (o.has("counteredBy")) o.optJSONArray("counteredBy").toIntList() else emptyList(),
                            goodWith = if (o.has("goodWith")) o.optJSONArray("goodWith").toIntList() else if (o.has("synergies")) o.optJSONArray("synergies").toIntList() else emptyList(),
                            tierUpdated = o.optStr("tierUpdated"), tierSource = o.optStr("tierSource"),
                            // Schema v2 ranking rows: scripts/build_hero_rankings.py folds the
                            // Rone `rankings` block's rows into the tier snapshot, so the rank
                            // fields ride on the row itself (0/false = no ranking coverage).
                            metaScore = o.optDouble("score", 0.0).toFloat(),
                            adjustedScore = o.optDouble("adjustedScore", 0.0).toFloat(),
                            compositeRank = o.optInt("compositeRank", 0),
                            winRateRank = o.optInt("winRateRank", 0),
                            lowSample = o.optBoolean("lowSample", false),
                            stats = HeroStats(
                                hp = statsObj.optInt("hp", 2500), hpGrowth = statsObj.optInt("hpGrowth", 150),
                                attack = statsObj.optInt("attack", 110), attackGrowth = statsObj.optInt("attackGrowth", 9),
                                defense = statsObj.optInt("defense", 18), magicDefense = statsObj.optInt("magicDefense", 15),
                                attackSpeed = statsObj.optDouble("attackSpeed", 0.82), movementSpeed = statsObj.optInt("movementSpeed", 260)
                            ),
                            tags = if (o.has("tags")) o.optJSONArray("tags").toStringList() else emptyList(),
                            patchVersion = o.optStrNonBlank("patchVersion", FALLBACK_PATCH_VERSION),
                            status = o.optStrNonBlank("status", "live"),
                            combos = o.optJSONArray("combos").toCombos(),
                            skillOrder = o.optJSONArray("skillOrder").toIntList(),
                            winRateDelta = o.optJSONObject("winRateDelta").toFloatMap(),
                            trendDays = o.optJSONArray("trendDays").toTrendDays(),
                            // heroes/academy.json keys; `academyLanes` is prefixed because the catalogue
                            // record already has `lanes` and sidecar keys overlay catalogue keys.
                            academyLanes = o.optJSONArray("academyLanes").toStringList().filter { it.isNotBlank() },
                            academyBuilds = o.optJSONArray("builds").toAcademyBuilds(),
                            durationWinRate = o.optJSONArray("durationWinRate").toDurationBuckets(),
                            durationTotalWinRate = if (o.has("durationTotalWinRate") && !o.isNull("durationTotalWinRate")) {
                                o.optDouble("durationTotalWinRate", Double.NaN).toFloat().takeIf { !it.isNaN() }
                            } else null,
                            durationLane = o.optStr("durationLane")
                        )
                    )
                }
            }
            // heroes/ranking.json also carries the generated Rone `rankings` block (produced by
            // scripts/build_hero_rankings.py). Overlay it by id: it is fresher than the bundled
            // tier snapshot and adds the composite score/rank the snapshot does not have. When it
            // is absent — a generation downloaded before that producer ran — the snapshot stands.
            val rankings = loadRoneRankings(context)
            when {
                rankings.rows.isNotEmpty() -> out.map { hero ->
                    rankings.rows[hero.id]?.let { row -> applyRoneRanking(hero, row, rankings) } ?: hero
                }
                // Schema v2: the rank fields ride on the rows themselves (parsed above), so only
                // the block-level provenance and the meta flag remain to apply.
                rankings.generatedAt.isNotBlank() -> out.map { hero ->
                    if (hero.compositeRank > 0) hero.copy(
                        tierUpdated = rankings.generatedAt.take(10).ifBlank { hero.tierUpdated },
                        tierSource = RONE_RANKING_TIER_SOURCE,
                        isMeta = hero.tier.trim().uppercase() == "S+",
                        hasTrackedData = true
                    ) else hero
                }
                else -> out
            }
        } catch (e: Exception) {
            // Never crash on bad bundled JSON, but do not fail silently either:
            // Settings reports "MISSING" with no reason otherwise. The broad catch
            // is deliberate (org.json throws JSONException; malformed data can also
            // surface as ClassCastException / IndexOutOfBounds) — flagged by detekt
            // SwallowedException / TooGenericExceptionCaught, 2026-11-27 lint scan.
            android.util.Log.e("GameData", "heroes.json parse failed", e)
            emptyList()
        }
    }

    fun loadItems(context: Context): List<Item> {
        return try {
            val arr = mergedRecords(context, "catalog/items.json", itemSidecars, "items")
            val out = mutableListOf<Item>()
            for (i in 0 until arr.length()) {
                runCatching {
                    val o = arr.getJSONObject(i)
                    val id = o.optInt("id", 0)
                    val name = o.optStr("name")
                    if (id == 0 || name.isBlank()) return@runCatching
                    val passive = if (o.has("passive") && !o.isNull("passive")) o.getJSONObject("passive") else null
                    val active = if (o.has("active") && !o.isNull("active")) o.getJSONObject("active") else null
                    val sdArr = o.optJSONArray("statsDetailed") ?: JSONArray()
                    out.add(
                        Item(
                            id = id, name = name, slug = o.optStr("slug"),
                            category = o.optStr("category"), tier = o.optStrNonBlank("tier", "A").uppercase().trim(),
                            price = if (o.isNull("price")) 0 else o.optInt("price", 0), sellPrice = o.optInt("sellPrice", 0),
                            stats = if (o.has("stats")) o.optJSONArray("stats").toStringList() else emptyList(),
                            statsDetailed = (0 until sdArr.length()).mapNotNull { j ->
                                runCatching {
                                    val s = sdArr.getJSONObject(j)
                                                    ItemStat(s.optStr("stat"), s.optStr("value"))
                                }.getOrNull()
                            },
                            passiveName = passive?.optStr("name"), passiveDescription = passive?.optStr("description"),
                            activeName = active?.optStr("name"), activeDescription = active?.optStr("description"),
                            description = o.optStr("description"), lore = if (o.isNull("lore")) null else o.optStr("lore"),
                            buildPath = if (o.has("buildPath")) o.optJSONArray("buildPath").toStringList() else emptyList(),
                            buildPathIds = if (o.has("buildPathIds")) o.optJSONArray("buildPathIds").toIntList() else emptyList(),
                            buildsInto = if (o.has("buildsInto")) o.optJSONArray("buildsInto").toIntList() else emptyList(),
                            goodAgainstItemIds = if (o.has("goodAgainst")) o.optJSONArray("goodAgainst").toIntList() else if (o.has("counters")) o.optJSONArray("counters").toIntList() else emptyList(),
                            badAgainstItemIds = if (o.has("badAgainst")) o.optJSONArray("badAgainst").toIntList() else if (o.has("counteredBy")) o.optJSONArray("counteredBy").toIntList() else emptyList(),
                            goodAgainstHeroes = if (o.has("goodAgainstHeroes")) o.optJSONArray("goodAgainstHeroes").toIntList() else if (o.has("worksAgainstHeroes")) o.optJSONArray("worksAgainstHeroes").toIntList() else emptyList(),
                            badAgainstHeroes = if (o.has("badAgainstHeroes")) o.optJSONArray("badAgainstHeroes").toIntList() else emptyList(),
                            goodWithHeroes = if (o.has("goodWithHeroes")) o.optJSONArray("goodWithHeroes").toIntList() else if (o.has("synergiesHeroes")) o.optJSONArray("synergiesHeroes").toIntList() else emptyList(),
                            priceType = o.optStrNonBlank("priceType", "shop"), priceNote = o.optStr("priceNote"),
                            counteredBy = if (o.has("counteredBy")) o.optJSONArray("counteredBy").toIntList() else emptyList(),
                            counters = if (o.has("counters")) o.optJSONArray("counters").toIntList() else emptyList(),
                            synergiesHeroes = if (o.has("synergiesHeroes")) o.optJSONArray("synergiesHeroes").toIntList() else emptyList(),
                            worksAgainstHeroes = if (o.has("worksAgainstHeroes")) o.optJSONArray("worksAgainstHeroes").toIntList() else emptyList(),
                            recommendedFor = if (o.has("recommendedFor")) o.optJSONArray("recommendedFor").toStringList() else emptyList(),
                            tags = if (o.has("tags")) o.optJSONArray("tags").toStringList() else emptyList(),
                            image = o.optStr("image"), portrait = o.optStr("portrait"),
                            status = o.optStrNonBlank("status", "active").lowercase(),
                            buildComponents = o.optJSONArray("buildComponents").toBuildComponents(),
                            recipeTier = o.optInt("recipeTier", -1)
                        )
                    )
                }
            }
            out
        } catch (e: Exception) {
            // Never crash on bad bundled JSON, but do not fail silently either:
            // Settings reports "MISSING" with no reason otherwise. The broad catch
            // is deliberate (org.json throws JSONException; malformed data can also
            // surface as ClassCastException / IndexOutOfBounds) — flagged by detekt
            // SwallowedException / TooGenericExceptionCaught, 2026-11-27 lint scan.
            android.util.Log.e("GameData", "items.json parse failed", e)
            emptyList()
        }
    }

    private fun parsePatchData(o: JSONObject): PatchData {
        val heroArr = o.optJSONArray("heroChanges") ?: JSONArray()
        val itemArr = o.optJSONArray("itemChanges") ?: JSONArray()
        return PatchData(
            version = o.optStr("version"), date = o.optStr("date"), server = o.optStr("server"),
            season = o.optStr("season"), title = o.optStr("title"), summary = o.optStr("summary"),
            highlights = if (o.has("highlights")) o.optJSONArray("highlights").toStringList() else emptyList(),
            heroChanges = (0 until heroArr.length()).mapNotNull { j ->
                runCatching {
                    val h = heroArr.getJSONObject(j)
                    PatchHeroChange(
                        heroId = h.optInt("heroId", 0), heroName = h.optStr("heroName"), type = h.optStr("type"), title = h.optStr("title"),
                        changes = if (h.has("changes")) h.optJSONArray("changes").toStringList() else emptyList(),
                        skillsAffected = if (h.has("skillsAffected")) h.optJSONArray("skillsAffected").toStringList() else emptyList(),
                        impact = h.optStr("impact"), tierChange = h.optStr("tierChange"), isMeta = h.optBoolean("isMeta", false)
                    )
                }.getOrNull()
            },
            itemChanges = (0 until itemArr.length()).mapNotNull { j ->
                runCatching {
                    val it = itemArr.getJSONObject(j)
                    PatchItemChange(itemId = it.optInt("itemId", 0), itemName = it.optStr("itemName"), type = it.optStr("type"),
                        changes = if (it.has("changes")) it.optJSONArray("changes").toStringList() else emptyList())
                }.getOrNull()
            },
            battlefieldChanges = if (o.has("battlefieldChanges")) o.optJSONArray("battlefieldChanges").toStringList() else emptyList(),
            systemChanges = if (o.has("systemChanges")) o.optJSONArray("systemChanges").toStringList() else emptyList(),
            metaNotes = o.optStr("metaNotes"), warning = o.optStr("warning"),
            source = o.optStr("source"), roamGuideLink = o.optStr("roamGuideLink"), previousPatch = o.optStr("previousPatch")
        )
    }

    /**
     * academy/reference.json -> spells, emblem talents and roles. Returns an empty
     * [AcademyReference] when the file is missing or malformed, so every consumer degrades to the
     * catalogue's own data instead of crashing (the file is bundled, so this is a corrupt-file path).
     */
    fun loadAcademyReference(context: Context): AcademyReference {
        return readAcademyJson(context, "academy/reference.json") { root ->
            AcademyReference(
                version = root.optStr("version"),
                updated = root.optStr("updated"),
                gameVersion = root.optStr("gameVersion"),
                attribution = root.optStr("attribution"),
                spells = root.optJSONArray("spells").toObjects().mapNotNull { s ->
                    AcademySpell(
                        id = s.optInt("id", 0),
                        name = s.optStr("name"),
                        shortDescription = s.optStr("shortDescription"),
                        description = s.optStr("description")
                    ).takeIf { it.id > 0 && it.name.isNotBlank() }
                },
                talents = root.optJSONArray("talents").toObjects().mapNotNull { t ->
                    AcademyTalent(
                        id = t.optInt("id", 0),
                        name = t.optStr("name"),
                        description = t.optStr("description"),
                        tier = t.optInt("tier", 0)
                    ).takeIf { it.id > 0 && it.name.isNotBlank() }
                },
                roles = root.optJSONArray("roles").toObjects().mapNotNull { r ->
                    AcademyRole(
                        id = r.optInt("id", 0),
                        name = r.optStr("name"),
                        attributes = r.optJSONArray("attributes").toStringList()
                    ).takeIf { it.id > 0 && it.name.isNotBlank() }
                }
            )
        } ?: AcademyReference()
    }

    /** academy/equipment.json -> the published equipment table (ids are the API's numbering). */
    fun loadAcademyEquipment(context: Context): AcademyCatalogue {
        return readAcademyJson(context, "academy/equipment.json") { root ->
            AcademyCatalogue(
                version = root.optStr("version"),
                updated = root.optStr("updated"),
                attribution = root.optStr("attribution"),
                equipment = root.optJSONArray("equipment").toObjects().mapNotNull { e ->
                    AcademyEquipment(
                        id = e.optInt("id", 0),
                        name = e.optStr("name"),
                        type = e.optStr("type"),
                        typeName = e.optStr("typeName"),
                        stats = e.optJSONArray("stats").toStringList(),
                        passives = e.optJSONArray("passives").toStringList(),
                        buildsFromId = e.optInt("buildsFromId", 0),
                        buildsFromIds = e.optJSONArray("buildsFromIds").toIntList(),
                        buildsIntoIds = e.optJSONArray("buildsIntoIds").toIntList(),
                        catalogId = e.optInt("catalogId", 0)
                    ).takeIf { it.id > 0 }
                }
            )
        } ?: AcademyCatalogue()
    }

    /** Parse one Academy file, logging and returning null on any failure (never crash on bundled JSON). */
    private fun <T> readAcademyJson(context: Context, path: String, parse: (JSONObject) -> T): T? {
        return runCatching {
            parse(JSONObject(DatasetStore.open(context, path).bufferedReader().use { it.readText() }))
        }.onFailure { android.util.Log.e("GameData", "$path parse failed", it) }.getOrNull()
    }

    fun loadPatchNotes(context: Context): PatchNotesFile {
        return try {
            val text = DatasetStore.open(context, "patches/latest.json").bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            // Flat layout (the shipped patch_notes.json): the root IS the Original Server block.
            // Falling back to the root keeps every hero change, item change, highlight and note.
            val orig = root.optJSONObject("originalServer")?.let { parsePatchData(it) } ?: parsePatchData(root)
            val adv = root.optJSONObject("advancedServer")?.let { parsePatchData(it) } ?: PatchData()
            val nov01 = root.optJSONObject("nov01") ?: JSONObject()
            val nov01Orig = nov01.optJSONObject("originalServer") ?: JSONObject()
            val nov01Adv = nov01.optJSONObject("advancedServer")?.let { parsePatchData(it) } ?: PatchData()
            val fileNotes = PatchNotesFile(
                version = root.optStr("version"), latest = root.optBoolean("latest", false),
                updated = root.optStr("updated").ifBlank { root.optStr("date") },
                originalServer = orig, advancedServer = adv,
                nov01OriginalEvent = if (nov01Orig.has("details")) nov01Orig.optJSONArray("details").toStringList() else emptyList(),
                nov01Advanced = nov01Adv, nov01LivePatch = nov01Orig.optStr("livePatchOnNov01")
            )
            // The catalogue manifest is the authoritative patch manifest for hero changes.
            // Merge its compact {hero,id,type,detail} entries into the richer legacy patch model.
            val heroRoot = runCatching {
                JSONObject(DatasetStore.open(context, "catalog/heroes.json").bufferedReader().use { it.readText() })
            }.getOrNull() ?: return fileNotes
            val manifestChanges = heroRoot.optJSONArray("patchChanges") ?: JSONArray()
            val manifestHeroes = (0 until manifestChanges.length()).mapNotNull { index ->
                runCatching {
                    val item = manifestChanges.getJSONObject(index)
                    val id = item.optInt("id", 0)
                    if (id <= 0) return@runCatching null
                    val detail = item.optStr("detail")
                    PatchHeroChange(
                        heroId = id,
                        heroName = item.optStr("hero"),
                        type = item.optStr("type"),
                        title = item.optStr("type").ifBlank { "Patch update" },
                        changes = listOfNotNull(detail.takeIf { it.isNotBlank() })
                    )
                }.getOrNull()
            }
            val mergedHeroes = (fileNotes.originalServer.heroChanges + manifestHeroes)
                .associateBy { it.heroId }.values.toList().sortedBy { it.heroId }
            val manifestVersion = heroRoot.optStr("version").removeSuffix("-fixed")
            // heroes.json carries both `patchDate` (when the patch went live, 2026-11-11)
            // and `updated` (when this data snapshot was refreshed, 2026-11-23). The patch
            // card title reads "{title} • {server} • {date}", so it must show the patch
            // date; using `updated` implied the patch landed on the refresh date.
            val manifestDate = heroRoot.optStr("patchDate").ifBlank { heroRoot.optStr("updated") }
            val patchBlock = fileNotes.originalServer.copy(
                version = manifestVersion.ifBlank { fileNotes.originalServer.version },
                date = manifestDate.ifBlank { fileNotes.originalServer.date },
                season = heroRoot.optStr("season").ifBlank { fileNotes.originalServer.season },
                title = heroRoot.optStr("patchName").ifBlank { fileNotes.originalServer.title },
                heroChanges = mergedHeroes,
                equipmentChanges = (heroRoot.optJSONArray("equipmentPatchChanges") ?: JSONArray()).toStringList(),
                source = heroRoot.optStr("source").ifBlank { fileNotes.originalServer.source }
            )
            fileNotes.copy(version = patchBlock.version.ifBlank { fileNotes.version }, originalServer = patchBlock)
        } catch (e: Exception) {
            // Never crash on bad bundled JSON, but do not fail silently either:
            // Settings reports "MISSING" with no reason otherwise. The broad catch
            // is deliberate (org.json throws JSONException; malformed data can also
            // surface as ClassCastException / IndexOutOfBounds) — flagged by detekt
            // SwallowedException / TooGenericExceptionCaught, 2026-11-27 lint scan.
            android.util.Log.e("GameData", "patch_notes.json parse failed", e)
            PatchNotesFile()
        }
    }
}

// ---------- GameData - single source of truth ----------

object GameData {
    @Volatile var heroes: List<Hero> = emptyList()
        private set
    @Volatile var items: List<Item> = emptyList()
        private set
    @Volatile var patchNotes: PatchNotesFile = PatchNotesFile()
        private set
    @Volatile var guides: Map<String, GuideFile> = emptyMap()
        private set
    /** Academy reference + equipment tables and the build-usage index; empty when the files are unusable. */
    @Volatile var academy: AcademyData = AcademyData()
        private set
    @Volatile var heroesLatest: Boolean = false
        private set
    @Volatile var itemsLatest: Boolean = false
        private set
    @Volatile var isLoaded: Boolean = false
        private set

    // Maps are built once in load(). Rebuilding them on every read caused per-recomposition work.
    @Volatile private var cachedHeroesById: Map<Int, Hero> = emptyMap()
    @Volatile private var cachedItemsById: Map<Int, Item> = emptyMap()
    val heroesById: Map<Int, Hero> get() = cachedHeroesById
    val itemsById: Map<Int, Item> get() = cachedItemsById

    // Indexes over the guide files, built once in load().
    @Volatile private var heroGuideIndex: Map<Int, List<HeroGuideRef>> = emptyMap()
    @Volatile private var itemGuideIndex: Map<String, List<ItemGuideRef>> = emptyMap()
    @Volatile private var heroesByCoreItem: Map<Int, List<Hero>> = emptyMap()

    /** Every guide type that lists this hero as a pick (heroes.json id). */
    fun guideRefsForHero(heroId: Int): List<HeroGuideRef> = heroGuideIndex[heroId].orEmpty()

    /** Every guide type that lists this item (by name, case-insensitive) as a core item. */
    fun guideRefsForItem(itemName: String): List<ItemGuideRef> = itemGuideIndex[itemName.trim().lowercase()].orEmpty()

    /** Heroes that have this item id in their core build. */
    fun heroesUsingItem(itemId: Int): List<Hero> = heroesByCoreItem[itemId].orEmpty()

    /** This patch's change entry for a hero / item (patch_notes.json), or null. */
    fun patchChangeForHero(heroId: Int): PatchHeroChange? =
        patchNotes.originalServer.heroChanges.firstOrNull { it.heroId == heroId }
    fun patchChangeForItem(itemId: Int): PatchItemChange? =
        patchNotes.originalServer.itemChanges.firstOrNull { it.itemId == itemId }

    /** Guide picks whose name is not in heroes.json / core items not in items.json (data health). */
    val unlinkedGuidePicks: List<String> get() = guides.values
        .flatMap { g -> g.types.flatMap { t -> t.heroes.filter { it.heroId == null }.map { it.name } } }.distinct().sorted()
    val unlinkedGuideItems: List<String> get() {
        val known = items.map { it.name.trim().lowercase() }.toSet()
        return guides.values.flatMap { g -> g.types.flatMap { it.coreItems } }
            .filter { it.trim().lowercase() !in known }.distinct().sorted()
    }

    val liveHeroes: List<Hero> get() = heroes.filter { it.isLive }
    val advancedHeroes: List<Hero> get() = heroes.filter { !it.isLive }

    val roamHeroes: List<Hero> get() = liveHeroes.filter { it.hasLane("Roam") }

    // Synchronized and idempotent, and uses the application context only. Call it from an
    // Activity or Service onCreate() before the first composition. Do not call it from a
    // @Composable, because the stores are plain properties and reads will not recompose.
    @Synchronized
    fun load(context: Context) {
        if (isLoaded) return
        val appContext = context.applicationContext
        val h = JsonLoader.loadHeroes(appContext)
        val it = JsonLoader.loadItems(appContext)
        val p = JsonLoader.loadPatchNotes(appContext)
        val itemsMap = it.associateBy { item -> item.id }
        heroes = h.map { hero ->
            hero.copy(coreItems = hero.coreItems.map { b -> b.copy(name = itemsMap[b.itemId]?.name ?: b.name) })
        }
        items = it
        patchNotes = p
        heroesLatest = JsonLoader.heroesCatalogLatest
        itemsLatest = JsonLoader.itemsCatalogLatest
        cachedHeroesById = heroes.associateBy { hero -> hero.id }
        cachedItemsById = items.associateBy { item -> item.id }
        guides = GuideLoader.loadAll(appContext, heroes)

        val heroRefs = HashMap<Int, MutableList<HeroGuideRef>>()
        val itemRefs = HashMap<String, MutableList<ItemGuideRef>>()
        for ((role, g) in guides) {
            for (t in g.types) {
                for (pick in t.heroes) {
                    val id = pick.heroId ?: continue
                    heroRefs.getOrPut(id) { mutableListOf() }.add(HeroGuideRef(role, t.id, t.shortLabel, pick.note))
                }
                for (itemName in t.coreItems) {
                    itemRefs.getOrPut(itemName.trim().lowercase()) { mutableListOf() }.add(ItemGuideRef(role, t.id, t.shortLabel))
                }
            }
        }
        heroGuideIndex = heroRefs
        itemGuideIndex = itemRefs
        val byItem = HashMap<Int, MutableList<Hero>>()
        for (hero in heroes) for (b in hero.coreItems) byItem.getOrPut(b.itemId) { mutableListOf() }.add(hero)
        heroesByCoreItem = byItem

        // Academy tables plus one index over every measured build, keyed by the catalogue item it
        // contains, so the item screens can answer "who builds this?" without rescanning heroes.
        val tables = AcademyData(JsonLoader.loadAcademyReference(appContext), JsonLoader.loadAcademyEquipment(appContext), items)
        academy = tables.withBuildUsage(indexBuildUsage(heroes, tables))
        isLoaded = heroes.isNotEmpty() || items.isNotEmpty()
    }

    /** Key every measured build by the catalogue item it contains; an item may sit in several builds. */
    private fun indexBuildUsage(heroes: List<Hero>, tables: AcademyData): Map<Int, List<HeroBuildUse>> {
        val usage = HashMap<Int, MutableList<HeroBuildUse>>()
        for (hero in heroes) for (build in hero.academyBuilds) {
            build.itemIds.mapNotNull { tables.catalogItemFor(it)?.id }.distinct().forEach { catalogId ->
                usage.getOrPut(catalogId) { mutableListOf() }.add(HeroBuildUse(hero, build))
            }
        }
        return usage.mapValues { (_, uses) -> uses.sortedByDescending { it.build.pickRate } }
    }
}

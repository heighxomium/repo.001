package com.mlbb.plus.ui.model

import androidx.compose.runtime.Immutable
import java.util.Locale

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
    val displayRole: String get() = if (secondaryRole != null) "$role / $secondaryRole" else role
}

@Immutable
data class BuildItem(
    val itemId: Int = 0,
    val name: String = "",
    val priority: Int = 1
)

// ---------- ACADEMY (reference + equipment tables) ----------

/** Battle spell from academy/reference.json; joined to hero recommendations by name. */
@Immutable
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
@Immutable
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
@Immutable
data class AcademyRole(
    val id: Int = 0,
    val name: String = "",
    val attributes: List<String> = emptyList()
) {
    /** Bundled emblem-set icon; null when the emblem id is unpublished. */
    val iconPath: String? get() = mediaIconPath("emblems", id)
}

/** Equipment entry from academy/equipment.json; stats/passives are empty on name-only rows. */
@Immutable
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

@Immutable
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

@Immutable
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
private val ACADEMY_POSSESSIVE_REGEX = Regex("'s(?![\\p{L}\\p{N}])")
private val ACADEMY_NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]+")
private val TIER_DIGIT_REGEX = Regex("\\d+")

internal fun normalizeAcademyName(value: String): String =
    value.trim().lowercase(Locale.ROOT)
        .replace(ACADEMY_POSSESSIVE_REGEX, "")
        .split(ACADEMY_NON_ALNUM_REGEX)
        .filter { it.isNotEmpty() && it != "the" }
        .joinToString("")

// ---------- ACADEMY (per hero) ----------

/**
 * A measured recommended build for one lane. [itemIds] are Academy equipment ids, resolved to
 * catalogue items through [AcademyData.catalogItemFor]. [talentIds] are opaque: no Academy
 * endpoint names that id space, so they are carried for a future mapping and never shown.
 */
@Immutable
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
@Immutable
data class HeroDurationBucket(
    val minutesFrom: Int = 0,
    val minutesTo: Int? = null,
    val winRate: Float = 0f
) {
    val label: String get() = if (minutesTo == null) "${minutesFrom}m+" else "${minutesFrom}-${minutesTo}m"
}

/** A measured build of [hero] that contains a given catalogue item. */
@Immutable
data class HeroBuildUse(val hero: Hero, val build: HeroAcademyBuild)

/**
 * Everything the Academy datasets publish, assembled once by [AssetGameDataRepository.load].
 *
 * Build item ids are Academy equipment ids — a different id space from the
 * catalogue's, overlapping numerically but meaning different items (Academy
 * `2008` is Corrosion Scythe, catalogue `2008` is Ice Queen Wand). They resolve
 * ONLY through the equipment table's published name joined to the catalogue by
 * [normalizeAcademyName]; an id the table lacks stays unresolved and renders as
 * an unknown-item chip, never as whichever catalogue row shares its number.
 * Nothing here falls back to `itemsById`.
 */
@Immutable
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
            itemsById[entry.catalogId]?.takeIf { item -> item.isActive }?.let { return it }
        }
        val published = entry.name.takeIf { it.isNotBlank() } ?: return null
        return itemsByName[normalizeAcademyName(published)]?.takeIf { item -> item.isActive }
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

    /** The same tables with the build-usage index attached; called once during repository loading. */
    fun withBuildUsage(usage: Map<Int, List<HeroBuildUse>>): AcademyData =
        AcademyData(reference, catalogue, itemsById.values.toList(), usage)
}

// ---------- ITEM ----------

@Immutable
data class ItemStat(val stat: String = "", val value: String = "")

/**
 * One direct component in an item's live recipe (`items/buildpath.json` `buildComponents`).
 * [id] is a **catalogue** item id. [quantityVerified] is true only when a reviewed override
 * or an unchanged prior component set verified the count; unverified counts stay 1 and the
 * UI shows no `xN` badge rather than inventing one.
 */
@Immutable
data class BuildComponent(
    val id: Int = 0,
    val quantity: Int = 1,
    val quantityVerified: Boolean = false
)

@Immutable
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
    // Item-vs-item relations are *ItemIds and item-vs-hero relations are *Heroes, so the
    // id space is part of the name (support/docs/main/data.md §4). The legacy spellings a split
    // generation may still carry — counters / counteredBy for items, synergiesHeroes /
    // worksAgainstHeroes for heroes — fold into these at load and are not stored twice.
    val goodAgainstItemIds: List<Int> = emptyList(),
    val badAgainstItemIds: List<Int> = emptyList(),
    val goodAgainstHeroes: List<Int> = emptyList(),
    val badAgainstHeroes: List<Int> = emptyList(),
    val goodWithHeroes: List<Int> = emptyList(),
    val priceType: String = "shop",
    val priceNote: String = "",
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
            else -> TIER_DIGIT_REGEX.find(tier)?.value?.toIntOrNull()?.takeIf { it in 1..3 } ?: 3
        }

    /** Typed availability for the raw [status] text; retired rows stay for id stability. */
    val statusValue: ItemStatus get() = ItemStatus.parse(status)

    /** True only for an explicitly active row — the filter every list, join and recipe applies. */
    val isActive: Boolean get() = statusValue.isAvailable

    /** Typed shop-recipe ladder for [resolvedRecipeTier]; carries the badge/label text. */
    val recipeTierValue: RecipeTier get() = RecipeTier.of(resolvedRecipeTier)

    /** Compact shop-chevron badge ("T1"/"T2"/"T3"), or null for untiered items. Never a hero S/A grade. */
    val recipeTierBadge: String? get() = recipeTierValue.badge

    /** Spoken/header tier label ("Tier 1"), or null for untiered items. */
    val recipeTierText: String? get() = recipeTierValue.text

    /** Price for list/detail rows; never prints "0 Gold" when upstream publishes no price. */
    fun priceLabel(short: Boolean = false): String = when {
        priceType == "granted" -> "Granted"
        price > 0 -> if (short) "${price}g" else "$price Gold"
        else -> "Price n/a"
    }
}

// ---------- PATCH NOTES ----------

@Immutable
data class PatchHeroChange(
    val heroId: Int = 0,
    val heroName: String = "",
    val type: String = "",
    val title: String = "",
    val changes: List<String> = emptyList(),
    val skillsAffected: List<String> = emptyList(),
    // Optional additive schema field: lets producers pin exact skill IDs when names/slots collide.
    val skillIds: List<Int> = emptyList(),
    val impact: String = "",
    val tierChange: String = "",
    val isMeta: Boolean = false
)

@Immutable
data class PatchItemChange(
    val itemId: Int = 0,
    val itemName: String = "",
    val type: String = "",
    val changes: List<String> = emptyList()
)

@Immutable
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

@Immutable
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

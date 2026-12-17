package com.mlbb.plus.ui.model

import androidx.compose.runtime.Immutable
import java.util.Locale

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

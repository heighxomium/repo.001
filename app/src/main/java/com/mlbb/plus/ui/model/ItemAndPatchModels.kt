package com.mlbb.plus.ui.model

import androidx.compose.runtime.Immutable
import java.util.Locale

// ---------- ITEM ----------

private val TIER_DIGIT_REGEX = Regex("\\d+")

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

/** Which entity kind a curator-pinned patch focus refers to. */
enum class PatchFocusKind { HERO, ITEM }

/** Optional curator pin from patch JSON: `"focus": { "kind": "hero", "id": 94 }`. */
@Immutable
data class PatchFocusOverride(val kind: PatchFocusKind, val id: Int)

/** Parses raw override fields; blank/unknown kind or non-positive id degrades to null (automatic selection). */
fun parsePatchFocusOverride(kindRaw: String, id: Int): PatchFocusOverride? {
    val kind = when (kindRaw.trim().lowercase(Locale.ROOT)) {
        "hero" -> PatchFocusKind.HERO
        "item" -> PatchFocusKind.ITEM
        else -> return null
    }
    return if (id > 0) PatchFocusOverride(kind, id) else null
}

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
    val previousPatch: String = "",
    // Optional curator pin for the Patch Focus card; null means automatic selection.
    val focus: PatchFocusOverride? = null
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

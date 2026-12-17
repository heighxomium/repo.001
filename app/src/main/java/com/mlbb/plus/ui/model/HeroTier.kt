package com.mlbb.plus.ui.model

import androidx.compose.runtime.Immutable
import java.util.Locale

/**
 * The tier bands the ranking producer publishes (`support/scripts/datasets/build_hero_rankings.py` writes
 * exactly S+ / S / A / B / C into `heroes/ranking.json`).
 *
 * A label outside that vocabulary is not an error the loader may invent a band for: it keeps
 * [UNPUBLISHED] and its verbatim text, and sorts after C — the behaviour the Heroes list has
 * always had, now named instead of re-derived from string prefixes at every call site.
 */
enum class TierBand(val label: String, val sortRank: Int) {
    S_PLUS("S+", 0),
    S("S", 1),
    A("A", 2),
    B("B", 3),
    C("C", 4),
    UNPUBLISHED("", 5);

    companion object {
        /** The bands the Heroes filter offers, in sort order. */
        val published: List<TierBand> = listOf(S_PLUS, S, A, B, C)

        /** Prefix match, widest first: `S+` must be tested before `S`. */
        internal fun of(normalizedLabel: String): TierBand = when {
            normalizedLabel.startsWith("S+") -> S_PLUS
            normalizedLabel.startsWith("S") -> S
            normalizedLabel.startsWith("A") -> A
            normalizedLabel.startsWith("B") -> B
            normalizedLabel.startsWith("C") -> C
            else -> UNPUBLISHED
        }
    }
}

/**
 * Typed hero tier at the domain boundary.
 *
 * The source label is kept verbatim (trimmed and upper-cased, exactly as the loader has always
 * normalised it) so provenance survives: a screen can show what the producer published, while
 * filters, sorting and tinting read the [band] instead of re-parsing strings.
 */
@Immutable
data class HeroTier(val band: TierBand, val sourceLabel: String) {
    /** The band label, or the source label when the producer published something unrecognised. */
    val display: String get() = band.label.ifBlank { sourceLabel }

    /** Sort key: S+ first, unrecognised labels last. */
    val sortRank: Int get() = band.sortRank

    /** `isMeta` keeps its documented rule: true exactly for the S+ band. */
    val isMeta: Boolean get() = band == TierBand.S_PLUS

    val isPublished: Boolean get() = band != TierBand.UNPUBLISHED

    companion object {
        /** Tier a record gets when the dataset publishes none (`support/docs/main/data.md`). */
        val DEFAULT: HeroTier = HeroTier(TierBand.A, "A")

        /** Normalise a raw tier label: trim, upper-case, then resolve the band. */
        fun parse(rawTier: String): HeroTier {
            val label = rawTier.trim().uppercase(Locale.ROOT)
            return HeroTier(TierBand.of(label), label)
        }
    }
}

/**
 * Shop recipe tier from `items/buildpath.json`: 1 = base, 2 = intermediate/upgraded boots,
 * 3 = finished, 0 = untiered (consumable / special / retired record).
 *
 * This is the shop-recipe ladder, never a hero-style S/A/B grade; the legacy `tier` string is
 * still mapped into it by [Item.resolvedRecipeTier] for generations published before
 * `recipeTier` existed.
 */
enum class RecipeTier(val level: Int, val badge: String?, val text: String?) {
    UNTIERED(0, null, null),
    BASE(1, "T1", "Tier 1"),
    INTERMEDIATE(2, "T2", "Tier 2"),
    FINISHED(3, "T3", "Tier 3");

    val isShopRecipe: Boolean get() = level in 1..3

    /** Sort key for the "Recommended" / "Most built" sorts: untiered rows last. */
    val sortRank: Int get() = if (isShopRecipe) level else 4

    companion object {
        /** A level outside 0..3 (an absent `-1` from an older generation) reads as untiered. */
        fun of(level: Int): RecipeTier = entries.firstOrNull { it.level == level } ?: UNTIERED
    }
}

package com.mlbb.plus.ui.screens

import com.mlbb.plus.ui.model.PatchFocusKind
import com.mlbb.plus.ui.model.PatchFocusOverride

/**
 * A patch entity eligible for the Patch Focus card. Heroes and items share one selection
 * pipeline so a future patch can highlight a new hero release or a new item with the same rule.
 */
internal sealed interface PatchFocusEntry {
    val key: String
    val tokens: List<PatchToken>
    val isMeta: Boolean

    data class HeroEntry(val card: PatchHeroCardModel) : PatchFocusEntry {
        override val key: String get() = card.key
        override val tokens: List<PatchToken> get() = card.tokens
        override val isMeta: Boolean get() = card.change.isMeta
    }

    data class ItemEntry(val card: PatchItemCardModel) : PatchFocusEntry {
        override val key: String get() = card.key
        override val tokens: List<PatchToken> get() = card.tokens
        override val isMeta: Boolean get() = false
    }
}

/** Lower is more newsworthy: new release, revamp, removal, then meta buffs/nerfs, then anything else. */
private fun focusRank(entry: PatchFocusEntry): Int = when {
    PatchToken.NEW in entry.tokens -> 0
    PatchToken.REVAMP in entry.tokens -> 1
    PatchToken.REMOVED in entry.tokens -> 2
    entry.isMeta && (PatchToken.NERF in entry.tokens || PatchToken.BUFF in entry.tokens) -> 3
    else -> 4
}

/** Automatic focus pick: highest-priority entry, ties keep catalogue order; null when there is nothing to show. */
internal fun selectPatchFocus(
    heroCards: List<PatchHeroCardModel>,
    itemCards: List<PatchItemCardModel>
): PatchFocusEntry? {
    val entries = heroCards.map { PatchFocusEntry.HeroEntry(it) } + itemCards.map { PatchFocusEntry.ItemEntry(it) }
    return entries.minByOrNull(::focusRank)
}

/** Resolves the curator override when it matches a real card; unknown ids fall back to automatic selection. */
internal fun resolvePatchFocus(
    override: PatchFocusOverride?,
    heroCards: List<PatchHeroCardModel>,
    itemCards: List<PatchItemCardModel>
): PatchFocusEntry? {
    if (override != null) {
        val pinned = when (override.kind) {
            PatchFocusKind.HERO -> heroCards.firstOrNull { it.change.heroId == override.id }?.let { PatchFocusEntry.HeroEntry(it) }
            PatchFocusKind.ITEM -> itemCards.firstOrNull { it.change.itemId == override.id }?.let { PatchFocusEntry.ItemEntry(it) }
        }
        if (pinned != null) return pinned
    }
    return selectPatchFocus(heroCards, itemCards)
}

/** Token → number of cards carrying that token across heroes and items; a card counts once per distinct token. */
internal fun patchChangeCounts(
    heroCards: List<PatchHeroCardModel>,
    itemCards: List<PatchItemCardModel>
): Map<PatchToken, Int> {
    val counts = mutableMapOf<PatchToken, Int>()
    fun add(tokens: List<PatchToken>) {
        tokens.distinct().forEach { token -> counts[token] = (counts[token] ?: 0) + 1 }
    }
    heroCards.forEach { add(it.tokens) }
    itemCards.forEach { add(it.tokens) }
    return counts
}

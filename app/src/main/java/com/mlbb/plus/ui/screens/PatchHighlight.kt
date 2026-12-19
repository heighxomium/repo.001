package com.mlbb.plus.ui.screens

import androidx.compose.runtime.Immutable
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.Item
import java.util.Locale

/**
 * Patch highlight — the first card on the Patch Notes screen.
 *
 * The card answers "what is the single biggest story in this patch?" by ranking every
 * detectable story against a fixed hierarchy. Rank 1 wins; ties inside a kind resolve to
 * the first row in data order:
 *
 *  1. [PatchHighlightKind.NEW_HERO]         hero change whose type token is `NEW`
 *  2. [PatchHighlightKind.NEW_ITEM]         item change whose type token is `NEW`
 *  3. [PatchHighlightKind.REVAMP_HERO]      hero change whose type token is `REVAMP`
 *  4. [PatchHighlightKind.REVAMP_ITEM]      item change whose type token is `REVAMP`
 *  5. [PatchHighlightKind.MECHANICS_UPDATE] battlefield/system notes about mechanics —
 *     at least one line matches [isMechanicsHighlightLine], or the tab carries
 *     >= [MECHANICS_VOLUME_LINES] non-UI system lines (a wall of system notes is itself
 *     a "huge" mechanics update)
 *  6. [PatchHighlightKind.UI_UPDATE]        battlefield/system notes matching
 *     [isUiHighlightLine]
 *  7. [PatchHighlightKind.HEADLINE]         the first free-form `highlights` bullet
 *     (last-resort story; its bullets are previewed minus the headline itself)
 *
 * When nothing matches, there is no card (`null`) and the screen keeps today's first
 * card (summary / event / At a Glance). See `todo.md` §3 for the product rationale.
 *
 * Zero Compose dependencies beyond `@Immutable`: every rule is covered by JVM unit tests
 * in `PatchHighlightTest`.
 */
internal enum class PatchHighlightKind(val rank: Int) {
    NEW_HERO(1),
    NEW_ITEM(2),
    REVAMP_HERO(3),
    REVAMP_ITEM(4),
    MECHANICS_UPDATE(5),
    UI_UPDATE(6),
    HEADLINE(7)
}

/** ≥ this many non-UI battlefield/system lines counts as a "huge" mechanics update. */
internal const val MECHANICS_VOLUME_LINES = 4

// Gameplay-mechanics vocabulary: reworks, revamps, overhauls, new systems/objectives…
private val MECHANICS_LINE = Regex(
    pattern = """\b(?:rework\w*|revamp\w*|overhaul\w*|restructur\w*|mechanic\w*|reintroduc\w*|""" +
        """new (?:system|objective|mode|map|feature|gameplay)|""" +
        """systems? (?:rework|overhaul|update|rebalance|change\w*))\b""",
    option = RegexOption.IGNORE_CASE
)

// Presentation vocabulary: interface, HUD, menus, layout, screens, artwork, VFX, QoL passes…
private val UI_LINE = Regex(
    pattern = """\b(?:ui|interface|hud|menus?|layouts?|displays?|screens?|quality of life|qol|vfx|""" +
        """visuals?|cosmetics?|icons?|iconography|localization|fonts?|art|ux)\b""",
    option = RegexOption.IGNORE_CASE
)

/** True when a battlefield/system line describes a gameplay-mechanics change. */
internal fun isMechanicsHighlightLine(line: String): Boolean = MECHANICS_LINE.containsMatchIn(line)

/** True when a battlefield/system line describes a game-UI / presentation change. */
internal fun isUiHighlightLine(line: String): Boolean = UI_LINE.containsMatchIn(line)

/** Counts behind the highlight card's KPI chip row; zero counts are never rendered. */
@Immutable
internal data class PatchHighlightStats(
    val newHeroes: Int = 0,
    val newItems: Int = 0,
    val revampedHeroes: Int = 0,
    val revampedItems: Int = 0,
    val systemLines: Int = 0,
    val entityChanges: Int = 0
) {
    val revampedTotal: Int get() = revampedHeroes + revampedItems
}

/**
 * Immutable projection of the chosen lead story. [headline] carries the entity name for
 * entity kinds (blank for MECHANICS/UI — the card formats those from string resources);
 * [jumpKey] is the LazyColumn key of the card this highlight links to, or null when the
 * story has no dedicated card (HEADLINE).
 */
@Immutable
internal data class PatchHighlightModel(
    val kind: PatchHighlightKind,
    val jumpKey: String?,
    val headline: String,
    /** Role • tier-change • META meta line for hero entities; blank otherwise. */
    val subline: String,
    /** Custom change title for hero entities (e.g. "Revamp — Ride Kupa"); blank otherwise. */
    val detailTitle: String,
    /** Up to three preview bullets pulled from the source record. */
    val bullets: List<String>,
    val hero: Hero? = null,
    val item: Item? = null,
    val stats: PatchHighlightStats = PatchHighlightStats()
)

/**
 * Picks the single lead story for one tab against the hierarchy documented on
 * [PatchHighlightKind]; returns null when the tab has no story worth a first card.
 *
 * [heroCards] / [itemCards] are the already-projected card models from
 * `buildPatchNotesUiState`, so token classification stays in one place.
 */
internal fun buildPatchHighlight(
    tab: PatchTabDescriptor,
    heroCards: List<PatchHeroCardModel>,
    itemCards: List<PatchItemCardModel>,
    highlights: List<String>
): PatchHighlightModel? {
    val prefix = tab.id.uppercase(Locale.ROOT)
    val battlefield = tab.data.battlefieldChanges
    val system = tab.data.systemChanges
    val systemLines = battlefield + system
    val mechanicsLines = systemLines.filter { isMechanicsHighlightLine(it) }
    val uiLines = systemLines.filter { isUiHighlightLine(it) }
    val nonUiLineCount = systemLines.size - uiLines.size

    val stats = PatchHighlightStats(
        newHeroes = heroCards.count { PatchToken.NEW in it.tokens },
        newItems = itemCards.count { PatchToken.NEW in it.tokens },
        revampedHeroes = heroCards.count { PatchToken.REVAMP in it.tokens },
        revampedItems = itemCards.count { PatchToken.REVAMP in it.tokens },
        systemLines = systemLines.size,
        entityChanges = heroCards.size + itemCards.size
    )

    fun heroStory(kind: PatchHighlightKind, card: PatchHeroCardModel): PatchHighlightModel {
        val change = card.change
        val typeLabel = change.type.trim()
        return PatchHighlightModel(
            kind = kind,
            jumpKey = "$prefix:hero:${change.heroId}",
            headline = change.heroName,
            subline = card.metaLine,
            detailTitle = change.title
                .takeIf { it.isNotBlank() && !it.trim().equals(typeLabel, ignoreCase = true) }
                .orEmpty(),
            bullets = change.changes.filter { it.isNotBlank() }.take(3),
            hero = card.hero,
            stats = stats
        )
    }

    fun itemStory(kind: PatchHighlightKind, card: PatchItemCardModel): PatchHighlightModel =
        PatchHighlightModel(
            kind = kind,
            jumpKey = "$prefix:item:${card.change.itemId}",
            headline = card.change.itemName,
            subline = "",
            detailTitle = "",
            bullets = card.change.changes.filter { it.isNotBlank() }.take(3),
            item = card.item,
            stats = stats
        )

    // ---- Hierarchy ranks 1–4: entity stories, first match in data order wins. ----
    heroCards.firstOrNull { PatchToken.NEW in it.tokens }?.let { return heroStory(PatchHighlightKind.NEW_HERO, it) }
    itemCards.firstOrNull { PatchToken.NEW in it.tokens }?.let { return itemStory(PatchHighlightKind.NEW_ITEM, it) }
    heroCards.firstOrNull { PatchToken.REVAMP in it.tokens }?.let { return heroStory(PatchHighlightKind.REVAMP_HERO, it) }
    itemCards.firstOrNull { PatchToken.REVAMP in it.tokens }?.let { return itemStory(PatchHighlightKind.REVAMP_ITEM, it) }

    // ---- Rank 5: huge mechanics update (keyword hit, or a wall of non-UI notes). ----
    if (mechanicsLines.isNotEmpty() || nonUiLineCount >= MECHANICS_VOLUME_LINES) {
        val jumpKey = when {
            battlefield.any { isMechanicsHighlightLine(it) } -> "$prefix:battlefield"
            system.any { isMechanicsHighlightLine(it) } -> "$prefix:system"
            battlefield.isNotEmpty() -> "$prefix:battlefield"
            else -> "$prefix:system"
        }
        return PatchHighlightModel(
            kind = PatchHighlightKind.MECHANICS_UPDATE,
            jumpKey = jumpKey,
            headline = "",
            subline = "",
            detailTitle = "",
            bullets = mechanicsLines.ifEmpty { systemLines }.take(3),
            stats = stats
        )
    }

    // ---- Rank 6: game UI update. ----
    if (uiLines.isNotEmpty()) {
        val jumpKey = if (battlefield.any { isUiHighlightLine(it) }) {
            "$prefix:battlefield"
        } else {
            "$prefix:system"
        }
        return PatchHighlightModel(
            kind = PatchHighlightKind.UI_UPDATE,
            jumpKey = jumpKey,
            headline = "",
            subline = "",
            detailTitle = "",
            bullets = uiLines.take(3),
            stats = stats
        )
    }

    // ---- Rank 7: first free-form highlight bullet as the last-resort story. ----
    highlights.firstOrNull()?.let { first ->
        return PatchHighlightModel(
            kind = PatchHighlightKind.HEADLINE,
            jumpKey = null,
            headline = first,
            subline = "",
            detailTitle = "",
            bullets = highlights.drop(1).filter { it.isNotBlank() }.take(3),
            stats = stats
        )
    }

    return null
}

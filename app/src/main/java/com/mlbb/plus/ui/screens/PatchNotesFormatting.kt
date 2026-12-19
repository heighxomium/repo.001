package com.mlbb.plus.ui.screens

import androidx.compose.runtime.Immutable
import com.mlbb.plus.ui.components.normalizeLaneKey
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroSkill
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.model.PatchData
import com.mlbb.plus.ui.model.PatchFocusKind
import com.mlbb.plus.ui.model.PatchFocusOverride
import com.mlbb.plus.ui.model.PatchHeroChange
import com.mlbb.plus.ui.model.PatchItemChange
import com.mlbb.plus.ui.model.PatchNotesFile
import java.util.Locale

/**
 * Pure Kotlin state projection and parsing helpers for [PatchNotesScreen].
 *
 * Zero Compose or Android framework dependencies so every parsing, tokenization, skill-matching,
 * lane-normalization, and date-formatting contract is covered by fast JVM unit tests.
 */
internal enum class PatchToken(val label: String) {
    REVAMP("REVAMP"),
    BUFF("BUFF"),
    NERF("NERF"),
    ADJUST("ADJUST"),
    REVERSION("REVERSION"),
    VISUAL("VISUAL"),
    FIX("FIX"),
    NEW("NEW"),
    REMOVED("REMOVED"),
    CHANGE("CHANGE")
}

private val TOKEN_SPLIT = Regex("[+/,]+")
private val ISO_DATE = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")
private val MONTH_NAMES = arrayOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
)
private val DELTA_ARROW = Regex("""\b(\d+(?:\.\d+)?%?(?:\s*[a-zA-Z]+)?)\s*(?:->|→)\s*(\d+(?:\.\d+)?%?(?:\s*[a-zA-Z]+)?)\b""")

@Immutable
internal data class PatchTabDescriptor(
    val id: String,
    val kind: Kind,
    val data: PatchData,
    val eventNotes: List<String> = emptyList(),
    val eventLivePatch: String = ""
) {
    enum class Kind { CURRENT, ADVANCED, EVENT }

    val isEventOnly: Boolean get() = kind == Kind.EVENT
}

@Immutable
internal data class ResolvedAffectedSkill(
    val rawRef: String,
    val slotLabel: String,
    val skillName: String,
    val iconPath: String?
)

@Immutable
internal data class PatchHeroCardModel(
    val key: String,
    val change: PatchHeroChange,
    val hero: Hero?,
    val laneKey: String?,
    val tokens: List<PatchToken>,
    val primaryToken: PatchToken,
    val secondaryToken: PatchToken?,
    val typeLabel: String,
    val metaLine: String,
    val resolvedSkills: List<ResolvedAffectedSkill>
)

@Immutable
internal data class PatchItemCardModel(
    val key: String,
    val change: PatchItemChange,
    val item: Item?,
    val tokens: List<PatchToken>,
    val primaryToken: PatchToken,
    val secondaryToken: PatchToken?,
    val typeLabel: String
)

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

@Immutable
internal data class MetaLaneGroup(
    val laneLabel: String,
    val laneKey: String?,
    val heroes: List<Hero>
)

@Immutable
internal data class OverlayCoverageRow(
    val role: String,
    val laneKey: String?,
    val typeCount: Int,
    val patch: String,
    val isOlder: Boolean
)

internal const val PATCH_FILTER_ALL = "ALL"

@Immutable
internal data class PatchFilterBucket(
    val id: String,
    val token: PatchToken?,
    val label: String,
    val count: Int
)

@Immutable
internal data class PatchQuickJumpEntity(
    val key: String,
    val name: String,
    val hero: Hero?,
    val item: Item?,
    val itemId: Int,
    val token: PatchToken
)

@Immutable
internal data class PatchQuickJumpGroup(
    val id: String,
    val token: PatchToken?,
    val entities: List<PatchQuickJumpEntity>
)

@Immutable
internal data class PatchNotesUiState(
    val tab: PatchTabDescriptor,
    val summaryKey: String,
    val summaryTitle: String,
    val summaryBody: String,
    val warningBody: String,
    val highlights: List<String>,
    val heroCards: List<PatchHeroCardModel>,
    val itemCards: List<PatchItemCardModel>,
    val filterBuckets: List<PatchFilterBucket>,
    val quickJumpGroups: List<PatchQuickJumpGroup>,
    val metaLaneGroups: List<MetaLaneGroup>,
    val coverageRows: List<OverlayCoverageRow>,
    val footerLines: List<String>
)

/**
 * Splits compound change types (`"BUFF+NERF"`, `"adjust / fix"`, `"visual, nerf"`) into distinct
 * known [PatchToken]s while degrading unknown or blank strings to `[PatchToken.CHANGE]`.
 */
internal fun classifyPatchType(raw: String): List<PatchToken> {
    val parts = raw.split(TOKEN_SPLIT)
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotEmpty() }
    if (parts.isEmpty()) return listOf(PatchToken.CHANGE)
    val tokens = parts.mapNotNull { part ->
        when (part) {
            "buff" -> PatchToken.BUFF
            "nerf" -> PatchToken.NERF
            "revamp", "rework" -> PatchToken.REVAMP
            "adjust", "adjustment", "tune", "tuning" -> PatchToken.ADJUST
            "reversion", "revert", "reverted" -> PatchToken.REVERSION
            "visual", "vfx", "cosmetic", "audio" -> PatchToken.VISUAL
            "fix", "bugfix", "bug fix" -> PatchToken.FIX
            "new", "added" -> PatchToken.NEW
            "removed", "delete", "deleted" -> PatchToken.REMOVED
            else -> null
        }
    }.distinct()
    return tokens.ifEmpty { listOf(PatchToken.CHANGE) }
}

/** Concise `"Nov 11"` formatter for ISO dates (`YYYY-MM-DD`); leaves arbitrary strings intact. */
internal fun formatShortPatchDate(raw: String): String {
    val trimmed = raw.trim()
    val match = ISO_DATE.matchEntire(trimmed) ?: return trimmed
    val month = match.groupValues[2].toIntOrNull() ?: return trimmed
    val day = match.groupValues[3].toIntOrNull() ?: return trimmed
    if (month !in 1..12 || day !in 1..31) return trimmed
    return "${MONTH_NAMES[month - 1]} $day"
}

/** Normalizes ASCII arrows (`"A -> B"`) into typographic arrows (`"A → B"`). */
internal fun normalizeTierArrow(tierChange: String): String =
    tierChange.trim().replace("->", "→")

/** Data-driven tabs built from [PatchNotesFile]; zero date-bound tab assumptions in rendering code. */
internal fun buildPatchTabs(notes: PatchNotesFile): List<PatchTabDescriptor> = buildList {
    add(
        PatchTabDescriptor(
            id = "current",
            kind = PatchTabDescriptor.Kind.CURRENT,
            data = notes.originalServer
        )
    )
    if (notes.advancedServer.hasContent) {
        add(
            PatchTabDescriptor(
                id = "advanced",
                kind = PatchTabDescriptor.Kind.ADVANCED,
                data = notes.advancedServer
            )
        )
    }
    if (notes.nov01Advanced.hasContent || notes.nov01OriginalEvent.isNotEmpty()) {
        add(
            PatchTabDescriptor(
                id = "nov01",
                kind = PatchTabDescriptor.Kind.EVENT,
                data = notes.nov01Advanced,
                eventNotes = notes.nov01OriginalEvent,
                eventLivePatch = notes.nov01LivePatch.ifBlank { notes.shortVersion }
            )
        )
    }
}

/** Short pill label for a skill slot (`"Passive"` -> `"P"`, `"Skill 3"` -> `"S3"`, `"Ultimate"` -> `"Ult"`). */
internal fun shortSkillSlot(type: String): String {
    val clean = type.trim().lowercase(Locale.ROOT)
    return when {
        clean.startsWith("passive") -> "P"
        clean.startsWith("ultimate") || clean == "ult" -> "Ult"
        clean.startsWith("skill ") -> "S" + clean.removePrefix("skill ").trim()
        clean.startsWith("s") && clean.length == 2 && clean[1].isDigit() -> clean.uppercase(Locale.ROOT)
        clean.isBlank() -> "?"
        else -> type.trim().take(4)
    }
}

private fun normalizeSkillText(raw: String): String =
    raw.trim().lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")

/**
 * 3-tier affected-skill resolver:
 * 1. Explicit additive `change.skillIds` when present.
 * 2. Exact normalized skill name after `:` (fixes slot/label drift such as Popol & Kupa `9430`).
 * 3. Unambiguous slot `type` fallback.
 *
 * Returns `iconPath = null` whenever matching is ambiguous or the skill has no bundled icon.
 */
internal fun resolveAffectedSkills(
    change: PatchHeroChange,
    hero: Hero?
): List<ResolvedAffectedSkill> {
    val skills = hero?.skills.orEmpty()
    if (change.skillIds.isNotEmpty() && skills.isNotEmpty()) {
        val byId = skills.associateBy { it.skillId }
        val resolvedFromIds = change.skillIds.mapNotNull { id ->
            val skill = byId[id] ?: return@mapNotNull null
            ResolvedAffectedSkill(
                rawRef = skill.name.ifBlank { skill.type },
                slotLabel = shortSkillSlot(skill.type),
                skillName = skill.name,
                iconPath = skill.iconPath
            )
        }
        if (resolvedFromIds.isNotEmpty()) return resolvedFromIds
    }
    return change.skillsAffected.map { raw ->
        val parts = raw.split(":", limit = 2)
        val slotPart = parts[0].trim()
        val namePart = parts.getOrNull(1)?.trim().orEmpty()
        val matched: HeroSkill? = when {
            skills.isEmpty() -> null
            namePart.isNotEmpty() -> {
                val targetName = normalizeSkillText(namePart)
                val byName = skills.filter { normalizeSkillText(it.name) == targetName }
                if (byName.size == 1) byName[0]
                else {
                    val targetSlot = normalizeSkillText(slotPart)
                    val bySlot = skills.filter { normalizeSkillText(it.type) == targetSlot }
                    if (bySlot.size == 1) bySlot[0] else null
                }
            }
            else -> {
                val targetSlot = normalizeSkillText(slotPart)
                val bySlot = skills.filter { normalizeSkillText(it.type) == targetSlot }
                if (bySlot.size == 1) bySlot[0] else null
            }
        }
        ResolvedAffectedSkill(
            rawRef = raw,
            slotLabel = shortSkillSlot(matched?.type?.ifBlank { slotPart } ?: slotPart),
            skillName = matched?.name?.ifBlank { namePart } ?: namePart,
            iconPath = matched?.iconPath
        )
    }
}

/** Finds numeric `old → new` delta ranges (for tabular numeric styling). */
internal fun findDeltaRanges(line: String): List<IntRange> =
    DELTA_ARROW.findAll(line).map { it.range }.toList()

/** Projects raw patch data + indexes into an immutable screen state once per input change. */
internal fun buildPatchNotesUiState(
    notes: PatchNotesFile,
    tab: PatchTabDescriptor,
    heroesById: Map<Int, Hero>,
    itemsById: Map<Int, Item>,
    liveHeroes: List<Hero>,
    guides: Map<String, GuideFile>
): PatchNotesUiState {
    val data = tab.data
    val tabPrefix = tab.id.uppercase(Locale.ROOT)
    val summaryTitle = listOfNotNull(
        data.title.ifBlank { "Patch ${data.version.ifBlank { notes.shortVersion }}" },
        data.server.takeIf { it.isNotBlank() },
        data.date.takeIf { it.isNotBlank() }
    ).joinToString(" • ")

    val heroCards = data.heroChanges.map { ch ->
        val known = heroesById[ch.heroId]
        val tokens = classifyPatchType(ch.type)
        val laneKey = normalizeLaneKey(known?.lane)
        val metaLine = buildList {
            if (!known?.role.isNullOrBlank()) add(known.role)
            if (ch.tierChange.isNotBlank()) add(normalizeTierArrow(ch.tierChange))
            if (ch.isMeta) add("META")
        }.joinToString(" • ")
        PatchHeroCardModel(
            key = "$tabPrefix:hero:${ch.heroId}",
            change = ch,
            hero = known,
            laneKey = laneKey,
            tokens = tokens,
            primaryToken = tokens.first(),
            secondaryToken = tokens.getOrNull(1),
            typeLabel = ch.type.trim().uppercase(Locale.ROOT).ifBlank { PatchToken.CHANGE.label },
            metaLine = metaLine,
            resolvedSkills = resolveAffectedSkills(ch, known)
        )
    }

    val itemCards = data.itemChanges.map { ic ->
        val known = itemsById[ic.itemId]
        val tokens = classifyPatchType(ic.type)
        PatchItemCardModel(
            key = "$tabPrefix:item:${ic.itemId}",
            change = ic,
            item = known,
            tokens = tokens,
            primaryToken = tokens.first(),
            secondaryToken = tokens.getOrNull(1),
            typeLabel = ic.type.trim().uppercase(Locale.ROOT).ifBlank { PatchToken.CHANGE.label }
        )
    }

    val metaLaneGroups = if (tab.kind == PatchTabDescriptor.Kind.CURRENT) {
        liveHeroes
            .filter { it.isMeta }
            .groupBy { it.lane }
            .entries
            .map { (lane, heroes) ->
                MetaLaneGroup(
                    laneLabel = lane,
                    laneKey = normalizeLaneKey(lane),
                    heroes = heroes.sortedByDescending { it.winRate }
                )
            }
    } else {
        emptyList()
    }

    val coverageRows = if (tab.kind == PatchTabDescriptor.Kind.CURRENT) {
        guides.values.map { g ->
            val guidePatch = g.patch.substringBefore("-")
            OverlayCoverageRow(
                role = g.role,
                laneKey = normalizeLaneKey(g.role),
                typeCount = g.types.size,
                patch = g.patch.ifBlank { "?" },
                isOlder = guidePatch.isNotBlank() && guidePatch != notes.shortVersion
            )
        }
    } else {
        emptyList()
    }

    val footerLines = buildList {
        if (data.source.isNotBlank()) add(data.source)
        if (data.previousPatch.isNotBlank()) add("Previous patch: ${data.previousPatch}")
    }

    val allCount = heroCards.size + itemCards.size
    val filterBuckets = buildList {
        if (allCount > 0) {
            add(PatchFilterBucket(PATCH_FILTER_ALL, null, "All", allCount))
            PatchToken.entries.forEach { token ->
                val count = heroCards.count { token in it.tokens } + itemCards.count { token in it.tokens }
                if (count > 0) {
                    add(PatchFilterBucket(token.name, token, token.label, count))
                }
            }
        }
    }

    val quickJumpGroups = buildList {
        PatchToken.entries.forEach { token ->
            val heroesForToken = heroCards.filter { it.primaryToken == token }
            if (heroesForToken.isNotEmpty()) {
                add(
                    PatchQuickJumpGroup(
                        id = "hero_${token.name}",
                        token = token,
                        entities = heroesForToken.map { card ->
                            PatchQuickJumpEntity(
                                key = card.key,
                                name = card.change.heroName.ifBlank { "Hero" },
                                hero = card.hero,
                                item = null,
                                itemId = 0,
                                token = token
                            )
                        }
                    )
                )
            }
        }
        if (itemCards.isNotEmpty()) {
            add(
                PatchQuickJumpGroup(
                    id = "items",
                    token = null,
                    entities = itemCards.map { card ->
                        PatchQuickJumpEntity(
                            key = card.key,
                            name = card.change.itemName.ifBlank { "Item" },
                            hero = null,
                            item = card.item,
                            itemId = card.change.itemId,
                            token = card.primaryToken
                        )
                    }
                )
            )
        }
    }

    return PatchNotesUiState(
        tab = tab,
        summaryKey = "$tabPrefix:summary",
        summaryTitle = summaryTitle,
        summaryBody = data.summary,
        warningBody = data.warning,
        highlights = data.highlights,
        heroCards = heroCards,
        itemCards = itemCards,
        filterBuckets = filterBuckets,
        quickJumpGroups = quickJumpGroups,
        metaLaneGroups = metaLaneGroups,
        coverageRows = coverageRows,
        footerLines = footerLines
    )
}

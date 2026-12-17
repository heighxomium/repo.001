package com.mlbb.plus.ui.model

import androidx.compose.runtime.Immutable

/** Publication state of a hero record, derived from the merged row's `status` text. */
enum class HeroStatusKind { LIVE, ADVANCED_SERVER_ONLY, UNRECOGNISED }

/**
 * Typed hero publication status at the domain boundary.
 *
 * [raw] is carried verbatim: the loader applies no case folding to hero status, and the
 * documented rule is "everything except the exact advanced-server-only marker is live". An
 * unrecognised value therefore stays live *and* stays visible as [HeroStatusKind.UNRECOGNISED]
 * rather than being silently coerced into a band nobody published.
 */
@Immutable
data class HeroStatus(val raw: String) {
    val kind: HeroStatusKind
        get() = when (raw) {
            LIVE_LABEL -> HeroStatusKind.LIVE
            ADVANCED_SERVER_ONLY_LABEL -> HeroStatusKind.ADVANCED_SERVER_ONLY
            else -> HeroStatusKind.UNRECOGNISED
        }

    /** Documented rule: only the advanced-server-only marker keeps a hero out of live lists. */
    val isLive: Boolean get() = kind != HeroStatusKind.ADVANCED_SERVER_ONLY

    val isAdvancedServerOnly: Boolean get() = kind == HeroStatusKind.ADVANCED_SERVER_ONLY

    companion object {
        const val LIVE_LABEL = "live"
        const val ADVANCED_SERVER_ONLY_LABEL = "advanced-server-only"

        /** Status a record gets when the dataset publishes none (`support/docs/main/data.md`). */
        val LIVE = HeroStatus(LIVE_LABEL)

        fun parse(raw: String): HeroStatus = HeroStatus(raw)
    }
}

/** Availability of a catalogue item: active rows are shown, retired rows stay for id stability. */
enum class ItemStatusKind { ACTIVE, RETIRED, UNRECOGNISED }

/**
 * Typed catalogue item status at the domain boundary.
 *
 * The loader lower-cases item status, so `active` / `retired` are the published vocabulary;
 * [raw] is preserved for diagnostics and an unrecognised value is *not* treated as available —
 * showing an item the dataset never published as active would be a fabricated catalogue entry.
 */
@Immutable
data class ItemStatus(val raw: String) {
    val kind: ItemStatusKind
        get() = when (raw) {
            ACTIVE_LABEL -> ItemStatusKind.ACTIVE
            RETIRED_LABEL -> ItemStatusKind.RETIRED
            else -> ItemStatusKind.UNRECOGNISED
        }

    /** True only for an explicitly active row: every list, join and recipe filters on this. */
    val isAvailable: Boolean get() = kind == ItemStatusKind.ACTIVE

    val isRetired: Boolean get() = kind == ItemStatusKind.RETIRED

    companion object {
        const val ACTIVE_LABEL = "active"
        const val RETIRED_LABEL = "retired"

        /** Status a record gets when the dataset publishes none (`support/docs/main/data.md`). */
        val ACTIVE = ItemStatus(ACTIVE_LABEL)

        fun parse(raw: String): ItemStatus = ItemStatus(raw)
    }
}

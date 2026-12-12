package com.mlbb.plus.ui.model

/**
 * One fully constructed, read-only view of the application data and its derived indexes.
 *
 * A [GameDataRepository] publishes this value in one volatile write after loading and indexing
 * finish. A reader that captures its snapshot therefore sees records and indexes from the same
 * load, instead of observing the former sequence of independently assigned fields.
 */
internal data class GameDataSnapshot(
    val heroes: List<Hero> = emptyList(),
    val items: List<Item> = emptyList(),
    val patchNotes: PatchNotesFile = PatchNotesFile(),
    val guides: Map<String, GuideFile> = emptyMap(),
    /** Academy reference + equipment tables and the build-usage index. */
    val academy: AcademyData = AcademyData(),
    val heroesLatest: Boolean = false,
    val itemsLatest: Boolean = false,
    val isLoaded: Boolean = false,
    /**
     * What the tolerant readers skipped while building this snapshot. Empty for a validated
     * generation; the Settings diagnostics card reports anything else.
     */
    val diagnostics: DatasetDiagnostics = DatasetDiagnostics.EMPTY,
    val heroesById: Map<Int, Hero> = emptyMap(),
    val itemsById: Map<Int, Item> = emptyMap(),
    val heroGuideIndex: Map<Int, List<HeroGuideRef>> = emptyMap(),
    val itemGuideIndex: Map<String, List<ItemGuideRef>> = emptyMap(),
    val heroesByCoreItem: Map<Int, List<Hero>> = emptyMap()
) {
    internal companion object
}

/**
 * The value a screen may compose while the session is locked (contract §8.3).
 *
 * It is the same shape as "nothing has been loaded yet", so locked Home/Settings code paths that
 * already handle an empty dataset keep working, and no dataset-derived list, count, guide, index
 * or detail callback can be read from it. It is `internal` data, not authorization: the real
 * authorization decision is the server's, and the app never installs data while locked.
 */
internal val GameDataSnapshot.Companion.empty: GameDataSnapshot get() = GameDataSnapshot()

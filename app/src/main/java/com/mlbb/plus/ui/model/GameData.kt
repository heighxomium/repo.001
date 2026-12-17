package com.mlbb.plus.ui.model

import android.content.Context
import java.util.Locale

/**
 * Process-wide compatibility facade retained for older callers and tests.
 *
 * Production screens and platform entry points should depend on [GameDataRepository] and capture
 * its [GameDataSnapshot] once when they need related values. The facade delegates to the same
 * default repository so compatibility reads cannot drift from the app's current dataset.
 */
object GameData : GameDataAppStateProvider {
    private val repository: GameDataRepository get() = GameDataRepositories.default

    override fun currentSummary(): GameDataSummary = repository.currentSummary()

    override fun currentGuides(): Map<String, GuideFile> = repository.currentGuides()

    /** A consistent read view. Capture once when several related collections are needed. */
    internal val snapshot: GameDataSnapshot get() = repository.snapshot

    val heroes: List<Hero> get() = snapshot.heroes
    val items: List<Item> get() = snapshot.items
    val patchNotes: PatchNotesFile get() = snapshot.patchNotes
    val guides: Map<String, GuideFile> get() = snapshot.guides

    /** Academy reference + equipment tables and the build-usage index. */
    val academy: AcademyData get() = snapshot.academy
    val heroesLatest: Boolean get() = snapshot.heroesLatest
    val itemsLatest: Boolean get() = snapshot.itemsLatest
    val isLoaded: Boolean get() = snapshot.isLoaded

    /** Records the tolerant readers skipped for the current snapshot (data health). */
    val diagnostics: DatasetDiagnostics get() = snapshot.diagnostics

    val heroesById: Map<Int, Hero> get() = snapshot.heroesById
    val itemsById: Map<Int, Item> get() = snapshot.itemsById

    /** Every guide type that lists this hero as a pick (heroes.json id). */
    fun guideRefsForHero(heroId: Int): List<HeroGuideRef> = snapshot.heroGuideIndex[heroId].orEmpty()

    /** Every guide type that lists this item (by name, case-insensitive) as a core item. */
    fun guideRefsForItem(itemName: String): List<ItemGuideRef> =
        snapshot.itemGuideIndex[itemName.trim().lowercase(Locale.ROOT)].orEmpty()

    /** Heroes that have this item id in their core build. */
    fun heroesUsingItem(itemId: Int): List<Hero> = snapshot.heroesByCoreItem[itemId].orEmpty()

    /** This patch's change entry for a hero / item (patch_notes.json), or null. */
    fun patchChangeForHero(heroId: Int): PatchHeroChange? =
        snapshot.patchNotes.originalServer.heroChanges.firstOrNull { it.heroId == heroId }

    fun patchChangeForItem(itemId: Int): PatchItemChange? =
        snapshot.patchNotes.originalServer.itemChanges.firstOrNull { it.itemId == itemId }

    /** Guide picks whose name is not in heroes.json / core items not in items.json (data health). */
    val unlinkedGuidePicks: List<String>
        get() = snapshot.guides.values
            .flatMap { guide ->
                guide.types.flatMap { type -> type.heroes.filter { it.heroId == null }.map { it.name } }
            }
            .distinct()
            .sorted()

    val unlinkedGuideItems: List<String>
        get() {
            val data = snapshot
            val known = data.items.map { it.name.trim().lowercase(Locale.ROOT) }.toSet()
            return data.guides.values
                .flatMap { guide -> guide.types.flatMap { it.coreItems } }
                .filter { it.trim().lowercase(Locale.ROOT) !in known }
                .distinct()
                .sorted()
        }

    val liveHeroes: List<Hero> get() = snapshot.heroes.filter { it.isLive }
    val advancedHeroes: List<Hero> get() = snapshot.heroes.filter { !it.isLive }
    val roamHeroes: List<Hero> get() = snapshot.heroes.filter { it.isLive && it.hasLane("Roam") }

    // Load from Activity/Service lifecycle wiring before the first composition. Do not call from
    // a @Composable: the compatibility values are plain objects and do not trigger recomposition.
    fun load(context: Context) = repository.load(context)
}

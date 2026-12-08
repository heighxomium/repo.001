package com.mlbb.plus.ui.model

import android.content.Context

/**
 * Process-wide compatibility facade for the application dataset.
 *
 * The load operation builds every record and derived index locally, then atomically publishes
 * one [GameDataSnapshot]. Existing callers can keep using the read-only properties while new
 * code that needs cross-dataset consistency can capture [snapshot] once.
 */
object GameData {
    @Volatile
    private var current = GameDataSnapshot()

    /** A consistent read view. Capture once when several related collections are needed. */
    internal val snapshot: GameDataSnapshot get() = current

    val heroes: List<Hero> get() = current.heroes
    val items: List<Item> get() = current.items
    val patchNotes: PatchNotesFile get() = current.patchNotes
    val guides: Map<String, GuideFile> get() = current.guides

    /** Academy reference + equipment tables and the build-usage index. */
    val academy: AcademyData get() = current.academy
    val heroesLatest: Boolean get() = current.heroesLatest
    val itemsLatest: Boolean get() = current.itemsLatest
    val isLoaded: Boolean get() = current.isLoaded

    val heroesById: Map<Int, Hero> get() = current.heroesById
    val itemsById: Map<Int, Item> get() = current.itemsById

    /** Every guide type that lists this hero as a pick (heroes.json id). */
    fun guideRefsForHero(heroId: Int): List<HeroGuideRef> = current.heroGuideIndex[heroId].orEmpty()

    /** Every guide type that lists this item (by name, case-insensitive) as a core item. */
    fun guideRefsForItem(itemName: String): List<ItemGuideRef> =
        current.itemGuideIndex[itemName.trim().lowercase()].orEmpty()

    /** Heroes that have this item id in their core build. */
    fun heroesUsingItem(itemId: Int): List<Hero> = current.heroesByCoreItem[itemId].orEmpty()

    /** This patch's change entry for a hero / item (patch_notes.json), or null. */
    fun patchChangeForHero(heroId: Int): PatchHeroChange? =
        current.patchNotes.originalServer.heroChanges.firstOrNull { it.heroId == heroId }

    fun patchChangeForItem(itemId: Int): PatchItemChange? =
        current.patchNotes.originalServer.itemChanges.firstOrNull { it.itemId == itemId }

    /** Guide picks whose name is not in heroes.json / core items not in items.json (data health). */
    val unlinkedGuidePicks: List<String>
        get() = current.guides.values
            .flatMap { guide ->
                guide.types.flatMap { type -> type.heroes.filter { it.heroId == null }.map { it.name } }
            }
            .distinct()
            .sorted()

    val unlinkedGuideItems: List<String>
        get() {
            val data = current
            val known = data.items.map { it.name.trim().lowercase() }.toSet()
            return data.guides.values
                .flatMap { guide -> guide.types.flatMap { it.coreItems } }
                .filter { it.trim().lowercase() !in known }
                .distinct()
                .sorted()
        }

    val liveHeroes: List<Hero> get() = current.heroes.filter { it.isLive }
    val advancedHeroes: List<Hero> get() = current.heroes.filter { !it.isLive }
    val roamHeroes: List<Hero> get() = current.heroes.filter { it.isLive && it.hasLane("Roam") }

    // Synchronized and idempotent, and uses the application context only. Call it from an
    // Activity or Service onCreate() before the first composition. Do not call it from a
    // @Composable, because these are plain values and reads do not trigger recomposition.
    @Synchronized
    fun load(context: Context) {
        if (current.isLoaded) return

        val appContext = context.applicationContext
        val parsedHeroes = JsonLoader.loadHeroes(appContext)
        val loadedItems = JsonLoader.loadItems(appContext)
        val itemsById = loadedItems.associateBy { item -> item.id }
        val loadedHeroes = parsedHeroes.map { hero ->
            hero.copy(
                coreItems = hero.coreItems.map { buildItem ->
                    buildItem.copy(name = itemsById[buildItem.itemId]?.name ?: buildItem.name)
                }
            )
        }
        val loadedPatchNotes = JsonLoader.loadPatchNotes(appContext)
        val loadedGuides = GuideLoader.loadAll(appContext, loadedHeroes)
        val heroGuideIndex = buildHeroGuideIndex(loadedGuides)
        val itemGuideIndex = buildItemGuideIndex(loadedGuides)
        val heroesByCoreItem = buildHeroesByCoreItem(loadedHeroes)

        // Build the Academy tables and their measured-build index from the same local records.
        val academyTables = AcademyData(
            JsonLoader.loadAcademyReference(appContext),
            JsonLoader.loadAcademyEquipment(appContext),
            loadedItems
        )
        val loadedAcademy = academyTables.withBuildUsage(indexBuildUsage(loadedHeroes, academyTables))

        // Publish only after all records and indexes are ready. Readers that retain a snapshot
        // cannot accidentally combine new catalogue rows with old indexes (or vice versa).
        current = GameDataSnapshot(
            heroes = loadedHeroes,
            items = loadedItems,
            patchNotes = loadedPatchNotes,
            guides = loadedGuides,
            academy = loadedAcademy,
            heroesLatest = JsonLoader.heroesCatalogLatest,
            itemsLatest = JsonLoader.itemsCatalogLatest,
            isLoaded = loadedHeroes.isNotEmpty() || loadedItems.isNotEmpty(),
            heroesById = loadedHeroes.associateBy { hero -> hero.id },
            itemsById = itemsById,
            heroGuideIndex = heroGuideIndex,
            itemGuideIndex = itemGuideIndex,
            heroesByCoreItem = heroesByCoreItem
        )
    }

    private fun buildHeroGuideIndex(guides: Map<String, GuideFile>): Map<Int, List<HeroGuideRef>> {
        val index = HashMap<Int, MutableList<HeroGuideRef>>()
        for ((role, guide) in guides) {
            for (type in guide.types) {
                for (pick in type.heroes) {
                    val id = pick.heroId ?: continue
                    index.getOrPut(id) { mutableListOf() }
                        .add(HeroGuideRef(role, type.id, type.shortLabel, pick.note))
                }
            }
        }
        return index.mapValues { (_, refs) -> refs.toList() }
    }

    private fun buildItemGuideIndex(guides: Map<String, GuideFile>): Map<String, List<ItemGuideRef>> {
        val index = HashMap<String, MutableList<ItemGuideRef>>()
        for ((role, guide) in guides) {
            for (type in guide.types) {
                for (itemName in type.coreItems) {
                    index.getOrPut(itemName.trim().lowercase()) { mutableListOf() }
                        .add(ItemGuideRef(role, type.id, type.shortLabel))
                }
            }
        }
        return index.mapValues { (_, refs) -> refs.toList() }
    }

    private fun buildHeroesByCoreItem(heroes: List<Hero>): Map<Int, List<Hero>> {
        val index = HashMap<Int, MutableList<Hero>>()
        for (hero in heroes) {
            for (buildItem in hero.coreItems) {
                index.getOrPut(buildItem.itemId) { mutableListOf() }.add(hero)
            }
        }
        return index.mapValues { (_, items) -> items.toList() }
    }

    /** Key every measured build by the catalogue item it contains; an item may sit in several builds. */
    private fun indexBuildUsage(heroes: List<Hero>, tables: AcademyData): Map<Int, List<HeroBuildUse>> {
        val usage = HashMap<Int, MutableList<HeroBuildUse>>()
        for (hero in heroes) for (build in hero.academyBuilds) {
            build.itemIds.mapNotNull { tables.catalogItemFor(it)?.id }.distinct().forEach { catalogId ->
                usage.getOrPut(catalogId) { mutableListOf() }.add(HeroBuildUse(hero, build))
            }
        }
        return usage.mapValues { (_, uses) -> uses.sortedByDescending { it.build.pickRate } }
    }
}

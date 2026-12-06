package com.mlbb.plus.ui.model

import android.content.Context

/**
 * Process-wide store: the single source of truth every screen and the overlay read from.
 *
 * Split out of `Models.kt` on the 2026-12-06 quality sweep. It is the only consumer of
 * [JsonLoader].
 */

// ---------- GameData - single source of truth ----------

object GameData {
    @Volatile var heroes: List<Hero> = emptyList()
        private set
    @Volatile var items: List<Item> = emptyList()
        private set
    @Volatile var patchNotes: PatchNotesFile = PatchNotesFile()
        private set
    @Volatile var guides: Map<String, GuideFile> = emptyMap()
        private set
    /** Academy reference + equipment tables and the build-usage index; empty when the files are unusable. */
    @Volatile var academy: AcademyData = AcademyData()
        private set
    @Volatile var heroesLatest: Boolean = false
        private set
    @Volatile var itemsLatest: Boolean = false
        private set
    @Volatile var isLoaded: Boolean = false
        private set

    // Maps are built once in load(). Rebuilding them on every read caused per-recomposition work.
    @Volatile private var cachedHeroesById: Map<Int, Hero> = emptyMap()
    @Volatile private var cachedItemsById: Map<Int, Item> = emptyMap()
    val heroesById: Map<Int, Hero> get() = cachedHeroesById
    val itemsById: Map<Int, Item> get() = cachedItemsById

    // Indexes over the guide files, built once in load().
    @Volatile private var heroGuideIndex: Map<Int, List<HeroGuideRef>> = emptyMap()
    @Volatile private var itemGuideIndex: Map<String, List<ItemGuideRef>> = emptyMap()
    @Volatile private var heroesByCoreItem: Map<Int, List<Hero>> = emptyMap()

    /** Every guide type that lists this hero as a pick (heroes.json id). */
    fun guideRefsForHero(heroId: Int): List<HeroGuideRef> = heroGuideIndex[heroId].orEmpty()

    /** Every guide type that lists this item (by name, case-insensitive) as a core item. */
    fun guideRefsForItem(itemName: String): List<ItemGuideRef> = itemGuideIndex[itemName.trim().lowercase()].orEmpty()

    /** Heroes that have this item id in their core build. */
    fun heroesUsingItem(itemId: Int): List<Hero> = heroesByCoreItem[itemId].orEmpty()

    /** This patch's change entry for a hero / item (patch_notes.json), or null. */
    fun patchChangeForHero(heroId: Int): PatchHeroChange? =
        patchNotes.originalServer.heroChanges.firstOrNull { it.heroId == heroId }
    fun patchChangeForItem(itemId: Int): PatchItemChange? =
        patchNotes.originalServer.itemChanges.firstOrNull { it.itemId == itemId }

    /** Guide picks whose name is not in heroes.json / core items not in items.json (data health). */
    val unlinkedGuidePicks: List<String> get() = guides.values
        .flatMap { g -> g.types.flatMap { t -> t.heroes.filter { it.heroId == null }.map { it.name } } }.distinct().sorted()
    val unlinkedGuideItems: List<String> get() {
        val known = items.map { it.name.trim().lowercase() }.toSet()
        return guides.values.flatMap { g -> g.types.flatMap { it.coreItems } }
            .filter { it.trim().lowercase() !in known }.distinct().sorted()
    }

    val liveHeroes: List<Hero> get() = heroes.filter { it.isLive }
    val advancedHeroes: List<Hero> get() = heroes.filter { !it.isLive }

    val roamHeroes: List<Hero> get() = liveHeroes.filter { it.hasLane("Roam") }

    // Synchronized and idempotent, and uses the application context only. Call it from an
    // Activity or Service onCreate() before the first composition. Do not call it from a
    // @Composable, because the stores are plain properties and reads will not recompose.
    @Synchronized
    fun load(context: Context) {
        if (isLoaded) return
        val appContext = context.applicationContext
        val h = JsonLoader.loadHeroes(appContext)
        val it = JsonLoader.loadItems(appContext)
        val p = JsonLoader.loadPatchNotes(appContext)
        val itemsMap = it.associateBy { item -> item.id }
        heroes = h.map { hero ->
            hero.copy(coreItems = hero.coreItems.map { b -> b.copy(name = itemsMap[b.itemId]?.name ?: b.name) })
        }
        items = it
        patchNotes = p
        heroesLatest = JsonLoader.heroesCatalogLatest
        itemsLatest = JsonLoader.itemsCatalogLatest
        cachedHeroesById = heroes.associateBy { hero -> hero.id }
        cachedItemsById = items.associateBy { item -> item.id }
        guides = GuideLoader.loadAll(appContext, heroes)

        val heroRefs = HashMap<Int, MutableList<HeroGuideRef>>()
        val itemRefs = HashMap<String, MutableList<ItemGuideRef>>()
        for ((role, g) in guides) {
            for (t in g.types) {
                for (pick in t.heroes) {
                    val id = pick.heroId ?: continue
                    heroRefs.getOrPut(id) { mutableListOf() }.add(HeroGuideRef(role, t.id, t.shortLabel, pick.note))
                }
                for (itemName in t.coreItems) {
                    itemRefs.getOrPut(itemName.trim().lowercase()) { mutableListOf() }.add(ItemGuideRef(role, t.id, t.shortLabel))
                }
            }
        }
        heroGuideIndex = heroRefs
        itemGuideIndex = itemRefs
        val byItem = HashMap<Int, MutableList<Hero>>()
        for (hero in heroes) for (b in hero.coreItems) byItem.getOrPut(b.itemId) { mutableListOf() }.add(hero)
        heroesByCoreItem = byItem

        // Academy tables plus one index over every measured build, keyed by the catalogue item it
        // contains, so the item screens can answer "who builds this?" without rescanning heroes.
        val tables = AcademyData(JsonLoader.loadAcademyReference(appContext), JsonLoader.loadAcademyEquipment(appContext), items)
        academy = tables.withBuildUsage(indexBuildUsage(heroes, tables))
        isLoaded = heroes.isNotEmpty() || items.isNotEmpty()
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

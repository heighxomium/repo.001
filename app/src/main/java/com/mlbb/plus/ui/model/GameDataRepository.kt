package com.mlbb.plus.ui.model

import androidx.compose.runtime.Immutable
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Minimal data summary consumed by the app-level state owner. */
@Immutable
data class GameDataSummary(
    val isLoaded: Boolean,
    val heroCount: Int,
    val itemCount: Int,
    val patchVersion: String
)

/** App-state data contract so ViewModels do not depend on the global compatibility facade. */
interface GameDataAppStateProvider {
    fun currentSummary(): GameDataSummary

    /** Guide metadata needed to validate/persist a role type without reading the compatibility facade. */
    fun currentGuides(): Map<String, GuideFile>
}

/** Owns loading and the current immutable dataset view. Implementations publish complete snapshots. */
internal interface GameDataRepository : GameDataAppStateProvider {
    val snapshot: GameDataSnapshot

    fun load(context: Context)

    /**
     * [load], off the main thread.
     *
     * The first approved frame triggers the load, and the load reads and parses every dataset file
     * and rebuilds several indexes -- on the thread that renders, that is launch jank that grows
     * with the dataset (P2.04). Callers on the main dispatcher use this; [load] stays synchronous
     * so tests and the release-boundary code can drive it directly.
     */
    suspend fun loadOffMainThread(context: Context) = withContext(Dispatchers.IO) { load(context) }

    /**
     * Drop the published snapshot so the next [load] re-reads the installed generation.
     *
     * [load] early-returns once [snapshot] is loaded, which is what keeps a locked launch from
     * parsing anything; without this, applying a freshly installed generation in-process would
     * re-render the old data (P4.03).
     */
    fun invalidate()
}

/** Default repository backed by the bundled/installed-generation readers. */
internal object GameDataRepositories {
    val default: GameDataRepository = AssetGameDataRepository()
}

internal class AssetGameDataRepository : GameDataRepository {
    /**
     * The published snapshot, as observable state rather than a volatile field.
     *
     * The load finishes *after* the composition is already on screen -- [MainActivity] defers it
     * to the first approved access emission, so the first approved frame is composed while the
     * parse is still running. A plain field would leave that frame showing the empty snapshot it
     * was handed, with the real one sitting on disk and nobody to tell Compose; state tracked by
     * the Compose runtime invalidates exactly the compositions that read it, which is what makes
     * the published data -- and a newly applied generation -- appear without a restart.
     */
    private var current by mutableStateOf(GameDataSnapshot())

    override val snapshot: GameDataSnapshot get() = current

    override fun invalidate() {
        publish(GameDataSnapshot())
    }

    /**
     * The only place [current] changes.
     *
     * One write per load keeps the promise [GameDataSnapshot] makes: a reader sees records and
     * indexes from the same load, never a half-published mixture. It is `internal` so a test can
     * publish without parsing the whole bundled generation.
     */
    internal fun publish(snapshot: GameDataSnapshot) {
        current = snapshot
    }

    override fun currentSummary(): GameDataSummary = current.let { data ->
        GameDataSummary(
            isLoaded = data.isLoaded,
            heroCount = data.heroes.size,
            itemCount = data.items.size,
            patchVersion = data.patchNotes.shortVersion
        )
    }

    override fun currentGuides(): Map<String, GuideFile> = current.guides

    // Build every record and index before publication. Retaining a snapshot gives callers a
    // consistent view even if a future repository implementation supports refreshes.
    @Synchronized
    override fun load(context: Context) {
        if (current.isLoaded) return

        val appContext = context.applicationContext
        // One collector for the whole load: the snapshot publishes the report with the records it
        // describes, so a reader cannot see issues from a different generation.
        val diagnostics = DatasetDiagnosticsCollector()
        val parsedHeroes = JsonLoader.loadHeroes(appContext, diagnostics)
        val loadedItems = JsonLoader.loadItems(appContext, diagnostics)
        val itemsById = loadedItems.associateBy { item -> item.id }
        val loadedHeroes = parsedHeroes.map { hero ->
            hero.copy(
                coreItems = hero.coreItems.map { buildItem ->
                    buildItem.copy(name = itemsById[buildItem.itemId]?.name ?: buildItem.name)
                }
            )
        }
        val loadedPatchNotes = JsonLoader.loadPatchNotes(appContext, diagnostics)
        val loadedGuides = GuideLoader.loadAll(appContext, loadedHeroes, diagnostics)
        val heroGuideIndex = buildHeroGuideIndex(loadedGuides)
        val itemGuideIndex = buildItemGuideIndex(loadedGuides)
        val heroesByCoreItem = buildHeroesByCoreItem(loadedHeroes)

        val academyTables = AcademyData(
            JsonLoader.loadAcademyReference(appContext, diagnostics),
            JsonLoader.loadAcademyEquipment(appContext, diagnostics),
            loadedItems
        )
        val loadedAcademy = academyTables.withBuildUsage(indexBuildUsage(loadedHeroes, academyTables))

        publish(
            GameDataSnapshot(
                heroes = loadedHeroes,
                items = loadedItems,
                patchNotes = loadedPatchNotes,
                guides = loadedGuides,
                academy = loadedAcademy,
                heroesLatest = JsonLoader.heroesCatalogLatest,
                itemsLatest = JsonLoader.itemsCatalogLatest,
                isLoaded = loadedHeroes.isNotEmpty() || loadedItems.isNotEmpty(),
                diagnostics = diagnostics.toDiagnostics(),
                heroesById = loadedHeroes.associateBy { hero -> hero.id },
                itemsById = itemsById,
                heroGuideIndex = heroGuideIndex,
                itemGuideIndex = itemGuideIndex,
                heroesByCoreItem = heroesByCoreItem
            )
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
                    index.getOrPut(itemName.trim().lowercase(Locale.ROOT)) { mutableListOf() }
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

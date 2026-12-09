package com.mlbb.plus.ui.model

import android.content.Context
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import java.util.UUID

/**
 * One logical dataset group in the update manifest. [fileName] is the stable group key
 * (status rows, validation labels, error messages); [paths] lists every bundled asset file
 * the group owns. paths[0] is the primary file used for version/status display.
 */
data class DatasetFile(val fileName: String, val title: String = fileName, val paths: List<String>)

data class DatasetVersionStatus(
    val fileName: String,
    val title: String,
    val version: String,
    val updated: String,
    val isDownloadedOverride: Boolean
)

/**
 * Response of GitHub's `GET /repos/{owner}/{repo}/git/ref/heads/{branch}`.
 *
 * Only the pinned commit id is read. This endpoint answers with a few hundred bytes,
 * whereas `GET /repos/{owner}/{repo}/commits/{branch}` attaches a patch for every changed
 * file and grows with the dataset (775 KB when the manifest listed 71 files), which the updater's bounded
 * response reader rejects.
 */
@Serializable
internal data class GitRefResponse(
    @SerialName("object") val target: GitRefTarget
)

@Serializable
internal data class GitRefTarget(val sha: String)

object DatasetStore {
    private const val OWNER = "heighxomium"
    private const val REPOSITORY = "repo.cdn"
    private const val REF = "main"
    private const val ASSET_PREFIX = "repo.001/datasets"
    private const val DIRECTORY = "mlbb-datasets"
    private const val ACTIVE_GENERATION = "active-generation"
    private const val MAX_FILE_BYTES = 8 * 1024 * 1024
    private val COMMIT_SHA_PATTERN = Regex("[a-fA-F0-9]{40}")
    /** Unknown keys are ignored so a new field in GitHub's payload cannot break the update. */
    private val apiJson = Json { ignoreUnknownKeys = true }
    private val sourceCacheLock = Any()
    @Volatile private var sourceCacheGeneration: String? = null
    private val usableOverrides = mutableMapOf<String, Boolean>()

    private fun guidePaths(role: String, types: List<String>): List<String> =
        listOf("guides/$role/meta.json") +
            types.flatMap { type -> listOf("guides/$role/$type/profile.json", "guides/$role/$type/steps.json") }

    /**
     * Concern sidecars overlaid onto the catalogue records when reading (JsonLoader.mergedRecords)
     * and re-checked when installing (validateCrossReferences). The manifest, the install
     * validator, and the loader all reference these two lists: a new sidecar is added once.
     */
    internal val heroSidecarPaths = listOf(
        "heroes/ranking.json", "heroes/lore.json", "heroes/skills.json",
        "heroes/synergies.json", "heroes/stats.json", "heroes/build.json",
        "heroes/academy.json"
    )

    /** Academy reference tables (spells, talents, roles) and the equipment catalogue. */
    internal val academyPaths = listOf("academy/reference.json", "academy/equipment.json")

    internal val itemSidecarPaths = listOf(
        "items/price.json", "items/buildpath.json", "items/stats.json",
        "items/description.json", "items/matchup.json"
    )

    val files = listOf(
        DatasetFile(
            "heroes.json", "Heroes",
            listOf("catalog/heroes.json") + heroSidecarPaths
        ),
        DatasetFile(
            "items.json", "Items",
            listOf("catalog/items.json") + itemSidecarPaths
        ),
        DatasetFile("academy.json", "Academy", academyPaths),
        DatasetFile("patch_notes.json", "Patch notes", listOf("patches/latest.json")),
        DatasetFile(
            "roam_guide.json", "Roam guide",
            guidePaths("roam", listOf("crowd_control", "initiator", "charge", "control", "support", "heal"))
        ),
        DatasetFile(
            "jungle_guide.json", "Jungle guide",
            guidePaths("jungle", listOf("assassin", "fighter", "tank", "marksman", "mage_burst"))
        ),
        DatasetFile(
            "mid_guide.json", "Mid guide",
            guidePaths("mid", listOf("control", "burst", "poke", "assassin_mid", "sustain_push"))
        ),
        DatasetFile(
            "gold_guide.json", "Gold guide",
            guidePaths("gold", listOf("crit", "dps", "burst_gold", "utility_gold", "early_fighter_gold"))
        ),
        DatasetFile(
            "exp_guide.json", "EXP guide",
            guidePaths("exp", listOf("bruiser", "tank_exp", "duelist", "teamfight", "control_mage_exp"))
        )
    )

    /** Every physical asset path owned by the manifest, in group order. */
    val allPaths: List<String> = files.flatMap { it.paths }

    /** Membership test for the manifest; keeps per-file lookups off a freshly built set. */
    private val allPathsSet: Set<String> = allPaths.toSet()

    /** Read an installed dataset override, falling back to the immutable APK asset. [path] is an assets/-relative file path. */
    fun open(context: Context, path: String): InputStream {
        val override = usableOverrideFile(context, path)
        return if (override != null) override.inputStream() else context.assets.open(path)
    }

    fun versionStatuses(context: Context): List<DatasetVersionStatus> = files.map { group ->
        val primary = group.paths.first()
        val override = usableOverrideFile(context, primary)
        val root = open(context, primary).bufferedReader().use { reader -> JSONObject(reader.readText()) }
        val meta = root.optJSONObject("meta")
        val version = root.optString("version").takeIf { it.isNotBlank() }
            ?: meta?.optString("version")?.takeIf { it.isNotBlank() }
            ?: root.optString("patch").takeIf { it.isNotBlank() }
            ?: meta?.optString("patch").orEmpty().ifBlank { "Unknown version" }
        val updated = datasetUpdated(root)
        DatasetVersionStatus(
            fileName = group.fileName,
            title = group.title,
            version = version,
            updated = updated,
            isDownloadedOverride = override?.isFile == true
        )
    }

    /** Refuse a mixed-set update if any dated source file would roll back installed data. */
    fun requireNotOlderThanInstalled(context: Context, downloaded: Map<String, ByteArray>) {
        allPaths.forEach { path ->
            val currentDate = open(context, path).bufferedReader().use { reader ->
                datasetUpdated(JSONObject(reader.readText()))
            }
            val incomingBytes = requireNotNull(downloaded[path]) { "Missing downloaded dataset $path." }
            val incomingDate = datasetUpdated(JSONObject(incomingBytes.toString(Charsets.UTF_8)))
            val current = currentDate.toLocalDateOrNull()
            val incoming = incomingDate.toLocalDateOrNull()
            require(current == null || incoming == null || !incoming.isBefore(current)) {
                "$path is older than the installed version ($incomingDate vs $currentDate). No files were changed."
            }
        }
    }

    /**
     * Validate and install a full generation. The active pointer changes only after every file
     * downloaded and parsed successfully, so a partial network failure leaves the prior set intact.
     */
    fun installGeneration(context: Context, downloaded: Map<String, ByteArray>) {
        require(downloaded.keys == allPaths.toSet()) { "Dataset response was incomplete." }
        val root = File(context.filesDir, DIRECTORY).apply { mkdirs() }
        val previous = activeGeneration(root)
        val generation = "set-${UUID.randomUUID()}"
        val staging = File(root, "staging-${UUID.randomUUID()}")
        check(staging.mkdirs()) { "Could not create dataset staging directory." }
        val pointerTemp = File(root, "$ACTIVE_GENERATION.tmp")

        try {
            val parsedDatasets = LinkedHashMap<String, JSONObject>()
            allPaths.forEach { path ->
                val bytes = requireNotNull(downloaded[path])
                require(bytes.isNotEmpty() && bytes.size <= MAX_FILE_BYTES) { "Invalid size for $path." }
                val json = JSONObject(bytes.toString(Charsets.UTF_8))
                parsedDatasets[path] = json
                val destination = File(staging, path)
                destination.parentFile?.mkdirs()
                destination.writeBytes(bytes)
            }
            files.forEach { group ->
                val roots = group.paths.associateWith { path -> requireNotNull(parsedDatasets[path]) }
                validateDataset(group, roots)
            }
            validateCrossReferences(parsedDatasets)

            val stagedGeneration = File(root, generation)
            check(staging.renameTo(stagedGeneration)) { "Could not stage the downloaded datasets." }
            pointerTemp.writeText(generation)
            val activePointer = File(root, ACTIVE_GENERATION).toPath()
            try {
                Files.move(
                    pointerTemp.toPath(),
                    activePointer,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(pointerTemp.toPath(), activePointer, StandardCopyOption.REPLACE_EXISTING)
            }
            runCatching { cleanupGenerations(root, keep = setOfNotNull(generation, previous)) }
        } catch (error: Exception) {
            staging.deleteRecursively()
            File(root, generation).deleteRecursively()
            pointerTemp.delete()
            throw error
        }
    }

    private fun normalizeEntityName(value: String): String =
        value.trim().lowercase()
            .replace(Regex("([a-z])['’]s\\b")) { match -> match.groupValues[1] }
            .filter(Char::isLetterOrDigit)

    private fun datasetUpdated(root: JSONObject): String =
        root.optString("updated").ifBlank {
            root.optJSONObject("meta")?.optString("updated").orEmpty()
        }.ifBlank {
            root.optString("generatedAt").ifBlank {
                root.optString("patchDate").ifBlank { root.optString("date") }
            }
        }

    private fun String.toLocalDateOrNull(): LocalDate? =
        runCatching { LocalDate.parse(take(10)) }.getOrNull()

    /** Per-file structural validation: version metadata + update date on every file, plus group rules. */
    private fun validateDataset(group: DatasetFile, roots: Map<String, JSONObject>) {
        roots.forEach { (path, root) ->
            val version = root.optString("version").ifBlank {
                root.optJSONObject("meta")?.optString("version").orEmpty()
            }
            require(version.isNotBlank() || root.optString("patch").isNotBlank()) {
                "$path has no version metadata."
            }
            require(datasetUpdated(root).toLocalDateOrNull() != null) { "$path has no valid update date." }
        }
        when (group.fileName) {
            "heroes.json" -> {
                val catalog = requireObjects(requireNotNull(roots["catalog/heroes.json"]), "heroes", minimum = 100)
                val catalogIds = uniqueIds(catalog, "id", "catalog/heroes.json")
                group.paths.drop(1).forEach { path ->
                    val records = requireObjects(requireNotNull(roots[path]), "heroes", minimum = 1)
                    require(idSet(records, path) == catalogIds) {
                        "$path hero IDs do not match catalog/heroes.json."
                    }
                }
                val ranking = requireNotNull(roots["heroes/ranking.json"])
                val rone = ranking.optJSONObject("rankings") ?: error("heroes/ranking.json is missing 'rankings'.")
                // Legacy v1 has a nested heroes array; v2 stores ranks on snapshot rows.
                // If the key is present it must still be a well-formed legacy array.
                if (rone.has("heroes")) requireObjects(rone, "heroes", minimum = 100)
            }

            "items.json" -> {
                val catalog = requireObjects(requireNotNull(roots["catalog/items.json"]), "items", minimum = 50)
                val catalogIds = uniqueIds(catalog, "id", "catalog/items.json")
                group.paths.drop(1).forEach { path ->
                    val records = requireObjects(requireNotNull(roots[path]), "items", minimum = 1)
                    require(idSet(records, path) == catalogIds) {
                        "$path item IDs do not match catalog/items.json."
                    }
                }
            }

            "academy.json" -> {
                // Reference tables must be present and id-unique; a generation that lost one of
                // them would leave the Heroes/Items screens silently missing Academy data.
                val reference = requireNotNull(roots["academy/reference.json"])
                require(reference.optString("gameVersion").isNotBlank()) { "academy/reference.json has no gameVersion." }
                listOf("spells", "talents", "roles").forEach { key ->
                    val rows = requireObjects(reference, key, minimum = 1)
                    uniqueIds(rows, "id", "academy/reference.json $key")
                }
                val equipment = requireObjects(requireNotNull(roots["academy/equipment.json"]), "equipment", minimum = 1)
                uniqueIds(equipment, "id", "academy/equipment.json")
            }

            "patch_notes.json" -> {
                require(requireNotNull(roots["patches/latest.json"]).has("version")) {
                    "patches/latest.json has no version."
                }
            }

            else -> {
                // Guide group: <role>_guide.json -> guides/<role>/{meta.json, <type>/{profile,steps}.json}
                val role = group.fileName.removeSuffix("_guide.json")
                val metaRoot = requireNotNull(roots["guides/$role/meta.json"])
                require(metaRoot.optJSONObject("meta") != null) { "guides/$role/meta.json has no guide metadata." }
                val types = metaRoot.optJSONArray("types")
                    ?: error("guides/$role/meta.json is missing the 'types' index.")
                require(types.length() >= 3) { "guides/$role declares only ${types.length()} guide types." }
                require(group.paths.size == 1 + 2 * types.length()) {
                    "guides/$role type index and bundled type files disagree."
                }
                for (index in 0 until types.length()) {
                    val typeId = types.optString(index)
                    require(typeId.isNotBlank()) { "guides/$role types[$index] has no id." }
                    val profile = requireNotNull(roots["guides/$role/$typeId/profile.json"])
                    require(profile.optString("id") == typeId) {
                        "guides/$role/$typeId/profile.json has id '${profile.optString("id")}'."
                    }
                    requireObjects(profile, "heroes", minimum = 1)
                    val stepsRoot = requireNotNull(roots["guides/$role/$typeId/steps.json"])
                    requireObjects(stepsRoot, "steps", minimum = 3)
                }
            }
        }
    }

    private fun validateCrossReferences(datasets: Map<String, JSONObject>) {
        val heroesRoot = requireNotNull(datasets["catalog/heroes.json"])
        val itemsRoot = requireNotNull(datasets["catalog/items.json"])
        val patchesRoot = requireNotNull(datasets["patches/latest.json"])
        val catalogHeroes = requireObjects(heroesRoot, "heroes", minimum = 100)
        val catalogItems = requireObjects(itemsRoot, "items", minimum = 50)
        val heroIds = uniqueIds(catalogHeroes, "id", "catalog/heroes.json")
        val itemIds = uniqueIds(catalogItems, "id", "catalog/items.json")
        val heroNames = catalogHeroes.map { normalizeEntityName(it.optString("name")) }.toSet()
        val itemNames = catalogItems.map { normalizeEntityName(it.optString("name")) }.toSet()

        // Overlay sidecar fields onto the catalog records so cross-field checks see the merged view.
        val heroesById = LinkedHashMap<Int, JSONObject>().apply { catalogHeroes.forEach { put(it.optInt("id"), it) } }
        val itemsById = LinkedHashMap<Int, JSONObject>().apply { catalogItems.forEach { put(it.optInt("id"), it) } }
        heroSidecarPaths.forEach { path ->
            overlaySidecar(requireNotNull(datasets[path]), "heroes", heroIds, heroesById, path)
        }
        itemSidecarPaths.forEach { path ->
            overlaySidecar(requireNotNull(datasets[path]), "items", itemIds, itemsById, path)
        }

        heroesById.values.forEach { hero ->
            listOf("coreItems", "coreBuild").forEach { key ->
                requireIdReferences(hero, key, itemIds, "Hero ${hero.optString("name")} -> item")
            }
            // Canonical spellings plus the legacy ones: a downloaded generation may predate
            // the collapse to one spelling per relation, and an absent key is skipped, so
            // validating both costs nothing and still catches a bad id in either.
            listOf("counters", "counteredBy", "synergies", "bestPartners", "goodAgainst", "badAgainst", "goodWith")
                .forEach { key -> requireIdReferences(hero, key, heroIds, "Hero ${hero.optString("name")} -> hero") }
        }
        itemsById.values.forEach { item ->
            listOf("buildPathIds", "buildsInto").forEach { key ->
                requireIdReferences(item, key, itemIds, "Item ${item.optString("name")} -> item")
            }
            item.optJSONArray("buildComponents")?.let { components ->
                for (index in 0 until components.length()) {
                    val component = components.optJSONObject(index)
                        ?: error("Item ${item.optString("name")} has a malformed buildComponents entry.")
                    val componentId = component.optInt("id", -1)
                    require(componentId in itemIds) {
                        "Item ${item.optString("name")} -> unknown component item $componentId"
                    }
                    require(component.optInt("quantity", 0) >= 1) {
                        "Item ${item.optString("name")} has a non-positive component quantity."
                    }
                    val verified = component.optBoolean("quantityVerified", false)
                    require(component.optInt("quantity", 1) == 1 || verified) {
                        "Item ${item.optString("name")} claims an unverified component quantity > 1."
                    }
                }
            }
        }

        // Rone ranking snapshot nested under heroes/ranking.json.rankings.
        val rankingRoot = requireNotNull(datasets["heroes/ranking.json"])
        val rone = rankingRoot.optJSONObject("rankings") ?: error("heroes/ranking.json is missing 'rankings'.")
        // Pre-merge generations (schema v1) carry their own `rankings.heroes[]` rows keyed by
        // heroId; schema v2 folds them into the snapshot rows, which then carry the merged rank
        // fields. Validate whichever shape is installed.
        val snapshotRows = requireObjects(rankingRoot, "heroes", minimum = 100)
        if (rone.has("heroes")) {
            val roneHeroes = requireObjects(rone, "heroes", minimum = 100)
            val rankingIds = uniqueIds(roneHeroes, "heroId", "heroes/ranking.json rankings")
            require(heroIds.containsAll(rankingIds)) { "heroes/ranking.json rankings reference an unknown hero id." }
        } else {
            val ranked = snapshotRows.count { it.optInt("compositeRank", 0) > 0 }
            require(ranked >= 100) {
                "heroes/ranking.json: the rankings block has no rows and only $ranked snapshot rows carry merged rank fields."
            }
        }
        val snapshotIds = idSet(snapshotRows, "heroes/ranking.json snapshot")
        require(heroIds.containsAll(snapshotIds)) { "heroes/ranking.json tier snapshot references an unknown hero id." }

        val heroesPatch = heroesRoot.optString("version").substringBefore('-')
        val itemsPatch = itemsRoot.optString("version").substringBefore('-')
        val notesPatch = patchesRoot.optString("version").substringBefore('-')
        require(heroesPatch.isNotBlank() && itemsPatch.isNotBlank() && notesPatch.isNotBlank()) {
            "catalog/heroes.json, catalog/items.json, or patches/latest.json has no comparable patch version."
        }
        require(heroesPatch == itemsPatch && itemsPatch == notesPatch) {
            "catalog/heroes.json, catalog/items.json, and patches/latest.json target different patches."
        }

        val patchHeroes = patchesRoot.optJSONArray("heroChanges") ?: JSONArray()
        requireIdReferences(patchHeroes, "heroId", heroIds, "patches/latest.json -> hero")
        val patchItems = patchesRoot.optJSONArray("itemChanges") ?: JSONArray()
        requireIdReferences(patchItems, "itemId", itemIds, "patches/latest.json -> item")
        val manifestChanges = heroesRoot.optJSONArray("patchChanges") ?: JSONArray()
        requireIdReferences(manifestChanges, "id", heroIds, "catalog/heroes.json patchChanges -> hero")

        listOf("roam_guide.json", "jungle_guide.json", "mid_guide.json", "gold_guide.json", "exp_guide.json")
            .forEach { fileName ->
                val role = fileName.removeSuffix("_guide.json")
                val metaRoot = requireNotNull(datasets["guides/$role/meta.json"])
                val types = metaRoot.optJSONArray("types")
                    ?: error("guides/$role/meta.json is missing the 'types' index.")
                for (index in 0 until types.length()) {
                    val typeId = types.optString(index)
                    val profile = requireNotNull(datasets["guides/$role/$typeId/profile.json"])
                    require(profile.optString("id").isNotBlank()) { "$fileName contains a type with no id." }
                    val stepsRoot = requireNotNull(datasets["guides/$role/$typeId/steps.json"])
                    require(stepsRoot.optJSONArray("steps")?.length()?.let { it >= 3 } == true) {
                        "$fileName type $typeId has too few guide steps."
                    }
                    val picks = profile.optJSONArray("heroes") ?: JSONArray()
                    require(picks.length() > 0) { "$fileName type $typeId has no hero picks." }
                    for (pickIndex in 0 until picks.length()) {
                        val name = normalizeEntityName(picks.optJSONObject(pickIndex)?.optString("name").orEmpty())
                        require(name.isNotBlank() && name in heroNames) {
                            "$fileName references an unknown hero '$name'."
                        }
                    }
                    val coreItems = profile.optJSONArray("core_items") ?: JSONArray()
                    for (itemIndex in 0 until coreItems.length()) {
                        val name = normalizeEntityName(coreItems.optString(itemIndex))
                        require(name.isNotBlank() && name in itemNames) {
                            "$fileName references an unknown item '$name'."
                        }
                    }
                }
            }
    }

    /** Merge a sidecar's record array into the id-keyed catalog view; IDs must already be known. */
    private fun overlaySidecar(
        root: JSONObject,
        container: String,
        validIds: Set<Int>,
        target: MutableMap<Int, JSONObject>,
        path: String
    ) {
        val records = requireObjects(root, container, minimum = 1)
        records.forEach { record ->
            val id = record.optInt("id", -1)
            require(id in validIds) { "$path references unknown $container id $id." }
            val merged = requireNotNull(target[id])
            val keys = record.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key != "id") merged.put(key, record.get(key))
            }
        }
    }

    private fun requireObjects(root: JSONObject, key: String, minimum: Int): List<JSONObject> {
        val array = root.optJSONArray(key) ?: error("Dataset is missing '$key'.")
        require(array.length() >= minimum) { "Dataset '$key' is unexpectedly small (${array.length()} entries)." }
        return (0 until array.length()).map { index ->
            array.optJSONObject(index) ?: error("Dataset '$key' contains a malformed entry at $index.")
        }
    }

    private fun uniqueIds(entries: List<JSONObject>, key: String, fileName: String): Set<Int> {
        val ids = entries.map { entry ->
            entry.optInt(key, -1).also { id ->
                val hasRequiredName = key == "heroId" || entry.optString("name").isNotBlank()
                require(id > 0 && hasRequiredName) { "$fileName has a missing or invalid $key." }
            }
        }
        require(ids.distinct().size == ids.size) { "$fileName contains duplicate $key values." }
        return ids.toSet()
    }

    private fun idSet(entries: List<JSONObject>, label: String): Set<Int> {
        val ids = entries.map { entry -> entry.optInt("id", -1) }
        require(ids.all { it > 0 }) { "$label has a missing or invalid id." }
        require(ids.distinct().size == ids.size) { "$label contains duplicate id values." }
        return ids.toSet()
    }

    private fun requireIdReferences(owner: JSONObject, key: String, validIds: Set<Int>, label: String) {
        if (!owner.has(key)) return
        val values = owner.optJSONArray(key) ?: error("$label has malformed '$key'.")
        for (index in 0 until values.length()) {
            val id = values.optInt(index, -1)
            require(id in validIds) { "$label has unresolved id $id in '$key'." }
        }
    }

    private fun requireIdReferences(values: JSONArray, key: String, validIds: Set<Int>, label: String) {
        for (index in 0 until values.length()) {
            val id = values.optJSONObject(index)?.optInt(key, -1) ?: -1
            require(id in validIds) { "$label has unresolved id $id." }
        }
    }

    /** A retained download must not shadow newer data shipped in a subsequent APK. */
    /**
     * Installed overrides are usable only as a whole group: a generation installs its files
     * atomically, so it must fall back atomically. If any file in the group is missing,
     * undated, or older than its bundled twin, every path in the group reads the bundled copy —
     * a stale sidecar must never mix with a newer catalogue (a mixed read can blank the
     * hero/item list). Per-path flags are cached under [sourceCacheLock] and cleared whenever
     * the active generation changes.
     */
    private fun usableOverrideFile(context: Context, path: String): File? {
        if (path !in allPathsSet) return null
        val root = File(context.filesDir, DIRECTORY)
        val generation = activeGeneration(root) ?: return null
        val groupPaths = files.firstOrNull { path in it.paths }?.paths ?: return null
        val generationDir = File(root, generation)
        val usable = synchronized(sourceCacheLock) {
            if (sourceCacheGeneration != generation) {
                sourceCacheGeneration = generation
                usableOverrides.clear()
            }
            groupPaths.all { candidate ->
                usableOverrides.getOrPut(candidate) {
                    pathUsableAgainstBundled(context, generationDir, candidate)
                }
            }
        }
        if (!usable) return null
        return File(generationDir, path).takeIf { it.isFile }
    }

    private fun pathUsableAgainstBundled(context: Context, generationDir: File, path: String): Boolean {
        val overrideFile = File(generationDir, path)
        if (!overrideFile.isFile) return false
        val bundledDate = runCatching {
            context.assets.open(path).bufferedReader().use { datasetUpdated(JSONObject(it.readText())) }
        }.getOrDefault("").toLocalDateOrNull()
        val overrideDate = runCatching {
            overrideFile.bufferedReader().use { datasetUpdated(JSONObject(it.readText())) }
        }.getOrDefault("").toLocalDateOrNull()
        return bundledDate != null && overrideDate != null && !overrideDate.isBefore(bundledDate)
    }

    private fun activeGeneration(root: File): String? {
        val pointer = File(root, ACTIVE_GENERATION)
        if (!pointer.isFile) return null
        val name = runCatching { pointer.readText().trim() }.getOrNull() ?: return null
        return name.takeIf { name.matches(Regex("set-[a-f0-9-]{36}")) && File(root, name).isDirectory }
    }

    private fun cleanupGenerations(root: File, keep: Set<String>) {
        root.listFiles()?.filter { it.isDirectory && it.name.startsWith("set-") && it.name !in keep }
            ?.forEach { it.deleteRecursively() }
        root.listFiles()?.filter { it.name.startsWith("staging-") }?.forEach { it.deleteRecursively() }
    }

    /**
     * The branch ref, not the commit: this response is ~400 bytes and does not include the
     * per-file patches that make the commits endpoint grow past the updater's size guard.
     */
    internal fun commitRefUrl(): String =
        "https://api.github.com/repos/$OWNER/$REPOSITORY/git/ref/heads/$REF"

    internal fun parseCommitSha(responseBody: String): String {
        val sha = runCatching {
            apiJson.decodeFromString(GitRefResponse.serializer(), responseBody).target.sha
        }.getOrNull().orEmpty()
        require(sha.matches(COMMIT_SHA_PATTERN)) { "GitHub did not return a valid commit SHA." }
        return sha
    }

    internal fun rawUrlPrefix(): String =
        "https://cdn.jsdelivr.net/gh/$OWNER/$REPOSITORY@"

    /** Primary mirror: jsDelivr serves the public `repo.cdn` files from a pinned commit. */
    internal fun rawUrl(commitSha: String, path: String): String {
        requirePinnedPath(commitSha, path)
        return "${rawUrlPrefix()}$commitSha/$ASSET_PREFIX/$path"
    }

    internal fun githubRawUrlPrefix(): String =
        "https://raw.githubusercontent.com/$OWNER/$REPOSITORY/"

    /** Fallback mirror: GitHub serves the same pinned commit when jsDelivr is unreachable. */
    internal fun githubRawUrl(commitSha: String, path: String): String {
        requirePinnedPath(commitSha, path)
        return "${githubRawUrlPrefix()}$commitSha/$ASSET_PREFIX/$path"
    }

    private fun requirePinnedPath(commitSha: String, path: String) {
        require(commitSha.matches(COMMIT_SHA_PATTERN)) { "Invalid dataset commit SHA." }
        require(path in allPathsSet) { "Unknown dataset file." }
    }

    internal fun maxFileBytes(): Int = MAX_FILE_BYTES
}

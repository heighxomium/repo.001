package com.mlbb.plus.ui.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import java.util.UUID

/** Bundled dataset that can be updated as one complete set from the canonical public branch. */
data class DatasetFile(val fileName: String, val title: String = fileName)

data class DatasetVersionStatus(
    val fileName: String,
    val title: String,
    val version: String,
    val updated: String,
    val isDownloadedOverride: Boolean
)

object DatasetStore {
    private const val OWNER = "heighxomium"
    private const val REPOSITORY = "repo.001"
    private const val REF = "main"
    private const val DIRECTORY = "mlbb-datasets"
    private const val ACTIVE_GENERATION = "active-generation"
    private const val MAX_FILE_BYTES = 8 * 1024 * 1024
    private val sourceCacheLock = Any()
    @Volatile private var sourceCacheGeneration: String? = null
    private val usableOverrides = mutableMapOf<String, Boolean>()

    val files = listOf(
        DatasetFile("heroes.json", "Heroes"),
        DatasetFile("items.json", "Items"),
        DatasetFile("patch_notes.json", "Patch notes"),
        DatasetFile("hero_rankings.json", "Hero rankings"),
        DatasetFile("roam_guide.json", "Roam guide"),
        DatasetFile("jungle_guide.json", "Jungle guide"),
        DatasetFile("mid_guide.json", "Mid guide"),
        DatasetFile("gold_guide.json", "Gold guide"),
        DatasetFile("exp_guide.json", "EXP guide")
    )

    /** Read an installed dataset override, falling back to the immutable APK asset. */
    fun open(context: Context, fileName: String): InputStream {
        val override = usableOverrideFile(context, fileName)
        return if (override != null) override.inputStream() else context.assets.open(fileName)
    }

    fun versionStatuses(context: Context): List<DatasetVersionStatus> = files.map { file ->
        val override = usableOverrideFile(context, file.fileName)
        val root = open(context, file.fileName).bufferedReader().use { reader -> JSONObject(reader.readText()) }
        val meta = root.optJSONObject("meta")
        val version = root.optString("version").takeIf { it.isNotBlank() }
            ?: meta?.optString("version")?.takeIf { it.isNotBlank() }
            ?: root.optString("patch").takeIf { it.isNotBlank() }
            ?: meta?.optString("patch").orEmpty().ifBlank { "Unknown version" }
        val updated = datasetUpdated(root)
        DatasetVersionStatus(
            fileName = file.fileName,
            title = file.title,
            version = version,
            updated = updated,
            isDownloadedOverride = override?.isFile == true
        )
    }

    /** Refuse a mixed-set update if any dated source file would roll back installed data. */
    fun requireNotOlderThanInstalled(context: Context, downloaded: Map<String, ByteArray>) {
        files.forEach { descriptor ->
            val currentDate = open(context, descriptor.fileName).bufferedReader().use { reader ->
                datasetUpdated(JSONObject(reader.readText()))
            }
            val incomingBytes = requireNotNull(downloaded[descriptor.fileName])
            val incomingDate = datasetUpdated(JSONObject(incomingBytes.toString(Charsets.UTF_8)))
            val current = currentDate.toLocalDateOrNull()
            val incoming = incomingDate.toLocalDateOrNull()
            require(current == null || incoming == null || !incoming.isBefore(current)) {
                "${descriptor.fileName} is older than the installed version ($incomingDate vs $currentDate). No files were changed."
            }
        }
    }

    /**
     * Validate and install a full generation. The active pointer changes only after every file
     * downloaded and parsed successfully, so a partial network failure leaves the prior set intact.
     */
    fun installGeneration(context: Context, downloaded: Map<String, ByteArray>) {
        require(downloaded.keys == files.map { it.fileName }.toSet()) { "Dataset response was incomplete." }
        val root = File(context.filesDir, DIRECTORY).apply { mkdirs() }
        val previous = activeGeneration(root)
        val generation = "set-${UUID.randomUUID()}"
        val staging = File(root, "staging-${UUID.randomUUID()}")
        check(staging.mkdirs()) { "Could not create dataset staging directory." }

        try {
            val parsedDatasets = LinkedHashMap<String, JSONObject>()
            files.forEach { descriptor ->
                val bytes = requireNotNull(downloaded[descriptor.fileName])
                require(bytes.isNotEmpty() && bytes.size <= MAX_FILE_BYTES) { "Invalid size for ${descriptor.fileName}." }
                val json = JSONObject(bytes.toString(Charsets.UTF_8))
                validateDataset(descriptor.fileName, json)
                parsedDatasets[descriptor.fileName] = json
                File(staging, descriptor.fileName).writeBytes(bytes)
            }
            validateCrossReferences(parsedDatasets)

            val stagedGeneration = File(root, generation)
            check(staging.renameTo(stagedGeneration)) { "Could not stage the downloaded datasets." }
            val pointerTemp = File(root, "$ACTIVE_GENERATION.tmp")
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
            throw error
        }
    }

    private fun normalizeEntityName(value: String): String =
        value.trim().lowercase().replace(Regex("([a-z])['’]s\\b"), "\\$1").filter(Char::isLetterOrDigit)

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

    private fun validateDataset(fileName: String, root: JSONObject) {
        val version = root.optString("version").ifBlank {
            root.optJSONObject("meta")?.optString("version").orEmpty()
        }
        require(version.isNotBlank() || root.optString("patch").isNotBlank()) {
            "$fileName has no version metadata."
        }
        require(datasetUpdated(root).toLocalDateOrNull() != null) { "$fileName has no valid update date." }
        when (fileName) {
            "heroes.json" -> requireObjects(root, "heroes", minimum = 100)
            "hero_rankings.json" -> requireObjects(root, "heroes", minimum = 100)
            "items.json" -> requireObjects(root, "items", minimum = 50)
            "patch_notes.json" -> require(root.has("version")) { "patch_notes.json has no version." }
            else -> {
                require(root.optJSONObject("meta") != null) { "$fileName has no guide metadata." }
                requireObjects(root, "roles", minimum = 3)
            }
        }
    }

    private fun validateCrossReferences(datasets: Map<String, JSONObject>) {
        val heroesRoot = requireNotNull(datasets["heroes.json"])
        val itemsRoot = requireNotNull(datasets["items.json"])
        val patchesRoot = requireNotNull(datasets["patch_notes.json"])
        val heroes = requireObjects(heroesRoot, "heroes", minimum = 100)
        val items = requireObjects(itemsRoot, "items", minimum = 50)
        val heroIds = uniqueIds(heroes, "id", "heroes.json")
        val itemIds = uniqueIds(items, "id", "items.json")
        val heroNames = heroes.map { normalizeEntityName(it.optString("name")) }.toSet()
        val itemNames = items.map { normalizeEntityName(it.optString("name")) }.toSet()

        heroes.forEach { hero ->
            listOf("coreItems", "coreBuild").forEach { key ->
                requireIdReferences(hero, key, itemIds, "Hero ${hero.optString("name")} -> item")
            }
            listOf("counters", "counteredBy", "synergies", "bestPartners", "goodAgainst", "badAgainst", "goodWith")
                .forEach { key -> requireIdReferences(hero, key, heroIds, "Hero ${hero.optString("name")} -> hero") }
        }
        items.forEach { item ->
            listOf("buildPathIds", "buildsInto").forEach { key ->
                requireIdReferences(item, key, itemIds, "Item ${item.optString("name")} -> item")
            }
        }

        val rankings = requireObjects(requireNotNull(datasets["hero_rankings.json"]), "heroes", minimum = 100)
        val rankingIds = uniqueIds(rankings, "heroId", "hero_rankings.json")
        require(heroIds.containsAll(rankingIds)) { "hero_rankings.json references an unknown hero id." }

        listOf("heroes", "items", "patch_notes").forEach { name ->
            val root = requireNotNull(datasets["$name.json"])
            val patch = root.optString("version").substringBefore('-')
            require(patch.isNotBlank()) { "$name.json has no comparable patch version." }
        }
        val heroesPatch = heroesRoot.optString("version").substringBefore('-')
        val itemsPatch = itemsRoot.optString("version").substringBefore('-')
        val notesPatch = patchesRoot.optString("version").substringBefore('-')
        require(heroesPatch == itemsPatch && itemsPatch == notesPatch) {
            "heroes.json, items.json, and patch_notes.json target different patches."
        }

        val patchHeroes = patchesRoot.optJSONArray("heroChanges") ?: JSONArray()
        requireIdReferences(patchHeroes, "heroId", heroIds, "patch_notes.json -> hero")
        val patchItems = patchesRoot.optJSONArray("itemChanges") ?: JSONArray()
        requireIdReferences(patchItems, "itemId", itemIds, "patch_notes.json -> item")
        val manifestChanges = heroesRoot.optJSONArray("patchChanges") ?: JSONArray()
        requireIdReferences(manifestChanges, "id", heroIds, "heroes.json patchChanges -> hero")

        listOf("roam_guide.json", "jungle_guide.json", "mid_guide.json", "gold_guide.json", "exp_guide.json")
            .forEach { fileName ->
                val guide = requireNotNull(datasets[fileName])
                val roles = requireObjects(guide, "roles", minimum = 3)
                roles.forEach { role ->
                    require(role.optString("id").isNotBlank()) { "$fileName contains a role with no id." }
                    require(role.optJSONArray("steps")?.length()?.let { it >= 3 } == true) {
                        "$fileName role ${role.optString("id")} has too few guide steps."
                    }
                    val picks = role.optJSONArray("heroes") ?: JSONArray()
                    require(picks.length() > 0) { "$fileName role ${role.optString("id")} has no hero picks." }
                    for (index in 0 until picks.length()) {
                        val name = normalizeEntityName(picks.optJSONObject(index)?.optString("name").orEmpty())
                        require(name.isNotBlank() && name in heroNames) {
                            "$fileName references an unknown hero '$name'."
                        }
                    }
                    val coreItems = role.optJSONArray("core_items") ?: JSONArray()
                    for (index in 0 until coreItems.length()) {
                        val name = normalizeEntityName(coreItems.optString(index))
                        require(name.isNotBlank() && name in itemNames) {
                            "$fileName references an unknown item '$name'."
                        }
                    }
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
    private fun usableOverrideFile(context: Context, fileName: String): File? {
        if (files.none { it.fileName == fileName }) return null
        val root = File(context.filesDir, DIRECTORY)
        val generation = activeGeneration(root) ?: return null
        val override = File(File(root, generation), fileName).takeIf { it.isFile } ?: return null
        val usable = synchronized(sourceCacheLock) {
            if (sourceCacheGeneration != generation) {
                sourceCacheGeneration = generation
                usableOverrides.clear()
            }
            usableOverrides.getOrPut(fileName) {
                val bundledDate = runCatching {
                    context.assets.open(fileName).bufferedReader().use { datasetUpdated(JSONObject(it.readText())) }
                }.getOrDefault("").toLocalDateOrNull()
                val overrideDate = runCatching {
                    override.bufferedReader().use { datasetUpdated(JSONObject(it.readText())) }
                }.getOrDefault("").toLocalDateOrNull()
                bundledDate == null || overrideDate == null || !overrideDate.isBefore(bundledDate)
            }
        }
        return override.takeIf { usable }
    }

    private fun overrideFile(context: Context, fileName: String): File? {
        if (files.none { it.fileName == fileName }) return null
        val root = File(context.filesDir, DIRECTORY)
        val generation = activeGeneration(root) ?: return null
        return File(File(root, generation), fileName)
    }

    private fun activeGeneration(root: File): String? {
        val pointer = File(root, ACTIVE_GENERATION)
        if (!pointer.isFile) return null
        val name = runCatching { pointer.readText().trim() }.getOrNull() ?: return null
        return name.takeIf { it.matches(Regex("set-[a-f0-9-]{36}")) && File(root, it).isDirectory }
    }

    private fun cleanupGenerations(root: File, keep: Set<String>) {
        root.listFiles()?.filter { it.isDirectory && it.name.startsWith("set-") && it.name !in keep }
            ?.forEach { it.deleteRecursively() }
        root.listFiles()?.filter { it.name.startsWith("staging-") }?.forEach { it.deleteRecursively() }
    }

    internal fun commitShaUrl(): String =
        "https://api.github.com/repos/$OWNER/$REPOSITORY/commits/$REF"

    internal fun parseCommitSha(responseBody: String): String {
        val sha = JSONObject(responseBody).optString("sha")
        require(sha.matches(Regex("[a-fA-F0-9]{40}"))) { "GitHub did not return a valid commit SHA." }
        return sha
    }

    internal fun rawUrl(commitSha: String, fileName: String): String {
        require(commitSha.matches(Regex("[a-fA-F0-9]{40}"))) { "Invalid dataset commit SHA." }
        require(files.any { it.fileName == fileName }) { "Unknown dataset file." }
        return "https://raw.githubusercontent.com/$OWNER/$REPOSITORY/$commitSha/app/src/main/assets/$fileName"
    }

    internal fun maxFileBytes(): Int = MAX_FILE_BYTES
}

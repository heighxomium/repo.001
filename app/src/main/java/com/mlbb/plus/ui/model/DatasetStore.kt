package com.mlbb.plus.ui.model

import android.content.Context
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
            files.forEach { descriptor ->
                val bytes = requireNotNull(downloaded[descriptor.fileName])
                require(bytes.isNotEmpty() && bytes.size <= MAX_FILE_BYTES) { "Invalid size for ${descriptor.fileName}." }
                val json = JSONObject(bytes.toString(Charsets.UTF_8))
                validateDataset(descriptor.fileName, json)
                File(staging, descriptor.fileName).writeBytes(bytes)
            }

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
        require(datasetUpdated(root).isNotBlank()) { "$fileName has no update date." }
        when (fileName) {
            "heroes.json", "hero_rankings.json" -> require(root.optJSONArray("heroes") != null) {
                "$fileName is missing its heroes array."
            }
            "items.json" -> require(root.optJSONArray("items") != null) {
                "$fileName is missing its items array."
            }
            "patch_notes.json" -> require(root.has("version")) { "patch_notes.json has no version." }
            else -> require(root.optJSONObject("meta") != null && root.optJSONArray("roles") != null) {
                "$fileName is missing guide metadata or roles."
            }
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

    internal fun rawUrl(fileName: String): String =
        "https://raw.githubusercontent.com/$OWNER/$REPOSITORY/$REF/app/src/main/assets/$fileName"

    internal fun maxFileBytes(): Int = MAX_FILE_BYTES
}

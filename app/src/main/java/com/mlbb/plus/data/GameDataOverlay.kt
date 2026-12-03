package com.mlbb.plus.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * The store for downloaded game data.
 *
 * Layout under `filesDir/game_data`:
 *
 *   sets/<setId>/<file>   one promoted copy of a file
 *   staging/<file>        a download that has not been promoted yet
 *   pointer.json          the only document that says what is installed
 *
 * `pointer.json` is written to a temp file and then renamed over the old one, so a
 * reader always sees one complete set: either every file of the previous set or every
 * file of the new one. A download is staged first and is only referenced by the
 * pointer after it has been validated, so an interrupted update can never leave half
 * a data set behind, and the bundled assets remain the fallback for anything that is
 * not installed.
 */
object GameDataOverlay {

    private const val ROOT_DIR = "game_data"
    private const val SETS_DIR = "sets"
    private const val STAGING_DIR = "staging"
    private const val POINTER_NAME = "pointer.json"
    private const val POINTER_TEMP_NAME = "pointer.json.tmp"

    /** One installed file: where it lives and what it says about itself. */
    data class Entry(
        val name: String,
        val setId: String,
        val sha: String,
        val size: Long,
        val version: String,
        val patch: String,
        val date: String,
        val patchDate: String,
        val installedAt: Long
    )

    /** What the last check saw upstream: the identity of the published file. */
    data class Remote(
        val name: String,
        val sha: String,
        val size: Long
    )

    /** The persisted pointer document. */
    data class State(
        val entries: Map<String, Entry> = emptyMap(),
        val remote: Map<String, Remote> = emptyMap(),
        val lastCheckAt: Long = 0L,
        val lastError: String = "",
        /** The files the last check could not read or validate. */
        val failedFiles: Set<String> = emptySet()
    )

    @Volatile
    private var cachedState: State? = null

    @Volatile
    private var cachedBundled: Map<String, Entry> = emptyMap()

    // ---------- locations ----------

    /** The root of the download store. */
    fun root(context: Context): File = File(context.filesDir, ROOT_DIR)

    private fun setsDir(context: Context): File = File(root(context), SETS_DIR)

    private fun stagingDir(context: Context): File = File(root(context), STAGING_DIR)

    private fun pointerFile(context: Context): File = File(root(context), POINTER_NAME)

    // ---------- the pointer ----------

    /** The current state of the store. Read once and kept until something changes. */
    fun state(context: Context): State {
        cachedState?.let { return it }
        return synchronized(this) {
            cachedState ?: readState(context).also { cachedState = it }
        }
    }

    /** Re-reads the pointer from disk. */
    fun refresh(context: Context): State = synchronized(this) {
        readState(context).also { cachedState = it }
    }

    private fun readState(context: Context): State {
        val file = pointerFile(context)
        if (!file.isFile) return State()
        return runCatching {
            val root = JSONObject(file.readText())
            val entries = LinkedHashMap<String, Entry>()
            val files = root.optJSONObject("files")
            if (files != null) {
                for (name in files.keys()) {
                    val entry = files.optJSONObject(name) ?: continue
                    entries[name] = Entry(
                        name = name,
                        setId = entry.optString("set"),
                        sha = entry.optString("sha"),
                        size = entry.optLong("size"),
                        version = entry.optString("version"),
                        patch = entry.optString("patch"),
                        date = entry.optString("date"),
                        patchDate = entry.optString("patchDate"),
                        installedAt = entry.optLong("installedAt")
                    )
                }
            }
            val remote = LinkedHashMap<String, Remote>()
            val published = root.optJSONObject("remote")
            if (published != null) {
                for (name in published.keys()) {
                    val entry = published.optJSONObject(name) ?: continue
                    remote[name] = Remote(
                        name = name,
                        sha = entry.optString("sha"),
                        size = entry.optLong("size")
                    )
                }
            }
            val failed = LinkedHashSet<String>()
            val failedArray = root.optJSONArray("failedFiles")
            if (failedArray != null) {
                for (index in 0 until failedArray.length()) {
                    val name = failedArray.optString(index)
                    if (name.isNotBlank()) failed += name
                }
            }
            State(
                entries = entries,
                remote = remote,
                lastCheckAt = root.optLong("lastCheckAt"),
                lastError = root.optString("lastError"),
                failedFiles = failed
            )
        }.getOrDefault(State())
    }

    /**
     * Writes the pointer atomically: the new document goes to a temp file in the same
     * directory and is then renamed over the old one, so a reader never sees a
     * half-written pointer.
     */
    fun writeState(context: Context, state: State) {
        val directory = root(context)
        directory.mkdirs()
        val document = JSONObject()
        document.put("version", 1)
        document.put("lastCheckAt", state.lastCheckAt)
        document.put("lastError", state.lastError)
        document.put("failedFiles", JSONArray().also { array -> state.failedFiles.forEach { array.put(it) } })
        val files = JSONObject()
        state.entries.forEach { (name, entry) ->
            files.put(
                name,
                JSONObject().apply {
                    put("set", entry.setId)
                    put("sha", entry.sha)
                    put("size", entry.size)
                    put("version", entry.version)
                    put("patch", entry.patch)
                    put("date", entry.date)
                    put("patchDate", entry.patchDate)
                    put("installedAt", entry.installedAt)
                }
            )
        }
        document.put("files", files)
        val published = JSONObject()
        state.remote.forEach { (name, remote) ->
            published.put(
                name,
                JSONObject().apply {
                    put("sha", remote.sha)
                    put("size", remote.size)
                }
            )
        }
        document.put("remote", published)

        val text = document.toString()
        val temporary = File(directory, POINTER_TEMP_NAME)
        val target = pointerFile(context)
        temporary.writeText(text)
        if (!temporary.renameTo(target)) {
            // renameTo can fail on odd filesystems; writing the text is the last resort.
            target.writeText(text)
            temporary.delete()
        }
        cachedState = state
    }

    // ---------- files ----------

    /** The promoted copy of [name], or null when the app runs on the bundled file. */
    fun installedFile(context: Context, name: String): File? {
        val entry = state(context).entries[name] ?: return null
        val file = File(File(setsDir(context), entry.setId), name)
        return if (file.isFile) file else null
    }

    /** Writes [bytes] into the staging area. Nothing is installed yet. */
    fun stage(context: Context, name: String, bytes: ByteArray): File {
        val directory = stagingDir(context)
        directory.mkdirs()
        val file = File(directory, name)
        file.writeBytes(bytes)
        return file
    }

    /** Moves a staged file into the set directory of the next update. */
    fun promoteFile(context: Context, setId: String, name: String): File {
        val directory = File(setsDir(context), setId)
        directory.mkdirs()
        val target = File(directory, name)
        val staged = File(stagingDir(context), name)
        if (staged.isFile) {
            if (target.exists()) target.delete()
            if (!staged.renameTo(target)) {
                staged.copyTo(target, overwrite = true)
                staged.delete()
            }
        }
        return target
    }

    /** Removes everything that is still waiting in the staging area. */
    fun clearStaging(context: Context) {
        stagingDir(context).listFiles()?.forEach { it.deleteRecursively() }
    }

    /** Deletes the set directories the pointer does not refer to any more. */
    fun collectGarbage(context: Context) {
        val keep = state(context).entries.values.map { it.setId }.toSet()
        setsDir(context).listFiles()?.forEach { directory ->
            if (directory.isDirectory && directory.name !in keep) directory.deleteRecursively()
        }
    }

    /**
     * The patch the catalogue describes right now ("2.2.23").
     *
     * It is read from the copy of heroes.json the app actually reads, so a downloaded
     * catalogue reports its own patch and a bundled one reports the patch it shipped
     * with.
     */
    fun cataloguePatch(context: Context): String {
        val entry = state(context).entries[GameDataFiles.HEROES]
            ?: bundledEntry(context, GameDataFiles.HEROES)
        val patch = entry?.patch.orEmpty()
        return patch.ifBlank { GameDataVersion.bareVersion(entry?.version.orEmpty()) }
    }

    // ---------- the bundled baseline ----------

    /**
     * The bundled copy of [name]: its git blob id and the metadata it carries.
     *
     * The APK assets never change while the app runs, so this is computed once and
     * then kept in memory. The git blob id is what makes it possible to tell that
     * upstream has not changed a file without downloading it.
     */
    fun bundledEntry(context: Context, name: String): Entry? {
        cachedBundled[name]?.let { return it }
        val bytes = runCatching { context.assets.open(name).use { it.readBytes() } }.getOrNull() ?: return null
        val validation = GameDataValidator.validate(name, String(bytes, Charsets.UTF_8))
        if (validation !is GameDataValidation.Valid) return null
        val meta = validation.meta
        val entry = Entry(
            name = name,
            setId = "",
            sha = gitBlobSha(bytes),
            size = bytes.size.toLong(),
            version = meta.version,
            patch = meta.patch,
            date = meta.date,
            patchDate = meta.patchDate,
            installedAt = 0L
        )
        cachedBundled = cachedBundled + (name to entry)
        return entry
    }

    /** The git blob id of [bytes] — the same sha the GitHub tree API reports. */
    fun gitBlobSha(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update("blob ${bytes.size}".toByteArray(Charsets.UTF_8))
        digest.update(0.toByte())
        digest.update(bytes)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

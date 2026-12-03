package com.mlbb.plus.data

import android.content.Context
import com.mlbb.plus.ui.model.GameData

/** What one update run did. */
sealed class GameDataUpdateResult {

    /**
     * The run finished. [updated] lists the files that were downloaded and installed,
     * [unchanged] the ones that were already current.
     */
    data class Success(
        val updated: List<String>,
        val unchanged: List<String>,
        val cataloguePatch: String
    ) : GameDataUpdateResult()

    /** Nothing was installed; [reason] says why, and is shown in Settings. */
    data class Failed(val reason: String) : GameDataUpdateResult()
}

/**
 * Downloads, validates and installs the game-data files.
 *
 * The run is all-or-nothing. Every file that needs an update is downloaded into the
 * staging area and validated there; only when all of them pass are they promoted
 * together through one atomic pointer write. A file that cannot be downloaded, or that
 * fails validation, leaves the installed data exactly as it was — the bundled assets
 * keep serving that slot and the run reports why.
 *
 * The catalogue additionally has to be coherent: heroes.json, items.json and
 * patch_notes.json must describe one and the same patch, because a catalogue that
 * mixes patches is the half-updated data set the app must never show.
 */
class GameDataUpdater(
    private val context: Context,
    private val source: GameDataSource = GitHubGameDataSource(UrlConnectionGameDataHttpClient()),
    private val now: () -> Long = { System.currentTimeMillis() }
) {

    private data class StagedFile(val remote: RemoteGameDataFile, val meta: GameDataFileMeta)

    /** Runs one update. Safe to call from a background thread. */
    fun update(): GameDataUpdateResult {
        val appContext = context.applicationContext
        val previous = GameDataOverlay.state(appContext)

        val published = try {
            source.manifest()
        } catch (e: Exception) {
            // The source could not be read at all, so every file is unknown again.
            return fail(
                previous,
                "Could not read the data source: ${e.message ?: "network error"}",
                GameDataFiles.ALL.toSet()
            )
        }
        val remote = published.associateBy { it.name }

        // Only the files whose published sha differs from the copy the app reads right
        // now have to be downloaded; everything else is already current.
        val pending = LinkedHashMap<String, RemoteGameDataFile>()
        for (name in GameDataFiles.ALL) {
            val upstream = remote[name] ?: continue
            val current = effectiveEntry(appContext, previous, name)?.sha ?: continue
            if (current != upstream.sha) pending[name] = upstream
        }

        if (pending.isEmpty()) {
            GameDataOverlay.writeState(
                appContext,
                previous.copy(
                    remote = remoteValues(remote),
                    lastCheckAt = now(),
                    lastError = "",
                    failedFiles = emptySet()
                )
            )
            return GameDataUpdateResult.Success(
                updated = emptyList(),
                unchanged = GameDataFiles.ALL,
                cataloguePatch = cataloguePatch(appContext, previous)
            )
        }

        val staged = LinkedHashMap<String, StagedFile>()
        for ((name, upstream) in pending) {
            val bytes = try {
                source.download(upstream)
            } catch (e: Exception) {
                return fail(
                    previous,
                    "Could not download $name: ${e.message ?: "network error"}",
                    setOf(name)
                )
            }
            when (val validation = GameDataValidator.validate(name, String(bytes, Charsets.UTF_8))) {
                is GameDataValidation.Invalid ->
                    return fail(previous, "$name failed validation: ${validation.reason}", setOf(name))

                is GameDataValidation.Valid -> {
                    GameDataOverlay.stage(appContext, name, bytes)
                    staged[name] = StagedFile(upstream, validation.meta)
                }
            }
        }

        val incoherence = catalogueIncoherence(appContext, previous, staged)
        if (incoherence != null) return fail(previous, incoherence, GameDataFiles.CATALOGUE.toSet())

        // Promote: one set directory, then one atomic pointer write. The pointer swap
        // is what makes the switch from the old data set to the new one atomic.
        val timestamp = now()
        val setId = "set-$timestamp"
        val entries = LinkedHashMap(previous.entries)
        for ((name, file) in staged) {
            GameDataOverlay.promoteFile(appContext, setId, name)
            entries[name] = GameDataOverlay.Entry(
                name = name,
                setId = setId,
                sha = file.remote.sha,
                size = file.remote.size,
                version = file.meta.version,
                patch = file.meta.patch,
                date = file.meta.date,
                patchDate = file.meta.patchDate,
                installedAt = timestamp
            )
        }
        GameDataOverlay.writeState(
            appContext,
            GameDataOverlay.State(
                entries = entries,
                remote = remoteValues(remote),
                lastCheckAt = timestamp,
                lastError = "",
                failedFiles = emptySet()
            )
        )
        GameDataOverlay.clearStaging(appContext)
        GameDataOverlay.collectGarbage(appContext)

        // The in-memory catalogue now reads the new files, and every screen that shows
        // catalogue data recomposes.
        GameData.reload(appContext)

        return GameDataUpdateResult.Success(
            updated = staged.keys.toList(),
            unchanged = GameDataFiles.ALL.filter { it !in staged },
            cataloguePatch = cataloguePatch(appContext, GameDataOverlay.state(appContext))
        )
    }

    /**
     * Records the failure and leaves the installed data untouched.
     *
     * [failedFiles] names the files the run could not read or validate, so Settings can
     * show which ones failed rather than a single error line.
     */
    private fun fail(
        state: GameDataOverlay.State,
        reason: String,
        failedFiles: Set<String>
    ): GameDataUpdateResult.Failed {
        val appContext = context.applicationContext
        GameDataOverlay.clearStaging(appContext)
        GameDataOverlay.writeState(
            appContext,
            state.copy(lastCheckAt = now(), lastError = reason, failedFiles = failedFiles)
        )
        return GameDataUpdateResult.Failed(reason)
    }

    /** The copy of [name] the app reads right now: the download, or the bundled file. */
    private fun effectiveEntry(
        context: Context,
        state: GameDataOverlay.State,
        name: String
    ): GameDataOverlay.Entry? = state.entries[name] ?: GameDataOverlay.bundledEntry(context, name)

    /** The patch the catalogue describes right now ("2.2.23"). */
    private fun cataloguePatch(context: Context, state: GameDataOverlay.State): String {
        val entry = effectiveEntry(context, state, GameDataFiles.HEROES) ?: return ""
        return entry.patch.ifBlank { GameDataVersion.bareVersion(entry.version) }
    }

    /**
     * The patch each catalogue file describes, once the staged files are taken into
     * account. Returns a message when they disagree, or null when they agree.
     */
    private fun catalogueIncoherence(
        context: Context,
        state: GameDataOverlay.State,
        staged: Map<String, StagedFile>
    ): String? {
        val patches = LinkedHashMap<String, String>()
        for (name in GameDataFiles.CATALOGUE) {
            val patch = staged[name]?.let { it.meta.patch }
                ?: effectiveEntry(context, state, name)?.patch
                ?: ""
            if (patch.isBlank()) continue
            patches[name] = patch
        }
        if (patches.values.distinct().size <= 1) return null
        val detail = patches.entries.joinToString(", ") { "${it.key} ${it.value}" }
        return "The upstream catalogue mixes patches ($detail); nothing was installed"
    }

    private fun remoteValues(remote: Map<String, RemoteGameDataFile>): Map<String, GameDataOverlay.Remote> =
        remote.mapValues { (_, file) -> GameDataOverlay.Remote(file.name, file.sha, file.size) }
}

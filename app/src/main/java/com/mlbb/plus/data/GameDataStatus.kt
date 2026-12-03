package com.mlbb.plus.data

import android.content.Context

/**
 * How one game-data file compares with the rest of the app.
 *
 * The states are decided on the real metadata — the patch a file describes and the
 * sha the source publishes — and not on the `latest` flag a file may carry.
 */
enum class GameDataFileState {
    /** The file matches what the source publishes and describes the current patch. */
    CURRENT,

    /** The source publishes a different (newer) version of the file. */
    UPDATE_AVAILABLE,

    /** The file describes an older patch than the catalogue. */
    OUTDATED_PATCH,

    /** The last check could not read or validate the file. */
    FAILED,

    /** The file has never been checked against the source. */
    UNKNOWN
}

/** The status of one game-data file, as Settings shows it. */
data class GameDataFileStatus(
    val name: String,
    val downloaded: Boolean,
    val version: String,
    val patch: String,
    val date: String,
    val state: GameDataFileState
)

/**
 * Builds the per-file status the Settings screen shows.
 *
 * The comparison is deliberately conservative: a file is only called current when the
 * source publishes exactly the same bytes and the file describes the patch the
 * catalogue is on. A guide that still describes an older patch is reported as
 * outdated even though its `latest` flag says otherwise — that is the state a reader
 * of the numbers needs to see.
 */
object GameDataStatus {

    /** The status of every refreshable file, in the order Settings lists them. */
    fun files(context: Context): List<GameDataFileStatus> {
        val state = GameDataOverlay.state(context)
        val cataloguePatch = GameDataOverlay.cataloguePatch(context)
        return GameDataFiles.ALL.map { name ->
            val entry = state.entries[name] ?: GameDataOverlay.bundledEntry(context, name)
            val remote = state.remote[name]
            val patch = entry?.patch.orEmpty()
            val downloaded = state.entries.containsKey(name)
            val fileState = when {
                // The last check could not read or validate this file: that is the
                // state the player has to see first.
                name in state.failedFiles -> GameDataFileState.FAILED
                entry == null -> GameDataFileState.UNKNOWN
                remote != null && remote.sha != entry.sha -> GameDataFileState.UPDATE_AVAILABLE
                cataloguePatch.isNotBlank() && patch.isNotBlank() &&
                    GameDataVersion.compare(patch, cataloguePatch) < 0 -> GameDataFileState.OUTDATED_PATCH
                else -> GameDataFileState.CURRENT
            }
            GameDataFileStatus(
                name = name,
                downloaded = downloaded,
                version = entry?.version.orEmpty(),
                patch = patch,
                date = entry?.date.orEmpty(),
                state = fileState
            )
        }
    }
}

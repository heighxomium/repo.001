package com.mlbb.plus.data

import org.json.JSONObject

/**
 * What a game-data file says about itself.
 *
 * [version] is the file's own data stamp ("2.2.23-tier-2026-12-03"), [patch] the patch
 * number it describes ("2.2.23"), [date] the day the file was refreshed and
 * [patchDate] the day the patch went live (the catalogue files only).
 */
data class GameDataFileMeta(
    val version: String = "",
    val patch: String = "",
    val date: String = "",
    val patchDate: String = "",
    val entries: Int = 0
)

/** The outcome of validating one downloaded file. */
sealed class GameDataValidation {

    /** The file is structurally sound and can be promoted. */
    data class Valid(val meta: GameDataFileMeta) : GameDataValidation()

    /** The file must not be promoted; [reason] says why. */
    data class Invalid(val reason: String) : GameDataValidation()
}

/**
 * Validates a downloaded game-data file before it may replace the bundled one.
 *
 * The rules are deliberately about *structure*, not about numbers: a download that
 * parses, carries a version and holds the entries the app reads is good enough to
 * install. What the file claims about itself (its version, patch and date) is read
 * here as well, so the status in Settings can be decided on the real metadata.
 *
 * A file that fails validation never reaches the installed data set — the bundled
 * asset keeps serving that slot.
 */
object GameDataValidator {

    /** Validates [text] as the file called [name]. */
    fun validate(name: String, text: String): GameDataValidation {
        if (text.isBlank()) return GameDataValidation.Invalid("the file is empty")
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            return GameDataValidation.Invalid("the file is not valid JSON")
        }
        return when {
            name == GameDataFiles.HEROES -> validateHeroes(root)
            name == GameDataFiles.ITEMS -> validateItems(root)
            name == GameDataFiles.PATCH_NOTES -> validatePatchNotes(root)
            GameDataFiles.isGuide(name) -> validateGuide(root)
            else -> GameDataValidation.Invalid("unknown game-data file")
        }
    }

    private fun validateHeroes(root: JSONObject): GameDataValidation {
        val version = root.optString("version").trim()
        if (version.isBlank()) return GameDataValidation.Invalid("heroes.json has no version")
        val array = root.optJSONArray("heroes")
            ?: return GameDataValidation.Invalid("heroes.json has no hero list")
        if (array.length() == 0) return GameDataValidation.Invalid("heroes.json has an empty hero list")
        val ids = HashSet<Int>()
        for (index in 0 until array.length()) {
            val hero = array.optJSONObject(index)
                ?: return GameDataValidation.Invalid("hero $index is not an object")
            val id = hero.optInt("id", 0)
            if (id <= 0) return GameDataValidation.Invalid("hero $index has no id")
            if (!ids.add(id)) return GameDataValidation.Invalid("hero id $id appears twice")
            if (hero.optString("name").isBlank()) return GameDataValidation.Invalid("hero $id has no name")
        }
        return GameDataValidation.Valid(
            GameDataFileMeta(
                version = version,
                patch = GameDataVersion.bareVersion(version),
                date = root.optString("updated").trim(),
                patchDate = root.optString("patchDate").trim(),
                entries = array.length()
            )
        )
    }

    private fun validateItems(root: JSONObject): GameDataValidation {
        val version = root.optString("version").trim()
        if (version.isBlank()) return GameDataValidation.Invalid("items.json has no version")
        val array = root.optJSONArray("items")
            ?: return GameDataValidation.Invalid("items.json has no item list")
        if (array.length() == 0) return GameDataValidation.Invalid("items.json has an empty item list")
        val ids = HashSet<Int>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index)
                ?: return GameDataValidation.Invalid("item $index is not an object")
            val id = item.optInt("id", 0)
            if (id <= 0) return GameDataValidation.Invalid("item $index has no id")
            if (!ids.add(id)) return GameDataValidation.Invalid("item id $id appears twice")
            if (item.optString("name").isBlank()) return GameDataValidation.Invalid("item $id has no name")
        }
        return GameDataValidation.Valid(
            GameDataFileMeta(
                version = version,
                patch = GameDataVersion.bareVersion(version),
                date = root.optString("updated").trim(),
                patchDate = root.optString("patchDate").trim(),
                entries = array.length()
            )
        )
    }

    private fun validatePatchNotes(root: JSONObject): GameDataValidation {
        val version = root.optString("version").trim()
        if (version.isBlank()) return GameDataValidation.Invalid("patch_notes.json has no version")
        val carriesChanges = listOf("heroChanges", "itemChanges", "battlefieldChanges", "systemChanges", "highlights")
            .any { key -> (root.optJSONArray(key)?.length() ?: 0) > 0 }
        if (!carriesChanges && root.optString("summary").isBlank()) {
            return GameDataValidation.Invalid("patch_notes.json carries no patch content")
        }
        val entries = listOf("heroChanges", "itemChanges", "battlefieldChanges", "systemChanges", "highlights")
            .sumOf { key -> root.optJSONArray(key)?.length() ?: 0 }
        return GameDataValidation.Valid(
            GameDataFileMeta(
                version = version,
                patch = GameDataVersion.bareVersion(version),
                date = root.optString("updated").trim().ifBlank { root.optString("date").trim() },
                patchDate = root.optString("date").trim(),
                entries = entries
            )
        )
    }

    private fun validateGuide(root: JSONObject): GameDataValidation {
        val meta = root.optJSONObject("meta")
            ?: return GameDataValidation.Invalid("the guide has no meta block")
        val roles = root.optJSONArray("roles")
            ?: root.optJSONArray("plans")
            ?: root.optJSONArray("types")
            ?: return GameDataValidation.Invalid("the guide has no role list")
        var withSteps = 0
        for (index in 0 until roles.length()) {
            val role = roles.optJSONObject(index) ?: continue
            val steps = role.optJSONArray("steps") ?: continue
            if (steps.length() > 0) withSteps++
        }
        if (withSteps == 0) return GameDataValidation.Invalid("the guide has no role with steps")
        return GameDataValidation.Valid(
            GameDataFileMeta(
                version = meta.optString("version").trim(),
                patch = meta.optString("patch").trim(),
                date = meta.optString("updated").trim(),
                entries = withSteps
            )
        )
    }
}

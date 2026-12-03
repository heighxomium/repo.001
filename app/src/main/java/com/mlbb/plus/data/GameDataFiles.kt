package com.mlbb.plus.data

/**
 * The game-data files the app can refresh from the upstream repository.
 *
 * The names are the same in the APK (`app/src/main/assets`) and in the repository, so
 * one name identifies one file whether it comes from the bundle or from a download.
 * The bundled assets stay in the APK forever: they are the offline fallback that keeps
 * the app usable when an update cannot be downloaded or fails validation.
 */
object GameDataFiles {

    /** The hero catalogue: stats, tiers, rates, skills and the patch manifest. */
    const val HEROES = "heroes.json"

    /** The equipment catalogue: items, build trees and the patch manifest. */
    const val ITEMS = "items.json"

    /** The notes of the current patch (hero, item, battlefield and system changes). */
    const val PATCH_NOTES = "patch_notes.json"

    /** The five role guides, in the order Settings lists them. */
    val GUIDES: List<String> = listOf(
        "exp_guide.json",
        "gold_guide.json",
        "jungle_guide.json",
        "mid_guide.json",
        "roam_guide.json"
    )

    /** Every refreshable file, in a stable order: the catalogue first, then the guides. */
    val ALL: List<String> = listOf(HEROES, ITEMS, PATCH_NOTES) + GUIDES

    /**
     * The catalogue files that have to describe one and the same patch.
     *
     * A heroes.json from a newer patch next to an items.json from the old one is
     * exactly the half-updated data set the app must never show, so the update flow
     * refuses to install a catalogue that mixes patches.
     */
    val CATALOGUE: List<String> = listOf(HEROES, ITEMS, PATCH_NOTES)

    /** True for the five role guides. */
    fun isGuide(name: String): Boolean = name in GUIDES

    /** "Roam" -> "roam_guide.json". */
    fun guideFileForRole(role: String): String = "${role.lowercase()}_guide.json"
}

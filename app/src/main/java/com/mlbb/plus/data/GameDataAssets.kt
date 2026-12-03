package com.mlbb.plus.data

import android.content.Context

/**
 * Reads the game-data files, preferring a downloaded copy over the bundled one.
 *
 * Every reader in the app — the catalogue, the patch notes, the guides and the
 * overlay — goes through here, so one download reaches all of them and the assets in
 * the APK stay the fallback whenever the download is missing, unreadable or broken.
 */
object GameDataAssets {

    /** The downloaded copy of [name], or null when the app has to use the bundled file. */
    fun overlayText(context: Context, name: String): String? {
        val file = GameDataOverlay.installedFile(context, name) ?: return null
        return runCatching { file.readText() }.getOrNull()
    }

    /** The bundled asset, or "" when the APK does not carry it. */
    fun bundledText(context: Context, name: String): String =
        runCatching { context.assets.open(name).bufferedReader().use { it.readText() } }.getOrDefault("")

    /** The file the app should read: the download when there is one, the bundle otherwise. */
    fun readText(context: Context, name: String): String =
        overlayText(context, name) ?: bundledText(context, name)

    /** True when the file can be read at all, downloaded or bundled. */
    fun exists(context: Context, name: String): Boolean =
        GameDataOverlay.installedFile(context, name)?.isFile == true || bundledExists(context, name)

    /** Every game-data file the app can read right now, the bundled ones included. */
    fun availableFiles(context: Context): Set<String> {
        val names = LinkedHashSet<String>()
        runCatching { context.assets.list("")?.forEach { names.add(it) } }
        names.addAll(GameDataOverlay.state(context).entries.keys)
        return names
    }

    private fun bundledExists(context: Context, name: String): Boolean =
        runCatching {
            context.assets.open(name).use { }
            true
        }.getOrDefault(false)
}

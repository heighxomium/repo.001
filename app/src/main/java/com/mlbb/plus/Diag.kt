package com.mlbb.plus

import android.util.Log

/**
 * The app's only way to talk to logcat.
 *
 * Two problems this solves, both of which showed up in the source as a hundred small decisions:
 *
 *  * **One tag per area, not per file.** The app used to carry `"GameData"` in five files and a
 *    `private const val TAG` in another, so "show me the data loader" was `logcat -s GameData` and
 *    "show me the overlay" was a different string, and a new file was free to invent a third. The
 *    areas below are the whole vocabulary: [data], [overlay], [dataset].
 *  * **A message that costs nothing when nobody reads it.** Every argument is a lambda, and the
 *    verbose/debug levels are behind `BuildConfig.DEBUG`, which is a compile-time constant. In a
 *    release build the branch folds away, and the proguard rule that deletes `Log.v`/`Log.d` makes
 *    it certain rather than likely.
 *
 * Why not a library: this app has one module, about a dozen call sites and no multiplatform
 * ambition. `Timber` (last release 2021) and Square's `logcat` both solve problems that start at
 * a larger scale than this; a facade over `android.util.Log` is 40 lines and has no dependency to
 * upgrade. If that changes, this file is the only thing that has to change — which is the point of
 * having a facade at all.
 *
 * Levels, in the order they are worth keeping in a release build:
 *
 * | Level | Release | Use it for |
 * |---|---|---|
 * | `v` / `d` | deleted by R8 | tracing a value while developing |
 * | `i` | kept | a state change worth seeing in a bug report |
 * | `w` | kept | something was skipped, the app continues |
 * | `e` | kept | a file or an operation failed, and the user may notice |
 *
 * The player-facing download log is a different thing entirely (`DownloadTrace`): it is a product
 * feature that must survive in release, and it never goes through logcat.
 */
internal object Diag {
    /** `GameData`: parsing and loading the bundled or downloaded JSON. */
    val data = Area("GameData")

    /** `Overlay`: the floating widget, its window and its lifecycle. */
    val overlay = Area("Overlay")

    /** `Dataset`: access, sessions and downloads, as seen by the app shell. */
    val dataset = Area("Dataset")
}

/**
 * One tagged area. Every method takes its message as a lambda so a disabled level costs a function
 * call and an object that the JIT never escapes — not a string built and thrown away.
 */
internal class Area(val tag: String) {
    inline fun v(message: () -> String) {
        if (BuildConfig.DEBUG) Log.v(tag, message())
    }

    inline fun d(message: () -> String) {
        if (BuildConfig.DEBUG) Log.d(tag, message())
    }

    fun i(message: () -> String) {
        Log.i(tag, message())
    }

    fun w(throwable: Throwable? = null, message: () -> String) {
        Log.w(tag, message(), throwable)
    }

    fun e(throwable: Throwable? = null, message: () -> String) {
        Log.e(tag, message(), throwable)
    }
}

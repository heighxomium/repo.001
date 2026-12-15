package com.mlbb.plus.security

import android.content.Context

/**
 * The bundled-data check: do the files inside this APK still hash to what the build recorded?
 *
 * `integrity/bundled.sha256` is written by `support/scripts/security/asset_digests.py` before the build
 * and travels inside the APK, next to the files it describes: one `"<sha256>  <path>"` line per
 * asset. The check walks that list, hashes the bytes the app is actually holding, and reports the
 * first file that disagrees.
 *
 * It exists because the signer pin answers a different question. The pin says "this APK was signed
 * by the key I expect"; it says nothing about whether an *unpinned* copy — an older release, or one
 * whose signer check was patched out — still holds the data it shipped with. This check does not
 * look at the signer at all, so the two are independent: defeating one leaves the other standing.
 *
 * **What it cannot do.** The manifest is inside the same APK it describes, so a rebuild from
 * modified source regenerates it and this check agrees. It catches the edit-after-build family —
 * files rewritten inside a signed APK and the copy re-signed, a patched signer check, a truncated
 * install — not an attacker who builds their own APK. `support/docs/main/hardening.md` §5 records the same
 * ceiling.
 *
 * Everything here fails open: a missing manifest, or an asset that cannot be read, produces
 * [State.NOT_CHECKED] rather than an accusation. Only a successfully read file with a different
 * digest is reported as [State.MODIFIED], because a false "modified data" on an honest device
 * would tell the owner their own install is a forgery.
 */
object BundledAssets {

    /**
     * The manifest's path inside the APK.
     *
     * `support/scripts/security/asset_digests.py` owns the same string; if the two drift, every install
     * reads [State.NOT_CHECKED] — no accusation, no protection. `test_asset_digests.py` fails when
     * the committed manifest is stale for exactly that reason.
     */
    const val MANIFEST_PATH = "integrity/bundled.sha256"

    enum class State {
        /** No manifest, or something could not be read: no claim either way. */
        NOT_CHECKED,

        /** Every listed file matched its recorded digest. */
        INTACT,

        /** A file the manifest lists is present and does not hash to it. */
        MODIFIED,
    }

    data class Result(val state: State, val detail: String = "")

    /**
     * Parsed `"<sha256>  <path>"` pairs, in manifest order.
     *
     * Comment and blank lines are skipped, and a malformed line is dropped rather than guessed at:
     * a manifest this code cannot read is a manifest that should not accuse anyone.
     */
    fun entries(manifest: String): List<Pair<String, String>> = manifest.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .mapNotNull { line ->
            val separator = line.indexOf("  ")
            if (separator <= 0) return@mapNotNull null
            val digest = line.substring(0, separator).trim()
            val path = line.substring(separator + 2).trim()
            if (digest.length != DIGEST_LENGTH || path.isEmpty()) null else digest to path
        }
        .toList()

    /**
     * The verdict for one manifest, with [digestOf] supplying the bytes' digest — null when the
     * file could not be read.
     *
     * Split out from [verify] so the decision is testable on the JVM without an APK: the Android
     * half only reads files.
     */
    fun check(manifest: String, digestOf: (String) -> String?): Result {
        val entries = entries(manifest)
        if (entries.isEmpty()) return Result(State.NOT_CHECKED, "the manifest lists no files")
        for ((expected, path) in entries) {
            val actual = digestOf(path) ?: return Result(State.NOT_CHECKED, "could not read $path")
            if (!actual.equals(expected, ignoreCase = true)) {
                return Result(State.MODIFIED, "$path does not match the build manifest")
            }
        }
        return Result(State.INTACT, "${entries.size} bundled files")
    }

    /**
     * Runs the check once per process and remembers it.
     *
     * Hashing ~10 MB of assets costs a few hundred milliseconds, so it must not repeat for every
     * caller: [IntegrityChecks] runs on `Dispatchers.IO` at startup, and the Settings card's
     * "run checks again" would otherwise re-read the whole bundle. The cache is in memory only —
     * a persisted result would be one more thing a modified copy could write.
     */
    @Volatile
    private var cached: Result? = null

    /** Blocking; call from `Dispatchers.IO`. Never throws. */
    fun verify(context: Context): Result {
        cached?.let { return it }
        return synchronized(this) {
            cached ?: runCatching { read(context) }
                .getOrElse { Result(State.NOT_CHECKED, "the manifest or an asset could not be read") }
                .also { cached = it }
        }
    }

    private fun read(context: Context): Result {
        val assets = context.assets
        val manifest = assets.open(MANIFEST_PATH).bufferedReader().use { it.readText() }
        return check(manifest) { path ->
            runCatching {
                assets.open(path).use { stream -> IntegritySignals.sha256Hex(stream.readBytes()) }
            }.getOrNull()
        }
    }

    private const val DIGEST_LENGTH = 64
}

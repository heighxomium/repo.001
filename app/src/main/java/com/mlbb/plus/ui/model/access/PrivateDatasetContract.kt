package com.mlbb.plus.ui.model.access

import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

/**
 * The client's copy of the private dataset contract, schema 1.
 *
 * Mirrors `support/scripts/delivery/private_dataset_contract.py` and `support/supabase/functions/_shared/contract.ts`.
 * [PrivateDatasetContractTest] loads `support/scripts/testdata/private-dataset/contract.json` from the
 * repository and asserts this file agrees with the same vectors the other two languages do, so a
 * drift between client, publisher and backend fails a test instead of failing an install.
 *
 * The constants are deliberately duplicated rather than fetched: the backend must be able to
 * reject a request built by an older client, and a client that "asks the server what the limits
 * are" cannot bound its own memory use.
 */
internal object PrivateDatasetContract {
    const val SCHEMA_VERSION = 1

    const val MAX_FILE_BYTES = 8 * 1024 * 1024
    const val MAX_TOTAL_BYTES = 128L * 1024 * 1024
    const val MAX_FILES = 512
    const val MAX_MANIFEST_BYTES = 128 * 1024
    const val MAX_PATH_CHARS = 512
    /** Bound on an access/manifest response so a hostile server cannot exhaust memory. */
    const val MAX_RESPONSE_BYTES = 256 * 1024

    /**
     * The generation id pattern exactly as `support/scripts/testdata/private-dataset/contract.json` spells
     * it, so the vectors can assert it character for character against the Python and TypeScript
     * copies. The anchors are part of the contract text; [Regex] applies them through `matches`.
     */
    const val GENERATION_PATTERN = "^g-[0-9a-f]{32}$"

    private val GENERATION = Regex(GENERATION_PATTERN)
    private val SEGMENT = Regex("[A-Za-z0-9._-]{1,128}")
    private val SHA256 = Regex("[0-9a-f]{64}")

    /** Percent, backslash, URL delimiters and C0/DEL: never legal in a path (contract §3). */
    const val FORBIDDEN_CHARACTERS = "%\\?#"

    class ContractViolation(message: String) : IllegalArgumentException(message)

    fun isAscii(value: String): Boolean = value.all { it.code in 0x00..0x7f }

    fun validateGeneration(generation: String?): String {
        if (generation == null || !GENERATION.matches(generation)) {
            throw ContractViolation("Invalid generation identifier.")
        }
        return generation
    }

    fun validatePath(path: String?): String {
        if (path.isNullOrEmpty() || path.length > MAX_PATH_CHARS) throw ContractViolation("Invalid dataset path.")
        if (!isAscii(path) || path.startsWith("/")) throw ContractViolation("Invalid dataset path.")
        if (path.any { it in FORBIDDEN_CHARACTERS }) throw ContractViolation("Invalid dataset path.")
        if (path.any { it.code < 0x20 || it.code == 0x7f }) throw ContractViolation("Invalid dataset path.")
        path.split('/').forEach { segment ->
            if (!SEGMENT.matches(segment) || segment == "." || segment == "..") {
                throw ContractViolation("Invalid dataset path.")
            }
        }
        return path
    }

    fun validateSha256(digest: String?): String {
        if (digest == null || !SHA256.matches(digest)) throw ContractViolation("Invalid SHA-256 digest.")
        return digest
    }

    fun validateSize(size: Long): Long {
        if (size < 1 || size > MAX_FILE_BYTES) throw ContractViolation("Invalid dataset file size.")
        return size
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(Locale.ROOT, it) }

    /** Builds a Storage object name only from values the contract has already validated. */
    fun objectNameForFile(generation: String, path: String): String =
        "datasets/${validateGeneration(generation)}/files/${validatePath(path)}"

    /** One validated manifest entry. [path] is exactly the string the `/file` route expects. */
    data class Entry(val path: String, val size: Long, val sha256: String)

    data class Manifest(val generation: String, val entries: List<Entry>) {
        val totalBytes: Long get() = entries.sumOf { it.size }

        /**
         * Canonical UTF-8 JSON, byte-identical to the server's `encode_manifest`: sorted keys at
         * both levels, `,`/`:` separators with no spaces, ASCII escapes, and the entries in
         * ascending path order (which [parseManifest] has already enforced).
         *
         * The publisher and the deployment check take the manifest digest over exactly these
         * bytes, so a client that re-serialises differently would compute a different digest and
         * fail to recognise a perfectly good manifest. Only ASCII paths and hex digests reach
         * here, so no escaping subtleties apply.
         */
        fun canonicalJson(): String = buildString {
            append("{\"files\":[")
            entries.forEachIndexed { index, entry ->
                if (index > 0) append(',')
                append("{\"path\":\"").append(entry.path)
                append("\",\"sha256\":\"").append(entry.sha256)
                append("\",\"size\":").append(entry.size)
                append('}')
            }
            append("],\"generation\":\"").append(generation)
            append("\",\"schema_version\":").append(SCHEMA_VERSION)
            append('}')
        }

        fun canonicalBytes(): ByteArray = canonicalJson().toByteArray(Charsets.UTF_8)
    }

    /**
     * Parse a `/manifest` response into a [Manifest]. The generation is pinned by the caller
     * where it already knows one; this checks structure, order, duplicates and every bound.
     */
    fun parseManifest(body: String, expectedGeneration: String? = null): Manifest {
        // The bound is enforced here, not only by the transport: the transport limit protects
        // memory while reading, this one is the contract's own maximum for a manifest body.
        if (body.length > MAX_MANIFEST_BYTES) throw ContractViolation("Manifest exceeds the size limit.")
        // A single trailing newline is permitted (JSON text is a sequence of whitespace); the
        // canonical bytes the publisher writes end with one.
        val text = body.removeSuffix("\n")
        val root = runCatching { JSONObject(text) }.getOrElse { throw ContractViolation("Manifest is not JSON.") }
        val keys = root.keys().asSequence().toSet()
        if (keys != setOf("schema_version", "generation", "files")) {
            throw ContractViolation("Manifest has unexpected fields.")
        }
        if (root.optInt("schema_version", -1) != SCHEMA_VERSION) {
            throw ContractViolation("Unsupported manifest schema version.")
        }
        val generation = validateGeneration(root.optString("generation"))
        if (expectedGeneration != null && generation != expectedGeneration) {
            throw ContractViolation("Manifest generation changed during the update.")
        }
        val files = root.optJSONArray("files") ?: throw ContractViolation("Manifest has no file list.")
        if (files.length() < 1 || files.length() > MAX_FILES) throw ContractViolation("File count out of bounds.")
        val entries = ArrayList<Entry>(files.length())
        val seen = HashSet<String>(files.length())
        var total = 0L
        for (index in 0 until files.length()) {
            val file = files.optJSONObject(index) ?: throw ContractViolation("Malformed manifest entry.")
            if (file.keys().asSequence().toSet() != setOf("path", "size", "sha256")) {
                throw ContractViolation("Manifest entry has unexpected fields.")
            }
            val path = validatePath(file.optString("path"))
            if (!seen.add(path)) throw ContractViolation("Manifest has a duplicate path.")
            val size = validateSize(file.optLong("size", -1))
            total += size
            if (total > MAX_TOTAL_BYTES) throw ContractViolation("Manifest exceeds the aggregate size limit.")
            entries += Entry(path, size, validateSha256(file.optString("sha256")))
        }
        val sortedPaths = seen.sorted()
        if (entries.map { it.path } != sortedPaths) throw ContractViolation("Manifest entries are not ordered by path.")
        return Manifest(generation, entries)
    }

    /**
     * The install set. A generation is only installable when it is EXACTLY this set: no missing,
     * extra or duplicate path (contract §8.1, and the plan's "reject rather than install a
     * partial set" rule). [expected] is `DatasetStore.allPaths`, which
     * support/scripts/validation/validate_assets.py already pins against the bundled assets.
     */
    fun requireExactSet(manifest: Manifest, expected: Collection<String>) {
        val actual = manifest.entries.map { it.path }
        val expectedSorted = expected.sorted()
        if (actual.size != actual.toSet().size) throw ContractViolation("Manifest has a duplicate path.")
        // A duplicated path on the *expected* side is a broken caller, not a broken manifest: it
        // cannot match a manifest that has no duplicates anyway, but saying so directly beats
        // letting it fail as an anonymous set difference later.
        if (expectedSorted.size != expectedSorted.toSet().size) {
            throw ContractViolation("The expected dataset set has a duplicate path.")
        }
        // A set comparison, not a sequence one: the manifest's ordering is already enforced where
        // it is parsed, and this function is about which files are in it. Comparing the sequences
        // made an unsorted-but-identical manifest fail with `missing [], extra []`, which reads as
        // "nothing is wrong" and sends the reader looking in the wrong place.
        if (actual.toSet() == expectedSorted.toSet()) return
        val missing = expectedSorted.filterNot { it in actual }
        val extra = actual.filterNot { it in expectedSorted }
        throw ContractViolation(
            "Generation is not the expected dataset set (missing ${missing.take(3)}, extra ${extra.take(3)})."
        )
    }
}

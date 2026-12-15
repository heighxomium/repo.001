package com.mlbb.plus.ui.model.access

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Kotlin half of the cross-language contract suite (support/docs/temp/temp.rep.1212.md#archive-private-dataset-contract).
 *
 * The vectors are NOT duplicated here: the same `support/scripts/testdata/private-dataset/contract.json`
 * and `manifest.json` drive the Python and the TypeScript suites, so a rule that one language
 * relaxes shows up as a failure in this test rather than as an Android client that accepts a
 * manifest the backend would never have produced.
 *
 * Robolectric is required, not incidental: the module sets `isReturnDefaultValues = true`, so a
 * plain JVM test gets the android.jar `org.json` stub, whose getters return null and would make
 * every assertion here meaningless (a "rejected" manifest that was never parsed).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrivateDatasetContractTest {
    private val root: File by lazy {
        // Gradle runs unit tests with the module directory as the working directory; support an
        // explicit override so a different runner can point at the checkout root.
        val explicit = System.getProperty("mlbb.repoRoot")?.let(::File)
        val candidates = listOfNotNull(
            explicit,
            File("."),
            File(".."),
            File("../..")
        )
        candidates.firstOrNull { File(it, "support/scripts/testdata/private-dataset/contract.json").isFile }
            ?: error("Could not locate support/scripts/testdata/private-dataset/contract.json")
    }

    private val contract: JSONObject by lazy {
        JSONObject(File(root, "support/scripts/testdata/private-dataset/contract.json").readText())
    }

    private val manifestJson: JSONObject by lazy {
        JSONObject(File(root, "support/scripts/testdata/private-dataset/contract.json").readText())
            .getJSONObject("manifest")
    }

    private fun strings(name: String): List<String> =
        contract.getJSONArray(name).let { array -> List(array.length()) { array.getString(it) } }

    @Test
    fun limitsMatchTheSharedVectors() {
        val limits = contract.getJSONObject("limits")
        assertEquals(limits.getLong("max_file_bytes").toInt(), PrivateDatasetContract.MAX_FILE_BYTES)
        assertEquals(limits.getLong("max_total_bytes"), PrivateDatasetContract.MAX_TOTAL_BYTES)
        assertEquals(limits.getInt("max_files"), PrivateDatasetContract.MAX_FILES)
        assertEquals(limits.getLong("max_manifest_bytes").toInt(), PrivateDatasetContract.MAX_MANIFEST_BYTES)
        assertEquals(limits.getInt("max_path_chars"), PrivateDatasetContract.MAX_PATH_CHARS)
    }

    @Test
    fun generationPatternMatchesTheSharedVectors() {
        assertEquals(contract.getString("generation_pattern"), PrivateDatasetContract.GENERATION_PATTERN)
        strings("generation_valid").forEach { generation ->
            assertEquals(generation, PrivateDatasetContract.validateGeneration(generation))
        }
        strings("generation_invalid").forEach { generation ->
            assertViolation("generation $generation") { PrivateDatasetContract.validateGeneration(generation) }
        }
    }

    @Test
    fun pathValidationAcceptsAndRejectsTheSharedVectors() {
        strings("path_valid").forEach { path ->
            assertEquals(path, PrivateDatasetContract.validatePath(path))
        }
        strings("path_invalid").forEach { path ->
            assertViolation("path $path") { PrivateDatasetContract.validatePath(path) }
        }
    }

    @Test
    fun forbiddenCharactersAreRejectedAnywhereInAPath() {
        val forbidden = contract.getJSONArray("forbidden_characters")
        for (index in 0 until forbidden.length()) {
            val character = forbidden.getString(index)
            assertViolation("path containing $character") {
                PrivateDatasetContract.validatePath("catalog/heroes$character.json")
            }
        }
    }

    @Test
    fun generationPrefixesEveryObjectName() {
        val generation = contract.getJSONObject("manifest").getString("generation")
        // Same layout as `private_dataset_contract.object_name_for_file`:
        // datasets/<generation>/files/<path> (the publisher's Storage key).
        assertEquals(
            "datasets/$generation/files/catalog/heroes.json",
            PrivateDatasetContract.objectNameForFile(generation, "catalog/heroes.json")
        )
        assertViolation("traversal") {
            PrivateDatasetContract.objectNameForFile(generation, "../escape.json")
        }
    }

    @Test
    fun theSharedManifestParsesAndRoundTrips() {
        val expected = manifestJson
        val body = File(root, "support/scripts/testdata/private-dataset/manifest.json").readText()
        val manifest = PrivateDatasetContract.parseManifest(body, expected.getString("generation"))
        assertEquals(expected.getString("generation"), manifest.generation)
        assertEquals(expected.getInt("file_count"), manifest.entries.size)
        // Canonical form is what the digest is taken over, so re-serialising must be byte-equal.
        assertEquals(
            expected.getString("canonical_sha256"),
            PrivateDatasetContract.sha256Hex(manifest.canonicalBytes())
        )
    }

    @Test
    fun manifestRequiresTheExactExpectedSet() {
        val expected = manifestJson
        val body = File(root, "support/scripts/testdata/private-dataset/manifest.json").readText()
        val manifest = PrivateDatasetContract.parseManifest(body)
        val paths = manifest.entries.map { it.path }
        PrivateDatasetContract.requireExactSet(manifest, paths)
        assertViolation("missing path") {
            PrivateDatasetContract.requireExactSet(manifest, paths.drop(1))
        }
        assertViolation("extra path") {
            PrivateDatasetContract.requireExactSet(manifest, paths + "catalog/extra.json")
        }
        assertViolation("duplicate expectation") {
            PrivateDatasetContract.requireExactSet(manifest, paths + paths.first())
        }
        // Order is not this function's business: the parser enforces it, and comparing sequences
        // here failed an identical set with `missing [], extra []` -- a message that names no
        // problem at all.
        PrivateDatasetContract.requireExactSet(manifest, paths.reversed())
        assertEquals(expected.getInt("file_count"), manifest.entries.size)
    }

    @Test
    fun aManifestForAnotherGenerationIsRefused() {
        val body = File(root, "support/scripts/testdata/private-dataset/manifest.json").readText()
        assertViolation("pinned generation mismatch") {
            PrivateDatasetContract.parseManifest(body, "g-ffffffffffffffffffffffffffffffff")
        }
    }

    @Test
    fun everyMalformedManifestShapeIsRefused() {
        val body = File(root, "support/scripts/testdata/private-dataset/manifest.json").readText()
        val valid = JSONObject(body)
        val cases = listOf(
            "unknown top-level key" to JSONObject(valid.toString()).put("extra", 1),
            "missing files" to JSONObject(valid.toString()).apply { remove("files") },
            "wrong schema" to JSONObject(valid.toString()).put("schema_version", 2),
            "empty files" to JSONObject(valid.toString()).put("files", org.json.JSONArray()),
            "unknown entry key" to JSONObject(valid.toString()).apply {
                getJSONArray("files").getJSONObject(0).put("mode", "0644")
            },
            "duplicate path" to JSONObject(valid.toString()).apply {
                val files = getJSONArray("files")
                files.put(JSONObject(files.getJSONObject(0).toString()))
            },
            "unsorted paths" to JSONObject(valid.toString()).apply {
                val files = getJSONArray("files")
                val first = files.getJSONObject(0)
                files.put(0, files.getJSONObject(files.length() - 1))
                files.put(files.length() - 1, first)
            },
            "negative size" to JSONObject(valid.toString()).apply {
                getJSONArray("files").getJSONObject(0).put("size", -1)
            },
            "size over the cap" to JSONObject(valid.toString()).apply {
                getJSONArray("files").getJSONObject(0)
                    .put("size", PrivateDatasetContract.MAX_FILE_BYTES + 1L)
            },
            "short digest" to JSONObject(valid.toString()).apply {
                getJSONArray("files").getJSONObject(0).put("sha256", "abc")
            },
            "uppercase digest" to JSONObject(valid.toString()).apply {
                val entry = getJSONArray("files").getJSONObject(0)
                entry.put("sha256", entry.getString("sha256").uppercase())
            },
            "unsafe path" to JSONObject(valid.toString()).apply {
                getJSONArray("files").getJSONObject(0).put("path", "../escape.json")
            }
        )
        cases.forEach { (label, payload) ->
            assertViolation(label) { PrivateDatasetContract.parseManifest(payload.toString()) }
        }
        // The untouched copy must still parse, so the cases above fail for the reason claimed.
        assertNotNull(PrivateDatasetContract.parseManifest(valid.toString()))
    }

    @Test
    fun manifestOverTheByteBudgetIsRefusedBeforeParsing() {
        val body = File(root, "support/scripts/testdata/private-dataset/manifest.json").readText()
        // Comfortably past the bound without allocating megabytes in a unit test.
        val oversized = body + " ".repeat(PrivateDatasetContract.MAX_MANIFEST_BYTES + 1)
        assertViolation("oversized manifest") { PrivateDatasetContract.parseManifest(oversized) }
    }

    private fun assertViolation(label: String, block: () -> Unit) {
        try {
            block()
        } catch (_: PrivateDatasetContract.ContractViolation) {
            return
        } catch (error: Exception) {
            fail("$label threw ${error::class.java.simpleName} instead of a ContractViolation")
            return
        }
        fail("$label was accepted")
    }

    @Test
    fun fixtureFilesMatchTheirRecordedDigests() {
        val body = File(root, "support/scripts/testdata/private-dataset/manifest.json").readText()
        val manifest = PrivateDatasetContract.parseManifest(body)
        manifest.entries.forEach { entry ->
            val file = File(root, "support/scripts/testdata/private-dataset/fixtures/${entry.path}")
            assertTrue("${entry.path} is missing", file.isFile)
            assertEquals("${entry.path} size", entry.size, file.length())
            assertEquals(
                "${entry.path} digest",
                entry.sha256,
                PrivateDatasetContract.sha256Hex(file.readBytes())
            )
            assertFalse(entry.path.startsWith("/"))
        }
    }
}

package com.mlbb.plus.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bundled-data check and the verdict it produces.
 *
 * `BundledAssets.check` exists precisely so this decision can be tested without an APK:
 * [BundledAssets.verify] only reads files and hands them to it. The cases that matter are the
 * quiet ones — an unreadable file must not accuse anyone, and a manifest with nothing usable in
 * it must not read as "intact".
 */
class BundledAssetsTest {

    private val data = "AB".repeat(32)
    private val icon = "CD".repeat(32)

    private val manifest = """
        # sha256  path - generated, do not edit by hand
        $data  data/heroes.json
        $icon  icons/heroes/akai.webp
    """.trimIndent()

    @Test
    fun `manifest lines parse to digest and path`() {
        assertEquals(
            // sha256sum order: the digest first, then the path, exactly as the file is written.
            listOf(data to "data/heroes.json", icon to "icons/heroes/akai.webp"),
            BundledAssets.entries(manifest)
        )
    }

    @Test
    fun `comments blanks and malformed lines are dropped rather than guessed`() {
        val entries = BundledAssets.entries(
            "\n# a comment\nnot a manifest line\n$data  data/heroes.json\nABC  too-short.json\n"
        )
        assertEquals(listOf(data to "data/heroes.json"), entries)
    }

    @Test
    fun `matching digests are intact`() {
        val result = BundledAssets.check(manifest) { path ->
            when (path) {
                "data/heroes.json" -> data
                "icons/heroes/akai.webp" -> icon
                else -> null
            }
        }
        assertEquals(BundledAssets.State.INTACT, result.state)
        assertTrue(result.detail.contains("2"))
    }

    @Test
    fun `a changed file is named`() {
        val result = BundledAssets.check(manifest) { path ->
            when (path) {
                "data/heroes.json" -> data
                "icons/heroes/akai.webp" -> "EF".repeat(32)
                else -> null
            }
        }
        assertEquals(BundledAssets.State.MODIFIED, result.state)
        assertTrue("must name the file that disagreed", result.detail.contains("akai.webp"))
    }

    @Test
    fun `digest comparison ignores case`() {
        val lower = manifest.lowercase()
        val result = BundledAssets.check(lower) { path ->
            when (path) {
                "data/heroes.json" -> data
                "icons/heroes/akai.webp" -> icon
                else -> null
            }
        }
        assertEquals(BundledAssets.State.INTACT, result.state)
    }

    @Test
    fun `an unreadable file is not an accusation`() {
        val result = BundledAssets.check(manifest) { path ->
            if (path == "data/heroes.json") null else icon
        }
        assertEquals(BundledAssets.State.NOT_CHECKED, result.state)
    }

    @Test
    fun `a manifest with nothing usable makes no claim`() {
        assertEquals(BundledAssets.State.NOT_CHECKED, BundledAssets.check("# only a header\n") { data }.state)
    }

    @Test
    fun `edited data outranks the debug and device findings but not a re-signed copy`() {
        val clean = IntegrityPolicy(SignerKind.UPLOAD_KEY, false, false, false, false)
        assertEquals(IntegrityVerdict.DATA_TAMPERED, clean.copy(bundledDataIntact = false).verdict())
        // A debug build cannot be excused either: the files are not the files that shipped.
        assertEquals(
            IntegrityVerdict.DATA_TAMPERED,
            IntegrityPolicy(SignerKind.NON_RELEASE, true, true, true, true)
                .copy(bundledDataIntact = false)
                .verdict()
        )
        // The signer and the package name are stronger findings: they say the whole APK is not ours.
        assertEquals(
            IntegrityVerdict.RESIGNED_BUILD,
            IntegrityPolicy(SignerKind.SIGNING_KEY_MISMATCH, false, false, false, false)
                .copy(bundledDataIntact = false)
                .verdict()
        )
        assertEquals(IntegrityVerdict.VERIFIED, clean.verdict())
    }

    @Test
    fun `the report explains which file disagreed`() {
        val policy = IntegrityPolicy(SignerKind.UPLOAD_KEY, false, false, false, false)
            .copy(bundledDataIntact = false)
        val report = IntegrityReport.from(policy, emptyList(), "data/heroes.json does not match the build manifest")
        assertEquals(IntegrityVerdict.DATA_TAMPERED, report.verdict)
        assertTrue(report.findings.any { it.signal == IntegritySignal.BUNDLED_DATA })
        assertTrue(report.verdict.isBuildFinding)
    }
}

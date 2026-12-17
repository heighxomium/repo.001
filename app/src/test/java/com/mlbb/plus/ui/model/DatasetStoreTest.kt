package com.mlbb.plus.ui.model

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatasetStoreTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before
    fun clearPriorGeneration() {
        java.io.File(app.filesDir, "mlbb-datasets").deleteRecursively()
    }

    @Test
    fun theStoreHasNoPublicDownloadRoute() {
        // The store used to expose commitRefUrl()/rawUrl()/githubRawUrl()/parseCommitSha() and the
        // app fetched dataset bytes from a public CDN with no authentication
        // (support/docs/temp/history.md#archive-private-dataset-contract §8.4). All of that is gone: the only dataset
        // source now is the authenticated PrivateDatasetInstaller. This test states the invariant
        // for the store itself; support/scripts/tests/test_sync_cdn_assets.py asserts it for every client
        // source file, so a reintroduced public route fails the build in Python as well.
        val source = java.io.File(
            "src/main/java/com/mlbb/plus/ui/model/DatasetStore.kt"
        )
        if (!source.isFile) return // a runner with a different working directory; Python covers it
        val text = source.readText()
        listOf(
            "cdn.jsdelivr.net",
            "raw.githubusercontent.com",
            "api.github.com",
            "fun rawUrl",
            "fun commitRefUrl",
            "fun githubRawUrl",
            "fun parseCommitSha"
        ).forEach { forbidden ->
            assertFalse(
                "DatasetStore.kt must not contain a public download route ($forbidden)",
                text.contains(forbidden)
            )
        }
    }

    @Test
    fun versionStatusIncludesAllBundledDatasets() {
        val statuses = DatasetStore.versionStatuses(app)

        assertEquals(DatasetStore.files.map { it.fileName }, statuses.map { it.fileName })
        assertTrue(statuses.all { it.version.isNotBlank() })
        assertTrue(statuses.none { it.isDownloadedOverride })
    }

    @Test
    fun completeValidatedGenerationBecomesActiveAsOneSet() {
        DatasetStore.installGeneration(app, bundledDatasetBytes())

        val statuses = DatasetStore.versionStatuses(app)
        assertEquals(DatasetStore.files.size, statuses.size)
        assertTrue(statuses.all { it.isDownloadedOverride })
        DatasetStore.allPaths.forEach { path ->
            DatasetStore.open(app, path).use { input ->
                assertTrue(input.readBytes().isNotEmpty())
            }
        }
    }

    @Test
    fun legacyRankingGenerationInstalls() {
        val legacy = rankingGeneration { ranking ->
            ranking.getJSONObject("rankings").put("heroes", legacyRows(ranking))
        }

        DatasetStore.installGeneration(app, legacy)
        assertTrue(DatasetStore.versionStatuses(app).all { it.isDownloadedOverride })
    }

    @Test
    fun rankingValidationRejectsInvalidGenerationsWithoutReplacingActiveGeneration() {
        val valid = bundledDatasetBytes()
        DatasetStore.installGeneration(app, valid)
        val activeRanking = DatasetStore.open(app, "heroes/ranking.json").use { it.readBytes() }
        val pointer = java.io.File(app.filesDir, "mlbb-datasets/active-generation")
        val activeGeneration = pointer.readText()

        fun reject(expectedMessage: String, change: (org.json.JSONObject) -> Unit) {
            val failure = runCatching { DatasetStore.installGeneration(app, rankingGeneration(change)) }.exceptionOrNull()
            assertTrue("Expected validation error containing '$expectedMessage', got $failure",
                failure?.message?.contains(expectedMessage) == true)
            assertEquals(activeGeneration, pointer.readText())
            assertTrue(activeRanking.contentEquals(DatasetStore.open(app, "heroes/ranking.json").use { it.readBytes() }))
            assertTrue(DatasetStore.versionStatuses(app).all { it.isDownloadedOverride })
        }

        reject("only 99 snapshot rows carry merged rank fields") { ranking ->
            val rows = ranking.getJSONArray("heroes")
            for (i in 99 until rows.length()) rows.getJSONObject(i).put("compositeRank", 0)
        }
        reject("missing 'heroes'") { ranking -> ranking.getJSONObject("rankings").put("heroes", "not an array") }
        reject("missing 'heroes'") { ranking -> ranking.getJSONObject("rankings").put("heroes", org.json.JSONObject.NULL) }
        reject("unexpectedly small") { ranking ->
            ranking.getJSONObject("rankings").put("heroes", org.json.JSONArray())
        }
        reject("malformed entry") { ranking ->
            ranking.getJSONObject("rankings").put("heroes", legacyRows(ranking).put(0, "not an object"))
        }
        reject("missing or invalid heroId") { ranking ->
            ranking.getJSONObject("rankings").put("heroes", legacyRows(ranking).also { it.getJSONObject(0).put("heroId", 0) })
        }
        reject("duplicate heroId values") { ranking ->
            ranking.getJSONObject("rankings").put("heroes", legacyRows(ranking).also {
                it.getJSONObject(0).put("heroId", it.getJSONObject(1).getInt("heroId"))
            })
        }
        reject("reference an unknown hero id") { ranking ->
            ranking.getJSONObject("rankings").put("heroes", legacyRows(ranking).also { it.getJSONObject(0).put("heroId", 999999) })
        }
    }

    private fun rankingGeneration(change: (org.json.JSONObject) -> Unit): Map<String, ByteArray> {
        val datasets = bundledDatasetBytes().toMutableMap()
        val path = "heroes/ranking.json"
        val ranking = org.json.JSONObject(datasets.getValue(path).toString(Charsets.UTF_8))
        change(ranking)
        datasets[path] = ranking.toString().toByteArray(Charsets.UTF_8)
        return datasets
    }

    private fun legacyRows(ranking: org.json.JSONObject): org.json.JSONArray {
        val rows = ranking.getJSONArray("heroes")
        val legacy = org.json.JSONArray()
        for (i in 0 until rows.length()) legacy.put(org.json.JSONObject().put("heroId", rows.getJSONObject(i).getInt("id")))
        return legacy
    }

    @Test
    fun emptyCatalogueIsRejectedWithoutInstallingAnyDataset() {
        val incomplete = bundledDatasetBytes().toMutableMap()
        val heroes = org.json.JSONObject(incomplete.getValue("catalog/heroes.json").toString(Charsets.UTF_8))
        heroes.put("heroes", org.json.JSONArray())
        incomplete["catalog/heroes.json"] = heroes.toString().toByteArray()

        runCatching { DatasetStore.installGeneration(app, incomplete) }
            .onSuccess { error("An empty hero catalogue must be rejected.") }
        assertTrue(DatasetStore.versionStatuses(app).none { it.isDownloadedOverride })
    }

    @Test
    fun unresolvedBuildReferencesAreRejected() {
        val incompatible = bundledDatasetBytes().toMutableMap()
        val items = org.json.JSONObject(incompatible.getValue("catalog/items.json").toString(Charsets.UTF_8))
        items.getJSONArray("items").getJSONObject(0).put("id", 999999)
        incompatible["catalog/items.json"] = items.toString().toByteArray()

        runCatching { DatasetStore.installGeneration(app, incompatible) }
            .onSuccess { error("An unresolved hero build item must be rejected.") }
        assertTrue(DatasetStore.versionStatuses(app).none { it.isDownloadedOverride })
    }

    @Test
    fun unverifiedMultiQuantityBuildComponentIsRejected() {
        // The Usage/Build Path UI shows "xN" only for verified counts; an override that
        // claims 2 copies without verification is a fabricated recipe and must not install.
        val incompatible = buildPathGeneration { row ->
            row.put(
                "buildComponents",
                org.json.JSONArray().put(
                    org.json.JSONObject().put("id", 1106).put("quantity", 2).put("quantityVerified", false)
                )
            )
        }

        val failure = runCatching { DatasetStore.installGeneration(app, incompatible) }.exceptionOrNull()
        assertTrue(
            "Expected the unverified quantity to be rejected, got $failure",
            failure?.message?.contains("unverified component quantity") == true
        )
        assertTrue(DatasetStore.versionStatuses(app).none { it.isDownloadedOverride })
    }

    @Test
    fun unknownBuildComponentIdIsRejected() {
        val incompatible = buildPathGeneration { row ->
            row.put(
                "buildComponents",
                org.json.JSONArray().put(
                    org.json.JSONObject().put("id", 999999).put("quantity", 1).put("quantityVerified", false)
                )
            )
        }

        val failure = runCatching { DatasetStore.installGeneration(app, incompatible) }.exceptionOrNull()
        assertTrue(
            "Expected the unknown component id to be rejected, got $failure",
            failure?.message?.contains("unknown component item 999999") == true
        )
        assertTrue(DatasetStore.versionStatuses(app).none { it.isDownloadedOverride })
    }

    private fun buildPathGeneration(change: (org.json.JSONObject) -> Unit): Map<String, ByteArray> {
        val datasets = bundledDatasetBytes().toMutableMap()
        val path = "items/buildpath.json"
        val document = org.json.JSONObject(datasets.getValue(path).toString(Charsets.UTF_8))
        val row = document.getJSONArray("items").getJSONObject(0)
        change(row)
        datasets[path] = document.toString().toByteArray(Charsets.UTF_8)
        return datasets
    }

    @Test
    fun mismatchedCataloguePatchVersionsAreRejected() {
        val incompatible = bundledDatasetBytes().toMutableMap()
        val items = org.json.JSONObject(incompatible.getValue("catalog/items.json").toString(Charsets.UTF_8))
        items.put("version", "2.2.24-buildtree-test")
        incompatible["catalog/items.json"] = items.toString().toByteArray()

        runCatching { DatasetStore.installGeneration(app, incompatible) }
            .onSuccess { error("Catalogues for different patches must not be mixed.") }
        assertTrue(DatasetStore.versionStatuses(app).none { it.isDownloadedOverride })
    }

    @Test
    fun staleSavedOverrideDoesNotShadowNewerBundledAsset() {
        val older = bundledDatasetBytes().toMutableMap()
        val roam = org.json.JSONObject(older.getValue("guides/roam/meta.json").toString(Charsets.UTF_8))
        roam.getJSONObject("meta").put("updated", "2020-01-01")
        older["guides/roam/meta.json"] = roam.toString().toByteArray()
        DatasetStore.installGeneration(app, older)

        val roamStatus = DatasetStore.versionStatuses(app).single { it.fileName == "roam_guide.json" }
        assertFalse(roamStatus.isDownloadedOverride)
        assertEquals("2026-12-04", roamStatus.updated)
    }

    @Test
    fun staleSidecarFallsBackToTheWholeGroup() {
        val mutated = bundledDatasetBytes().toMutableMap()
        val build = org.json.JSONObject(mutated.getValue("heroes/build.json").toString(Charsets.UTF_8))
        build.put("updated", "2020-01-01")
        mutated["heroes/build.json"] = build.toString().toByteArray()
        DatasetStore.installGeneration(app, mutated)

        // One stale sidecar makes the whole heroes group read bundled bytes — never a mix
        // of an installed catalogue with a bundled sidecar (or the reverse).
        val heroesStatus = DatasetStore.versionStatuses(app).single { it.fileName == "heroes.json" }
        assertFalse(heroesStatus.isDownloadedOverride)
        assertEquals("2026-11-23", heroesStatus.updated)
        assertTrue(
            app.assets.open("catalog/heroes.json").use { it.readBytes() }
                .contentEquals(DatasetStore.open(app, "catalog/heroes.json").use { it.readBytes() })
        )

        // Groups whose files are all still current keep serving their installed override.
        val itemsStatus = DatasetStore.versionStatuses(app).single { it.fileName == "items.json" }
        assertTrue(itemsStatus.isDownloadedOverride)
    }

    @Test
    fun rollbackCanReplaceNewerInstalledGenerationWhenNotOlderThanBundle() {
        val path = "guides/roam/meta.json"
        fun generation(date: String) = bundledDatasetBytes().toMutableMap().apply {
            val meta = org.json.JSONObject(getValue(path).toString(Charsets.UTF_8))
            meta.getJSONObject("meta").put("updated", date)
            put(path, meta.toString().toByteArray())
        }
        val newer = generation("2099-01-01")
        val previous = generation("2098-01-01")
        assertEquals(newer.getValue(path).size, previous.getValue(path).size)
        fun pinActiveFileTime() {
            val root = File(app.filesDir, "mlbb-datasets")
            val active = File(root, "active-generation").readText().trim()
            assertTrue(File(root, "$active/$path").setLastModified(1_700_000_000_000L))
        }
        DatasetStore.installGeneration(app, newer)
        pinActiveFileTime()
        assertEquals("2099-01-01", DatasetStore.versionStatuses(app).single { it.fileName == "roam_guide.json" }.updated)

        DatasetStore.installGeneration(app, previous)
        pinActiveFileTime() // same length and timestamp must still miss the status cache
        val rolledBack = DatasetStore.versionStatuses(app).single { it.fileName == "roam_guide.json" }
        assertTrue(rolledBack.isDownloadedOverride)
        assertEquals("2098-01-01", rolledBack.updated)
    }

    @Test
    fun invalidDatasetDoesNotReplaceActiveGeneration() {
        DatasetStore.installGeneration(app, bundledDatasetBytes())
        val before = DatasetStore.versionStatuses(app).map { it.version }
        val invalid = bundledDatasetBytes().toMutableMap().apply {
            put("catalog/items.json", "not-json".toByteArray())
        }

        runCatching { DatasetStore.installGeneration(app, invalid) }
            .onSuccess { error("Invalid JSON must not be installed.") }

        assertEquals(before, DatasetStore.versionStatuses(app).map { it.version })
        assertTrue(DatasetStore.versionStatuses(app).all { it.isDownloadedOverride })
    }

    @Test
    fun legacyAcademySidecarWithoutOptionalEnrichmentParsesWithDocumentedDefaults() {
        val datasets = bundledDatasetBytes().toMutableMap()
        val path = "heroes/academy.json"
        val academy = org.json.JSONObject(datasets.getValue(path).toString(Charsets.UTF_8))
        val hero = academy.getJSONArray("heroes").let { rows ->
            (0 until rows.length()).map { rows.getJSONObject(it) }.first { it.getInt("id") == 1 }
        }
        // Older generations predate these enrichment keys; null appears in partially generated
        // legacy rows. Both forms must stay absent-safe at the model boundary.
        listOf("academyLanes", "builds", "durationWinRate").forEach { key -> hero.remove(key) }
        hero.put("durationTotalWinRate", org.json.JSONObject.NULL)
        hero.put("durationLane", org.json.JSONObject.NULL)
        datasets[path] = academy.toString().toByteArray(Charsets.UTF_8)

        DatasetStore.installGeneration(app, datasets)
        val loadedHeroes = JsonLoader.loadHeroes(app)
        val loaded = loadedHeroes.single { it.id == 1 }

        assertTrue(loadedHeroes.size >= 100)
        assertTrue(loaded.academyLanes.isEmpty())
        assertTrue(loaded.academyBuilds.isEmpty())
        assertTrue(loaded.durationWinRate.isEmpty())
        assertEquals(null, loaded.durationTotalWinRate)
        assertEquals("", loaded.durationLane)
    }

    @Test
    fun activeGenerationPointerFallsBackToBundledFilesWhenAbsent() {
        val statuses = DatasetStore.versionStatuses(app)
        assertFalse(statuses.any { it.isDownloadedOverride })
    }

    /**
     * A generation written before the collapse to one canonical spelling per relation must
     * still load: the legacy list names (`goodAgainst` / `badAgainst` / `goodWith` /
     * `bestPartners`) fold into `counters` / `counteredBy` / `synergies` while parsing, so
     * an installed override — or an older generation mirrored to the CDN — cannot empty the
     * Matchups tab. The Hero record no longer has fields for the second spelling, so there
     * is nothing left to keep in sync (support/docs/main/data.md §3).
     */
    @Test
    fun aLegacyRelationSpellingGenerationFoldsIntoTheCanonicalFields() {
        val canonical = JsonLoader.loadHeroes(app).associate { it.id to listOf(it.counters, it.counteredBy, it.synergies) }
        assertTrue("fixture: the bundled generation carries relations", canonical.values.any { it[0].isNotEmpty() })

        val datasets = bundledDatasetBytes().toMutableMap()
        val path = "heroes/synergies.json"
        val synergies = org.json.JSONObject(datasets.getValue(path).toString(Charsets.UTF_8))
        val rows = synergies.getJSONArray("heroes")
        var rewritten = 0
        for (index in 0 until rows.length()) {
            val row = rows.getJSONObject(index)
            if (!row.has("counters")) continue
            row.put("goodAgainst", row.getJSONArray("counters")).remove("counters")
            row.put("badAgainst", row.getJSONArray("counteredBy")).remove("counteredBy")
            row.put("goodWith", row.getJSONArray("synergies")).remove("synergies")
            rewritten++
        }
        assertTrue("fixture: the bundled sidecar writes the canonical spellings", rewritten > 0)
        datasets[path] = synergies.toString().toByteArray(Charsets.UTF_8)

        DatasetStore.installGeneration(app, datasets)
        // Prove the read below comes from the installed override, not the bundled asset.
        assertTrue(DatasetStore.versionStatuses(app).all { it.isDownloadedOverride })

        val folded = JsonLoader.loadHeroes(app).associate { it.id to listOf(it.counters, it.counteredBy, it.synergies) }
        assertEquals(canonical, folded)
    }

    @Test
    fun openThrowsWithoutFallbackWhenNoGenerationIsInstalled() {
        val previous = DatasetStore.allowBundledFallback
        DatasetStore.setAllowBundledFallbackForTest(false)
        try {
            assertFalse(DatasetStore.hasInstalledGeneration(app))
            assertTrue(DatasetStore.versionStatuses(app).isEmpty())
            val failure = runCatching {
                DatasetStore.open(app, "catalog/heroes.json").close()
            }.exceptionOrNull()
            assertTrue(
                "Expected FileNotFoundException when bundled fallback is disabled, got $failure",
                failure is java.io.FileNotFoundException
            )
        } finally {
            DatasetStore.setAllowBundledFallbackForTest(previous)
        }
    }

    @Test
    fun installedGenerationLoadsWithoutBundledTwinWhenFallbackDisabled() {
        val older = bundledDatasetBytes().toMutableMap()
        val roam = org.json.JSONObject(older.getValue("guides/roam/meta.json").toString(Charsets.UTF_8))
        roam.getJSONObject("meta").put("updated", "2020-01-01")
        older["guides/roam/meta.json"] = roam.toString().toByteArray()
        DatasetStore.installGeneration(app, older)

        val previous = DatasetStore.allowBundledFallback
        DatasetStore.setAllowBundledFallbackForTest(false)
        try {
            assertTrue(DatasetStore.hasInstalledGeneration(app))
            assertTrue(DatasetStore.versionStatuses(app).all { it.isDownloadedOverride })
            val roamStatus = DatasetStore.versionStatuses(app).single { it.fileName == "roam_guide.json" }
            assertEquals("2020-01-01", roamStatus.updated)
            DatasetStore.open(app, "catalog/heroes.json").use { input ->
                assertTrue(input.readBytes().isNotEmpty())
            }
        } finally {
            DatasetStore.setAllowBundledFallbackForTest(previous)
        }
    }

    private fun bundledDatasetBytes(): Map<String, ByteArray> = DatasetStore.allPaths.associate { path ->
        path to app.assets.open(path).use { it.readBytes() }
    }
}

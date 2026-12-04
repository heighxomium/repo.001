package com.mlbb.plus.ui.model

import android.app.Application
import androidx.test.core.app.ApplicationProvider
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
    fun allDatasetEndpointsUseCanonicalHttpsRawFiles() {
        assertEquals(DatasetStore.files.size, DatasetStore.files.map { it.fileName }.distinct().size)
        assertTrue(DatasetStore.files.all { file ->
            DatasetStore.rawUrl(file.fileName).startsWith("https://raw.githubusercontent.com/heighxomium/repo.001/main/app/src/main/assets/")
        })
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
        DatasetStore.files.forEach { descriptor ->
            DatasetStore.open(app, descriptor.fileName).use { input ->
                assertTrue(input.readBytes().isNotEmpty())
            }
        }
    }

    @Test
    fun staleSavedOverrideDoesNotShadowNewerBundledAsset() {
        val older = bundledDatasetBytes().toMutableMap()
        val roam = org.json.JSONObject(older.getValue("roam_guide.json").toString(Charsets.UTF_8))
        roam.getJSONObject("meta").put("updated", "2020-01-01")
        older["roam_guide.json"] = roam.toString().toByteArray()
        DatasetStore.installGeneration(app, older)

        val roamStatus = DatasetStore.versionStatuses(app).single { it.fileName == "roam_guide.json" }
        assertFalse(roamStatus.isDownloadedOverride)
        assertEquals("2026-12-04", roamStatus.updated)
    }

    @Test
    fun olderRemoteDatasetIsRejectedBeforeInstall() {
        val older = bundledDatasetBytes().toMutableMap()
        val roam = org.json.JSONObject(older.getValue("roam_guide.json").toString(Charsets.UTF_8))
        roam.getJSONObject("meta").put("updated", "2020-01-01")
        older["roam_guide.json"] = roam.toString().toByteArray()

        runCatching { DatasetStore.requireNotOlderThanInstalled(app, older) }
            .onSuccess { error("A dated source rollback must be rejected.") }
        assertTrue(DatasetStore.versionStatuses(app).none { it.isDownloadedOverride })
    }

    @Test
    fun invalidDatasetDoesNotReplaceActiveGeneration() {
        DatasetStore.installGeneration(app, bundledDatasetBytes())
        val before = DatasetStore.versionStatuses(app).map { it.version }
        val invalid = bundledDatasetBytes().toMutableMap().apply {
            put("items.json", "not-json".toByteArray())
        }

        runCatching { DatasetStore.installGeneration(app, invalid) }
            .onSuccess { error("Invalid JSON must not be installed.") }

        assertEquals(before, DatasetStore.versionStatuses(app).map { it.version })
        assertTrue(DatasetStore.versionStatuses(app).all { it.isDownloadedOverride })
    }

    @Test
    fun activeGenerationPointerFallsBackToBundledFilesWhenAbsent() {
        val statuses = DatasetStore.versionStatuses(app)
        assertFalse(statuses.any { it.isDownloadedOverride })
    }

    private fun bundledDatasetBytes(): Map<String, ByteArray> = DatasetStore.files.associate { file ->
        file.fileName to app.assets.open(file.fileName).use { it.readBytes() }
    }
}

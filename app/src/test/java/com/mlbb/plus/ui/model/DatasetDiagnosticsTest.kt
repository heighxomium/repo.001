package com.mlbb.plus.ui.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The loader's report of what it could not use (`DatasetDiagnostics.kt`).
 *
 * Toleration is unchanged — a malformed record is still skipped and optional enrichment still
 * falls back to its documented default — but a skip is now a named fact instead of a short list
 * nobody can explain. The validated bundled generation must report nothing at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatasetDiagnosticsTest {

    private lateinit var context: Context
    private lateinit var snapshot: GameDataSnapshot

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        snapshot = loadBundledSnapshot(context)
    }

    @Test
    fun theBundledGenerationSkipsNothing() {
        assertTrue(
            "expected no loader issues, got: ${snapshot.diagnostics.issues.map { it.line }}",
            snapshot.diagnostics.isEmpty
        )
        assertEquals(0, snapshot.diagnostics.issueCount)
        assertEquals("no skipped records", snapshot.diagnostics.summary)
        assertEquals(DatasetDiagnostics.EMPTY, snapshot.diagnostics)
        // The snapshot still carries every record the catalogue publishes, indexed once each.
        assertTrue(snapshot.heroes.isNotEmpty())
        assertTrue(snapshot.items.isNotEmpty())
        assertEquals(snapshot.heroes.size, snapshot.heroesById.size)
        assertEquals(snapshot.items.size, snapshot.itemsById.size)
    }

    @Test
    fun aSkippedRecordNamesTheFileTheRecordAndTheContractThatFailed() {
        val noIdentity = RequiredFields.identityIssue("catalog/heroes.json", 0, "")
        assertNotNull(noIdentity)
        assertEquals("catalog/heroes.json", noIdentity!!.source)
        assertEquals("record", noIdentity.subject)
        assertEquals(RequiredFields.ID, noIdentity.field)
        assertEquals("catalog/heroes.json — record (id): no id and no name; skipped", noIdentity.line)

        val noId = RequiredFields.identityIssue("catalog/items.json", -3, "Dagger")
        assertEquals(RequiredFields.ID, noId!!.field)
        assertEquals("Dagger", noId.subject)

        val noName = RequiredFields.identityIssue("catalog/items.json", 2008, "   ")
        assertEquals(RequiredFields.NAME, noName!!.field)
        assertEquals("id 2008", noName.subject)

        assertNull(
            "a usable record must not be reported",
            RequiredFields.identityIssue("catalog/items.json", 2008, "Ice Queen Wand")
        )
    }

    @Test
    fun theCollectorReportsEveryFailureKindAndSummarisesThem() {
        val collector = DatasetDiagnosticsCollector()
        collector.recordFileFailure("patches/latest.json", IllegalStateException("malformed json"))
        collector.recordRecordFailure("catalog/heroes.json", "index 3", RuntimeException("boom"))
        collector.recordUnmatchedSidecarRow("heroes/ranking.json", "heroes", 999)
        collector.recordSkippedRecord("catalog/items.json", 0, "No id")

        val diagnostics = collector.toDiagnostics()
        assertEquals(4, diagnostics.issueCount)
        assertEquals(
            listOf(
                "patches/latest.json",
                "catalog/heroes.json",
                "heroes/ranking.json",
                "catalog/items.json"
            ),
            diagnostics.sources
        )
        assertEquals(1, diagnostics.forSource("catalog/items.json").size)
        assertEquals(0, diagnostics.forSource("catalog/heroes.json").count { it.field == "file" })
        assertEquals("4 skipped across 4 files", diagnostics.summary)
        assertTrue(diagnostics.issues.any { it.field == "file" && it.detail == "malformed json" })
        assertTrue(diagnostics.issues.any { it.field == "parse" && it.detail == "boom" })
        assertTrue(diagnostics.issues.any { it.field == "sidecar" && it.subject == "id 999" })

        // The published report is immutable: recording afterwards cannot change what a reader saw.
        collector.recordFileFailure("academy/reference.json", RuntimeException("late"))
        assertEquals(4, diagnostics.issueCount)
        assertEquals(5, collector.toDiagnostics().issueCount)
    }

    @Test
    fun oneSourceSummarisesDifferentlyFromSeveral() {
        val collector = DatasetDiagnosticsCollector()
        collector.recordSkippedRecord("catalog/heroes.json", 0, "No id")
        collector.recordSkippedRecord("catalog/heroes.json", 0, "Also no id")
        assertEquals("2 skipped in catalog/heroes.json", collector.toDiagnostics().summary)
    }

    @Test
    fun aFailureWithoutAMessageStillReportsItsType() {
        val collector = DatasetDiagnosticsCollector()
        collector.recordFileFailure("catalog/heroes.json", RuntimeException())
        val issue = collector.toDiagnostics().issues.single()
        assertEquals("RuntimeException", issue.detail)
    }

    @Test
    fun theDiscardingCollectorKeepsReadersUsableWithoutAReport() {
        val discard = DatasetDiagnosticsCollector.DISCARD
        discard.recordFileFailure("catalog/heroes.json", RuntimeException("boom"))
        discard.recordSkippedRecord("catalog/items.json", 0, "")
        discard.recordUnmatchedSidecarRow("heroes/ranking.json", "heroes", 1)
        assertTrue(discard.toDiagnostics().isEmpty)
    }
}

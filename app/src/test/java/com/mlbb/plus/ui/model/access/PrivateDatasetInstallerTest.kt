package com.mlbb.plus.ui.model.access

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The installer's guarantees, with a fake transport and a recording store.
 *
 * Robolectric supplies a real `filesDir` so the staging-directory behaviour (created, then always
 * removed) is exercised on a filesystem; the [DatasetStore] semantic validation is replaced by a
 * recorder because it needs the real bundled assets, which this layer must not depend on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrivateDatasetInstallerTest {
    private lateinit var context: Context
    private lateinit var transport: FakeTransport
    private lateinit var store: RecordingStore
    private var approved = true
    private var token: String? = "token-abc"

    private val generation = "g-0123456789abcdef0123456789abcdef"
    private val paths = listOf("a/one.json", "b/two.json", "c/three.json")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        transport = FakeTransport(generation, paths)
        store = RecordingStore(paths)
        File(context.filesDir, "mlbb-dataset-staging").deleteRecursively()
    }

    @After
    fun tearDown() {
        File(context.filesDir, "mlbb-dataset-staging").deleteRecursively()
    }

    private fun installer() = PrivateDatasetInstaller(transport, store).apply {
        bindSession(token = { this@PrivateDatasetInstallerTest.token }, approvalIsCurrent = { approved })
    }

    @Test
    fun aCompleteVerifiedGenerationIsInstalled() = runTest {
        val outcome = installer().update(context)
        assertTrue("expected Installed, got $outcome", outcome is InstallOutcome.Installed)
        outcome as InstallOutcome.Installed
        assertEquals(generation, outcome.generation)
        assertEquals(paths.size, outcome.files)
        assertEquals(paths.toSet(), store.installed.keys)
        // Every path exactly once -- order is no longer meaningful, because requests overlap.
        assertEquals(paths.size, transport.requestedPaths.size)
        assertEquals(paths.toSet(), transport.requestedPaths.toSet())
        // Every request used the same pinned generation.
        assertEquals(setOf(generation), transport.requestedGenerations.toSet())
    }

    @Test
    fun stagingIsRemovedAfterASuccessfulInstall() = runTest {
        installer().update(context)
        assertFalse(File(context.filesDir, "mlbb-dataset-staging").exists())
    }

    @Test
    fun stagingIsRemovedAfterAFailureToo() = runTest {
        transport.failPath = "b/two.json"
        val outcome = installer().update(context)
        assertTrue(outcome is InstallOutcome.Failed)
        assertFalse("a failed download must not leave a partial staging tree", File(context.filesDir, "mlbb-dataset-staging").exists())
        assertTrue(store.installed.isEmpty())
    }

    @Test
    fun withoutATokenNothingIsDownloaded() = runTest {
        token = null
        val outcome = installer().update(context)
        assertTrue(outcome is InstallOutcome.Unavailable)
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun withoutACurrentApprovalNothingIsDownloaded() = runTest {
        approved = false
        val outcome = installer().update(context)
        assertEquals(InstallOutcome.Failed("approval is not current"), outcome)
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun aWrongDigestAbortsTheWholeInstall() = runTest {
        transport.corruptPath = "c/three.json"
        val outcome = installer().update(context)
        assertTrue("expected Failed, got $outcome", outcome is InstallOutcome.Failed)
        assertTrue(store.installed.isEmpty())
    }

    @Test
    fun aShortBodyAbortsTheWholeInstall() = runTest {
        transport.shortBodyPath = "a/one.json"
        val outcome = installer().update(context)
        assertTrue(outcome is InstallOutcome.Failed)
        assertTrue(store.installed.isEmpty())
    }

    @Test
    fun aBodyLongerThanDeclaredAbortsImmediately() = runTest {
        transport.oversizedPath = "a/one.json"
        val outcome = installer().update(context)
        assertTrue(outcome is InstallOutcome.Failed)
        assertTrue(store.installed.isEmpty())
    }

    @Test
    fun anUnexpectedPathInTheManifestIsRefusedBeforeAnyDownload() = runTest {
        transport.manifestPaths = paths + "catalog/extra.json"
        val outcome = installer().update(context)
        assertTrue("expected Failed, got $outcome", outcome is InstallOutcome.Failed)
        assertTrue("no file request may be made", transport.requestedPaths.isEmpty())
        assertTrue(store.installed.isEmpty())
    }

    @Test
    fun aMissingPathInTheManifestIsRefusedBeforeAnyDownload() = runTest {
        transport.manifestPaths = paths.drop(1)
        val outcome = installer().update(context)
        assertTrue(outcome is InstallOutcome.Failed)
        assertTrue(transport.requestedPaths.isEmpty())
    }

    @Test
    fun notApprovedAndRevokedAreDistinguished() = runTest {
        transport.manifestFailure = ManifestResponse.NotApproved
        assertTrue(installer().update(context) is InstallOutcome.Denied)
        transport.manifestFailure = ManifestResponse.Revoked
        val revoked = installer().update(context) as InstallOutcome.Denied
        assertTrue(revoked.revoked)
        // Only the revoked branch may be acted on destructively.
        transport.manifestFailure = ManifestResponse.NotApproved
        assertFalse((installer().update(context) as InstallOutcome.Denied).revoked)
    }

    @Test
    fun anApprovalThatLapsesMidTransferStopsBeforeTheNextWindow() = runTest {
        // A window is deliberately pinned to two files here, so the boundary is observable: the
        // approval lapses while the first window is in flight, and the second window never starts.
        val many = listOf("w/one.json", "w/two.json", "w/three.json", "w/four.json")
        val windowedTransport = FakeTransport(generation, many)
        val windowedStore = RecordingStore(many)
        val installer = PrivateDatasetInstaller(
            windowedTransport,
            windowedStore,
            maxParallelFiles = 2
        ).apply {
            bindSession(token = { this@PrivateDatasetInstallerTest.token }, approvalIsCurrent = { approved })
        }
        windowedTransport.beforeFile = { path -> if (path == "w/two.json") approved = false }
        val outcome = installer.update(context)
        assertEquals(InstallOutcome.Failed("approval expired during the transfer"), outcome)
        assertTrue(windowedStore.installed.isEmpty())
        assertFalse("the second window must not start", windowedTransport.requestedPaths.contains("w/three.json"))
        assertFalse(windowedTransport.requestedPaths.contains("w/four.json"))
    }

    @Test
    fun filesAreFetchedInWindowsInsteadOfOneAtATime() = runTest {
        val inFlight = AtomicInteger()
        val peak = AtomicInteger()
        transport.beforeFile = {
            val current = inFlight.incrementAndGet()
            peak.accumulateAndGet(current) { seen, candidate -> maxOf(seen, candidate) }
            // Hold the request open long enough for a sibling to overlap it. A sequential
            // installer would never see a peak above one.
            Thread.sleep(25)
        }
        transport.afterFile = { inFlight.decrementAndGet() }
        val outcome = installer().update(context)
        assertTrue("expected Installed, got $outcome", outcome is InstallOutcome.Installed)
        assertTrue("expected overlapping requests, peak was ${peak.get()}", peak.get() >= 2)
    }

    @Test
    fun aRefusalInOneWindowStillEndsTheUpdateAsADenial() = runTest {
        transport.deniedPath = "b/two.json"
        val outcome = installer().update(context)
        assertTrue("expected Denied, got $outcome", outcome is InstallOutcome.Denied)
        assertTrue(store.installed.isEmpty())
    }

    @Test
    fun aZeroWindowIsRefusedAtConstruction() {
        assertFalse(
            runCatching { PrivateDatasetInstaller(transport, store, maxParallelFiles = 0) }.isSuccess
        )
    }

    @Test
    fun anApprovalThatLapsesBeforeTheInstallStopsIt() = runTest {
        val installer = installer()
        transport.beforeFile = { path -> if (path == "c/three.json") approved = false }
        transport.afterFile = { approved = false }
        val outcome = installer.update(context)
        assertTrue("expected Failed, got $outcome", outcome is InstallOutcome.Failed)
        assertTrue("nothing may be installed without a current approval", store.installed.isEmpty())
    }

    @Test
    fun aTransportFailureNeverInstallsAPartialSet() = runTest {
        transport.failPath = "a/one.json"
        val outcome = installer().update(context)
        assertTrue(outcome is InstallOutcome.Failed)
        assertTrue(store.installed.isEmpty())
    }

    // --- what the install reports -----------------------------------------------------------------

    @Test
    fun everyFileIsReportedInManifestOrderWithItsSizeAndDuration() = runTest {
        val events = mutableListOf<InstallProgress>()
        installer().update(context) { events += it }

        val started = events.first()
        assertTrue("expected Started first, got $started", started is InstallProgress.Started)
        started as InstallProgress.Started
        assertEquals(generation, started.generation)
        assertEquals(paths.size, started.files)
        assertTrue("declared bytes must be reported", started.bytes > 0)

        val files = events.drop(1).filterIsInstance<InstallProgress.FileDone>()
        assertEquals(paths, files.map { it.path })
        assertEquals(listOf(1, 2, 3), files.map { it.done })
        assertEquals(setOf(paths.size), files.map { it.total }.toSet())
        assertTrue("a clean run reports no reasons, got ${files.map { it.reason }}", files.all { it.reason == null })
        assertTrue("every file must cost a measurable duration", files.all { it.millis >= 0 })
        assertTrue("every file must report its declared size", files.all { it.bytes > 0 })
    }

    @Test
    fun aFailureIsReportedAgainstTheFileItHappenedTo() = runTest {
        transport.corruptPath = "c/three.json"
        val events = mutableListOf<InstallProgress>()
        installer().update(context) { events += it }

        val files = events.filterIsInstance<InstallProgress.FileDone>()
        val failed = files.single { it.reason != null }
        assertEquals("c/three.json", failed.path)
        assertEquals(3, failed.done)
        // The rest of the window still reports: a log that stops mid-window is a log nobody trusts.
        assertEquals(paths, files.map { it.path })
        assertTrue(files.filter { it.path != "c/three.json" }.all { it.reason == null })
    }

    @Test
    fun anImpossibleManifestReportsNothingAtAll() = runTest {
        transport.manifestPaths = paths + "catalog/extra.json"
        val events = mutableListOf<InstallProgress>()
        installer().update(context) { events += it }
        assertTrue("nothing may be reported before the contract holds: $events", events.isEmpty())
    }

    // ---------------------------------------------------------------------------------------

    /** Records what reached the store so a test can assert nothing was installed. */
    private class RecordingStore(private val expected: List<String>) : DatasetStoreOperations {
        var installed: Map<String, ByteArray> = emptyMap()
        override fun expectedPaths(): List<String> = expected

        /** Reads what the installer staged on disk -- the install path never hands over bytes. */
        override fun installGeneration(context: Context, stagedDirectory: File) {
            installed = stagedDirectory.walkTopDown()
                .filter { it.isFile }
                .associate { it.relativeTo(stagedDirectory).invariantSeparatorsPath to it.readBytes() }
        }
    }

    /** Fake transport: serves the manifest and bodies the test corrupts on demand. */
    private class FakeTransport(generation: String, paths: List<String>) : DatasetTransport {
        var manifestPaths: List<String> = paths
        var manifestFailure: ManifestResponse? = null
        var failPath: String? = null
        var corruptPath: String? = null
        var shortBodyPath: String? = null
        var oversizedPath: String? = null
        var beforeFile: (String) -> Unit = {}
        var afterFile: () -> Unit = {}
        var deniedPath: String? = null

        // Windows mean several requests at once, so these recorders have to tolerate concurrent
        // writers; a plain MutableList would lose entries or throw.
        val calls = CopyOnWriteArrayList<String>()
        val requestedPaths = CopyOnWriteArrayList<String>()
        val requestedGenerations = CopyOnWriteArrayList<String>()

        private val generation = generation
        private val bodies: Map<String, ByteArray> = paths.associateWith { path ->
            "{\"path\":\"$path\"}".toByteArray()
        }

        override fun access(token: String): AccessResponse {
            calls += "access"
            return AccessResponse.Approved(200)
        }

        override fun manifest(token: String): ManifestResponse {
            calls += "manifest"
            manifestFailure?.let { return it }
            val entries = manifestPaths.map { path ->
                val body = bodyFor(path)
                PrivateDatasetContract.Entry(path, body.size.toLong(), sha256(body))
            }
            val manifest = PrivateDatasetContract.Manifest(generation, entries)
            return ManifestResponse.Ok(manifest, manifest.canonicalJson())
        }

        override fun openFile(token: String, generation: String, path: String, expectedSize: Long): FileResponse {
            calls += "file:$path"
            requestedPaths += path
            requestedGenerations += generation
            beforeFile(path)
            if (path == deniedPath) return FileResponse.Denied(revoked = false)
            if (path == failPath) return FileResponse.Unavailable("boom")
            return try {
                var bytes = bodyFor(path)
                if (path == corruptPath) {
                    bytes = bytes.copyOf().also { it[0] = 'X'.code.toByte() }
                } else if (path == shortBodyPath) {
                    bytes = bytes.copyOf(bytes.size - 1)
                } else if (path == oversizedPath) {
                    bytes = bytes + byteArrayOf('x'.code.toByte())
                }
                FileResponse.Bytes(sha256(bodyFor(path)), bytes.size.toLong(), ByteArrayInputStream(bytes))
            } finally {
                afterFile()
            }
        }

        /** A body for any path, including one the manifest advertises but the expected set lacks. */
        private fun bodyFor(path: String): ByteArray = bodies[path] ?: "{\"path\":\"$path\"}".toByteArray()

        private fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

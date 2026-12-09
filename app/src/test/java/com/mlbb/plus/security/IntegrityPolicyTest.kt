package com.mlbb.plus.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameDataSummary
import com.mlbb.plus.ui.model.GameDataAppStateProvider
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.viewmodel.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IntegrityPolicyTest {

    private val emptyDataProvider = object : GameDataAppStateProvider {
        override fun currentSummary() = GameDataSummary(false, 0, 0, "")
        override fun currentGuides() = emptyMap<String, GuideFile>()
    }

    // The real SHA-256 of the committed test certificate, as embedded by
    // app/build.gradle.kts. Lower-case input must still match (hex compare is case-insensitive).
    private val testKey = "0DFB2D3FE15F6FB24547D6486D1835BF2994E34C233CAE8B82C4F5144BFA05E7"
    private val uploadKey = "AA".repeat(32)

    @Test
    fun `release signed with the committed test key is test signed`() {
        assertEquals(SignerKind.TEST_KEY, SignerKind.resolve(true, testKey, testKey))
        assertEquals(SignerKind.TEST_KEY, SignerKind.resolve(true, testKey.lowercase(), testKey))
    }

    @Test
    fun `release signed with another key is an upload key`() {
        assertEquals(SignerKind.UPLOAD_KEY, SignerKind.resolve(true, uploadKey, testKey))
    }

    @Test
    fun `a pinned upload key turns another certificate into a mismatch`() {
        val pinned = "CC".repeat(32)
        assertEquals(SignerKind.UPLOAD_KEY, SignerKind.resolve(true, pinned, testKey, pinned))
        assertEquals(SignerKind.UPLOAD_KEY, SignerKind.resolve(true, pinned.lowercase(), testKey, pinned))
        assertEquals(SignerKind.SIGNING_KEY_MISMATCH, SignerKind.resolve(true, uploadKey, testKey, pinned))
        // No pin, no claim: an unpinned release still reports the (unverified) upload key.
        assertEquals(SignerKind.UPLOAD_KEY, SignerKind.resolve(true, uploadKey, testKey, ""))
    }

    @Test
    fun `a re-signed copy is never reported as verified`() {
        val policy = IntegrityPolicy(SignerKind.SIGNING_KEY_MISMATCH, false, false, false, false)
        assertEquals(IntegrityVerdict.RESIGNED_BUILD, policy.verdict())
        assertFalse(policy.verdict().isFullyVerified)
        // A re-signed copy on a rooted phone is still a re-signed copy, not "device unverified".
        assertEquals(IntegrityVerdict.RESIGNED_BUILD, policy.copy(rootIndicated = true).verdict())
    }

    @Test
    fun `a renamed package outranks every other verdict`() {
        // Not even a debug build may run under a foreign package name: an honest build
        // always runs under the application id it was compiled with.
        val debug = IntegrityPolicy(SignerKind.NON_RELEASE, true, true, true, true, packagedAsBuilt = false)
        assertEquals(IntegrityVerdict.REPACKAGED_BUILD, debug.verdict())
        val resigned = IntegrityPolicy(SignerKind.SIGNING_KEY_MISMATCH, false, false, false, false, packagedAsBuilt = false)
        assertEquals(IntegrityVerdict.REPACKAGED_BUILD, resigned.verdict())
    }

    @Test
    fun `the report blames the packaging, with evidence`() {
        val report = IntegrityReport.from(
            IntegrityPolicy(SignerKind.UPLOAD_KEY, false, false, false, false, packagedAsBuilt = false),
            emptyList()
        )
        assertEquals(IntegrityVerdict.REPACKAGED_BUILD, report.verdict)
        assertTrue(report.findings.any { it.evidence.contains("package name") })
    }

    @Test
    fun `the report explains a mismatch instead of blaming the device`() {
        val policy = IntegrityPolicy(SignerKind.SIGNING_KEY_MISMATCH, true, false, false, false)
        val report = IntegrityReport.from(policy, listOf("su binary on disk"))
        assertEquals(IntegrityVerdict.RESIGNED_BUILD, report.verdict)
        assertTrue(report.findings.any { it.signal == IntegritySignal.SIGNER })
        assertTrue(report.findings.any { it.signal == IntegritySignal.ROOT })
    }

    @Test
    fun `missing certificate never becomes verified`() {
        assertEquals(SignerKind.UNKNOWN, SignerKind.resolve(true, "", testKey))
        assertEquals(IntegrityVerdict.UNKNOWN_SIGNER, IntegrityPolicy(SignerKind.UNKNOWN, false, false, false, false).verdict())
    }

    @Test
    fun `debug builds are non release regardless of certificate`() {
        assertEquals(SignerKind.NON_RELEASE, SignerKind.resolve(false, uploadKey, testKey))
        assertEquals(IntegrityVerdict.DEBUG_BUILD, IntegrityPolicy(SignerKind.NON_RELEASE, true, true, true, true).verdict())
    }

    @Test
    fun `clean upload-key release is the only fully verified verdict`() {
        val policy = IntegrityPolicy(SignerKind.UPLOAD_KEY, false, false, false, false)
        assertEquals(IntegrityVerdict.VERIFIED, policy.verdict())
        assertTrue(policy.verdict().isFullyVerified)

        val rooted = policy.copy(rootIndicated = true)
        assertEquals(IntegrityVerdict.DEVICE_UNVERIFIED, rooted.verdict())
        assertFalse(rooted.verdict().isFullyVerified)
    }

    @Test
    fun `each debugger signal downgrades the verdict`() {
        val clean = IntegrityPolicy(SignerKind.UPLOAD_KEY, false, false, false, false)
        assertTrue(clean.copy(debuggerAttached = true).deviceUntrusted)
        assertTrue(clean.copy(nativeDebuggerTracer = true).deviceUntrusted)
        assertTrue(clean.copy(debuggable = true).deviceUntrusted)
    }

    @Test
    fun `root evidence is reported verbatim and each entry becomes a finding`() {
        val evidence = listOf("su binary on disk", "magisk binary on PATH")
        val report = IntegrityReport.from(
            IntegrityPolicy(SignerKind.UPLOAD_KEY, true, false, false, false),
            evidence
        )
        assertEquals(IntegrityVerdict.DEVICE_UNVERIFIED, report.verdict)
        assertEquals(evidence, report.findings.filter { it.signal == IntegritySignal.ROOT }.map { it.evidence })
        assertFalse(report.isFullyVerified)
    }

    @Test
    fun `test signed report explains the signer even without root`() {
        val report = IntegrityReport.from(IntegrityPolicy(SignerKind.TEST_KEY, false, false, false, false), emptyList())
        assertEquals(IntegrityVerdict.TEST_SIGNED, report.verdict)
        assertEquals(listOf(IntegritySignal.SIGNER), report.findings.map { it.signal })
    }

    @Test
    fun `clean upload key release has no findings`() {
        val report = IntegrityReport.from(IntegrityPolicy(SignerKind.UPLOAD_KEY, false, false, false, false), emptyList())
        assertTrue(report.findings.isEmpty())
        assertTrue(report.isFullyVerified)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IntegrityChecksTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    // IntegrityConfig reads BuildConfig, which Robolectric builds as a debug variant, so the
    // exact certificate value does not matter here: the injected test-key fingerprint decides.
    private val testKey = "AB".repeat(32)

    @OptIn(ExperimentalCoroutinesApi::class)
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun checks(
        certificate: String = testKey,
        root: List<String> = emptyList(),
        debugger: Boolean = false,
        tracer: Boolean = false,
        debuggable: Boolean = false,
        pinned: String = "",
        packaged: Boolean = true
    ) = IntegrityChecks(
        context = context,
        detectRootEvidence = { root },
        readSigner = { certificate },
        readDebugger = { debugger },
        readTracer = { tracer },
        readDebuggable = { debuggable },
        readPackageIdentity = { packaged },
        testKeySha256 = { testKey },
        pinnedSignerSha256 = { pinned },
        isRelease = { true }
    )

    @Test
    fun `the cached verdict is written after a run`() {
        val report = checks().run()
        assertEquals(report.verdict, checks().cachedVerdict())
        assertEquals(report.signer, checks().cachedSigner())
    }

    @Test
    fun `a pinned build reports a foreign certificate as a mismatch`() {
        val pinned = "CD".repeat(32)
        val report = checks(certificate = "EF".repeat(32), pinned = pinned).run()
        assertEquals(SignerKind.SIGNING_KEY_MISMATCH, report.signer)
        assertEquals(IntegrityVerdict.RESIGNED_BUILD, report.verdict)
        assertEquals(IntegrityVerdict.RESIGNED_BUILD, checks(certificate = "EF".repeat(32), pinned = pinned).cachedVerdict())
    }

    @Test
    fun `a pinned build accepts the pinned certificate`() {
        val pinned = "CD".repeat(32)
        val report = checks(certificate = pinned, pinned = pinned).run()
        assertEquals(SignerKind.UPLOAD_KEY, report.signer)
    }

    @Test
    fun `an unreadable certificate is never cached as verified`() {
        val report = checks(certificate = "").run()
        assertEquals(SignerKind.UNKNOWN, report.signer)
        assertFalse(report.verdict.isFullyVerified)
    }

    @Test
    fun `root evidence is attached to the report`() {
        val report = checks(root = listOf("su binary on disk")).run()
        assertTrue(report.findings.any { it.signal == IntegritySignal.ROOT && it.evidence == "su binary on disk" })
    }

    @Test
    fun `root checks are skipped once the device is already untrusted`() {
        var called = false
        val checks = IntegrityChecks(
            context = context,
            detectRootEvidence = { called = true; emptyList() },
            readSigner = { testKey },
            readDebugger = { true },
            readTracer = { false },
            readDebuggable = { false },
            readPackageIdentity = { true },
            testKeySha256 = { testKey },
            pinnedSignerSha256 = { "" },
            isRelease = { true }
        )
        checks.run()
        assertFalse("RootBeer must not run when a debugger already decided the verdict", called)
    }

    @Test
    fun `a renamed package is refused and skips root detection`() {
        var rootRan = false
        val report = IntegrityChecks(
            context = context,
            detectRootEvidence = { rootRan = true; emptyList() },
            readSigner = { testKey },
            readDebugger = { true },
            readTracer = { false },
            readDebuggable = { false },
            readPackageIdentity = { false },
            testKeySha256 = { testKey },
            pinnedSignerSha256 = { "" },
            isRelease = { true }
        ).run()
        assertEquals(IntegrityVerdict.REPACKAGED_BUILD, report.verdict)
        assertFalse("RootBeer must not run for a copy that is already refused", rootRan)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `viewModel publishes the report and clears the running flag`() {
        // Unconfined test dispatcher: the probes run inline, so the assertions cannot
        // race Dispatchers.IO the way a real thread pool would.
        val viewModel = AppViewModel(
            ioDispatcher = UnconfinedTestDispatcher(),
            appStateDataProvider = emptyDataProvider
        )
        viewModel.refreshIntegrity(context)
        val state = viewModel.uiState.value
        assertFalse("the spinner must stop when the run finishes", state.integrityRunning)
        assertTrue("the report must reach the screen", state.integrityReport != null)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `viewModel keeps an existing report unless forced`() {
        val viewModel = AppViewModel(
            ioDispatcher = UnconfinedTestDispatcher(),
            appStateDataProvider = emptyDataProvider
        )
        viewModel.refreshIntegrity(context)
        val first = viewModel.uiState.value.integrityReport
        assertTrue("the first run must publish a report", first != null)
        viewModel.refreshIntegrity(context)
        assertSame("an unforced second call must not re-scan", first, viewModel.uiState.value.integrityReport)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IntegrityGuardTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun report(
        signer: SignerKind,
        packagedAsBuilt: Boolean = true
    ) = IntegrityReport.from(
        IntegrityPolicy(signer, false, false, false, false, packagedAsBuilt),
        emptyList()
    )

    @Test
    fun `the guard refuses renamed and re-signed copies`() {
        assertNotNull(
            "a re-signed copy must not run",
            IntegrityGuard.reason(report(SignerKind.SIGNING_KEY_MISMATCH))
        )
        assertNotNull(
            "a renamed package must not run",
            IntegrityGuard.reason(report(SignerKind.UPLOAD_KEY, packagedAsBuilt = false))
        )
    }

    @Test
    fun `the guard never refuses a device finding`() {
        val deviceFindings = listOf(
            IntegrityPolicy(SignerKind.UPLOAD_KEY, true, false, false, false),
            IntegrityPolicy(SignerKind.UPLOAD_KEY, false, true, true, true),
            IntegrityPolicy(SignerKind.TEST_KEY, true, false, false, false),
            IntegrityPolicy(SignerKind.NON_RELEASE, true, true, true, true),
            IntegrityPolicy(SignerKind.UNKNOWN, false, false, false, false)
        )
        for (policy in deviceFindings) {
            assertNull(
                "root/debugger/debug-build findings must stay informational: $policy",
                IntegrityGuard.reason(IntegrityReport.from(policy, emptyList()))
            )
        }
    }

    @Test
    fun `blockingReason lets the real debug build run`() {
        // Robolectric builds a debug variant of the real package, i.e. the exact shape of
        // an honest install: nothing to pin, nothing renamed.
        assertNull(IntegrityGuard.blockingReason(context))
    }

    @Test
    fun `assertUntampered throws on a renamed clone and never on the real build`() {
        // The real (debug) build passes every enforcement point untouched.
        IntegrityGuard.assertUntampered(context)

        val clone = object : android.content.ContextWrapper(context) {
            override fun getPackageName(): String = "com.evil.clone"
        }
        var thrown = false
        try {
            IntegrityGuard.assertUntampered(clone)
        } catch (failure: IllegalStateException) {
            thrown = true
            assertTrue((failure.message ?: "").contains("renamed"))
        }
        assertTrue("a renamed clone must be refused at every enforcement point", thrown)
    }

    @Test
    fun `blockingReason stops a renamed clone before the first frame`() {
        val clone = object : android.content.ContextWrapper(context) {
            override fun getPackageName(): String = "com.evil.clone"
        }
        val reason = IntegrityGuard.blockingReason(clone)
        assertNotNull("a renamed clone must be stopped at launch", reason)
        assertTrue((reason ?: "").contains("renamed"))
    }
}

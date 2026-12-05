package com.mlbb.plus.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.viewmodel.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        debuggable: Boolean = false
    ) = IntegrityChecks(
        context = context,
        detectRootEvidence = { root },
        readSigner = { certificate },
        readDebugger = { debugger },
        readTracer = { tracer },
        readDebuggable = { debuggable },
        testKeySha256 = { testKey }
    )

    @Test
    fun `the cached verdict is written after a run`() {
        val report = checks().run()
        assertEquals(report.verdict, checks().cachedVerdict())
        assertEquals(report.signer, checks().cachedSigner())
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
            testKeySha256 = { testKey }
        )
        checks.run()
        assertFalse("RootBeer must not run when a debugger already decided the verdict", called)
    }

    @Test
    fun `viewModel publishes the report and clears the running flag`() {
        val viewModel = AppViewModel()
        viewModel.refreshIntegrity(context)
        val state = viewModel.uiState.value
        assertFalse("the spinner must stop when the run finishes", state.integrityRunning)
        assertTrue("the report must reach the screen", state.integrityReport != null)
    }

    @Test
    fun `viewModel keeps an existing report unless forced`() {
        val viewModel = AppViewModel()
        viewModel.refreshIntegrity(context)
        val first = viewModel.uiState.value.integrityReport
        viewModel.refreshIntegrity(context)
        assertSame("an unforced second call must not re-scan", first, viewModel.uiState.value.integrityReport)
    }
}

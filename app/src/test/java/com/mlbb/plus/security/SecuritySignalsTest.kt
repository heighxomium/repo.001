package com.mlbb.plus.security

import android.app.Application
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Smoke and contract tests for the runtime security helpers that previously had zero direct test
 * coverage: [IntegritySignals], [PlayIntegrity], and [RootDetector].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SecuritySignalsTest {

    @Test
    fun sha256HexMatchesKnownUpperCaseDigest() {
        assertEquals(
            "E3B0C44298FC1C149AFBF4C8996FB92427AE41E4649B934CA495991B7852B855",
            IntegritySignals.sha256Hex(ByteArray(0))
        )
        assertEquals(
            "2CF24DBA5FB0A30E26E83B2AC5B9E29E1B161E5C1FA7425E73043362938B9824",
            IntegritySignals.sha256Hex("hello".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun integritySignalsReturnConsistentValuesOnTestContext() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(IntegritySignals.packageNameMatches(app))
        val expectedDebuggable = (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        assertEquals(expectedDebuggable, IntegritySignals.isDebuggable(app))
        // Robolectric has no signing info configured; signer helper must fail open to blank.
        assertEquals("", IntegritySignals.signerCertificateSha256(app))
        assertFalse(IntegritySignals.javaDebuggerAttached())
        assertTrue(IntegritySignals.tracerPid() >= 0)
        assertEquals(IntegritySignals.tracerPid() != 0, IntegritySignals.tracerAttached())
    }

    @Test
    fun playIntegrityRemainsExplicitlyDeferredUntilBackendExists() {
        assertEquals("deferred", PlayIntegrity.STATUS)
        assertFalse(PlayIntegrity.IS_AVAILABLE)
        assertTrue(PlayIntegrity.prerequisites.isNotEmpty())
    }

    @Test
    fun rootDetectorReturnsFixedLabelsWithoutThrowing() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val detector = RootDetector(app)
        val findings = detector.detect()
        assertTrue(findings.all { it.isNotBlank() && !it.contains("/data/") })
        // Native library check must degrade safely on JVM rather than throwing.
        detector.isNativeLibraryLoaded()
    }
}

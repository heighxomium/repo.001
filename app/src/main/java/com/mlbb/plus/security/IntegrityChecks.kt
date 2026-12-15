package com.mlbb.plus.security

import android.content.Context
import androidx.core.content.edit

/**
 * Runs every runtime integrity probe once, off the main thread, and remembers the
 * verdict so the Settings screen can show it instantly on the next visit.
 *
 * The probes touch the filesystem (RootBeer, `/proc/self/status`) and the package
 * manager; none of that may happen while the first frame is being drawn. The
 * ViewModel calls [run] from `Dispatchers.IO` and exposes the result as state. Every
 * probe is individually guarded ([IntegritySignals] returns safe defaults,
 * [RootDetector] swallows per-check failures), so [run] itself does not throw.
 *
 * The stored value is only a cache of our own evaluation, not a security boundary:
 * a tampered copy of the APK can rewrite it. That is fine — the verdict is shown to
 * the device owner, never sent anywhere, and used for exactly one decision: the two
 * build findings stop a copy from launching ([IntegrityGuard]). Nothing is ever
 * *granted* on it.
 */
class IntegrityChecks(
    context: Context,
    private val detectRootEvidence: () -> List<String> = RootDetector(context)::detect,
    private val readSigner: (Context) -> String = IntegritySignals::signerCertificateSha256,
    private val readDebugger: () -> Boolean = IntegritySignals::javaDebuggerAttached,
    private val readTracer: () -> Boolean = IntegritySignals::tracerAttached,
    private val readDebuggable: (Context) -> Boolean = IntegritySignals::isDebuggable,
    private val readPackageIdentity: (Context) -> Boolean = IntegritySignals::packageNameMatches,
    /** Test seam: `BuildConfig.INTERNAL_TEST_CERT_SHA256` in the app. */
    private val testKeySha256: () -> String = { com.mlbb.plus.BuildConfig.INTERNAL_TEST_CERT_SHA256 },
    /** Test seam: `IntegrityConfig.pinnedSignerSha256`, blank when nothing was pinned. */
    private val pinnedSignerSha256: () -> String = { IntegrityConfig.pinnedSignerSha256 },
    /** Test seam: `IntegrityConfig.buildKind`; release in production, false for debug builds. */
    private val isRelease: () -> Boolean = { IntegrityConfig.buildKind == IntegrityConfig.BuildKind.RELEASE },
    /** Test seam: the bundled-data check; the real one hashes every asset once per process. */
    private val readBundledData: (Context) -> BundledAssets.Result = BundledAssets::verify
) {

    private val appContext = context.applicationContext

    /** Blocking; call from Dispatchers.IO. Never throws: every probe fails soft to "no indicator". */
    fun run(): IntegrityReport {
        val signer = SignerKind.resolve(
            isRelease = isRelease(),
            certificateSha256 = readSigner(appContext),
            testKeySha256 = testKeySha256(),
            pinnedSignerSha256 = pinnedSignerSha256()
        )
        val policy = IntegrityPolicy(
            signer = signer,
            rootIndicated = false,
            debuggable = readDebuggable(appContext),
            debuggerAttached = readDebugger(),
            nativeDebuggerTracer = readTracer(),
            packagedAsBuilt = readPackageIdentity(appContext)
        )
        // RootBeer is the slowest probe (disk + PackageManager); skip it for debug builds,
        // for copies that are already refused, and when a debugger decided the verdict.
        val rootEvidence = if (
            signer == SignerKind.NON_RELEASE || policy.deviceUntrusted || !policy.packagedAsBuilt
        ) {
            emptyList()
        } else {
            detectRootEvidence()
        }
        // The bundled-data check re-reads every asset (~10 MB), so it runs only where its answer
        // can matter: a debug build is informational anyway, and a copy already refused on its
        // signer or package name is not going to be excused by its data being intact too.
        val bundled = if (
            signer == SignerKind.NON_RELEASE ||
            signer == SignerKind.SIGNING_KEY_MISMATCH ||
            !policy.packagedAsBuilt
        ) {
            BundledAssets.Result(BundledAssets.State.NOT_CHECKED)
        } else {
            readBundledData(appContext)
        }
        val report = IntegrityReport.from(
            policy.copy(
                rootIndicated = rootEvidence.isNotEmpty(),
                bundledDataIntact = bundled.state != BundledAssets.State.MODIFIED
            ),
            rootEvidence,
            bundled.detail.takeIf { it.isNotEmpty() }
        )
        persist(report)
        return report
    }

    /** The verdict stored by the last successful [run], or null before the first run on this install. */
    fun cachedVerdict(): IntegrityVerdict? {
        val stored = prefs().getString(KEY_VERDICT, null) ?: return null
        return IntegrityVerdict.entries.firstOrNull { it.name == stored }
    }

    /** Cached signer kind, so Settings can explain an unverified verdict before the next run finishes. */
    fun cachedSigner(): SignerKind? {
        val stored = prefs().getString(KEY_SIGNER, null) ?: return null
        return SignerKind.entries.firstOrNull { it.name == stored }
    }

    /** Stores only enum names. Evidence (paths, package names) stays in memory: it is diagnostic, not telemetry. */
    private fun persist(report: IntegrityReport) {
        prefs().edit {
            putString(KEY_VERDICT, report.verdict.name)
            putString(KEY_SIGNER, report.signer.name)
        }
    }

    private fun prefs() = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "mlbb_plus_integrity"
        private const val KEY_VERDICT = "verdict"
        private const val KEY_SIGNER = "signer"
    }
}

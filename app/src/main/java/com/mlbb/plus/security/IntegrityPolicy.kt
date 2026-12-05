package com.mlbb.plus.security

/**
 * Which key the running APK was signed with. The committed test key in
 * `app/keystore/` has a public password, so a test-signed release cannot vouch for
 * anything — anyone can rebuild an APK with the same key. Only a build signed with
 * the private upload key (KEYSTORE_PATH secrets in CI) can reach [IntegrityVerdict.VERIFIED].
 * See docs/main/hardening.md for the signing lanes.
 */
enum class SignerKind {
    /** Signed with the developer's private upload key. */
    UPLOAD_KEY,

    /**
     * Signed with a key other than the one pinned at build time ([IntegrityConfig.pinnedSignerSha256]).
     *
     * This is the re-signed copy case: somebody decompiled a release, changed it, and
     * signed it again. Only reachable when a fingerprint was actually pinned.
     */
    SIGNING_KEY_MISMATCH,

    /** Signed with the committed, publicly known test key. */
    TEST_KEY,

    /** The platform could not report the signer; no claim is made either way. */
    UNKNOWN,

    /** Debug or other non-release build type. */
    NON_RELEASE,
    ;

    companion object {
        /**
         * Pure mapping from build facts to a signer kind.
         *
         * The upload certificate has no embedded fingerprint: a real key does not
         * exist yet, and "not the public test key" is the meaningful comparison.
         * [IntegrityChecks] only spends time on root detection for builds that could
         * still be verified.
         */
        fun resolve(
            isRelease: Boolean,
            certificateSha256: String,
            testKeySha256: String,
            pinnedSignerSha256: String = ""
        ): SignerKind = when {
            !isRelease -> NON_RELEASE
            certificateSha256.isBlank() -> UNKNOWN
            testKeySha256.isNotBlank() &&
                certificateSha256.equals(testKeySha256, ignoreCase = true) -> TEST_KEY
            pinnedSignerSha256.isBlank() -> UPLOAD_KEY
            certificateSha256.equals(pinnedSignerSha256, ignoreCase = true) -> UPLOAD_KEY
            else -> SIGNING_KEY_MISMATCH
        }
    }
}

/**
 * What the app may do with what it knows.
 *
 * A rooted or debugger-visible *device* is reported, not punished — the app itself is
 * still the app that was published. A tampered *build* (renamed package, or a re-signed
 * copy of a build that pinned its signer) is refused: [IntegrityGuard] stops those
 * verdicts at launch. [verdict] orders the tamper findings first so neither can be
 * excused as "debug build" or "device only".
 */
data class IntegrityPolicy(
    val signer: SignerKind,
    val rootIndicated: Boolean,
    val debuggable: Boolean,
    val debuggerAttached: Boolean,
    val nativeDebuggerTracer: Boolean,
    /** False when the process's package name is not the one this code was built into. */
    val packagedAsBuilt: Boolean = true
) {
    /** Rooted or debugger-visible devices are reported as unverified. */
    val deviceUntrusted: Boolean
        get() = rootIndicated || debuggable || debuggerAttached || nativeDebuggerTracer

    fun verdict(): IntegrityVerdict = when {
        // Build findings first, and a renamed package above all: an honest build — debug,
        // test-signed, whatever — always runs under the application id it was built with,
        // so a mismatch can only be tampering and must not be excused as "debug build"
        // or "device only". Same for a re-signed copy of a pinned release.
        !packagedAsBuilt -> IntegrityVerdict.REPACKAGED_BUILD
        signer == SignerKind.SIGNING_KEY_MISMATCH -> IntegrityVerdict.RESIGNED_BUILD
        signer == SignerKind.NON_RELEASE -> IntegrityVerdict.DEBUG_BUILD
        signer == SignerKind.TEST_KEY -> IntegrityVerdict.TEST_SIGNED
        signer == SignerKind.UNKNOWN -> IntegrityVerdict.UNKNOWN_SIGNER
        deviceUntrusted -> IntegrityVerdict.DEVICE_UNVERIFIED
        else -> IntegrityVerdict.VERIFIED
    }
}

enum class IntegrityVerdict(val label: String, val detail: String) {
    VERIFIED(
        "Verified",
        "Signed with the upload key; no root or debugger indicators were found."
    ),
    DEVICE_UNVERIFIED(
        "Device unverified",
        "The app itself is authentic, but the device shows root or debugger indicators."
    ),
    TEST_SIGNED(
        "Test-signed build",
        "Signed with the public test key, so tamper checks cannot vouch for this build."
    ),
    DEBUG_BUILD(
        "Debug build",
        "Development build: integrity checks are informational only."
    ),
    UNKNOWN_SIGNER(
        "Signature unreadable",
        "Android did not report the signing certificate; no claim is made."
    ),
    RESIGNED_BUILD(
        "Modified copy",
        "Signed with a different key than this release was built for: not the APK that was published."
    ),
    REPACKAGED_BUILD(
        "Repackaged copy",
        "The app's package name was changed and rebuilt: not the app that was published."
    ),
    PENDING("Checking…", "Running the root and debugger checks.")
    ;

    /** True only when every check that can pass on a real store build passed. */
    val isFullyVerified: Boolean
        get() = this == VERIFIED
}

/** Which check contributed to the verdict, for the Settings diagnostics list. */
enum class IntegritySignal { SIGNER, ROOT, DEBUG_ENABLED, DEBUGGER, NATIVE_TRACER }

/**
 * The verdict plus the individual observations that produced it, so Settings can
 * explain *why* instead of showing a bare boolean.
 */
data class IntegrityReport(
    val verdict: IntegrityVerdict,
    val signer: SignerKind,
    val findings: List<Finding>
) {
    data class Finding(val signal: IntegritySignal, val evidence: String)

    val isFullyVerified: Boolean get() = verdict.isFullyVerified

    companion object {
        fun from(policy: IntegrityPolicy, rootEvidence: List<String>): IntegrityReport {
            val findings = buildList {
                when (policy.signer) {
                    SignerKind.TEST_KEY -> add(
                        Finding(IntegritySignal.SIGNER, "public test key (app/keystore)")
                    )
                    SignerKind.UNKNOWN -> add(
                        Finding(IntegritySignal.SIGNER, "platform did not report a signing certificate")
                    )
                    SignerKind.SIGNING_KEY_MISMATCH -> add(
                        Finding(IntegritySignal.SIGNER, "signing certificate does not match the pinned expected signer")
                    )
                    SignerKind.UPLOAD_KEY, SignerKind.NON_RELEASE -> Unit
                }
                if (!policy.packagedAsBuilt) {
                    add(Finding(IntegritySignal.SIGNER, "package name does not match the built application id"))
                }
                if (policy.rootIndicated) {
                    if (rootEvidence.isEmpty()) {
                        add(Finding(IntegritySignal.ROOT, "root indicator"))
                    } else {
                        rootEvidence.forEach { add(Finding(IntegritySignal.ROOT, it)) }
                    }
                }
                if (policy.debuggable) {
                    add(Finding(IntegritySignal.DEBUG_ENABLED, "android:debuggable=true"))
                }
                if (policy.debuggerAttached) {
                    add(Finding(IntegritySignal.DEBUGGER, "a Java debugger is attached"))
                }
                if (policy.nativeDebuggerTracer) {
                    add(Finding(IntegritySignal.NATIVE_TRACER, "a tracing debugger is attached"))
                }
            }
            return IntegrityReport(policy.verdict(), policy.signer, findings)
        }
    }
}

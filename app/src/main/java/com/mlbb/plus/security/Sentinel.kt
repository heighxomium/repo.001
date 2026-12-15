package com.mlbb.plus.security

/**
 * Arms the native sentinel (`libsentinel.so`, built from
 * `app/src/main/cpp/sentinel.cpp`).
 *
 * Loading the library runs its `JNI_OnLoad`, which re-checks the signing
 * certificate and the package name at the native layer and aborts the process
 * on a confident mismatch — before any Kotlin code of the caller continues.
 * Patching the Kotlin gate ([IntegrityGuard]) is therefore not enough to bring
 * a modified copy back to life; the check must also be defeated inside the
 * binary, where a smali editor cannot reach.
 *
 * A build that cannot load its own sentinel is incomplete or modified:
 * deleting `lib/arm64-v8a/libsentinel.so` (or its `armeabi-v7a` twin) is the
 * cheapest possible patch, so
 * load failure refuses to run rather than falling back to the Kotlin checks.
 *
 * Debug builds do not arm the sentinel: developers must be able to run their
 * own debug builds on emulators of every ABI, and a repackaged debug build is
 * already indistinguishable from a development install (documented in
 * support/docs/main/hardening.md §5). Release builds arm it unconditionally.
 *
 * The seams exist so unit tests can exercise the policy without a device; on
 * Android there is exactly one implementation of each.
 */
object Sentinel {

    private const val LIBRARY_NAME = "sentinel"

    fun arm(
        shouldArm: () -> Boolean = { IntegrityConfig.buildKind == IntegrityConfig.BuildKind.RELEASE },
        loadLibrary: (String) -> Unit = System::loadLibrary
    ) {
        if (!shouldArm()) return
        try {
            loadLibrary(LIBRARY_NAME)
        } catch (failure: Throwable) {
            // UnsatisfiedLinkError is an Error, not an Exception — catch both.
            throw IllegalStateException(
                "This copy of MLBB Plus is missing its integrity library, so it is " +
                    "not running. Install the official build.",
                failure
            )
        }
    }
}

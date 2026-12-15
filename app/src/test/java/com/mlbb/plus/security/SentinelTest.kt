package com.mlbb.plus.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Policy tests for the native sentinel's arming. The C++ itself is exercised on
 * the host (see support/docs/main/hardening.md §5 for the fixture), because a JVM test
 * cannot load a target-architecture `.so`; what matters here is that the Kotlin
 * side loads it exactly when it must and refuses to run without it.
 */
class SentinelTest {

    @Test
    fun `debug builds never load the native sentinel`() {
        var loaded = false
        Sentinel.arm(shouldArm = { false }, loadLibrary = { loaded = true })
        assertFalse("a debug build must not require the .so", loaded)
    }

    @Test
    fun `an armed build loads the sentinel`() {
        var count = 0
        Sentinel.arm(shouldArm = { true }, loadLibrary = { count++ })
        assertEquals(1, count)
    }

    @Test
    fun `a build without the native library refuses to run`() {
        var message: String? = null
        try {
            Sentinel.arm(shouldArm = { true }, loadLibrary = { throw UnsatisfiedLinkError("no libsentinel.so") })
        } catch (failure: IllegalStateException) {
            message = failure.message
        }
        assertTrue(
            "the refusal must tell the user to install the official build, got: $message",
            message?.contains("official build") == true
        )
    }
}

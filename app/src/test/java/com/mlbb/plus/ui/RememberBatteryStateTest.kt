package com.mlbb.plus.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * app/src/test/java/com/mlbb/plus/ui/RememberBatteryStateTest.kt
 *
 * The background-start status hint must recompute on every ON_RESUME: a plain
 * composition-time snapshot would go stale the moment the player returns from
 * the autostart / battery settings screen (the activity result alone does not
 * mark the UI dirty). The injected `read` lambda counts how often the platform
 * state was actually consulted.
 *
 * The lifecycle is driven through a hand-rolled [LifecycleOwner] provided via
 * [LocalLifecycleOwner] instead of the compose rule's host activity —
 * `ComposeContentTestRule` (createComposeRule) exposes no activity rule, and a
 * custom owner tests exactly the resume-observer behaviour under test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RememberBatteryStateTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** Minimal LifecycleOwner the test drives by hand. */
    private class TestOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }

    private fun resumedOwner(): TestOwner = TestOwner().apply {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    @Test
    fun readsThePlatformStateOnceOnFirstComposition() {
        var reads = 0
        val owner = resumedOwner()
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                rememberIgnoringBatteryOptimizations(read = { reads += 1; false })
            }
        }
        composeRule.waitForIdle()
        assertEquals(1, reads)
    }

    @Test
    fun recomputesAfterAResumeCycle() {
        var reads = 0
        val owner = resumedOwner()
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                rememberIgnoringBatteryOptimizations(read = { reads += 1; false })
            }
        }
        composeRule.waitForIdle()
        assertEquals(1, reads)

        // Return-from-settings cycle: pause + stop must NOT re-read...
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        composeRule.waitForIdle()
        assertEquals(1, reads)

        // ...and the resume must re-read exactly once.
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        composeRule.waitForIdle()
        assertEquals(2, reads)
    }
}

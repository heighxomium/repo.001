package com.mlbb.plus.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RememberBatteryStateTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun readsThePlatformStateOnceOnFirstComposition() {
        var reads = 0
        composeRule.setContent {
            rememberIgnoringBatteryOptimizations(read = { reads += 1; false })
        }
        composeRule.waitForIdle()
        assertEquals(1, reads)
    }

    @Test
    fun recomputesAfterAResumeCycle() {
        var reads = 0
        composeRule.setContent {
            rememberIgnoringBatteryOptimizations(read = { reads += 1; false })
        }
        composeRule.waitForIdle()
        val before = reads
        // Return-from-settings cycle: pause the host activity, then resume it.
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
        assertTrue("state must be re-read after ON_RESUME", reads > before)
    }
}

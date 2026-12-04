package com.mlbb.plus.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchPolicyTest {

    /** The state of a launch in which every condition for an automatic start holds. */
    private fun autoStart(
        preferencesLoaded: Boolean = true,
        autoStartLastRole: Boolean = true,
        overlayGranted: Boolean = true,
        overlayRunning: Boolean = false,
        alreadyTriggeredThisSession: Boolean = false
    ): Boolean = LaunchPolicy.shouldAutoStartOnLaunch(
        preferencesLoaded = preferencesLoaded,
        autoStartLastRole = autoStartLastRole,
        overlayGranted = overlayGranted,
        overlayRunning = overlayRunning,
        alreadyTriggeredThisSession = alreadyTriggeredThisSession
    )

    @Test
    fun `auto start runs when the player asked for it and the permission is held`() {
        assertTrue(autoStart())
    }

    @Test
    fun `auto start waits until the preferences are loaded`() {
        assertFalse(autoStart(preferencesLoaded = false))
    }

    @Test
    fun `auto start stays off when the player has not asked for it`() {
        assertFalse(autoStart(autoStartLastRole = false))
    }

    @Test
    fun `auto start never runs without the overlay permission`() {
        assertFalse(autoStart(overlayGranted = false))
    }

    @Test
    fun `auto start does not start a guide that is already running`() {
        assertFalse(autoStart(overlayRunning = true))
    }

    @Test
    fun `auto start runs at most once per session`() {
        assertFalse(autoStart(alreadyTriggeredThisSession = true))
    }

    @Test
    fun `a start after a reboot needs both the opt in and the permission`() {
        assertTrue(LaunchPolicy.shouldStartOnBoot(autoStartFromBackground = true, overlayGranted = true))
        assertFalse(LaunchPolicy.shouldStartOnBoot(autoStartFromBackground = false, overlayGranted = true))
        assertFalse(LaunchPolicy.shouldStartOnBoot(autoStartFromBackground = true, overlayGranted = false))
        assertFalse(LaunchPolicy.shouldStartOnBoot(autoStartFromBackground = false, overlayGranted = false))
    }

    @Test
    fun `the overlay is drawn only while the permission is held`() {
        assertTrue(LaunchPolicy.shouldShowOverlay(overlayGranted = true))
        assertFalse(LaunchPolicy.shouldShowOverlay(overlayGranted = false))
    }
}

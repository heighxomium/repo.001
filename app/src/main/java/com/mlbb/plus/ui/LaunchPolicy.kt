package com.mlbb.plus.ui

/**
 * The launch decisions, written as plain functions of the state they depend on.
 *
 * They use no Android API, so the rules that decide when the guide starts are unit-tested on
 * the JVM. [MainActivity], [WidgetBootReceiver] and [WidgetOverlayService] ask these functions
 * and act on the answer. None of them decides for itself.
 */
internal object LaunchPolicy {

    /**
     * The guide starts when the app opens only if the player asked for it, the overlay permission
     * is granted, nothing is running, and this session has not started it yet. The preferences
     * must be loaded first, or the saved choice would be read as the default.
     */
    fun shouldAutoStartOnLaunch(
        preferencesLoaded: Boolean,
        autoStartLastRole: Boolean,
        overlayGranted: Boolean,
        overlayRunning: Boolean,
        alreadyTriggeredThisSession: Boolean
    ): Boolean =
        preferencesLoaded && autoStartLastRole && overlayGranted && !overlayRunning &&
            !alreadyTriggeredThisSession

    /**
     * A start after a reboot needs both the player's opt-in and the overlay permission. Without
     * the permission Android would stop the app shortly after it started.
     */
    fun shouldStartOnBoot(autoStartFromBackground: Boolean, overlayGranted: Boolean): Boolean =
        autoStartFromBackground && overlayGranted

    /** The overlay is drawn only while the permission is held. */
    fun shouldShowOverlay(overlayGranted: Boolean): Boolean = overlayGranted
}

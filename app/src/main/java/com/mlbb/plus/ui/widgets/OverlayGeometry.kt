package com.mlbb.plus.ui.widgets

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

// --- Service LifecycleOwner for ComposeView in a Service ---

class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore = ViewModelStore()

    fun onCreate() {
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }
    fun onStart() { lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START) }
    fun onResume() { lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
    fun onPause() { lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE) }
    fun onStop() { lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        viewModelStore.clear()
    }
}

/**
 * Clamps a saved bubble position to the current screen, in pixels. [x] is the offset from the
 * horizontal centre and [y] the offset from the top. Used on show() and after every rotation,
 * so a position saved in portrait cannot leave the bubble off-screen in landscape.
 *
 * The vertical band is the whole screen, because that is what the drag is allowed to use and what
 * [bubbleFractionY] documents the saved fraction as covering. It used to stop at half the screen,
 * so a bubble parked in the bottom half jumped to the middle after every restart or rotation
 * (P3.05, documented in ScreenProfiles).
 */
internal fun clampedOffset(x: Int, y: Int, screenWidthPx: Int, screenHeightPx: Int): Pair<Int, Int> =
    x.coerceIn(-screenWidthPx / 2, screenWidthPx / 2) to y.coerceIn(0, screenHeightPx)

/**
 * The vertical band a drag may leave the window in, in pixels as offsets from the top of the
 * screen: anywhere the whole window still fits. The drag is what writes the position that
 * [clampedOffset] later restores, so this is the one place the on-screen limit is decided.
 */
internal fun dragYRange(screenHeightPx: Int, viewHeightPx: Int): IntRange =
    0..(screenHeightPx - viewHeightPx).coerceAtLeast(0)

/** Keep the old left edge when resizing, unless it would push the window off-screen. */
internal fun resizedWindowOffset(x: Int, oldWidth: Int, newWidth: Int, screenWidth: Int): Int {
    val width = newWidth.coerceIn(0, screenWidth.coerceAtLeast(0))
    val desired = x + (width - oldWidth) / 2
    val limit = (screenWidth - width) / 2
    return desired.coerceIn(-limit, limit)
}

// --- Drag-to-dismiss (chat-head style) ---

/** Trash target diameter and bottom margin, and the arm radius around its centre, in dp. */
internal const val DISMISS_TARGET_SIZE_DP = 64f
internal const val DISMISS_TARGET_MARGIN_DP = 16f
internal const val DISMISS_ARM_RADIUS_DP = 72f

/**
 * True when the dragged bubble is close enough to the trash target to dismiss on drop. The
 * radius is generous on purpose: a bubble released anywhere around the target closes the
 * overlay, like chat-head overlays do. All coordinates are on-screen pixels.
 */
internal fun shouldArmDismiss(
    bubbleCx: Float,
    bubbleCy: Float,
    targetCx: Float,
    targetCy: Float,
    density: Float
): Boolean {
    val dx = bubbleCx - targetCx
    val dy = bubbleCy - targetCy
    val radius = DISMISS_ARM_RADIUS_DP * density
    return dx * dx + dy * dy <= radius * radius
}

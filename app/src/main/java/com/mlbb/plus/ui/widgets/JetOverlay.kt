package com.mlbb.plus.ui.widgets

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.roundToInt

/**
 * Generic floating-window host: a WindowManager overlay with a ComposeView inside.
 *
 * - The window is normally WRAP_CONTENT, anchored TOP | CENTER_HORIZONTAL. It is explicitly
 *   widened for the tracker. NOT_TOUCH_MODAL lets touches outside it reach the game.
 * - Dragging: the ComposeView sits inside a small FrameLayout that intercepts the gesture
 *   once the finger passes the system touch slop. Compose claims touches over any
 *   clickable or pointerInput, so an OnTouchListener on the ComposeView never fires.
 *   A plain tap still reaches the controls, and a drag cancels the press. There is no fling.
 *   Dragging the bubble also raises a trash target at the bottom of the screen; dropping
 *   the bubble on it calls [JetOverlay.onDismiss] (chat-head style, see shouldArmDismiss).
 * - The dropped position is saved and restored, clamped to the screen.
 * - [touchTick] / [wake]: every touch bumps a Compose state so content can wake from its
 *   idle fade. Content also calls wake() for alerts.
 */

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

// --- JetOverlay: WindowManager + ComposeView ---

class JetOverlayScope {
    var content: @Composable () -> Unit = {}
    fun overlayContent(content: @Composable () -> Unit) {
        this.content = content
    }
}

// StaticFieldLeak is suppressed deliberately: the View and WindowManager here are created from
// the Application context (never an Activity) and cleared in hide(), so nothing outlives the
// overlay.
@SuppressLint("StaticFieldLeak")
object JetOverlay {
    private const val TAG = "JetOverlay"

    private const val PREFS = "jet_overlay_prefs"
    private const val KEY_X = "overlay_x"
    private const val KEY_Y = "overlay_y"
    private const val DEFAULT_Y_DP = 36

    private var app: Application? = null
    private var scopeContent: @Composable () -> Unit = {}
    private var overlayRoot: View? = null
    private var windowManager: WindowManager? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var isShowing = false
    private var trackerWindowExpanded = false

    /**
     * Drag-to-dismiss: dropping the floating bubble on the trash target calls this. The
     * service wires it to stopSelf(); cleared again in hide() so a dead service is never
     * kept alive by the lambda.
     */
    var onDismiss: () -> Unit = {}

    /** True while the bubble (not the expanded guide card) is on screen. Set by FloatingGuide. */
    internal val dismissZoneEnabled = mutableStateOf(true)

    /** True while the dragged bubble is over the trash target. Drives both UIs' feedback. */
    internal val dismissArmed = mutableStateOf(false)

    /** The trash target's own overlay window, present only while a drag is in progress. */
    private var dismissRoot: View? = null

    /**
     * Width of the overlay's screen in dp, for the current orientation. Read by the guide card,
     * which is 70% of it. Taken from the window bounds (WindowMetrics on API 30+), so it follows
     * rotation; it is set in show() and on every configuration change.
     */
    var screenWidthDp by mutableFloatStateOf(0f)
        private set

    /**
     * True in landscape. The floating guide opens only in landscape, so the content reads this to
     * choose between the bubble and the guide. Set in show() and updated on rotation.
     */
    var isLandscape by mutableStateOf(false)
        private set

    // Bumped on every touch of the overlay window (and by wake()). The widget
    // observes it with snapshotFlow to wake from its idle fade.
    internal val touchTick = mutableLongStateOf(0L)

    /** Wake the widget from its idle fade (used for objective alerts). */
    internal fun wake() {
        touchTick.longValue += 1
    }

    fun initialize(app: Application, block: JetOverlayScope.() -> Unit) {
        this.app = app
        val scope = JetOverlayScope().apply(block)
        scopeContent = scope.content
    }

    fun show() {
        val context = app ?: return
        if (isShowing) return
        // MainActivity checks the permission before starting the service. If it was revoked
        // since then, log why nothing appeared rather than failing silently.
        if (!Settings.canDrawOverlays(context)) {
            Log.w(TAG, "overlay permission missing, overlay not shown")
            return
        }
        // getSystemService is annotated @Nullable and returns Object; an unchecked cast here
        // would throw inside the service's start path. WINDOW_SERVICE always resolves on a
        // real device, so a null is a platform-level fault worth reporting, not crashing on.
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (wm == null) {
            Log.e(TAG, "WINDOW_SERVICE unavailable, overlay not shown")
            return
        }
        windowManager = wm

        // Real LifecycleOwner, not null.
        val owner = OverlayLifecycleOwner()
        lifecycleOwner = owner
        owner.onCreate()

        val composeView = ComposeView(context).apply {
            setContent { scopeContent() }
        }

        // minSdk is 29, so TYPE_APPLICATION_OVERLAY (API 26+) is always available.
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

        val dm = context.resources.displayMetrics
        val prefs = ScreenProfiles.prefs(context)
        val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        // Automatic: this launch's screen size is recorded for its orientation.
        ScreenProfiles.record(prefs, dm.widthPixels, dm.heightPixels, landscape)
        isLandscape = landscape
        val (startX, startY) = restoredBubble(context, prefs, landscape, dm.widthPixels, dm.heightPixels)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            // NOT_TOUCH_MODAL: touches outside the widget pass through to the game.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            // x = offset from screen centre, y = offset from top (px).
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = startX
            y = startY
        }
        windowParams = params
        screenWidthDp = windowWidthDp(context, wm)
        Log.i(
            TAG,
            "overlay shown: screen ${screenWidthDp}dp, guide card ${landscapeWidgetWidthDp(screenWidthDp)}dp " +
                "(landscape=$landscape)"
        )

        // ── Drag: a parent FrameLayout that takes over the gesture past the touch slop ──
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        var initialX = 0
        var initialY = 0
        var downRawX = 0f
        var downRawY = 0f
        var isDragging = false

        val root = object : FrameLayout(context) {
            private fun beginTouch(ev: MotionEvent) {
                touchTick.longValue += 1
                initialX = params.x
                initialY = params.y
                downRawX = ev.rawX
                downRawY = ev.rawY
                isDragging = false
            }

            private fun passedSlop(ev: MotionEvent): Boolean =
                kotlin.math.abs(ev.rawX - downRawX) > touchSlop ||
                    kotlin.math.abs(ev.rawY - downRawY) > touchSlop

            private fun endTouch(drop: Boolean) {
                touchTick.longValue += 1
                // Dropped on the trash: close the overlay instead of saving the position
                // (a dismissed bubble should not reappear at the bottom of the screen).
                val dismissing = isDragging && drop && dismissArmed.value
                if (isDragging && !dismissing) {
                    // Saved under the orientation the drag happened in.
                    val screen = context.resources.displayMetrics
                    ScreenProfiles.saveBubble(
                        prefs, isLandscape, params.x, params.y, screen.widthPixels, screen.heightPixels
                    )
                }
                isDragging = false
                hideDismissTarget()
                if (dismissing) onDismiss()
            }

            private fun moveWindow(ev: MotionEvent) {
                val requestedX = initialX + (ev.rawX - downRawX).toInt()
                params.x = if (trackerWindowExpanded && params.width > 0) {
                    val screenPx = (screenWidthDp * context.resources.displayMetrics.density).roundToInt()
                    val limit = ((screenPx - params.width) / 2).coerceAtLeast(0)
                    requestedX.coerceIn(-limit, limit)
                } else requestedX
                // Same band the restore enforces: a drop that the next show() would silently
                // move is a position the user never asked for (P3.05).
                val screenHeightPx = context.resources.displayMetrics.heightPixels
                params.y = (initialY + (ev.rawY - downRawY).toInt())
                    .coerceIn(dragYRange(screenHeightPx, height))
                runCatching { wm.updateViewLayout(this, params) }
                // Chat-head style: the trash target appears while dragging the bubble, and
                // arms while the bubble is over it. The expanded card never dismisses - its
                // drags reposition it - so the zone stays away while the card is open.
                if (dismissRoot == null && dismissZoneEnabled.value) showDismissTarget()
                updateDismissArmed()
            }

            /** Arm or disarm the trash target based on where the bubble's centre sits now. */
            private fun updateDismissArmed() {
                if (dismissRoot == null || !dismissZoneEnabled.value) {
                    if (dismissArmed.value) dismissArmed.value = false
                    return
                }
                val dm = context.resources.displayMetrics
                // Both windows are FLAG_LAYOUT_IN_SCREEN and gravity-anchored, so the
                // target centre is exact geometry - no first-frame layout race.
                val bubbleCx = dm.widthPixels / 2f + params.x
                val bubbleCy = params.y + this.height / 2f
                val targetCx = dm.widthPixels / 2f
                val targetCy = dm.heightPixels -
                    (DISMISS_TARGET_MARGIN_DP + DISMISS_TARGET_SIZE_DP / 2f) * dm.density
                dismissArmed.value = shouldArmDismiss(bubbleCx, bubbleCy, targetCx, targetCy, dm.density)
            }

            // Called for every event while a child (Compose) is handling the gesture.
            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> beginTouch(ev)
                    MotionEvent.ACTION_MOVE -> if (!isDragging && passedSlop(ev)) isDragging = true
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!isDragging) endTouch(drop = false)
                }
                // true = steal the gesture: the child gets ACTION_CANCEL (press is dropped,
                // nothing fires) and the rest of the drag arrives in onTouchEvent.
                return isDragging
            }

            // Declared so the click contract is explicit; taps are reported from onTouchEvent.
            override fun performClick(): Boolean = super.performClick()

            // Receives the gesture after we intercepted it, or when nothing underneath
            // (empty padding / background) wanted it.
            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> beginTouch(event)
                    MotionEvent.ACTION_MOVE -> {
                        if (!isDragging && passedSlop(event)) isDragging = true
                        if (isDragging) moveWindow(event)
                    }
                    MotionEvent.ACTION_UP -> {
                        // A tap that was not dragged is a click, reported for accessibility services.
                        if (!isDragging) performClick()
                        // Only an UP may dismiss; a cancelled gesture (call, rotation) never does.
                        endTouch(drop = true)
                    }
                    MotionEvent.ACTION_CANCEL -> endTouch(drop = false)
                }
                return true
            }
        }
        root.addView(
            composeView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )

        // Compose finds its owners from the ROOT view of the window, so set them on both.
        listOf<View>(root, composeView).forEach { v ->
            v.setViewTreeLifecycleOwner(owner)
            v.setViewTreeSavedStateRegistryOwner(owner)
            v.setViewTreeViewModelStoreOwner(owner)
        }
        owner.onStart()
        owner.onResume()

        try {
            wm.addView(root, params)
            overlayRoot = root
            isShowing = true
        } catch (e: Exception) {
            // addView throws when the overlay permission was revoked mid-flight or the window
            // type is rejected. Log it, then tear the owner down so nothing leaks.
            Log.w(TAG, "addView failed, overlay not shown: ${e.message}")
            runCatching { owner.onPause() }
            runCatching { owner.onStop() }
            runCatching { owner.onDestroy() }
            lifecycleOwner = null
            overlayRoot = null
            windowManager = null
            windowParams = null
        }
    }

    /**
     * Show the trash target: its own small overlay window at the bottom centre of the
     * screen, present only while the bubble is being dragged. NOT_TOUCHABLE, so it can
     * never eat touches - it is a drop zone, not a button.
     */
    private fun showDismissTarget() {
        if (dismissRoot != null) return
        val context = app ?: return
        val wm = windowManager ?: return
        val owner = lifecycleOwner ?: return
        val view = ComposeView(context).apply {
            setContent { DismissTarget(active = dismissArmed.value) }
        }
        view.setViewTreeLifecycleOwner(owner)
        view.setViewTreeSavedStateRegistryOwner(owner)
        view.setViewTreeViewModelStoreOwner(owner)
        val density = context.resources.displayMetrics.density
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (DISMISS_TARGET_MARGIN_DP * density).roundToInt()
        }
        runCatching { wm.addView(view, params) }
            .onSuccess { dismissRoot = view }
            .onFailure { Log.w(TAG, "Could not show the dismiss target", it) }
    }

    /** Remove the trash target and disarm it. Idempotent. */
    private fun hideDismissTarget() {
        dismissArmed.value = false
        val view = dismissRoot ?: return
        dismissRoot = null
        runCatching { windowManager?.removeView(view) }
    }

    /** Resize the actual overlay window before the tracker needs its additional space.
     * The compact window remains WRAP_CONTENT so transparent space never eats game touches.
     */
    internal fun setTrackerWindowExpanded(expanded: Boolean) {
        val root = overlayRoot ?: return
        val params = windowParams ?: return
        val wm = windowManager ?: return
        val context = app ?: return
        val density = context.resources.displayMetrics.density
        val screenPx = (screenWidthDp * density).roundToInt().coerceAtLeast(1)
        val targetWidth = if (expanded) {
            (landscapeWidgetWidthDp(screenWidthDp) * density).roundToInt().coerceIn(1, screenPx)
        } else {
            // The guide's compact width; when changing orientation the bubble is smaller,
            // and WRAP_CONTENT will measure it normally.
            (minOf(HEADER_COMPACT_WIDTH_DP, landscapeWidgetWidthDp(screenWidthDp)) * density).roundToInt().coerceIn(1, screenPx)
        }
        if (expanded == trackerWindowExpanded && (!expanded || params.width == targetWidth)) return
        val oldWidth = if (params.width > 0) params.width else root.width
        if (oldWidth > 0 && isLandscape) {
            params.x = resizedWindowOffset(params.x, oldWidth, targetWidth, screenPx)
        }
        params.width = if (expanded) targetWidth else WindowManager.LayoutParams.WRAP_CONTENT
        trackerWindowExpanded = expanded
        runCatching { wm.updateViewLayout(root, params) }
            .onFailure { Log.w(TAG, "Could not resize tracker window", it) }
    }

    /**
     * Called from the service on every rotation. Records the new orientation's screen size,
     * switches the content (bubble or guide), and moves the bubble to that orientation's own
     * saved spot. If that orientation has no saved spot yet, the bubble stays where it is.
     */
    fun onConfigurationChanged(newConfig: Configuration) {
        val landscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        isLandscape = landscape
        val context = app ?: return
        val dm = context.resources.displayMetrics
        val prefs = ScreenProfiles.prefs(context)
        ScreenProfiles.record(prefs, dm.widthPixels, dm.heightPixels, landscape)
        // A drag in flight cannot survive rotation; drop its target window.
        hideDismissTarget()

        val root = overlayRoot ?: return
        val params = windowParams ?: return
        val wm = windowManager ?: return
        screenWidthDp = windowWidthDp(context, wm)
        val saved = ScreenProfiles.savedBubble(prefs, landscape, dm.widthPixels, dm.heightPixels)
        val (x, y) = if (saved != null) {
            clampedOffset(saved.first, saved.second, dm.widthPixels, dm.heightPixels)
        } else {
            // First time in this orientation: keep the bubble where the user left it.
            clampedOffset(params.x, params.y, dm.widthPixels, dm.heightPixels).also { (cx, cy) ->
                ScreenProfiles.saveBubble(prefs, landscape, cx, cy, dm.widthPixels, dm.heightPixels)
            }
        }
        if (x == params.x && y == params.y) return
        params.x = x
        params.y = y
        runCatching { wm.updateViewLayout(root, params) }
    }

    /** Width of the current window area in dp. WindowMetrics on API 30+, displayMetrics below. */
    private fun windowWidthDp(context: Context, wm: WindowManager): Float {
        val density = context.resources.displayMetrics.density
        val widthPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.currentWindowMetrics.bounds.width()
        } else {
            context.resources.displayMetrics.widthPixels
        }
        return widthPx / density
    }

    /**
     * Bubble position for [landscape]: its own saved spot if there is one, otherwise the single
     * position saved before per-orientation positions existed, otherwise the default.
     */
    private fun restoredBubble(
        context: Context,
        prefs: SharedPreferences,
        landscape: Boolean,
        widthPx: Int,
        heightPx: Int
    ): Pair<Int, Int> {
        ScreenProfiles.savedBubble(prefs, landscape, widthPx, heightPx)?.let { (x, y) ->
            return clampedOffset(x, y, widthPx, heightPx)
        }
        val legacy = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val defaultY = (DEFAULT_Y_DP * context.resources.displayMetrics.density).toInt()
        return clampedOffset(legacy.getInt(KEY_X, 0), legacy.getInt(KEY_Y, defaultY), widthPx, heightPx)
    }

    fun hide() {
        // Idempotent - safe to call twice (onDestroy + Hide button).
        if (!isShowing && overlayRoot == null) return
        hideDismissTarget()
        onDismiss = {}
        try {
            overlayRoot?.let { windowManager?.removeView(it) }
        } catch (e: Exception) {
            // removeView throws if the window is already gone (double hide, or the system tore
            // it down). Swallowing is correct because hide() must stay idempotent. Log it.
            Log.w(TAG, "removeView failed during hide(): ${e.message}")
        }
        overlayRoot = null
        windowManager = null
        windowParams = null
        isShowing = false
        trackerWindowExpanded = false
        lifecycleOwner?.let { owner ->
            runCatching { owner.onPause() }
            runCatching { owner.onStop() }
            runCatching { owner.onDestroy() }
        }
        lifecycleOwner = null
    }
}

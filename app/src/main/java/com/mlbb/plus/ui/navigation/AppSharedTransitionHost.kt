package com.mlbb.plus.ui.navigation

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

/** App-wide shared-transition scope for destinations (Batch 9 item 0.5). Null when no host wraps the tree. */
internal val LocalAppSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/**
 * Wraps the app navigation host in a [SharedTransitionLayout] and exposes its scope through
 * [LocalAppSharedTransitionScope]. Phase 1.3 opts hero tiles and the detail header into shared
 * elements with keys like `hero_wallpaper_${id}`.
 */
@Composable
internal fun AppSharedTransitionHost(content: @Composable () -> Unit) {
    SharedTransitionLayout {
        CompositionLocalProvider(LocalAppSharedTransitionScope provides this) {
            content()
        }
    }
}

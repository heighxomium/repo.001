package com.mlbb.plus.ui.navigation

import com.mlbb.plus.ui.model.access.DatasetAccessUiState

/**
 * Which destinations show dataset-derived content (contract §8.3).
 *
 * The classification is explicit and exhaustive by design: a new screen has to be added here
 * with a decision, rather than inheriting "safe" by default. Home and Settings are the only
 * non-dataset destinations. While locked the composition root withholds the shell and the
 * destination graph entirely (the gate is the whole screen), so neither is reachable as a tab;
 * this classification still backs the per-route lock layer for any graph composed directly.
 *
 * Hero, item and patch data, the role guides, the Academy tables and the Knowledge Base all read
 * the dataset snapshot, so every route except Home and Settings is protected.
 */
internal enum class ScreenAccess { SAFE, PROTECTED }

internal fun AppTab.access(): ScreenAccess = when (this) {
    AppTab.HOME, AppTab.SETTINGS -> ScreenAccess.SAFE
    AppTab.HEROES, AppTab.ITEMS, AppTab.PATCH -> ScreenAccess.PROTECTED
}

/** A route is protected when it is not Home or Settings. Unknown routes are protected. */
internal fun isProtectedRoute(route: AppRoute): Boolean = when (route) {
    AppRoute.HomeRoute, AppRoute.SettingsRoute -> false
    AppRoute.HeroesRoute, AppRoute.ItemsRoute, AppRoute.PatchRoute, AppRoute.KnowledgeBaseRoute -> true
    is AppRoute.HeroDetailRoute, is AppRoute.ItemDetailRoute -> true
}

/**
 * The single decision the UI and the widget share: only a currently approved state grants access.
 *
 * It lives here, on the merged UI value, and is deliberately the only extension of its name: an
 * earlier version also declared it on [com.mlbb.plus.ui.model.access.AccessState], and Kotlin then
 * resolves the receiver by the call site's static type, which silently rejected the UI-state call.
 * [DatasetAccessUiState] is already derived from the coordinator's freshness-re-evaluated
 * snapshot, so a stale approval locks here even if no recheck has run yet.
 */
internal fun DatasetAccessUiState.permitsProtectedContent(): Boolean =
    phase == DatasetAccessUiState.Phase.APPROVED

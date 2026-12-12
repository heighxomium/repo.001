package com.mlbb.plus.ui.navigation

import com.mlbb.plus.ui.model.access.DatasetAccessUiState

/**
 * Which destinations show dataset-derived content (contract §8.3).
 *
 * The classification is explicit and exhaustive by design: a new screen has to be added here
 * with a decision, rather than inheriting "safe" by default. Home and Settings are the only
 * screens reachable while locked, and even they render a reduced, non-dataset view (see
 * `LockedHome` / `LockedSettingsCard`).
 *
 * Hero, item and patch data, the role guides, the Academy tables and the Knowledge Base all read
 * the dataset snapshot, so every route except Home and Settings is protected.
 */
internal enum class ScreenAccess { SAFE, PROTECTED }

internal fun AppTab.access(): ScreenAccess = when (this) {
    AppTab.HOME, AppTab.SETTINGS -> ScreenAccess.SAFE
    AppTab.HEROES, AppTab.ITEMS, AppTab.PATCH -> ScreenAccess.PROTECTED
}

/**
 * True when the user may see this tab in the navigation chrome. Hiding the tab is a courtesy,
 * not the control: [AppNavHost] also refuses to compose the destination (contract §7 "not merely
 * by hiding navigation buttons").
 */
internal fun AppTab.visibleWhileLocked(): Boolean = access() == ScreenAccess.SAFE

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

package com.mlbb.plus.ui.navigation

import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import kotlin.reflect.KClass

/**
 * Route matching for the app shell, kept free of Compose and NavController so it is testable.
 *
 * The shell needs two different questions answered about the back stack, and they are not the
 * same set of destinations: whether the *current* destination is a top-level tab (the bottom bar
 * shows) and whether the current destination *belongs to* a tab (the tab stays highlighted while a
 * detail screen is on top of it, which is what `NavDestination.hierarchy` answers).
 */

/** The route types this destination itself matches, as a plain set. */
internal fun NavDestination?.activeRoutes(): Set<KClass<out AppRoute>> = setOfNotNull(
    AppRoute.HomeRoute::class.takeIf { hasRoute<AppRoute.HomeRoute>() },
    AppRoute.HeroesRoute::class.takeIf { hasRoute<AppRoute.HeroesRoute>() },
    AppRoute.HeroDetailRoute::class.takeIf { hasRoute<AppRoute.HeroDetailRoute>() },
    AppRoute.ItemsRoute::class.takeIf { hasRoute<AppRoute.ItemsRoute>() },
    AppRoute.ItemDetailRoute::class.takeIf { hasRoute<AppRoute.ItemDetailRoute>() },
    AppRoute.PatchRoute::class.takeIf { hasRoute<AppRoute.PatchRoute>() },
    AppRoute.SettingsRoute::class.takeIf { hasRoute<AppRoute.SettingsRoute>() },
    AppRoute.KnowledgeBaseRoute::class.takeIf { hasRoute<AppRoute.KnowledgeBaseRoute>() }
)

/** The route types of this destination and its parents, so a detail screen still selects its tab. */
internal fun NavDestination?.hierarchyRoutes(): Set<KClass<out AppRoute>> =
    this?.hierarchy?.flatMap { parent -> parent.activeRoutes() }?.toSet() ?: emptySet()

/** Destinations that carry the bottom bar: the five tabs, and no destination at all (first frame). */
private val TOP_LEVEL_ROUTES: Set<KClass<out AppRoute>> = setOf(
    AppRoute.HomeRoute::class,
    AppRoute.HeroesRoute::class,
    AppRoute.ItemsRoute::class,
    AppRoute.PatchRoute::class,
    AppRoute.SettingsRoute::class
)

/** True while a top-level destination is current (or none is yet), i.e. the bottom bar shows. */
internal fun isTopLevelDestination(activeRoutes: Set<KClass<out AppRoute>>): Boolean =
    activeRoutes.isEmpty() || TOP_LEVEL_ROUTES.any { it in activeRoutes }

/**
 * True when this tab owns one of [activeRoutes] — its own destination or a detail destination
 * pushed on top of it. Pass [hierarchyRoutes] so Hero Detail keeps HEROES selected.
 */
internal fun AppTab.owns(activeRoutes: Set<KClass<out AppRoute>>): Boolean = when (this) {
    AppTab.HOME -> AppRoute.HomeRoute::class in activeRoutes
    AppTab.HEROES -> AppRoute.HeroesRoute::class in activeRoutes ||
        AppRoute.HeroDetailRoute::class in activeRoutes

    AppTab.ITEMS -> AppRoute.ItemsRoute::class in activeRoutes ||
        AppRoute.ItemDetailRoute::class in activeRoutes

    AppTab.PATCH -> AppRoute.PatchRoute::class in activeRoutes
    AppTab.SETTINGS -> AppRoute.SettingsRoute::class in activeRoutes ||
        AppRoute.KnowledgeBaseRoute::class in activeRoutes
}

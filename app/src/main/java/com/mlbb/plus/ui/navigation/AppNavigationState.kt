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
    AppRoute.HomeRoute::class.takeIf { this?.hasRoute<AppRoute.HomeRoute>() == true },
    AppRoute.HeroesRoute::class.takeIf { this?.hasRoute<AppRoute.HeroesRoute>() == true },
    AppRoute.HeroDetailRoute::class.takeIf { this?.hasRoute<AppRoute.HeroDetailRoute>() == true },
    AppRoute.ItemsRoute::class.takeIf { this?.hasRoute<AppRoute.ItemsRoute>() == true },
    AppRoute.ItemDetailRoute::class.takeIf { this?.hasRoute<AppRoute.ItemDetailRoute>() == true },
    AppRoute.PatchRoute::class.takeIf { this?.hasRoute<AppRoute.PatchRoute>() == true },
    AppRoute.SettingsRoute::class.takeIf { this?.hasRoute<AppRoute.SettingsRoute>() == true },
    AppRoute.KnowledgeBaseRoute::class.takeIf { this?.hasRoute<AppRoute.KnowledgeBaseRoute>() == true },
    AppRoute.SettingsFloatingGuideRoute::class.takeIf { this?.hasRoute<AppRoute.SettingsFloatingGuideRoute>() == true },
    AppRoute.SettingsDatasetsRoute::class.takeIf { this?.hasRoute<AppRoute.SettingsDatasetsRoute>() == true },
    AppRoute.SettingsSecurityRoute::class.takeIf { this?.hasRoute<AppRoute.SettingsSecurityRoute>() == true },
    AppRoute.SettingsSetupRoute::class.takeIf { this?.hasRoute<AppRoute.SettingsSetupRoute>() == true },
    AppRoute.FloatingGuideSetupRoute::class.takeIf { this?.hasRoute<AppRoute.FloatingGuideSetupRoute>() == true },
    AppRoute.AccountRoute::class.takeIf { this?.hasRoute<AppRoute.AccountRoute>() == true }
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
        AppRoute.KnowledgeBaseRoute::class in activeRoutes ||
        AppRoute.SettingsFloatingGuideRoute::class in activeRoutes ||
        AppRoute.SettingsDatasetsRoute::class in activeRoutes ||
        AppRoute.SettingsSecurityRoute::class in activeRoutes ||
        AppRoute.SettingsSetupRoute::class in activeRoutes ||
        AppRoute.FloatingGuideSetupRoute::class in activeRoutes ||
        AppRoute.AccountRoute::class in activeRoutes
}

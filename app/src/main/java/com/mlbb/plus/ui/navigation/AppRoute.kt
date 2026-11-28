package com.mlbb.plus.ui.navigation

import com.mlbb.plus.ui.icons.FaGlyph
import com.mlbb.plus.ui.icons.FaIcons
import kotlinx.serialization.Serializable

/** Top-level bottom bar / navigation rail destinations, rendered with bundled FA 6 glyphs. */
enum class AppTab(val label: String, val icon: FaGlyph, val testTag: String) {
    HOME("Home", FaIcons.House, "nav_tab_home"),
    HEROES("Heroes", FaIcons.UserGroup, "nav_tab_heroes"),
    ITEMS("Items", FaIcons.LayerGroup, "nav_tab_items"),
    PATCH("Patch", FaIcons.ClockRotateLeft, "nav_tab_patch"),
    SETTINGS("Settings", FaIcons.Gear, "nav_tab_settings")
}

/** Type-safe Navigation Compose destination keys. */
sealed interface AppRoute {
    @Serializable
    data object HomeRoute : AppRoute

    @Serializable
    data object HeroesRoute : AppRoute

    @Serializable
    data class HeroDetailRoute(val heroId: Int) : AppRoute

    @Serializable
    data object ItemsRoute : AppRoute

    @Serializable
    data class ItemDetailRoute(val itemId: Int) : AppRoute

    @Serializable
    data object PatchRoute : AppRoute

    @Serializable
    data object SettingsRoute : AppRoute

    @Serializable
    data object KnowledgeBaseRoute : AppRoute
}

fun AppTab.toRoute(): AppRoute = when (this) {
    AppTab.HOME -> AppRoute.HomeRoute
    AppTab.HEROES -> AppRoute.HeroesRoute
    AppTab.ITEMS -> AppRoute.ItemsRoute
    AppTab.PATCH -> AppRoute.PatchRoute
    AppTab.SETTINGS -> AppRoute.SettingsRoute
}

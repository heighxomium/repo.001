package com.mlbb.plus.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import com.mlbb.plus.R
import com.mlbb.plus.ui.icons.AppIcons
import kotlinx.serialization.Serializable

/** Top-level bottom bar / navigation rail destinations, rendered with Tabler icons. */
enum class AppTab(@StringRes val labelRes: Int, val icon: ImageVector, val testTag: String) {
    HOME(R.string.nav_home, AppIcons.House, "nav_tab_home"),
    HEROES(R.string.nav_heroes, AppIcons.UserGroup, "nav_tab_heroes"),
    ITEMS(R.string.nav_items, AppIcons.LayerGroup, "nav_tab_items"),
    PATCH(R.string.nav_patch, AppIcons.ClockRotateLeft, "nav_tab_patch"),
    SETTINGS(R.string.nav_settings, AppIcons.Gear, "nav_tab_settings")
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

package com.mlbb.plus.ui.navigation

import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.Item

/**
 * Resolves the ids screens emit into a detail route, or into nothing when the loaded snapshot has
 * no such record.
 *
 * Screens emit whatever id their data carries; only the shell knows which ids the current snapshot
 * actually contains. Keeping the guard here means a stale id (a guide pick from an older
 * generation, a patch-notes row for a hero that was retired) cannot push a destination that would
 * immediately render its empty state.
 */
internal class DetailRouteResolver(heroIds: Collection<Int>, itemIds: Collection<Int>) {
    private val knownHeroes = heroIds.toSet()
    private val knownItems = itemIds.toSet()

    fun heroRoute(heroId: Int): AppRoute.HeroDetailRoute? =
        AppRoute.HeroDetailRoute(heroId).takeIf { heroId in knownHeroes }

    fun itemRoute(itemId: Int): AppRoute.ItemDetailRoute? =
        AppRoute.ItemDetailRoute(itemId).takeIf { itemId in knownItems }

    fun knowsHero(heroId: Int): Boolean = heroId in knownHeroes

    fun knowsItem(itemId: Int): Boolean = itemId in knownItems
}

/**
 * Every navigation the app performs, in one place instead of inline in the Activity.
 *
 * Destinations are constructed from [AppRoute] only; the NavController never leaves this class, so
 * a screen cannot pop, replace or re-parent the back stack on its own.
 */
internal class AppNavigator(
    private val navController: NavHostController,
    private val detailRoutes: DetailRouteResolver
) {
    /** Hero Detail for an id the snapshot contains; no-op for an id it does not. */
    fun openHeroDetail(heroId: Int) {
        detailRoutes.heroRoute(heroId)?.let { navController.navigate(it) }
    }

    fun openHero(hero: Hero) = openHeroDetail(hero.id)

    /** Item Detail for an id the snapshot contains; no-op for an id it does not. */
    fun openItemDetail(itemId: Int) {
        detailRoutes.itemRoute(itemId)?.let { navController.navigate(it) }
    }

    fun openItem(item: Item) = openItemDetail(item.id)

    fun openKnowledgeBase() {
        navController.navigate(AppRoute.KnowledgeBaseRoute)
    }

    /** Settings list rows push their detail screens (Phase 3 subscreens). */
    fun openFloatingGuideSettings() {
        navController.navigate(AppRoute.SettingsFloatingGuideRoute)
    }

    fun openSettingsDatasets() {
        navController.navigate(AppRoute.SettingsDatasetsRoute)
    }

    fun openSettingsSecurity() {
        navController.navigate(AppRoute.SettingsSecurityRoute)
    }

    fun openSettingsSetup() {
        navController.navigate(AppRoute.SettingsSetupRoute)
    }

    /** Guided permission setup: from Home's Enable Widget, or from a status row's fix path. */
    fun openFloatingGuideSetup() {
        navController.navigate(AppRoute.FloatingGuideSetupRoute)
    }

    fun openAccount() {
        navController.navigate(AppRoute.AccountRoute)
    }

    /**
     * Open the Datasets subscreen, where the app's consolidated data-source credit lives.
     *
     * Every "API source" link in the app calls this: land on the Settings tab, then push the
     * Datasets destination on top of it. Expanding the Data status & troubleshooting section and
     * scrolling to the credit is that screen's own concern — the caller owns a counter it hands
     * to the Datasets destination (see `DataFilesSection.openRequest`) — so this only moves the
     * back stack, with the same saved-state rules as tapping the Settings tab.
     */
    fun openDataStatus() {
        selectTab(AppTab.SETTINGS)
        navController.navigate(AppRoute.SettingsDatasetsRoute) {
            launchSingleTop = true
        }
    }

    /** Tab navigation: keep each tab's saved state, never stack a second copy of it. */
    fun selectTab(tab: AppTab) {
        navController.navigate(tab.toRoute()) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun back() {
        navController.popBackStack()
    }

    /**
     * Discard everything above Home, landing on Home itself.
     *
     * Called when the session locks: the gate replaces the whole graph, and the accepted cost of
     * the closed auth flow is that the back stack does not survive the lock, so a later
     * re-approval lands on Home rather than reopening the screen that was open when the session
     * went stale. No saved state is restored for the discarded destinations.
     */
    fun resetToHome() {
        navController.navigate(AppRoute.HomeRoute) {
            popUpTo(navController.graph.findStartDestination().id) {
                inclusive = false
            }
            launchSingleTop = true
        }
    }
}

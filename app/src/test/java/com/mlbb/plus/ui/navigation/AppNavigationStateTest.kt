package com.mlbb.plus.ui.navigation

import kotlin.reflect.KClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The shell's route rules, kept pure in `AppNavigationState.kt` so they can be checked without a
 * NavController: which destinations carry the bottom bar, which tab stays highlighted under a
 * detail screen, and which ids may open one at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppNavigationStateTest {

    @Test
    fun noDestinationYetIsTopLevelAndSelectsNoTab() {
        assertTrue("the first frame has no destination and must still show the bar", isTopLevelDestination(emptySet()))
        AppTab.entries.forEach { tab ->
            assertFalse("$tab must not be highlighted with no destination", tab.owns(emptySet()))
        }
    }

    @Test
    fun everyTabDestinationIsTopLevelAndSelectsOnlyItself() {
        AppTab.entries.forEach { tab ->
            val routes: Set<KClass<out AppRoute>> = setOf(tab.toRoute()::class)
            assertTrue("$tab shows the bottom bar", isTopLevelDestination(routes))
            assertEquals("$tab is the only highlighted tab", listOf(tab), AppTab.entries.filter { it.owns(routes) })
        }
    }

    @Test
    fun heroDetailHidesTheBottomBarAndKeepsHeroesHighlighted() {
        val detailOnly: Set<KClass<out AppRoute>> = setOf(AppRoute.HeroDetailRoute::class)
        assertFalse(isTopLevelDestination(detailOnly))

        // What the shell actually reads: the destination's hierarchy, i.e. the tab it was pushed on.
        val onHeroesTab: Set<KClass<out AppRoute>> =
            setOf(AppRoute.HeroesRoute::class, AppRoute.HeroDetailRoute::class)
        assertTrue(AppTab.HEROES.owns(onHeroesTab))
        AppTab.entries.filter { it != AppTab.HEROES }.forEach { tab ->
            assertFalse("$tab must not light up under Hero Detail", tab.owns(onHeroesTab))
        }
    }

    @Test
    fun itemDetailHidesTheBottomBarAndKeepsItemsHighlighted() {
        assertFalse(isTopLevelDestination(setOf(AppRoute.ItemDetailRoute::class)))
        val onItemsTab: Set<KClass<out AppRoute>> =
            setOf(AppRoute.ItemsRoute::class, AppRoute.ItemDetailRoute::class)
        assertEquals(listOf(AppTab.ITEMS), AppTab.entries.filter { it.owns(onItemsTab) })
    }

    @Test
    fun theKnowledgeBaseIsADetailOfSettings() {
        assertFalse(isTopLevelDestination(setOf(AppRoute.KnowledgeBaseRoute::class)))
        val onSettingsTab: Set<KClass<out AppRoute>> =
            setOf(AppRoute.SettingsRoute::class, AppRoute.KnowledgeBaseRoute::class)
        assertEquals(listOf(AppTab.SETTINGS), AppTab.entries.filter { it.owns(onSettingsTab) })
    }

    @Test
    fun detailRoutesResolveOnlyForIdsTheSnapshotContains() {
        val resolver = DetailRouteResolver(heroIds = listOf(1, 2), itemIds = listOf(10))

        assertEquals(AppRoute.HeroDetailRoute(1), resolver.heroRoute(1))
        assertEquals(AppRoute.HeroDetailRoute(2), resolver.heroRoute(2))
        assertNull("an id outside the snapshot must not push a destination", resolver.heroRoute(99))

        assertEquals(AppRoute.ItemDetailRoute(10), resolver.itemRoute(10))
        assertNull(resolver.itemRoute(11))

        assertTrue(resolver.knowsHero(2))
        assertFalse(resolver.knowsItem(2))
    }

    @Test
    fun anEmptySnapshotResolvesNoDetailRouteAtAll() {
        val resolver = DetailRouteResolver(heroIds = emptyList(), itemIds = emptyList())
        assertNull(resolver.heroRoute(1))
        assertNull(resolver.itemRoute(1))
    }
}

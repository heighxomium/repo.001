package com.mlbb.plus.ui.navigation

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.mlbb.plus.R
import com.mlbb.plus.ui.model.DatasetUpdateState
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.loadBundledSnapshot
import com.mlbb.plus.ui.screens.AccessGateTags
import com.mlbb.plus.ui.state.DatasetAccessUiState
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import com.mlbb.plus.ui.viewmodel.AppUiState
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The destination graph on its own: start destination, the lock layer, the sync states and the
 * honest empty state for an id the snapshot no longer carries.
 *
 * `AppRootClosedGateTest` covers the same rules from the composition root (shell withheld while
 * locked); this file composes [AppNavHost] directly, which is the graph a restored back stack or
 * a deep link actually lands in — including the case the production root no longer reaches
 * (a graph composed while locked, where Home itself carries the gate).
 *
 * The transitions are deliberately `EnterTransition.None`/`ExitTransition.None`; what matters
 * here is which destination is on screen and what it renders, never how it got there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppNavHostTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var snapshot: GameDataSnapshot
    private lateinit var navController: NavHostController

    private val approved = DatasetAccessUiState(
        phase = DatasetAccessUiState.Phase.APPROVED,
        signedIn = true
    )
    private val denied = DatasetAccessUiState(
        phase = DatasetAccessUiState.Phase.DENIED,
        signedIn = true
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        snapshot = loadBundledSnapshot(context)
    }

    private fun setGraph(
        access: DatasetAccessUiState,
        isDataReady: Boolean = true,
        datasetUpdateState: DatasetUpdateState = DatasetUpdateState(),
        onRetryDatasetSync: () -> Unit = {}
    ) {
        composeRule.setContent {
            navController = rememberNavController()
            val navigator = AppNavigator(
                navController = navController,
                detailRoutes = DetailRouteResolver(
                    heroIds = snapshot.heroesById.keys,
                    itemIds = snapshot.itemsById.keys
                )
            )
            MLBBPlusTheme {
                AppNavHost(
                    navController = navController,
                    navigator = navigator,
                    dataSnapshot = snapshot,
                    uiState = AppUiState(),
                    callbacks = AppScreenCallbacks(
                        onRoleChange = {},
                        onRoleTypeChange = {},
                        onLaunchWidget = {},
                        onBackgroundStartReturned = {},
                        onRunIntegrityChecks = {},
                        onRequestOverlayPermission = {}
                    ),
                    access = access,
                    onSignIn = { _, _, _ -> },
                    onSignUp = { _, _, _ -> },
                    onSignOut = {},
                    onRetryAccess = {},
                    isDataReady = isDataReady,
                    datasetUpdateState = datasetUpdateState,
                    onRetryDatasetSync = onRetryDatasetSync
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun navigateTo(route: AppRoute) {
        composeRule.runOnUiThread { navController.navigate(route) }
        composeRule.waitForIdle()
    }

    @Test
    fun anApprovedGraphStartsOnHome() {
        setGraph(approved)

        // Home's launch CTA is the same node the root-level gate test lands on after re-approval.
        composeRule.onNodeWithTag("home_launch_button").assertExists()
        composeRule.onNodeWithTag(AccessGateTags.ROOT).assertDoesNotExist()
    }

    @Test
    fun aGraphComposedWhileLockedCarriesTheGateOnHomeItself() {
        setGraph(denied)

        // Production composes the gate alone instead of this graph, but the branch stays as the
        // lock layer for a graph composed directly: Home renders the gate, never its own content.
        composeRule.onNodeWithTag(AccessGateTags.ROOT).assertExists()
        composeRule.onNodeWithTag("home_launch_button").assertDoesNotExist()
    }

    @Test
    fun aLockedProtectedDestinationShowsTheLockNeverTheContent() {
        setGraph(denied)
        navigateTo(AppRoute.HeroesRoute)

        // A restored back stack or a deep link into a protected route lands on the lock screen
        // with a way out — not on the dataset the session may not see.
        composeRule.onNodeWithTag(AccessGateTags.ROOT).assertExists()
        composeRule.onNodeWithTag("heroes_search_input").assertDoesNotExist()
    }

    @Test
    fun homeWaitsWithTheSyncStateUntilTheFirstSnapshotLands() {
        setGraph(approved, isDataReady = false)

        val downloading = context.getString(R.string.dataset_sync_downloading)
        val retryLabel = context.getString(R.string.dataset_sync_retry)

        // Idle: no failure to report and nothing running — the plain loading state, no retry.
        composeRule.onNodeWithText(context.getString(R.string.state_loading)).assertExists()
        composeRule.onNodeWithText(downloading).assertDoesNotExist()
        composeRule.onNodeWithText(retryLabel).assertDoesNotExist()
    }

    @Test
    fun aRunningSyncOffersTheDownloadingCopyAndNoRetry() {
        setGraph(
            approved,
            isDataReady = false,
            datasetUpdateState = DatasetUpdateState(running = true)
        )

        composeRule.onNodeWithText(context.getString(R.string.dataset_sync_downloading)).assertExists()
        // Retry beside a download that is still running would invite a second, duplicate request.
        composeRule.onNodeWithText(context.getString(R.string.dataset_sync_retry)).assertDoesNotExist()
    }

    @Test
    fun aFailedSyncOffersExactlyOneRetryAndItFiresTheCallback() {
        var retries = 0
        setGraph(
            approved,
            isDataReady = false,
            datasetUpdateState = DatasetUpdateState(message = "no route to the dataset API"),
            onRetryDatasetSync = { retries++ }
        )

        composeRule.onNodeWithText(context.getString(R.string.dataset_sync_retry)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, retries)
    }

    @Test
    fun anUnknownHeroIdShowsAnHonestEmptyStateWithAWayOut() {
        setGraph(approved)
        navigateTo(AppRoute.HeroDetailRoute(999_999_999))

        // Reachable only through a restored back stack whose id the current snapshot no longer
        // carries: an empty state and a back action, never a blank screen.
        composeRule.onNodeWithText(context.getString(R.string.state_empty_title)).assertExists()

        composeRule.onNodeWithText(context.getString(R.string.action_back)).performClick()
        composeRule.waitForIdle()
        // The way out pops back to Home rather than leaving a dead destination on screen.
        composeRule.onNodeWithTag("home_launch_button").assertExists()
    }

    @Test
    fun protectedRendersContentOnlyWhileTheSessionIsApproved() {
        var canShow by mutableStateOf(true)
        composeRule.setContent {
            Protected(
                canShowDataset = canShow,
                locked = { Box(Modifier.testTag("protected_locked")) },
                content = { Box(Modifier.testTag("protected_content")) }
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("protected_content").assertExists()
        composeRule.onNodeWithTag("protected_locked").assertDoesNotExist()

        composeRule.runOnUiThread { canShow = false }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("protected_locked").assertExists()
        composeRule.onNodeWithTag("protected_content").assertDoesNotExist()
    }

    @Test
    fun theLockedDestinationSlotIsTheSameLockScreenForEveryProtectedRoute() {
        val signedOut = DatasetAccessUiState(
            phase = DatasetAccessUiState.Phase.SIGNED_OUT,
            signedIn = false
        )
        composeRule.setContent {
            MLBBPlusTheme {
                val slot = remember {
                    LockedDestinationSlot(
                        access = signedOut,
                        onSignIn = { _, _, _ -> },
                        onSignUp = { _, _, _ -> },
                        onSignOut = {},
                        onRetryAccess = {},
                        onBack = {}
                    )
                }
                slot()
            }
        }
        composeRule.waitForIdle()

        // One captured slot, one implementation: the gate every protected destination falls back to.
        composeRule.onNodeWithTag(AccessGateTags.ROOT).assertExists()
        composeRule.onNodeWithTag(AccessGateTags.SIGN_IN).assertExists()
    }
}

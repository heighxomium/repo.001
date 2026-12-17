package com.mlbb.plus.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameDataSnapshotGate
import com.mlbb.plus.ui.model.asAppStateProvider
import com.mlbb.plus.ui.model.loadBundledSnapshot
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.navigation.AppTab
import com.mlbb.plus.ui.screens.AccessGateTags
import com.mlbb.plus.ui.viewmodel.AppViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The closed auth flow at the composition root (replaces the old `AppShellLockTest`, which
 * pinned the opposite rule — a shell filtered to the two SAFE tabs while locked).
 *
 * Now the shell and the destination graph are not composed at all while locked: no tabs, no
 * rail, no snackbar host, the gate is the whole screen. Locking also discards the back stack
 * above Home, so re-approval lands on Home rather than the screen that was open.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppRootClosedGateTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val denied = DatasetAccessUiState(
        phase = DatasetAccessUiState.Phase.DENIED,
        signedIn = true
    )
    private val approved = DatasetAccessUiState(
        phase = DatasetAccessUiState.Phase.APPROVED,
        signedIn = true
    )

    private lateinit var gate: GameDataSnapshotGate
    private lateinit var accessFlow: MutableStateFlow<DatasetAccessUiState>

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(AppViewModel.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    private fun setApp(initial: DatasetAccessUiState) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val snapshot = loadBundledSnapshot(context)
        gate = GameDataSnapshotGate { snapshot }
        gate.setUnlocked(initial.permitsProtectedContent)
        accessFlow = MutableStateFlow(initial)
        val viewModel = AppViewModel(appStateDataProvider = snapshot.asAppStateProvider())
        composeRule.setContent {
            MLBBPlusApp(
                snapshotGate = gate,
                viewModel = viewModel,
                accessFlow = accessFlow,
                onSignIn = { _, _, _ -> },
                onSignUp = { _, _, _ -> },
                onSignOut = {},
                onRetryAccess = {},
                onLaunchWidget = { _, _ -> false }
            )
        }
        composeRule.waitForIdle()
    }

    private fun setAccess(state: DatasetAccessUiState) {
        gate.setUnlocked(state.permitsProtectedContent)
        accessFlow.value = state
        composeRule.waitForIdle()
    }

    @Test
    fun aLockedAppIsTheGateAloneWithNoShellChrome() {
        setApp(denied)

        composeRule.onNodeWithTag(AccessGateTags.ROOT).assertExists()
        AppTab.entries.forEach { tab ->
            composeRule.onNodeWithTag(tab.testTag).assertDoesNotExist()
        }
        // The surfaces Settings used to carry for a locked-out account live on the gate itself:
        // sign-out (already there) and one help line. There is deliberately no delete card on
        // the gate (owner decision) — deletion lives on the Account destination after a full
        // sign-in, and the help dialog carries the owner's contact details meanwhile.
        composeRule.onNodeWithTag(AccessGateTags.SIGN_OUT).assertExists()
        composeRule.onNodeWithTag("settings_delete_account").assertDoesNotExist()
        composeRule.onNodeWithTag(AccessGateTags.HELP).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun anApprovedAppComposesTheShellWithEveryTab() {
        setApp(approved)

        composeRule.onNodeWithTag(AccessGateTags.ROOT).assertDoesNotExist()
        AppTab.entries.forEach { tab ->
            composeRule.onNodeWithTag(tab.testTag).assertExists()
        }
    }

    @Test
    fun relockingDiscardsTheBackStackSoReapprovalLandsOnHome() {
        setApp(approved)

        composeRule.onNodeWithTag(AppTab.HEROES.testTag).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("heroes_search_input").assertExists()

        setAccess(denied)
        composeRule.onNodeWithTag(AccessGateTags.ROOT).assertExists()
        AppTab.entries.forEach { tab ->
            composeRule.onNodeWithTag(tab.testTag).assertDoesNotExist()
        }

        setAccess(approved)
        // Back on Home, not reopening Heroes: the lock discarded everything above Home.
        composeRule.onNodeWithTag("heroes_search_input").assertDoesNotExist()
        composeRule.onNodeWithTag("home_launch_button").assertExists()
    }
}

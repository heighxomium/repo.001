package com.mlbb.plus.ui.model.access

import com.mlbb.plus.R
import com.mlbb.plus.ui.model.EmptyGameDataSnapshot
import com.mlbb.plus.ui.model.GameDataSnapshotGate
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.navigation.AppRoute
import com.mlbb.plus.ui.navigation.AppTab
import com.mlbb.plus.ui.navigation.ScreenAccess
import com.mlbb.plus.ui.navigation.access
import com.mlbb.plus.ui.navigation.isProtectedRoute
import com.mlbb.plus.ui.state.DatasetAccessUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every entry point's access decision, in one place (contract §8.3).
 *
 * The plan's Android gate lists the surfaces that must be gated: routes, a restored back stack,
 * deep links, Home and Settings, the widget, boot and the notification. Most of those are
 * Compose-side, but the *decisions* they make are pure functions, and this test pins them.
 */
class AccessGatingTest {
    private val realSnapshot = GameDataSnapshot(isLoaded = true, heroesLatest = true)

    @Test
    fun onlyAProvedStatePermitsProtectedContent() {
        val states = listOf(
            AccessState.SignedOut,
            AccessState.Checking,
            AccessState.Denied(AccessState.DenialReason.NOT_APPROVED),
            AccessState.Denied(AccessState.DenialReason.REVOKED),
            AccessState.Unavailable("timeout")
        )
        states.forEach { state ->
            assertFalse("$state must not unlock", state.grantsAccess)
            val merged = mergeAccessUiState(state, signedIn = true, authState = AuthUiState.SignedOut)
            assertFalse("$state must not unlock the UI", merged.permitsProtectedContent)
        }
        assertTrue(AccessState.Approved.grantsAccess)
        assertTrue(
            mergeAccessUiState(AccessState.Approved, signedIn = true, authState = AuthUiState.SignedOut)
                .permitsProtectedContent
        )
    }

    @Test
    fun everyDestinationExceptHomeAndSettingsIsProtected() {
        assertFalse(isProtectedRoute(AppRoute.HomeRoute))
        assertFalse(isProtectedRoute(AppRoute.SettingsRoute))
        assertTrue(isProtectedRoute(AppRoute.HeroesRoute))
        assertTrue(isProtectedRoute(AppRoute.ItemsRoute))
        assertTrue(isProtectedRoute(AppRoute.PatchRoute))
        assertTrue(isProtectedRoute(AppRoute.KnowledgeBaseRoute))
        assertTrue(isProtectedRoute(AppRoute.HeroDetailRoute(heroId = 993)))
        assertTrue(isProtectedRoute(AppRoute.ItemDetailRoute(itemId = 12)))
    }

    @Test
    fun settingsSubscreensAreClassifiedByTheirContent() {
        // Phase 3: only the Datasets subscreen shows dataset-derived content (file
        // versions, the download log, per-file diagnostics); the other subscreens and
        // the account destination carry preferences, permission status or identity,
        // which stay reachable while locked — a denied account must still be able to
        // sign out from there. (Deletion is no longer part of that rationale: it needs
        // a full sign-in and lives behind approval; the gate routes deletion requests
        // to the owner's contact details instead.)
        assertTrue(isProtectedRoute(AppRoute.SettingsDatasetsRoute))
        assertFalse(isProtectedRoute(AppRoute.SettingsFloatingGuideRoute))
        assertFalse(isProtectedRoute(AppRoute.SettingsSecurityRoute))
        assertFalse(isProtectedRoute(AppRoute.SettingsSetupRoute))
        assertFalse(isProtectedRoute(AppRoute.FloatingGuideSetupRoute))
        assertFalse(isProtectedRoute(AppRoute.AccountRoute))
    }

    @Test
    fun onlyHomeAndSettingsAreSafeBehindTheClosedGate() {
        // The shell is no longer filtered tab-by-tab while locked: `MLBBPlusApp` withholds the
        // shell and the graph entirely, so no tab is visible at all (pinned by
        // `AppRootClosedGateTest`). What stays is the classification underneath it, and the
        // per-route lock that reads it when a graph is composed directly.
        assertEquals(ScreenAccess.SAFE, AppTab.HOME.access())
        assertEquals(ScreenAccess.SAFE, AppTab.SETTINGS.access())
        listOf(
            AppTab.HEROES to AppRoute.HeroesRoute,
            AppTab.ITEMS to AppRoute.ItemsRoute,
            AppTab.PATCH to AppRoute.PatchRoute
        ).forEach { (tab, route) ->
            assertEquals("$tab is dataset-derived", ScreenAccess.PROTECTED, tab.access())
            assertTrue(isProtectedRoute(route))
        }
    }

    @Test
    fun aLockedGateHandsOutAnEmptySnapshotNotTheRealOne() {
        val gate = GameDataSnapshotGate { realSnapshot }
        gate.setUnlocked(false)
        assertFalse(gate.mayRenderDatasetContent())
        val locked = gate.snapshotForComposition()
        assertEquals(EmptyGameDataSnapshot, locked)
        assertTrue(locked.heroes.isEmpty())
        assertTrue(locked.heroesById.isEmpty())
        assertTrue(locked.guides.isEmpty())
        assertFalse("a locked snapshot must not claim to be loaded", locked.isLoaded)
        // The live value is still reachable, but only for code that proved it may use it.
        assertSame(realSnapshot, gate.liveSnapshot())
    }

    @Test
    fun anUnlockedGateHandsOutTheLiveSnapshot() {
        val gate = GameDataSnapshotGate { realSnapshot }
        gate.setUnlocked(true)
        assertTrue(gate.mayRenderDatasetContent())
        assertSame(realSnapshot, gate.snapshotForComposition())
    }

    @Test
    fun lockingAfterUnlockingTakesTheDataAwayAgain() {
        val gate = GameDataSnapshotGate { realSnapshot }
        gate.setUnlocked(true)
        assertSame(realSnapshot, gate.snapshotForComposition())
        // A revocation, a revoked refresh token or a stale approval all end here.
        gate.setUnlocked(false)
        assertEquals(EmptyGameDataSnapshot, gate.snapshotForComposition())
    }

    @Test
    fun theUiStateMergesTheCoordinatorAndTheSessionWithoutInventingApproval() {
        val cases = listOf(
            AccessState.SignedOut to DatasetAccessUiState.Phase.SIGNED_OUT,
            AccessState.Checking to DatasetAccessUiState.Phase.CHECKING,
            AccessState.Approved to DatasetAccessUiState.Phase.APPROVED,
            AccessState.Denied(AccessState.DenialReason.NOT_APPROVED) to DatasetAccessUiState.Phase.DENIED,
            AccessState.Denied(AccessState.DenialReason.REVOKED) to DatasetAccessUiState.Phase.DENIED,
            AccessState.Unavailable("network") to DatasetAccessUiState.Phase.UNAVAILABLE
        )
        cases.forEach { (access, phase) ->
            val merged = mergeAccessUiState(access, signedIn = true, authState = AuthUiState.SignedOut)
            assertEquals(phase, merged.phase)
            assertEquals("only APPROVED unlocks", access.grantsAccess, merged.permitsProtectedContent)
        }
    }

    @Test
    fun aRevocationIsReportedOnlyForTheRevokedReason() {
        val revoked = mergeAccessUiState(
            AccessState.Denied(AccessState.DenialReason.REVOKED),
            signedIn = true, authState = AuthUiState.SignedOut
        )
        assertTrue(revoked.revoked)
        val notApproved = mergeAccessUiState(
            AccessState.Denied(AccessState.DenialReason.NOT_APPROVED),
            signedIn = true, authState = AuthUiState.SignedOut
        )
        assertFalse(notApproved.revoked)
        val unavailable = mergeAccessUiState(
            AccessState.Unavailable("timeout"),
            signedIn = true, authState = AuthUiState.SignedOut
        )
        assertFalse("an outage is never a revocation", unavailable.revoked)
    }

    @Test
    fun aRestoringSessionShowsTheCheckingScreenNotTheSignInForm() {
        // P1.01: the restore is asynchronous, so for a moment after launch the app knows there may
        // be a session but not who it is. Offering the sign-in form in that window would invite a
        // user who already holds a session to type a password, and offline it would last as long
        // as the refresh takes to fail. It must read as "checking", and it must still be locked.
        val merged = mergeAccessUiState(
            AccessState.SignedOut,
            signedIn = false,
            authState = AuthUiState.Restoring
        )
        assertEquals(DatasetAccessUiState.Phase.CHECKING, merged.phase)
        assertTrue("the window is treated as signed in", merged.signedIn)
        assertFalse("the gate must not ask for credentials", merged.requiresSignIn)
        assertTrue("and it shows that the app is waiting", merged.authWorking)
        assertFalse("a pending restore never unlocks", merged.permitsProtectedContent)
    }

    @Test
    fun theSpinnerEndsWhenTheApprovalAnswerLands() {
        // P3.01: a successful sign-in parks the session in AwaitingApproval. That counts as
        // "waiting" only while the coordinator is still checking -- an answer that supersedes the
        // wait must not leave a spinner beside the card that explains the answer.
        val answers = listOf(
            AccessState.Approved,
            AccessState.Denied(AccessState.DenialReason.NOT_APPROVED),
            AccessState.Unavailable("offline")
        )
        answers.forEach { answer ->
            val merged = mergeAccessUiState(answer, signedIn = true, authState = AuthUiState.AwaitingApproval)
            assertFalse("$answer must end the wait", merged.authWorking)
        }
        assertTrue(
            "an unanswered check is a genuine wait",
            mergeAccessUiState(AccessState.Checking, signedIn = true, authState = AuthUiState.AwaitingApproval)
                .authWorking
        )
        assertTrue(
            "a request in flight is a genuine wait",
            mergeAccessUiState(AccessState.Checking, signedIn = true, authState = AuthUiState.Working).authWorking
        )
        assertFalse(
            "nobody signed in means nothing to wait for",
            mergeAccessUiState(AccessState.SignedOut, signedIn = false, authState = AuthUiState.SignedOut)
                .authWorking
        )
    }

    @Test
    fun anAuthErrorCarriesItsMessageAndStopsTheSpinner() {
        // The copy lives in strings.xml; the merged state carries the resource to show (P3.06).
        val merged = mergeAccessUiState(
            AccessState.Checking,
            signedIn = false,
            authState = AuthUiState.Error(AuthFailure.RATE_LIMITED)
        )
        assertFalse(merged.authWorking)
        assertEquals(R.string.auth_error_rate_limited, merged.authMessageRes)
    }

    @Test
    fun aSignedOutSessionRequiresSignInEvenWhileChecking() {
        val merged = mergeAccessUiState(
            AccessState.Checking, signedIn = false, authState = AuthUiState.SignedOut
        )
        assertTrue(merged.requiresSignIn)
        assertFalse(merged.permitsProtectedContent)
    }
}

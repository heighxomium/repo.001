package com.mlbb.plus.ui.model.access

import com.mlbb.plus.ui.model.EmptyGameDataSnapshot
import com.mlbb.plus.ui.model.GameDataSnapshotGate
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.navigation.AppRoute
import com.mlbb.plus.ui.navigation.AppTab
import com.mlbb.plus.ui.navigation.access
import com.mlbb.plus.ui.navigation.isProtectedRoute
import com.mlbb.plus.ui.navigation.visibleWhileLocked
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
            val merged = mergeAccessUiState(state, signedIn = true, authWorking = false, authMessage = null)
            assertFalse("$state must not unlock the UI", merged.permitsProtectedContent)
        }
        assertTrue(AccessState.Approved.grantsAccess)
        assertTrue(
            mergeAccessUiState(AccessState.Approved, signedIn = true, authWorking = false, authMessage = null)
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
    fun theChromeOffersOnlySafeTabsWhileLocked() {
        assertTrue(AppTab.HOME.visibleWhileLocked())
        assertTrue(AppTab.SETTINGS.visibleWhileLocked())
        listOf(AppTab.HEROES, AppTab.ITEMS, AppTab.PATCH).forEach { tab ->
            assertFalse("$tab is dataset-derived", tab.visibleWhileLocked())
            assertEquals(com.mlbb.plus.ui.navigation.ScreenAccess.PROTECTED, tab.access())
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
            val merged = mergeAccessUiState(access, signedIn = true, authWorking = false, authMessage = null)
            assertEquals(phase, merged.phase)
            assertEquals("only APPROVED unlocks", access.grantsAccess, merged.permitsProtectedContent)
        }
    }

    @Test
    fun aRevocationIsReportedOnlyForTheRevokedReason() {
        val revoked = mergeAccessUiState(
            AccessState.Denied(AccessState.DenialReason.REVOKED),
            signedIn = true, authWorking = false, authMessage = null
        )
        assertTrue(revoked.revoked)
        val notApproved = mergeAccessUiState(
            AccessState.Denied(AccessState.DenialReason.NOT_APPROVED),
            signedIn = true, authWorking = false, authMessage = null
        )
        assertFalse(notApproved.revoked)
        val unavailable = mergeAccessUiState(
            AccessState.Unavailable("timeout"),
            signedIn = true, authWorking = false, authMessage = null
        )
        assertFalse("an outage is never a revocation", unavailable.revoked)
    }

    @Test
    fun aSignedOutSessionRequiresSignInEvenWhileChecking() {
        val merged = mergeAccessUiState(
            AccessState.Checking, signedIn = false, authWorking = false, authMessage = null
        )
        assertTrue(merged.requiresSignIn)
        assertFalse(merged.permitsProtectedContent)
    }
}

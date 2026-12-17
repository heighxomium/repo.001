package com.mlbb.plus.ui.model.access

import com.mlbb.plus.ui.state.AccountUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * "Remember me" is the sign-in form's only decision that outlives the screen, so it is tested at
 * the layer that owns persistence rather than at the composable that draws a checkbox.
 *
 * The rule being proved: [DatasetSessionManager.adopt] is the single place a session is written,
 * and the choice made at sign-in is what it consults. Who is signed in, what the token is, and
 * whether the answer was a refresh are all irrelevant — a session the user did not ask to keep must
 * not appear on disk, now or after a token refresh an hour later.
 */
class SessionPersistenceTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun aRememberedSignInIsWrittenToTheStore() {
        val store = RecordingStore()
        val manager = newManager(store)

        manager.signIn("player@example.test", "secret123", remember = true)
        awaitUntil { store.saved.isNotEmpty() }

        val saved = store.saved.single()
        assertEquals("user-1", saved.userId)
        assertEquals("refresh-1", saved.refreshToken)
        assertTrue("a remembered session must not clear the store", store.clears.isEmpty())
    }

    @Test
    fun aSignInThatDoesNotAskToBeRememberedWritesNothing() {
        val store = RecordingStore(previouslyStored = storedSession())
        val manager = newManager(store)

        manager.signIn("player@example.test", "secret123", remember = false)
        // The session is live: the app is usable for this process.
        awaitUntil { manager.authState.value == AuthUiState.AwaitingApproval }
        awaitUntil { store.clears.isNotEmpty() }

        assertTrue("nothing may be written for a session the user did not keep", store.saved.isEmpty())
        // And the previous account's session is gone rather than left behind: "do not remember me"
        // cannot mean "keep the last person's session instead".
        assertNull(store.load())
    }

    @Test
    fun aTokenRefreshDoesNotResurrectASessionThatWasNotRemembered() {
        // The session expires immediately, so the very next check has to refresh it -- and that
        // refresh goes through the same adopt() the sign-in did. If the flag were read once at
        // sign-in time and lost, this is the test that would notice.
        val store = RecordingStore()
        val auth = FakeAuth(expiresInSeconds = 0)
        val manager = newManager(store, auth)

        manager.signIn("player@example.test", "secret123", remember = false)
        awaitUntil { manager.authState.value == AuthUiState.AwaitingApproval }
        manager.recheckNow()
        awaitUntil { auth.refreshCount.get() >= 1 }

        assertTrue("a refreshed token is still not a remembered session", store.saved.isEmpty())
    }

    @Test
    fun signingUpHonoursTheSameChoice() {
        val store = RecordingStore()
        val manager = newManager(store)

        manager.signUp("player@example.test", "secret123", remember = false)
        awaitUntil { manager.authState.value == AuthUiState.AwaitingApproval }
        awaitUntil { store.clears.isNotEmpty() }

        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun aConfirmationLinkSignsInWithTheSessionItHandsBack() {
        val store = RecordingStore()
        val manager = newManager(store)

        manager.beginAccountLink(
            RecoveryLink.Session("access-from-link", "refresh-from-link", fromConfirmation = true)
        )
        awaitUntil { manager.authState.value == AuthUiState.AwaitingApproval }
        awaitUntil { store.saved.isNotEmpty() }

        assertEquals(AccountUiState.Confirmed, manager.accountState.value)
        assertEquals("user-1", store.saved.single().userId)
    }

    @Test
    fun aResetLinkStillWaitsForANewPasswordInsteadOfSigningIn() {
        val store = RecordingStore()
        val manager = newManager(store)

        manager.beginAccountLink(
            RecoveryLink.Session("access-from-link", "refresh-from-link", fromConfirmation = false)
        )
        awaitUntil { manager.accountState.value == AccountUiState.AwaitingNewPassword }

        assertEquals(AuthUiState.SignedOut, manager.authState.value)
        assertTrue("a reset link must not adopt a session on its own", store.saved.isEmpty())
    }

    @Test
    fun signOutClearsTheStoredSession() {
        val store = RecordingStore(previouslyStored = storedSession())
        val manager = newManager(store)

        manager.signOut()

        assertEquals(AuthUiState.SignedOut, manager.authState.value)
        awaitUntil { store.clears.isNotEmpty() }
        assertNull(store.load())
    }

    @Test
    fun confirmedAccountDeletionReportsCleanErase() {
        val store = RecordingStore()
        val auth = FakeAuth(deletionResult = DeletionResult.Deleted)
        var erased = false
        val manager = newManager(store, auth, eraseLocalData = { erased = true })

        manager.signIn("player@example.test", "secret123", remember = true)
        awaitUntil { manager.authState.value == AuthUiState.AwaitingApproval }
        manager.deleteAccount()
        awaitUntil { manager.accountState.value == AccountUiState.Deleted }

        assertTrue(erased)
        assertEquals(AuthUiState.SignedOut, manager.authState.value)
        assertNull(store.load())
    }

    @Test
    fun confirmedAccountDeletionReportsLocalCleanupFailure() {
        val store = RecordingStore()
        val auth = FakeAuth(deletionResult = DeletionResult.Deleted)
        val manager = newManager(
            store,
            auth,
            eraseLocalData = { throw java.io.IOException("disk full") }
        )

        manager.signIn("player@example.test", "secret123", remember = true)
        awaitUntil { manager.authState.value == AuthUiState.AwaitingApproval }
        manager.deleteAccount()
        awaitUntil { manager.accountState.value == AccountUiState.DeletedLocalCleanupFailed }

        assertEquals(AuthUiState.SignedOut, manager.authState.value)
        assertNull(store.load())
    }

    // ---------------------------------------------------------------------------------------
    // Fixtures. The store is an interface so these tests can supply one; production is
    // SecureSessionStore, which needs the Android Keystore and a Context.
    // ---------------------------------------------------------------------------------------

    private fun newManager(
        store: SessionStore,
        auth: DatasetAuthService = FakeAuth(),
        eraseLocalData: () -> Unit = {}
    ): DatasetSessionManager {
        // A long recheck interval keeps the periodic loop out of the way: what is under test is
        // the write on adopt(), not the cadence of the checks.
        val coordinator = DatasetAccessCoordinator(scope, recheckIntervalMillis = 10 * 60_000L)
        return DatasetSessionManager(
            scope = scope,
            store = store,
            auth = auth,
            api = UnavailableApi(),
            coordinator = coordinator,
            eraseLocalData = eraseLocalData
        )
    }

    private fun storedSession() = StoredSession(
        userId = "someone-else",
        accessToken = "access-old",
        refreshToken = "refresh-old",
        expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000
    )

    /** Remembers what was written, cleared, and what a load would find. */
    private class RecordingStore(private val previouslyStored: StoredSession? = null) : SessionStore {
        val saved = CopyOnWriteArrayList<StoredSession>()
        val clears = CopyOnWriteArrayList<Unit>()
        private var current: StoredSession? = previouslyStored

        override fun load(): StoredSession? = current

        override fun save(session: StoredSession): Boolean {
            saved += session
            current = session
            return true
        }

        override fun clear() {
            clears += Unit
            current = null
        }
    }

    private class FakeAuth(
        private val expiresInSeconds: Long = 3_600,
        private val deletionResult: DeletionResult = DeletionResult.Unavailable
    ) : DatasetAuthService {
        val refreshCount = java.util.concurrent.atomic.AtomicInteger()

        private fun session() = AuthSession(
            userId = "user-1",
            accessToken = "access-1",
            refreshToken = "refresh-1",
            expiresInSeconds = expiresInSeconds,
            issuedAtEpochMillis = System.currentTimeMillis()
        )

        override fun signUp(email: String, password: String): AuthResult = AuthResult.Success(session())
        override fun signIn(email: String, password: String): AuthResult = AuthResult.Success(session())

        override fun signInWithGoogle(idToken: String, nonce: String): AuthResult =
            AuthResult.Success(session())

        override fun refresh(refreshToken: String): AuthResult {
            refreshCount.incrementAndGet()
            return AuthResult.Success(session())
        }

        override fun signOut(accessToken: String) = Unit
        override fun recover(email: String): AuthResult = AuthResult.Accepted
        override fun resendConfirmation(email: String): AuthResult = AuthResult.Accepted
        override fun setPassword(accessToken: String, newPassword: String): AuthResult =
            AuthResult.Accepted

        override fun deleteAccount(accessToken: String): DeletionResult = deletionResult
    }

    /** Never approves anything, so no test depends on an access answer. */
    private class UnavailableApi : DatasetAccessApi {
        override fun checkAccess(token: String, identity: SessionIdentity): AccessEvent =
            AccessEvent.Unavailable("test")
    }

    private fun awaitUntil(timeoutMillis: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(10)
        }
        fail("condition was not met within ${timeoutMillis}ms")
    }
}

package com.mlbb.plus.ui.model.access

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * P1.01: session restore and token freshening must never do their IO on the launching thread.
 *
 * `DatasetRuntime.get()` runs inside `MainActivity.onCreate` and called `restore()`, which read the
 * Android Keystore and then performed a blocking refresh (`HttpURLConnection`, 10 s connect / 20 s
 * read) right there. A stored refresh token plus an unreachable Auth host therefore froze the first
 * frame for up to the read timeout, and the failure surfaced as a plain `IOException` instead of a
 * lock screen. The manual retry had the same shape: `recheckNow()` ran `ensureFreshToken()` on the
 * button's thread.
 *
 * These tests drive the real entry points (`restore()`, `recheckNow()`) and record the thread that
 * touched the store, the auth service and the API. Nothing here asserts *when* an answer arrives --
 * only that the caller is never the thread that waits for it, and that the app is still locked
 * while it is pending. The caller's thread stands in for the main thread: on device that is what
 * `onCreate` and the retry button run on, so "not the caller's thread" is exactly the invariant the
 * finding asked for.
 */
class SessionRestoreThreadingTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun restoreReturnsBeforeTheRefreshAnswers() {
        val auth = RecordingAuth(listOf(AuthResult.Success(session())), refreshSleepMillis = 400)
        val store = RecordingStore(stored())
        val manager = newManager(store, auth)
        val caller = Thread.currentThread()

        val startedAt = System.nanoTime()
        manager.restore()
        val elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000

        assertTrue(
            "restore() took ${elapsedMillis}ms: the launch path waited for the network",
            elapsedMillis < 200
        )
        assertTrue("the refresh must still happen, just not on the caller", auth.awaitFirstRefresh())
        awaitUntil { store.saveThreads.isNotEmpty() && auth.refreshCount == 1 }
        assertNotEquals(
            "the Keystore read must not run on the launching thread",
            caller,
            store.loadThreads.single()
        )
        assertNotEquals(
            "the refresh must not run on the launching thread",
            caller,
            auth.refreshThreads.single()
        )
        assertNotEquals(
            "the encrypted write must not run on the launching thread",
            caller,
            store.saveThreads.single()
        )
    }

    @Test
    fun restoreKeepsTheAppLockedWhileTheAnswerIsPending() {
        val auth = RecordingAuth(listOf(AuthResult.Unavailable("no network")), refreshSleepMillis = 300)
        val manager = newManager(RecordingStore(stored()), auth)

        manager.restore()

        assertEquals(
            "a pending restore is 'restoring', never 'signed out': the gate must not offer the form",
            AuthUiState.Restoring,
            manager.authState.value
        )
        assertNull("and no token may be handed out yet", manager.accessToken)

        assertTrue(auth.awaitFirstRefresh())
        awaitUntil { manager.authState.value is AuthUiState.Error }
        assertEquals(
            AuthFailure.SESSION_UNVERIFIED,
            (manager.authState.value as AuthUiState.Error).failure
        )
    }

    @Test
    fun restoreWithoutAStoredSessionEndsSignedOut() {
        val auth = RecordingAuth(listOf(AuthResult.Success(session())))
        val manager = newManager(RecordingStore(stored = null), auth)

        manager.restore()

        awaitUntil { manager.authState.value == AuthUiState.SignedOut }
        assertTrue(
            "a device with no stored session must never ask Auth for a token",
            auth.refreshCount == 0
        )
    }

    @Test
    fun aManualRetryDoesNotRunItsCheckOnTheCallersThread() {
        val auth = RecordingAuth(listOf(AuthResult.Success(session())))
        val api = RecordingApi()
        val manager = newManager(RecordingStore(stored()), auth, api)
        val caller = Thread.currentThread()

        manager.restore()
        assertTrue(auth.awaitFirstRefresh())
        awaitUntil { api.checkThreads.isNotEmpty() }

        // What the locked screen's retry button does, on the thread that drew it.
        manager.recheckNow()
        awaitUntil { api.checkThreads.size >= 2 }

        assertTrue(
            "a check must never run on the caller's thread",
            api.checkThreads.all { it != caller }
        )
    }

    @Test
    fun anExpiryRefreshStaysOffTheCallersThread() {
        // The stored session refreshes into one that is already at its expiry, so the very next
        // check has to refresh again -- the path `ensureFreshToken()` owns.
        val auth = RecordingAuth(
            listOf(
                AuthResult.Success(session(expiresInSeconds = 0)),
                AuthResult.Success(session())
            )
        )
        val manager = newManager(RecordingStore(stored()), auth)
        val caller = Thread.currentThread()

        manager.restore()

        assertTrue(auth.awaitFirstRefresh())
        awaitUntil { auth.refreshCount >= 2 }
        assertTrue(
            "an expiry refresh must never run on the caller's thread",
            auth.refreshThreads.all { it != caller }
        )
    }

    // ---------------------------------------------------------------------------------------
    // Fixtures. The store is an interface only so these tests can supply one; production has
    // `SecureSessionStore`, which needs the Android Keystore and a Context.
    // ---------------------------------------------------------------------------------------

    private fun newManager(
        store: SessionStore,
        auth: DatasetAuthService,
        api: DatasetAccessApi = RecordingApi()
    ): DatasetSessionManager {
        // A long recheck interval keeps the background loop out of the way: these tests are about
        // the launch path, and a short cadence would only add uninteresting checks to the record.
        val coordinator = DatasetAccessCoordinator(scope, recheckIntervalMillis = 10 * 60_000L)
        return DatasetSessionManager(
            scope = scope,
            store = store,
            auth = auth,
            api = api,
            coordinator = coordinator
        )
    }

    private fun session(expiresInSeconds: Long = 3_600) = AuthSession(
        userId = "user-1",
        accessToken = "access-1",
        refreshToken = "refresh-1",
        expiresInSeconds = expiresInSeconds,
        issuedAtEpochMillis = System.currentTimeMillis()
    )

    private fun stored() = StoredSession(
        userId = "user-1",
        accessToken = "access-old",
        refreshToken = "refresh-old",
        expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000
    )

    private fun awaitUntil(timeoutMillis: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(10)
        }
        assertTrue("condition was not met within ${timeoutMillis}ms", condition())
    }

    /** Answers refreshes from a script and remembers which thread served each one. */
    private class RecordingAuth(
        private val results: List<AuthResult>,
        private val refreshSleepMillis: Long = 0
    ) : DatasetAuthService {
        val refreshThreads = CopyOnWriteArrayList<Thread>()
        private val calls = AtomicInteger(0)
        private val firstRefresh = CountDownLatch(1)

        val refreshCount: Int get() = refreshThreads.size

        fun awaitFirstRefresh(timeoutMillis: Long = 5_000): Boolean =
            firstRefresh.await(timeoutMillis, TimeUnit.MILLISECONDS)

        override fun refresh(refreshToken: String): AuthResult {
            refreshThreads += Thread.currentThread()
            try {
                if (refreshSleepMillis > 0) Thread.sleep(refreshSleepMillis)
                val index = calls.getAndIncrement()
                return results[index.coerceAtMost(results.lastIndex)]
            } finally {
                firstRefresh.countDown()
            }
        }

        override fun signUp(email: String, password: String): AuthResult =
            AuthResult.Unavailable("unused in these tests")

        override fun signIn(email: String, password: String): AuthResult =
            AuthResult.Unavailable("unused in these tests")

        override fun signInWithGoogle(idToken: String, nonce: String): AuthResult =
            AuthResult.Unavailable("unused in these tests")

        override fun signOut(accessToken: String) = Unit

        override fun recover(email: String): AuthResult =
            AuthResult.Unavailable("unused in these tests")

        override fun resendConfirmation(email: String): AuthResult =
            AuthResult.Unavailable("unused in these tests")

        override fun setPassword(accessToken: String, newPassword: String): AuthResult =
            AuthResult.Unavailable("unused in these tests")

        override fun deleteAccount(accessToken: String): DeletionResult =
            DeletionResult.Unavailable
    }

    /** Hands back one stored session and remembers which thread read or wrote it. */
    private class RecordingStore(private val stored: StoredSession?) : SessionStore {
        val loadThreads = CopyOnWriteArrayList<Thread>()
        val saveThreads = CopyOnWriteArrayList<Thread>()

        override fun load(): StoredSession? {
            loadThreads += Thread.currentThread()
            return stored
        }

        override fun save(session: StoredSession): Boolean {
            saveThreads += Thread.currentThread()
            return true
        }

        override fun clear() {
            saveThreads.clear()
        }
    }

    /** Refuses to unlock, so the tests never depend on an approval state. */
    private class RecordingApi : DatasetAccessApi {
        val checkThreads = CopyOnWriteArrayList<Thread>()

        override fun checkAccess(token: String, identity: SessionIdentity): AccessEvent {
            checkThreads += Thread.currentThread()
            return AccessEvent.Unavailable("test")
        }
    }
}

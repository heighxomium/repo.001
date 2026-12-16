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
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * One session shape for every fake in this file: who signed in, with a token that is not near
 * expiry, so the fakes never trigger a refresh the test did not ask for.
 */
private fun googleTestSession() = AuthSession(
    userId = "user-1",
    accessToken = "access-1",
    refreshToken = "refresh-1",
    expiresInSeconds = 3_600,
    issuedAtEpochMillis = System.currentTimeMillis()
)

/**
 * Google sign-in, model half: the token reaches Auth with the nonce that binds it to this device,
 * and the session it returns is adopted under exactly the same rules as a password sign-in.
 *
 * The platform chooser is not simulated here -- it is Activity code and a JVM test cannot drive it.
 * What can be, and is, is everything after the token exists: the request the client makes, the
 * failure mapping, and the fact that "signed in with Google" is never "approved".
 */
class GoogleSignInTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun theTokenAndItsNonceAreSentInOneRequestAndTheSessionIsAdopted() {
        val store = RecordingStore()
        val auth = RecordingAuth()
        val manager = newManager(store, auth)

        manager.signInWithGoogle("google-id-token", "raw-nonce-1")
        awaitUntil { manager.authState.value == AuthUiState.AwaitingApproval }

        // Exactly what the server contract needs: the token, the raw nonce (never the hash Google
        // signed), and no password or email anywhere in the call.
        assertEquals(listOf("google-id-token" to "raw-nonce-1"), auth.googleCalls.toList())
        assertEquals("user-1", manager.userId)
        assertEquals("access-1", manager.accessToken)
        // Signing in is not approval: the state is "awaiting approval", never approved, and only
        // the coordinator's server answer can unlock anything.
        assertTrue(manager.authState.value is AuthUiState.AwaitingApproval)
        assertEquals("refresh-1", store.saved.single().refreshToken)
    }

    @Test
    fun aGoogleSessionIsKeptOnlyWhenTheFormAskedToRememberIt() {
        val store = RecordingStore()
        val manager = newManager(store)

        manager.signInWithGoogle("google-id-token", "raw-nonce-1", remember = false)
        awaitUntil { manager.authState.value == AuthUiState.AwaitingApproval }
        awaitUntil { store.clears.isNotEmpty() }

        assertTrue("nothing may be written for a session the user did not keep", store.saved.isEmpty())
        assertNull(store.load())
    }

    @Test
    fun anEmptyTokenIsRefusedBeforeAnyRequest() {
        val auth = RecordingAuth()
        val manager = newManager(RecordingStore(), auth)

        manager.signInWithGoogle("", "raw-nonce-1")

        assertEquals(
            AuthUiState.Error(AuthFailure.GOOGLE_SIGN_IN_UNAVAILABLE),
            manager.authState.value
        )
        assertTrue("a blank token must not cost a round trip", auth.googleCalls.isEmpty())
    }

    @Test
    fun anUnconfirmedAddressAsksForTheConfirmationMail() {
        val manager = newManager(RecordingStore(), RecordingAuth(AuthResult.EmailNotConfirmed))

        manager.signInWithGoogle("google-id-token", "raw-nonce-1")
        awaitUntil { manager.authState.value == AuthUiState.Error(AuthFailure.EMAIL_UNCONFIRMED) }
    }

    @Test
    fun anAddressThatAlreadyBelongsToAnotherAccountIsReportedAsTaken() {
        val manager = newManager(RecordingStore(), RecordingAuth(AuthResult.EmailTaken))

        manager.signInWithGoogle("google-id-token", "raw-nonce-1")
        awaitUntil { manager.authState.value == AuthUiState.Error(AuthFailure.EMAIL_TAKEN) }
    }

    @Test
    fun aChooserThatProducedNothingIsReportedOnTheForm() {
        val manager = newManager(RecordingStore(), RecordingAuth())

        manager.reportGoogleSignInFailure()

        assertEquals(
            AuthUiState.Error(AuthFailure.GOOGLE_SIGN_IN_UNAVAILABLE),
            manager.authState.value
        )
        assertNull("nothing was signed in", manager.accessToken)
    }

    // ---- The nonce ---------------------------------------------------------------------------

    @Test
    fun everyAttemptGetsItsOwnNonce() {
        val first = newGoogleNonce()
        val second = newGoogleNonce()

        assertNotEquals("a repeated nonce would let a captured token be replayed", first, second)
        // Lower-case hex, fixed width: what the SHA-256 below is taken over, unambiguously.
        assertTrue("a nonce is 32 bytes of hex", Regex("[0-9a-f]{64}").matches(first))
    }

    @Test
    fun theHashGivenToGoogleIsTheSha256OfTheRawNonce() {
        // Published vector for "abc": the client must not invent its own encoding, because the
        // server hashes the raw value with the same algorithm before comparing.
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            googleNonceHash("abc")
        )
        val nonce = newGoogleNonce()
        assertEquals(64, googleNonceHash(nonce).length)
        // The two halves that travel are different values, which is the point of hashing.
        assertNotEquals(nonce, googleNonceHash(nonce))
    }

    // ---- Fixtures ----------------------------------------------------------------------------

    private fun newManager(
        store: SessionStore,
        auth: DatasetAuthService = RecordingAuth()
    ): DatasetSessionManager {
        val coordinator = DatasetAccessCoordinator(scope, recheckIntervalMillis = 10 * 60_000L)
        return DatasetSessionManager(
            scope = scope,
            store = store,
            auth = auth,
            api = UnavailableApi(),
            coordinator = coordinator
        )
    }

    private class RecordingStore : SessionStore {
        val saved = CopyOnWriteArrayList<StoredSession>()
        val clears = CopyOnWriteArrayList<Unit>()
        private var current: StoredSession? = null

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

    /** Records what the Google grant was called with; every other verb is unused here. */
    private class RecordingAuth(
        private val googleResult: AuthResult = AuthResult.Success(googleTestSession())
    ) : DatasetAuthService {
        val googleCalls = CopyOnWriteArrayList<Pair<String, String>>()

        override fun signInWithGoogle(idToken: String, nonce: String): AuthResult {
            googleCalls += idToken to nonce
            return googleResult
        }

        override fun signUp(email: String, password: String): AuthResult =
            AuthResult.Unavailable("unused in these tests")

        override fun signIn(email: String, password: String): AuthResult =
            AuthResult.Unavailable("unused in these tests")

        override fun refresh(refreshToken: String): AuthResult = AuthResult.Success(googleTestSession())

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

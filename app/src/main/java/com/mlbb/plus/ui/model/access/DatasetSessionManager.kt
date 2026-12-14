package com.mlbb.plus.ui.model.access

import android.content.Context
import androidx.annotation.StringRes
import com.mlbb.plus.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The auth failures this app can report, each pointing at its own resource.
 *
 * The copy lives in `res/values/strings.xml`, not here: this layer knows *which* failure happened
 * and the UI knows how to say it (P3.06). Keeping the text out of the model is what lets a future
 * locale cover the sign-in screen at all.
 */
internal enum class AuthFailure(@StringRes val messageRes: Int) {
    /** The pair would not be submitted: not an email address, or a password under six characters. */
    INVALID_INPUT(R.string.auth_error_invalid_input),
    WRONG_CREDENTIALS(R.string.auth_error_wrong_credentials),
    EMAIL_TAKEN(R.string.auth_error_email_taken),
    RATE_LIMITED(R.string.auth_error_rate_limited),
    SIGN_IN_UNAVAILABLE(R.string.auth_error_sign_in_unavailable),
    SIGN_UP_UNAVAILABLE(R.string.auth_error_sign_up_unavailable),
    SESSION_UNVERIFIED(R.string.auth_error_session_unverified)
}

/** What the sign-in / sign-up UI shows. Never contains a token, password or raw server text. */
internal sealed interface AuthUiState {
    data object SignedOut : AuthUiState
    data object Working : AuthUiState
    data class Error(val failure: AuthFailure) : AuthUiState
    data object AwaitingApproval : AuthUiState
}

/**
 * What the sign-in form will accept as a credential pair, defined once.
 *
 * The manager refuses an invalid pair before it spends a round trip, and the form disables its
 * submit button on the same predicate -- two copies of this rule would let a greyed-out button and
 * a server call disagree about which inputs are submittable.
 */
internal fun validCredentials(email: String, password: String): Boolean =
    email.trim().matches(Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) && password.length >= 6

/**
 * Owns the signed-in session and keeps exactly one access state in sync with it.
 *
 * Responsibilities, all in one place so no screen can invent a second source of truth:
 *  - sign up / sign in / refresh / sign out, storing only the refresh token encrypted;
 *  - starting and ending the coordinator's session on every identity change, so an account
 *    switch always locks before anything else happens;
 *  - turning a fresh revocation into a one-time deletion request for the install/erase layer;
 *  - exposing the current token to the transport and to the installer, or null when signed out.
 *
 * Nothing here decides authorization: the coordinator does, from server answers. This class only
 * makes sure the server is asked on behalf of the right identity.
 */
internal class DatasetSessionManager(
    private val scope: CoroutineScope,
    private val store: SecureSessionStore,
    private val auth: DatasetAuthService,
    private val api: DatasetAccessApi,
    val coordinator: DatasetAccessCoordinator
) {
    private val _authState = MutableStateFlow<AuthUiState>(AuthUiState.SignedOut)
    val authState: StateFlow<AuthUiState> = _authState.asStateFlow()

    private var current: AuthSession? = null
    private var recheckJob: Job? = null

    /** The bearer token for the signed-in user, or null. Re-derived after a refresh. */
    val accessToken: String? get() = current?.accessToken

    val userId: String? get() = current?.userId

    /**
     * Restore a stored session on launch. The app starts LOCKED: this only establishes *who* is
     * signed in; the coordinator then checks approval and stays locked until the server approves.
     */
    fun restore() {
        val stored = store.load()
        if (stored == null) {
            coordinator.onSessionEnded()
            _authState.value = AuthUiState.SignedOut
            return
        }
        // The stored blob has no usable access token: refresh it before trusting the identity.
        when (val result = auth.refresh(stored.refreshToken)) {
            is AuthResult.Success -> adopt(result.session)
            is AuthResult.SessionExpired, is AuthResult.InvalidCredentials -> signOutLocally()
            else -> {
                // Could not reach Auth: keep the identity, stay locked, and let the UI retry.
                coordinator.onSessionStarted(stored.userId)
                _authState.value = AuthUiState.Error(AuthFailure.SESSION_UNVERIFIED)
            }
        }
    }

    fun signIn(email: String, password: String) {
        if (!validCredentials(email, password)) {
            _authState.value = AuthUiState.Error(AuthFailure.INVALID_INPUT)
            return
        }
        _authState.value = AuthUiState.Working
        scope.launch {
            when (val result = withContext(Dispatchers.IO) { auth.signIn(email.trim(), password) }) {
                is AuthResult.Success -> adopt(result.session)
                AuthResult.InvalidCredentials -> _authState.value =
                    AuthUiState.Error(AuthFailure.WRONG_CREDENTIALS)
                is AuthResult.RateLimited -> _authState.value =
                    AuthUiState.Error(AuthFailure.RATE_LIMITED)
                else -> _authState.value =
                    AuthUiState.Error(AuthFailure.SIGN_IN_UNAVAILABLE)
            }
        }
    }

    fun signUp(email: String, password: String) {
        if (!validCredentials(email, password)) {
            _authState.value = AuthUiState.Error(AuthFailure.INVALID_INPUT)
            return
        }
        _authState.value = AuthUiState.Working
        scope.launch {
            when (val result = withContext(Dispatchers.IO) { auth.signUp(email.trim(), password) }) {
                is AuthResult.Success -> adopt(result.session)
                AuthResult.EmailTaken -> _authState.value =
                    AuthUiState.Error(AuthFailure.EMAIL_TAKEN)
                is AuthResult.RateLimited -> _authState.value =
                    AuthUiState.Error(AuthFailure.RATE_LIMITED)
                else -> _authState.value =
                    AuthUiState.Error(AuthFailure.SIGN_UP_UNAVAILABLE)
            }
        }
    }

    fun signOut() {
        val token = current?.accessToken
        current = null
        store.clear()
        coordinator.onSessionEnded()
        _authState.value = AuthUiState.SignedOut
        if (token != null) scope.launch { withContext(Dispatchers.IO) { auth.signOut(token) } }
    }

    /**
     * Re-establish a token if it is close to expiry. Called before a check or a download; a
     * failure locks (the coordinator's check will report unavailable) rather than reusing a
     * token that may already be dead.
     */
    fun ensureFreshToken(): String? {
        val session = current ?: return null
        val now = System.currentTimeMillis()
        if (session.expiresAtEpochMillis() - REFRESH_SKEW_MILLIS > now) return session.accessToken
        return when (val result = auth.refresh(session.refreshToken)) {
            is AuthResult.Success -> {
                adopt(result.session, recheck = false)
                current?.accessToken
            }
            is AuthResult.SessionExpired, is AuthResult.InvalidCredentials -> {
                signOutLocally()
                null
            }
            else -> null
        }
    }

    /** One check against the server, completed into the coordinator's ticket system. */
    fun recheckNow(): Boolean {
        if (current?.userId == null) return false
        val token = ensureFreshToken() ?: return false
        return coordinator.launchCheck { session -> api.checkAccess(token, session) } != null
    }

    /**
     * Start (or restart) the periodic recheck. Called once at startup and again on every
     * sign-in, so an account signed in after launch is covered by the same cadence.
     */
    fun startBackgroundRecheck() {
        recheckJob?.cancel()
        recheckJob = coordinator.startPeriodicRecheck { session ->
            val token = ensureFreshToken() ?: return@startPeriodicRecheck AccessEvent.Unauthorized
            api.checkAccess(token, session)
        }
    }

    private fun adopt(session: AuthSession, recheck: Boolean = true) {
        val previousUser = current?.userId
        current = session
        if (previousUser != null && previousUser != session.userId) {
            // Account switch: end the old session first so no in-flight answer can leak across.
            coordinator.onSessionEnded()
        }
        coordinator.onSessionStarted(session.userId)
        val saved = store.save(StoredSession(session.userId, session.accessToken, session.refreshToken, session.expiresAtEpochMillis()))
        if (!saved) {
            // Do not keep a session we cannot store securely across a process death; the current
            // process may continue, but the next launch starts signed out.
            store.clear()
        }
        // The auth request is over; what remains is the approval question, which the coordinator
        // answers. Leaving this as Working is what left the lock screen spinning for the life of
        // the process whenever the answer was DENIED or UNAVAILABLE (P3.01).
        _authState.value = AuthUiState.AwaitingApproval
        startBackgroundRecheck()
        if (recheck) recheckNow()
    }

    private fun signOutLocally() {
        current = null
        store.clear()
        coordinator.onSessionEnded()
        _authState.value = AuthUiState.SignedOut
    }

    private companion object {
        /** Refresh this long before the access token expires rather than on a 401. */
        const val REFRESH_SKEW_MILLIS = 60_000L
    }
}

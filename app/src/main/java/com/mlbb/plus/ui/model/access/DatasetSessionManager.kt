package com.mlbb.plus.ui.model.access

import androidx.annotation.StringRes
import com.mlbb.plus.Diag
import com.mlbb.plus.R
import kotlinx.coroutines.CancellationException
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
    SESSION_UNVERIFIED(R.string.auth_error_session_unverified),

    /** The account exists but its address is not confirmed, so sign-in is refused for now. */
    EMAIL_UNCONFIRMED(R.string.auth_error_email_not_confirmed),

    /**
     * The device's Google account chooser produced no token -- no Play Services, no account, or a
     * provider that refused. Nothing was sent to Auth, so this is not a credential answer: the
     * email and password form is still the way in.
     */
    GOOGLE_SIGN_IN_UNAVAILABLE(R.string.auth_error_google_sign_in_unavailable)
}

/** What the sign-in / sign-up UI shows. Never contains a token, password or raw server text. */
internal sealed interface AuthUiState {
    data object SignedOut : AuthUiState

    /**
     * A stored session is being read and refreshed, and nothing is known about it yet (P1.01).
     *
     * Restoring is asynchronous because the Keystore read and the refresh are network-bound, so
     * there is a window after launch in which the app cannot yet say whether anyone is signed in.
     * This state fills that window: locked, waiting, and *not* "signed out" -- the gate would
     * otherwise offer the sign-in form to a user who already holds a session, for as long as an
     * offline refresh takes to fail.
     */
    data object Restoring : AuthUiState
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
internal val EMAIL_PATTERN = Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")

/** The Auth project's own minimum (project settings, `password_min_length`). Lowered nowhere. */
internal const val MIN_PASSWORD_LENGTH = 6

internal fun validEmail(email: String): Boolean = email.trim().matches(EMAIL_PATTERN)

internal fun validCredentials(email: String, password: String): Boolean =
    validEmail(email) && password.length >= MIN_PASSWORD_LENGTH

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
    private val store: SessionStore,
    private val auth: DatasetAuthService,
    private val api: DatasetAccessApi,
    val coordinator: DatasetAccessCoordinator,
    /**
     * Removes every dataset file this install downloaded. Injected because the eraser needs a
     * Context and this class must stay testable; it runs only after the server confirmed the
     * account is gone, so a failed deletion can never present itself as a wiped device.
     */
    private val eraseLocalData: () -> Unit = {}
) {
    /**
     * Whether the session created by the current attempt is written to the encrypted store.
     *
     * The sign-in form asks ("Remember me") and this is what the answer means: [adopt] is the only
     * place a session is written, so it is the only place the choice has to be consulted — a
     * refreshed token never sneaks a forgotten session back onto the disk. It is a plain field,
     * not a persisted preference, and deliberately so: a session that is not remembered does not
     * exist across a process death, so neither does the answer that produced it.
     */
    private var rememberSession: Boolean = true

    private val _authState = MutableStateFlow<AuthUiState>(AuthUiState.SignedOut)
    val authState: StateFlow<AuthUiState> = _authState.asStateFlow()

    /** Recovery, confirmation and deletion (P2.08). Separate from access, which it never grants. */
    private val _accountState = MutableStateFlow<AccountUiState>(AccountUiState.Idle)
    val accountState: StateFlow<AccountUiState> = _accountState.asStateFlow()

    /**
     * Written from the restore/sign-in coroutines and read from the UI thread, so it is volatile:
     * restoring a session moved off the caller's thread in P1.01, and a torn/stale read here would
     * hand the installer a token that the manager has already replaced.
     */
    @Volatile
    private var current: AuthSession? = null
    private var recheckJob: Job? = null

    /**
     * The tokens a reset link handed back, held in memory only and only until a new password is
     * saved. They are not adopted as the signed-in session before that: a reset link must not sign
     * a device in while the password it was resetting is still the old one.
     */
    private var resetSession: AuthSession? = null

    /** The bearer token for the signed-in user, or null. Re-derived after a refresh. */
    val accessToken: String? get() = current?.accessToken

    val userId: String? get() = current?.userId

    /**
     * Restore a stored session on launch. The app starts LOCKED: this only establishes *who* is
     * signed in; the coordinator then checks approval and stays locked until the server approves.
     *
     * This returns immediately. It is called from `DatasetRuntime.initialize`, which runs inside
     * the Activity's `onCreate`, and it used to do the Keystore read and the refresh round trip
     * right there -- a saved refresh token plus a dead network meant a blocked main thread for the
     * transport's whole timeout (P1.01). Both now happen on `Dispatchers.IO` inside [scope], so the
     * caller gets a frame while the answer is pending. Nothing is unlocked early by the move: the
     * runtime publishes `CHECKING` before calling this, and the lock is only released when the
     * coordinator accepts a server answer -- which still requires [adopt] to have run first.
     */
    fun restore() {
        // Published before the launch, so the first frame after this call shows "checking" rather
        // than the sign-in form (see AuthUiState.Restoring). It grants nothing: only the
        // coordinator's APPROVED phase unlocks anything.
        _authState.value = AuthUiState.Restoring
        scope.launch {
            // The stored blob has no usable access token: refresh it before trusting the identity.
            val stored = withContext(Dispatchers.IO) { store.load() }
            // A confirmation link that launched the app can sign in while this restore is still
            // reading the store. That session wins: a restore that found nothing (or a stale one)
            // must not sign it back out or replace it.
            if (current != null) return@launch
            if (stored == null) {
                coordinator.onSessionEnded()
                _authState.value = AuthUiState.SignedOut
                return@launch
            }
            val result = withContext(Dispatchers.IO) { auth.refresh(stored.refreshToken) }
            if (current != null) return@launch
            when (result) {
                is AuthResult.Success -> adopt(result.session)
                is AuthResult.SessionExpired, is AuthResult.InvalidCredentials -> signOutLocally()
                else -> {
                    // Could not reach Auth: keep the identity, stay locked, and let the UI retry.
                    coordinator.onSessionStarted(stored.userId)
                    _authState.value = AuthUiState.Error(AuthFailure.SESSION_UNVERIFIED)
                }
            }
        }
    }

    fun signIn(email: String, password: String, remember: Boolean = true) {
        if (!validCredentials(email, password)) {
            _authState.value = AuthUiState.Error(AuthFailure.INVALID_INPUT)
            return
        }
        rememberSession = remember
        _authState.value = AuthUiState.Working
        scope.launch {
            when (val result = withContext(Dispatchers.IO) { auth.signIn(email.trim(), password) }) {
                is AuthResult.Success -> adopt(result.session)
                AuthResult.InvalidCredentials -> _authState.value =
                    AuthUiState.Error(AuthFailure.WRONG_CREDENTIALS)
                AuthResult.EmailNotConfirmed -> _authState.value =
                    AuthUiState.Error(AuthFailure.EMAIL_UNCONFIRMED)
                is AuthResult.RateLimited -> _authState.value =
                    AuthUiState.Error(AuthFailure.RATE_LIMITED)
                else -> _authState.value =
                    AuthUiState.Error(AuthFailure.SIGN_IN_UNAVAILABLE)
            }
        }
    }

    fun signUp(email: String, password: String, remember: Boolean = true) {
        if (!validCredentials(email, password)) {
            _authState.value = AuthUiState.Error(AuthFailure.INVALID_INPUT)
            return
        }
        rememberSession = remember
        _authState.value = AuthUiState.Working
        scope.launch {
            when (val result = withContext(Dispatchers.IO) { auth.signUp(email.trim(), password) }) {
                is AuthResult.Success -> adopt(result.session)
                AuthResult.EmailTaken -> _authState.value =
                    AuthUiState.Error(AuthFailure.EMAIL_TAKEN)
                is AuthResult.RateLimited -> _authState.value =
                    AuthUiState.Error(AuthFailure.RATE_LIMITED)
                // The account exists and is waiting on its address: the user needs the
                // confirmation email, not a different password.
                AuthResult.EmailNotConfirmed -> _authState.value =
                    AuthUiState.Error(AuthFailure.EMAIL_UNCONFIRMED)
                else -> _authState.value =
                    AuthUiState.Error(AuthFailure.SIGN_UP_UNAVAILABLE)
            }
        }
    }

    /**
     * Sign in with a Google ID token: the second way into the same account system, beside the
     * password form (owner decision, 2026-12-16: both stay).
     *
     * Everything after the token arrives is the password path. [adopt] writes the session
     * (honouring [remember], the form's own checkbox), starts the coordinator's session and hands
     * the access question to the server, so a Google account starts *signed in and locked* exactly
     * like a password account: signing in is never approval.
     */
    fun signInWithGoogle(idToken: String, nonce: String, remember: Boolean = true) {
        if (idToken.isBlank() || nonce.isBlank()) {
            // No token means the chooser produced nothing usable. Say so instead of sending an
            // empty grant to Auth, which could only answer with a refusal about a token that
            // never existed.
            _authState.value = AuthUiState.Error(AuthFailure.GOOGLE_SIGN_IN_UNAVAILABLE)
            return
        }
        rememberSession = remember
        _authState.value = AuthUiState.Working
        scope.launch {
            when (val result = withContext(Dispatchers.IO) { auth.signInWithGoogle(idToken, nonce) }) {
                is AuthResult.Success -> adopt(result.session)
                AuthResult.EmailNotConfirmed -> _authState.value =
                    AuthUiState.Error(AuthFailure.EMAIL_UNCONFIRMED)
                // The address already belongs to an account this app will not merge into: the
                // useful next step is signing in with that account's own password.
                AuthResult.EmailTaken -> _authState.value =
                    AuthUiState.Error(AuthFailure.EMAIL_TAKEN)
                is AuthResult.RateLimited -> _authState.value =
                    AuthUiState.Error(AuthFailure.RATE_LIMITED)
                else -> _authState.value =
                    AuthUiState.Error(AuthFailure.SIGN_IN_UNAVAILABLE)
            }
        }
    }

    /**
     * The platform's Google chooser failed before any token existed -- no Play Services, no
     * account on the device, or a provider that refused. Nothing was sent to Auth, so nothing is
     * signed in; reporting it here is what keeps the button from failing silently.
     */
    fun reportGoogleSignInFailure() {
        // A request already in flight owns the screen: its answer, not this, decides what is said.
        if (_authState.value == AuthUiState.Working) return
        _authState.value = AuthUiState.Error(AuthFailure.GOOGLE_SIGN_IN_UNAVAILABLE)
    }

    fun signOut() {
        val token = current?.accessToken
        current = null
        coordinator.onSessionEnded()
        _authState.value = AuthUiState.SignedOut
        scope.launch {
            withContext(Dispatchers.IO) {
                store.clear()
                if (token != null) auth.signOut(token)
            }
        }
    }

    /**
     * Re-establish a token if it is close to expiry. Called before a check or a download; a
     * failure locks (the coordinator's check will report unavailable) rather than reusing a
     * token that may already be dead.
     */
    suspend fun ensureFreshToken(): String? {
        val session = current ?: return null
        val now = System.currentTimeMillis()
        if (session.expiresAtEpochMillis() - REFRESH_SKEW_MILLIS > now) return session.accessToken
        return when (val result = withContext(Dispatchers.IO) { auth.refresh(session.refreshToken) }) {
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

    /**
     * One check against the server, completed into the coordinator's ticket system.
     *
     * The freshening and the request run on [scope] rather than on the caller, because the retry
     * button and the launch path both reach this from the main thread (P1.01). The check's ticket
     * still decides what the answer may do: a late one is discarded by [coordinator].
     */
    fun recheckNow() {
        if (current?.userId == null) return
        scope.launch {
            val token = ensureFreshToken() ?: return@launch
            coordinator.launchCheck { session -> api.checkAccess(token, session) }
        }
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

    // ---------------------------------------------------------------------------------------
    // Account lifecycle (P2.08). None of this grants access: approval still comes from the
    // coordinator's server answer, and a password reset only proves possession of the inbox.
    // ---------------------------------------------------------------------------------------

    /**
     * Ask the server to mail a reset link. The answer is deliberately the same whether or not an
     * account exists (the server does that, not this class), so [AccountUiState.Sent] means "the
     * request was taken", never "an account was found" and never "mail was delivered".
     */
    fun requestRecovery(email: String) {
        if (!validEmail(email)) {
            _accountState.value = AccountUiState.Failed(AccountFailure.INVALID_EMAIL)
            return
        }
        val address = email.trim()
        _accountState.value = AccountUiState.Working
        scope.launch {
            _accountState.value = when (withContext(Dispatchers.IO) { auth.recover(address) }) {
                is AuthResult.Accepted -> AccountUiState.Sent(AccountNotice.RECOVERY, address)
                is AuthResult.RateLimited -> AccountUiState.Failed(AccountFailure.RATE_LIMITED)
                else -> AccountUiState.Failed(AccountFailure.RECOVERY_UNAVAILABLE)
            }
        }
    }

    /** Ask for the confirmation email again; used when the server says the address is unconfirmed. */
    fun resendConfirmation(email: String) {
        if (!validEmail(email)) {
            _accountState.value = AccountUiState.Failed(AccountFailure.INVALID_EMAIL)
            return
        }
        val address = email.trim()
        _accountState.value = AccountUiState.Working
        scope.launch {
            _accountState.value = when (withContext(Dispatchers.IO) { auth.resendConfirmation(address) }) {
                is AuthResult.Accepted -> AccountUiState.Sent(AccountNotice.CONFIRMATION, address)
                is AuthResult.RateLimited -> AccountUiState.Failed(AccountFailure.RATE_LIMITED)
                else -> AccountUiState.Failed(AccountFailure.CONFIRM_UNAVAILABLE)
            }
        }
    }

    /**
     * An account link arrived from the platform: a password reset (`type=recovery`) or a sign-up
     * confirmation (`type=signup`), both landing on `mlbbplus://auth/reset`.
     *
     * A reset link's tokens are kept aside, not adopted: the account is signed in only after the
     * new password is saved, so a half-finished reset leaves the app exactly as it was. A
     * confirmation link is different: following it is the whole verification, so the app proves
     * the handed-back session with a refresh and signs in with it. Approval still comes from the
     * coordinator's server answer, never from this call.
     */
    fun beginAccountLink(link: RecoveryLink) {
        when (link) {
            is RecoveryLink.Session -> if (link.fromConfirmation) {
                adoptConfirmedSession(link)
            } else {
                resetSession = AuthSession(
                    userId = "",
                    accessToken = link.accessToken,
                    refreshToken = link.refreshToken,
                    expiresInSeconds = RESET_SESSION_SECONDS,
                    issuedAtEpochMillis = System.currentTimeMillis()
                )
                _accountState.value = AccountUiState.AwaitingNewPassword
            }
            is RecoveryLink.Rejected -> _accountState.value =
                AccountUiState.Failed(AccountFailure.RESET_LINK_EXPIRED)
            RecoveryLink.Unusable -> Unit
        }
    }

    /**
     * The email address was confirmed through its link. The link's tokens are exchanged for a
     * session with the same refresh a reset finishes with, and that session is adopted; a link
     * the server will not honour is reported, not swallowed.
     */
    private fun adoptConfirmedSession(link: RecoveryLink.Session) {
        _accountState.value = AccountUiState.Working
        scope.launch {
            when (val refreshed = withContext(Dispatchers.IO) { auth.refresh(link.refreshToken) }) {
                is AuthResult.Success -> {
                    _accountState.value = AccountUiState.Confirmed
                    adopt(refreshed.session)
                }
                is AuthResult.SessionExpired, is AuthResult.InvalidCredentials ->
                    _accountState.value = AccountUiState.Failed(AccountFailure.CONFIRM_LINK_EXPIRED)
                is AuthResult.RateLimited ->
                    _accountState.value = AccountUiState.Failed(AccountFailure.RATE_LIMITED)
                else -> _accountState.value =
                    AccountUiState.Failed(AccountFailure.CONFIRM_LINK_UNAVAILABLE)
            }
        }
    }

    /** Save the new password, then prove the session and sign in with it. */
    fun setNewPassword(password: String) {
        if (password.length < MIN_PASSWORD_LENGTH) {
            _accountState.value = AccountUiState.Failed(AccountFailure.INVALID_PASSWORD)
            return
        }
        val session = resetSession
        if (session == null) {
            _accountState.value = AccountUiState.Failed(AccountFailure.RESET_LINK_EXPIRED)
            return
        }
        _accountState.value = AccountUiState.Working
        scope.launch {
            when (withContext(Dispatchers.IO) { auth.setPassword(session.accessToken, password) }) {
                is AuthResult.Accepted -> {
                    resetSession = null
                    // The saved password is only useful if it can open a session; a refresh is
                    // what turns "the server took it" into an identity this app can act as.
                    when (val refreshed =
                        withContext(Dispatchers.IO) { auth.refresh(session.refreshToken) }) {
                        is AuthResult.Success -> {
                            _accountState.value = AccountUiState.PasswordSaved
                            adopt(refreshed.session)
                        }
                        else -> {
                            // The password IS saved. Say so, and send the user to sign in rather
                            // than leaving a stale session behind.
                            signOutLocally()
                            _accountState.value = AccountUiState.Failed(AccountFailure.RESET_UNAVAILABLE)
                        }
                    }
                }
                is AuthResult.RateLimited -> _accountState.value =
                    AccountUiState.Failed(AccountFailure.RATE_LIMITED)
                is AuthResult.SessionExpired -> {
                    resetSession = null
                    _accountState.value = AccountUiState.Failed(AccountFailure.RESET_LINK_EXPIRED)
                }
                else -> _accountState.value = AccountUiState.Failed(AccountFailure.RESET_UNAVAILABLE)
            }
        }
    }

    /** Leave the reset flow (or dismiss a notice) without changing anything. */
    fun cancelRecovery() {
        resetSession = null
        if (_accountState.value !is AccountUiState.Deleting) {
            _accountState.value = AccountUiState.Idle
        }
    }

    /**
     * Delete the signed-in account. Order matters and is not negotiable: the server answers first,
     * because that is the only part the app cannot undo or fake. Local data is erased only after a
     * confirmed deletion, so a failed request leaves the device exactly as it was.
     */
    fun deleteAccount() {
        val session = current
        if (session == null) {
            _accountState.value = AccountUiState.Failed(AccountFailure.DELETE_UNAUTHORIZED)
            return
        }
        _accountState.value = AccountUiState.Deleting
        scope.launch {
            when (withContext(Dispatchers.IO) { auth.deleteAccount(session.accessToken) }) {
                DeletionResult.Deleted -> {
                    val localErased = try {
                        withContext(Dispatchers.IO) { eraseLocalData() }
                        true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Diag.dataset.w {
                            "Local dataset cleanup failed after account deletion (${error.javaClass.simpleName})."
                        }
                        false
                    }
                    resetSession = null
                    signOutLocally()
                    _accountState.value = if (localErased) {
                        AccountUiState.Deleted
                    } else {
                        AccountUiState.DeletedLocalCleanupFailed
                    }
                }
                DeletionResult.Unauthorized -> {
                    // The token is dead: the account was NOT deleted through this request.
                    signOutLocally()
                    _accountState.value = AccountUiState.Failed(AccountFailure.DELETE_UNAUTHORIZED)
                }
                DeletionResult.Unavailable -> _accountState.value =
                    AccountUiState.Failed(AccountFailure.DELETE_UNAVAILABLE)
            }
        }
    }

    private suspend fun adopt(session: AuthSession, recheck: Boolean = true) {
        val previousUser = current?.userId
        current = session
        if (previousUser != null && previousUser != session.userId) {
            // Account switch: end the old session first so no in-flight answer can leak across.
            coordinator.onSessionEnded()
        }
        coordinator.onSessionStarted(session.userId)
        // Keystore encryption plus a synchronous commit: off the caller's thread, since adopt()
        // now completes from a restore/sign-in coroutine (P1.01).
        //
        // "Remember me" is answered here and nowhere else. Unticked clears the store instead of
        // writing it -- a previous account's session must not outlive the choice -- and leaves the
        // current process working, exactly like a session that could not be stored securely. A
        // token refresh comes through this same function, so it cannot undo the choice either.
        val saved = withContext(Dispatchers.IO) {
            if (!rememberSession) {
                store.clear()
                false
            } else {
                store.save(
                    StoredSession(
                        session.userId,
                        session.accessToken,
                        session.refreshToken,
                        session.expiresAtEpochMillis()
                    )
                )
            }
        }
        if (!saved) {
            // Do not keep a session we cannot store securely across a process death; the current
            // process may continue, but the next launch starts signed out.
            withContext(Dispatchers.IO) { store.clear() }
        }
        // The auth request is over; what remains is the approval question, which the coordinator
        // answers. Leaving this as Working is what left the lock screen spinning for the life of
        // the process whenever the answer was DENIED or UNAVAILABLE (P3.01).
        _authState.value = AuthUiState.AwaitingApproval
        startBackgroundRecheck()
        if (recheck) recheckNow()
    }

    private suspend fun signOutLocally() {
        current = null
        withContext(Dispatchers.IO) { store.clear() }
        coordinator.onSessionEnded()
        _authState.value = AuthUiState.SignedOut
    }

    private companion object {
        /** Refresh this long before the access token expires rather than on a 401. */
        const val REFRESH_SKEW_MILLIS = 60_000L

        /**
         * How long the link's access token is assumed to live. Only used to hold the token until
         * the password is saved; the server still decides whether it accepts the request.
         */
        const val RESET_SESSION_SECONDS = 3_600L
    }
}

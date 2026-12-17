package com.mlbb.plus.ui.model.access

import android.content.Context
import com.mlbb.plus.BuildConfig
import com.mlbb.plus.ui.state.AccountActions
import com.mlbb.plus.ui.state.AccountUiState
import com.mlbb.plus.ui.state.DatasetAccessUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The application's one access stack: session, coordinator, transport, installer.
 *
 * There is deliberately a single instance per process. Two access state machines would mean two
 * answers to "may this account see the data", which is exactly the class of bug the private
 * dataset contract forbids (§8.2), so every entry point -- Activity, widget service, boot
 * receiver, sticky service and notifications -- goes through this object rather than constructing
 * its own.
 *
 * Wiring order matters: [PrivateDatasetInstaller.bindSession] is the only place the installer can
 * obtain a token, and it asks this object for one that is both present and freshly approved, so a
 * download cannot outlive the approval it started under.
 */
internal object DatasetRuntime {
    private val started = AtomicBoolean(false)

    private lateinit var _sessionManager: DatasetSessionManager
    private lateinit var _accountActions: AccountActions
    private lateinit var _coordinator: DatasetAccessCoordinator
    private lateinit var _installer: PrivateDatasetInstaller
    private lateinit var _uiAccess: MutableStateFlow<DatasetAccessUiState>

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * The merged value every screen and surface renders. It starts locked (CHECKING) before
     * [get] completes, so a collector registered very early sees "locked", never "approved".
     */
    val uiAccess: StateFlow<DatasetAccessUiState> get() = _uiAccess

    /** Installs once per process; a second call from another entry point is a no-op. */
    fun get(context: Context): DatasetRuntime {
        if (started.compareAndSet(false, true)) {
            initialize(context.applicationContext)
        }
        return this
    }

    private fun initialize(app: Context) {
        val coordinator = DatasetAccessCoordinator(scope)
        val transport = HttpDatasetTransport(BuildConfig.DATASET_API_BASE)
        val api = DatasetApiClient(transport)
        val store = SecureSessionStore(app)
        val auth = SupabaseAuthService(BuildConfig.DATASET_API_BASE.toAuthBase(), BuildConfig.SUPABASE_ANON_KEY)
        val session = DatasetSessionManager(
            scope = scope,
            store = store,
            auth = auth,
            api = api,
            coordinator = coordinator,
            // Deletion erases local files only after the server confirmed the account is gone;
            // the same eraser a confirmed revocation uses, so there is one definition of "wiped".
            eraseLocalData = { PrivateDatasetEraser.erase(app) }
        )
        val installer = PrivateDatasetInstaller(transport)
        installer.bindSession(
            token = { session.accessToken?.takeIf { coordinator.approvalIsCurrent() } },
            approvalIsCurrent = { coordinator.approvalIsCurrent() }
        )

        this._coordinator = coordinator
        this._sessionManager = session
        this._accountActions = AccountActions(
            requestRecovery = { email -> session.requestRecovery(email) },
            resendConfirmation = { email -> session.resendConfirmation(email) },
            setNewPassword = { password -> session.setNewPassword(password) },
            cancelRecovery = { session.cancelRecovery() },
            deleteAccount = { session.deleteAccount() }
        )
        this._installer = installer
        val uiAccess = MutableStateFlow(initialUiState())
        this._uiAccess = uiAccess
        // One writer for the merged value. A freshness deadline passing is not a flow emission,
        // so the cadence below feeds a third source into the same combine: the tick recomputes the
        // merge from the current snapshot instead of patching the phase of whatever it last read.
        // Patching was a lost-update race -- a tick that read `uiAccess` before a merge emission
        // could write after it and revert authWorking/authMessage to their pre-merge values (P3.02).
        val freshness = MutableStateFlow(0L)
        scope.launch {
            while (true) {
                delay(DatasetAccessCoordinator.RECHECK_INTERVAL_MILLIS)
                freshness.value += 1
            }
        }
        scope.launch {
            combine(coordinator.state, session.authState, freshness) { _, authState, _ -> authState }
                .collect { authState ->
                    uiAccess.value = mergeAccessUiState(
                        access = coordinator.snapshot(),
                        signedIn = session.userId != null,
                        authState = authState
                    )
                }
        }

        // A confirmed revocation is the only event allowed to delete downloaded data, and this is
        // the only place that acts on it. Failure is reported by the return value, not by
        // pretending the data is gone.
        scope.launch {
            var handled = 0L
            coordinator.revocation.collect { epoch ->
                if (epoch > handled) {
                    handled = epoch
                    PrivateDatasetEraser.erase(app)
                    session.signOut()
                }
            }
        }

        // Both of these return immediately and finish on the runtime's scope. initialize() runs
        // inside the Activity's onCreate, and the app is already published as CHECKING above, so
        // the screen draws while the Keystore read, the token refresh and the first check are in
        // flight -- none of that work may sit on the launching thread (P1.01).
        session.restore()
        session.startBackgroundRecheck()
    }

    private fun initialUiState() = DatasetAccessUiState(
        phase = DatasetAccessUiState.Phase.CHECKING,
        signedIn = false
    )

    /**
     * True only for a fresh, unexpired server approval. Every protected entry point asks this,
     * and it reads the coordinator's monotonic-clock snapshot, never a cached flag.
     */
    fun isApprovedNow(): Boolean =
        if (::_coordinator.isInitialized) _coordinator.approvalIsCurrent() else false

    /**
     * [remember] is the sign-in form's "Remember me": true keeps the session in the encrypted
     * store across a restart, false ends it when the process does.
     */
    fun signIn(email: String, password: String, remember: Boolean = true) =
        _sessionManager.signIn(email, password, remember)

    fun signUp(email: String, password: String, remember: Boolean = true) =
        _sessionManager.signUp(email, password, remember)

    /**
     * Google sign-in: the device's account chooser has already produced [idToken], and this is the
     * exchange that turns it into a session. The session is subject to the same approval check as
     * a password sign-in, so the app stays locked until the server approves the account.
     */
    fun signInWithGoogle(idToken: String, nonce: String, remember: Boolean = true) =
        _sessionManager.signInWithGoogle(idToken, nonce, remember)

    /** The chooser produced no token (see [DatasetSessionManager.reportGoogleSignInFailure]). */
    fun reportGoogleSignInFailure() = _sessionManager.reportGoogleSignInFailure()

    fun signOut() = _sessionManager.signOut()

    /** Recovery, confirmation and deletion state; never an access answer. */
    val accountState: StateFlow<AccountUiState>
        get() = _sessionManager.accountState

    /** The account verbs a screen may call. There is exactly one implementation: this object. */
    val accountActions: AccountActions get() = _accountActions

    /**
     * A `mlbbplus://auth/reset…` link arrived: a password reset (`type=recovery`) or a sign-up
     * confirmation (`type=signup`). Parsing is pure, so a malformed link changes nothing; a reset
     * link waits until the user saves a new password, a confirmation link signs in.
     */
    fun openAccountLink(raw: String?) {
        _sessionManager.beginAccountLink(RecoveryLinks.parse(raw))
    }

    /** The installer "check for updates" uses; it re-checks the same approval itself. */
    val installer: PrivateDatasetInstaller get() = _installer

    /**
     * Ask the server again now: a manual attempt from the locked screen covers the case where the
     * first check failed while offline. The result flows back through the coordinator, so a
     * retry cannot unlock anything by itself.
     */
    fun retry() {
        // Called from the locked screen (main thread): recheckNow() hands the freshening and the
        // request to its own scope instead of running them here (P1.01).
        _sessionManager.recheckNow()
    }
}

/** The UI phase of one coordinator state, in one place so no consumer re-derives it. */
internal fun phaseOfAccess(access: AccessState): DatasetAccessUiState.Phase = when (access) {
    AccessState.SignedOut -> DatasetAccessUiState.Phase.SIGNED_OUT
    AccessState.Checking -> DatasetAccessUiState.Phase.CHECKING
    AccessState.Approved -> DatasetAccessUiState.Phase.APPROVED
    is AccessState.Denied -> DatasetAccessUiState.Phase.DENIED
    is AccessState.Unavailable -> DatasetAccessUiState.Phase.UNAVAILABLE
}

/**
 * The Auth API lives on the same project origin as the function endpoints.
 * `https://<ref>.supabase.co/functions/v1/dataset-delivery` -> `https://<ref>.supabase.co`.
 *
 * Derived rather than configured twice so the two can never point at different projects.
 * [SupabaseAuthService] appends the `/auth/v1/...` paths itself, so this must NOT include them.
 */
internal fun String.toAuthBase(): String {
    val suffix = "/functions/v1/"
    require(startsWith("https://")) { "The dataset API base must be HTTPS." }
    val index = indexOf(suffix)
    require(index > "https://".length) { "The dataset API base is not a Supabase functions URL." }
    return substring(0, index)
}

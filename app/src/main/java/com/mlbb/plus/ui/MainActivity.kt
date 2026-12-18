package com.mlbb.plus.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.lifecycleScope
import androidx.core.net.toUri
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.mlbb.plus.BuildConfig
import com.mlbb.plus.Diag
import com.mlbb.plus.ui.model.DatasetStore
import com.mlbb.plus.ui.model.DatasetUpdateRunner
import com.mlbb.plus.ui.model.GameDataRepositories
import com.mlbb.plus.ui.model.GameDataRepository
import com.mlbb.plus.ui.model.GameDataSnapshotGate
import com.mlbb.plus.ui.model.access.DatasetRuntime
import com.mlbb.plus.ui.model.access.googleNonceHash
import com.mlbb.plus.ui.model.access.newGoogleNonce
import com.mlbb.plus.ui.navigation.permitsProtectedContent
import com.mlbb.plus.ui.viewmodel.AppViewModel
import com.mlbb.plus.ui.viewmodel.AppViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Platform entry point: lifecycle, the launch-time integrity gate and the overlay-service intent.
 *
 * Everything compositional lives in [MLBBPlusApp] (`AppRoot.kt`), the shell chrome in
 * `ui/navigation/AppShell.kt` and the destination graph in `ui/navigation/AppNavHost.kt`. The
 * Activity owns what only an Activity can: the ViewModel factory, the repository load before the
 * first frame, and starting a foreground service.
 *
 * Google sign-in lives here rather than in the composition for one platform reason: Credential
 * Manager needs an Activity-based context to launch the account chooser, and the composition is
 * the part that must stay testable without one. Everything after the token arrives is model code.
 *
 * Access gating (support/docs/temp/history.md#archive-private-dataset-contract §8): the Activity no longer loads the
 * dataset unconditionally. The load runs inside a [GameDataSnapshotGate] that stays locked until
 * a fresh server approval arrives, and the composition receives the gate -- not the repository --
 * so a locked screen is handed an empty snapshot rather than the real one plus a flag.
 */
class MainActivity : ComponentActivity() {
    private val gameDataRepository: GameDataRepository = GameDataRepositories.default
    private val appViewModel: AppViewModel by viewModels {
        AppViewModelFactory(gameDataRepository)
    }

    private lateinit var snapshotGate: GameDataSnapshotGate

    /** The one access stack for the process; [DatasetRuntime.get] installs it on first use. */
    private val runtime: DatasetRuntime by lazy { DatasetRuntime.get(applicationContext) }

    /**
     * Created after `onCreate`, on first use, and deliberately with *this* Activity: the manager
     * keeps the context it is given, and the Google account chooser launches a UI, so the
     * application context fails with "Failed to launch the selector UI".
     */
    private val credentialManager: CredentialManager by lazy { CredentialManager.create(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Launch gate: a renamed or re-signed copy must not run at all (see
        // IntegrityGuard). The exception is the point — the app crashes before the
        // first frame instead of showing someone else's rebrand of MLBB Plus.
        com.mlbb.plus.security.IntegrityGuard.assertUntampered(this)
        // A reset or confirmation link that launched the app is read here, before the first
        // frame, so the gate's first composition already knows a password is waiting to be chosen
        // or that a confirmation is being signed in.
        handleAccessLink(intent)
        snapshotGate = GameDataSnapshotGate { gameDataRepository.snapshot }
        // Collect the one merged access value here: the composition needs the current state, and
        // this screen is the only place that may trigger the repository load. Loading is deferred
        // to the first approved state, so a locked launch never reads a single dataset file.
        // In release builds (no bundled JSON datasets), an approved launch with no installed
        // generation starts the private dataset download automatically and drops the in-memory
        // snapshot whenever access locks again.
        lifecycleScope.launch {
            var autoSyncStarted = false
            runtime.uiAccess.collect { state ->
                val approved = state.permitsProtectedContent
                snapshotGate.setUnlocked(approved)
                if (approved) {
                    val needsFirstRunCheck =
                        !gameDataRepository.snapshot.isLoaded && !DatasetStore.allowBundledFallback
                    val installed = if (needsFirstRunCheck) {
                        withContext(Dispatchers.IO) {
                            DatasetStore.hasInstalledGeneration(this@MainActivity)
                        }
                    } else {
                        true
                    }
                    if (!installed) {
                        if (!autoSyncStarted) {
                            autoSyncStarted = true
                            DatasetUpdateRunner.start(this@MainActivity)
                        }
                    } else {
                        // Parsing and index building move off the frame thread (P2.04); the state
                        // refresh that follows the load is what re-validates the saved playstyle
                        // (P2.03), so it stays ordered behind it.
                        gameDataRepository.loadOffMainThread(this@MainActivity)
                        appViewModel.refreshDataState()
                    }
                } else {
                    autoSyncStarted = false
                    gameDataRepository.invalidate()
                    appViewModel.refreshDataState()
                }
            }
        }
        // Reload automatically once a download finishes installing while approved, so a first-run
        // player never has to restart the app to see the newly downloaded generation.
        lifecycleScope.launch {
            var lastSucceeded = DatasetUpdateRunner.state.value.succeeded
            DatasetUpdateRunner.state.collect { state ->
                val newlySucceeded = state.succeeded && !lastSucceeded
                lastSucceeded = state.succeeded
                if (newlySucceeded && runtime.isApprovedNow()) {
                    gameDataRepository.invalidate()
                    gameDataRepository.loadOffMainThread(this@MainActivity)
                    appViewModel.refreshDataState()
                }
            }
        }
        appViewModel.refreshDataState()
        appViewModel.loadPreferences(this)
        setContent {
            MLBBPlusApp(
                snapshotGate = snapshotGate,
                viewModel = appViewModel,
                accessFlow = runtime.uiAccess,
                onSignIn = { email, password, remember -> runtime.signIn(email, password, remember) },
                onSignUp = { email, password, remember -> runtime.signUp(email, password, remember) },
                onSignOut = {
                    runtime.signOut()
                    clearGoogleCredentialState()
                },
                onRetryAccess = { runtime.retry() },
                onSignInWithGoogle = { remember -> signInWithGoogle(remember) },
                onLaunchWidget = { role, roleType -> launchWidget(role, roleType) },
                accountFlow = runtime.accountState,
                accountActions = runtime.accountActions
            )
        }
    }

    /**
     * An account link comes back as `mlbbplus://auth/reset#access_token=…`: a fragment, which the
     * platform's URI routing never sees, so it is read here from the raw intent data. A reset link
     * and a sign-up confirmation link share that shape and are told apart by `type`. Only a link
     * this app's own scheme can produce is handed on, and [DatasetRuntime.openAccountLink] treats
     * anything unusable as a no-op, so no other URI can change account state.
     */
    private fun handleAccessLink(incoming: Intent?) {
        val data = incoming?.data ?: return
        if (!"mlbbplus".equals(data.scheme, ignoreCase = true)) return
        DatasetRuntime.get(applicationContext).openAccountLink(data.toString())
        // Read once: a configuration change replays the Activity's intent, and re-reading it would
        // drop the user back into the reset card after they had already finished or left it.
        incoming.data = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAccessLink(intent)
    }

    /**
     * "Continue with Google": ask the platform for a Google ID token, then hand it to the runtime.
     *
     * Nothing here sees a password, an email or a Google account: Credential Manager shows the
     * device's own chooser, and the provider mints a token whose audience is
     * [BuildConfig.GOOGLE_WEB_CLIENT_ID] (the *web* OAuth client -- the audience Supabase verifies).
     *
     * Two platform details fix the shape of this function: the call needs this Activity as its
     * context (it launches a UI), and it must run on the main dispatcher, which is where
     * `lifecycleScope` starts it. The nonce is fresh per attempt: Google signs its SHA-256 and the
     * raw value travels with the token to Auth, so a token captured from one attempt cannot be
     * replayed into another.
     */
    private fun signInWithGoogle(remember: Boolean) {
        val nonce = newGoogleNonce()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(
                GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                    .setNonce(googleNonceHash(nonce))
                    .build()
            )
            .build()
        lifecycleScope.launch {
            val credential = try {
                credentialManager.getCredential(this@MainActivity, request).credential
            } catch (dismissed: GetCredentialCancellationException) {
                // The user closed the chooser. That is a decision, not a failure: say nothing.
                return@launch
            } catch (interrupted: GetCredentialInterruptedException) {
                // A second request superseded this one; the later attempt owns the screen.
                return@launch
            } catch (missing: NoCredentialException) {
                // No Google account on this device can sign in to this app. The password form is
                // still on screen, and the message says to use it.
                runtime.reportGoogleSignInFailure()
                return@launch
            } catch (failed: GetCredentialException) {
                Diag.dataset.w { "Google sign-in could not start (${failed.type})." }
                runtime.reportGoogleSignInFailure()
                return@launch
            }
            // Only a Google ID token is accepted here. The provider's subtype (the button flow's
            // own) is carried inside the same credential type, so one check covers both.
            val custom = credential as? CustomCredential ?: return@launch
            if (custom.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) return@launch
            val idToken = try {
                GoogleIdTokenCredential.createFrom(custom.data).idToken
            } catch (malformed: GoogleIdTokenParsingException) {
                Diag.dataset.w { "Google sign-in returned a token that could not be parsed." }
                runtime.reportGoogleSignInFailure()
                return@launch
            }
            runtime.signInWithGoogle(idToken, nonce, remember)
        }
    }

    /**
     * Tell the credential provider that this app is signed out, so the next attempt offers every
     * account instead of prioritising the one that was active. Best effort: a provider that cannot
     * clear its state must not turn a completed sign-out into a visible failure.
     */
    private fun clearGoogleCredentialState() {
        lifecycleScope.launch {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (failed: ClearCredentialException) {
                Diag.dataset.w { "Credential state could not be cleared (${failed.type})." }
            }
        }
    }

    private fun launchWidget(role: String, roleType: String): Boolean {
        // Redundant launch gate (deliberate): re-checked on the user-triggered path too.
        com.mlbb.plus.security.IntegrityGuard.assertUntampered(this)
        // The widget is a protected surface: it may only start from a fresh approval. The
        // service repeats this check on start and on its own schedule (contract §8.3).
        if (!DatasetRuntime.get(applicationContext).isApprovedNow()) return false
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                "package:$packageName".toUri()
            )
            startActivity(intent)
            return false
        }
        requestNotificationPermissionIfNeeded()
        val intent = Intent(this, WidgetOverlayService::class.java).apply {
            putExtra(WidgetOverlayService.EXTRA_ROLE, role)
            putExtra(WidgetOverlayService.EXTRA_ROLE_TYPE, roleType)
        }
        ContextCompat.startForegroundService(this, intent)
        return true
    }

    /**
     * The system permission result for [requestNotificationPermissionIfNeeded], registered up
     * front the way ComponentActivity requires. The callback is intentionally empty: the
     * foreground-service overlay startup proceeds whether the grant lands or not — granting
     * only lets the persistent notification show — so there is nothing to react to here.
     */
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    /**
     * One-time Android 13+ notification request on overlay launch. Foreground-service overlay
     * startup still proceeds even if denied; granting only lets the persistent notification show.
     * Uses `registerForActivityResult` (aligned with the toolchain upgrade, PR #199) rather than
     * `ActivityCompat.requestPermissions`, so the result arrives through the activity's own
     * ActivityResult registry with no request-code plumbing.
     */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val prefs = getPreferences(MODE_PRIVATE)
        if (prefs.getBoolean(PREF_NOTIFICATION_PERMISSION_ASKED, false)) return
        prefs.edit().putBoolean(PREF_NOTIFICATION_PERMISSION_ASKED, true).apply()
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private companion object {
        const val PREF_NOTIFICATION_PERMISSION_ASKED = "notification_permission_asked"
    }
}

package com.mlbb.plus.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.core.net.toUri
import com.mlbb.plus.ui.model.GameDataRepositories
import com.mlbb.plus.ui.model.GameDataRepository
import com.mlbb.plus.ui.model.GameDataSnapshotGate
import com.mlbb.plus.ui.model.access.DatasetRuntime
import com.mlbb.plus.ui.navigation.permitsProtectedContent
import com.mlbb.plus.ui.viewmodel.AppViewModel
import com.mlbb.plus.ui.viewmodel.AppViewModelFactory
import kotlinx.coroutines.launch

/**
 * Platform entry point: lifecycle, the launch-time integrity gate and the overlay-service intent.
 *
 * Everything compositional lives in [MLBBPlusApp] (`AppRoot.kt`), the shell chrome in
 * `ui/navigation/AppShell.kt` and the destination graph in `ui/navigation/AppNavHost.kt`. The
 * Activity owns what only an Activity can: the ViewModel factory, the repository load before the
 * first frame, and starting a foreground service.
 *
 * Access gating (docs/temp/temp.rep.1212.md#archive-private-dataset-contract §8): the Activity no longer loads the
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

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Launch gate: a renamed or re-signed copy must not run at all (see
        // IntegrityGuard). The exception is the point — the app crashes before the
        // first frame instead of showing someone else's rebrand of MLBB Plus.
        com.mlbb.plus.security.IntegrityGuard.assertUntampered(this)
        val runtime = DatasetRuntime.get(applicationContext)
        snapshotGate = GameDataSnapshotGate { gameDataRepository.snapshot }
        // Collect the one merged access value here: the composition needs the current state, and
        // this screen is the only place that may trigger the repository load. Loading is deferred
        // to the first approved state, so a locked launch never reads a single dataset file.
        lifecycleScope.launch {
            runtime.uiAccess.collect { state ->
                val approved = state.permitsProtectedContent
                snapshotGate.setUnlocked(approved)
                if (approved) {
                    // Parsing and index building move off the frame thread (P2.04); the state
                    // refresh that follows the load is what re-validates the saved playstyle
                    // (P2.03), so it stays ordered behind it.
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
                onSignIn = { email, password -> runtime.signIn(email, password) },
                onSignUp = { email, password -> runtime.signUp(email, password) },
                onSignOut = { runtime.signOut() },
                onRetryAccess = { runtime.retry() },
                onLaunchWidget = { role, roleType -> launchWidget(role, roleType) }
            )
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
        val intent = Intent(this, WidgetOverlayService::class.java).apply {
            putExtra(WidgetOverlayService.EXTRA_ROLE, role)
            putExtra(WidgetOverlayService.EXTRA_ROLE_TYPE, roleType)
        }
        ContextCompat.startForegroundService(this, intent)
        return true
    }
}

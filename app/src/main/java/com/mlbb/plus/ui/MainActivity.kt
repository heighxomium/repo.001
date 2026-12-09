package com.mlbb.plus.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.mlbb.plus.ui.model.GameDataRepositories
import com.mlbb.plus.ui.model.GameDataRepository
import com.mlbb.plus.ui.viewmodel.AppViewModel
import com.mlbb.plus.ui.viewmodel.AppViewModelFactory

/**
 * Platform entry point: lifecycle, the launch-time integrity gate and the overlay-service intent.
 *
 * Everything compositional lives in [MLBBPlusApp] (`AppRoot.kt`), the shell chrome in
 * `ui/navigation/AppShell.kt` and the destination graph in `ui/navigation/AppNavHost.kt`. The
 * Activity owns what only an Activity can: the ViewModel factory, the repository load before the
 * first frame, and starting a foreground service.
 */
class MainActivity : ComponentActivity() {
    private val gameDataRepository: GameDataRepository = GameDataRepositories.default
    private val appViewModel: AppViewModel by viewModels {
        AppViewModelFactory(gameDataRepository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Launch gate: a renamed or re-signed copy must not run at all (see
        // IntegrityGuard). The exception is the point — the app crashes before the
        // first frame instead of showing someone else's rebrand of MLBB Plus.
        com.mlbb.plus.security.IntegrityGuard.assertUntampered(this)
        gameDataRepository.load(this)
        appViewModel.refreshDataState()
        appViewModel.loadPreferences(this)
        setContent {
            MLBBPlusApp(
                dataSnapshot = gameDataRepository.snapshot,
                viewModel = appViewModel,
                onLaunchWidget = { role, roleType -> launchWidget(role, roleType) }
            )
        }
    }

    private fun launchWidget(role: String, roleType: String): Boolean {
        // Redundant launch gate (deliberate): re-checked on the user-triggered path too.
        com.mlbb.plus.security.IntegrityGuard.assertUntampered(this)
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

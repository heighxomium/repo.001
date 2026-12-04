package com.mlbb.plus.ui.viewmodel

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mlbb.plus.AppLogger
import com.mlbb.plus.data.GameDataFileStatus
import com.mlbb.plus.data.GameDataOverlay
import com.mlbb.plus.data.GameDataStatus
import com.mlbb.plus.data.GameDataUpdateResult
import com.mlbb.plus.data.GameDataUpdateScheduler
import com.mlbb.plus.data.GameDataUpdateSettings
import com.mlbb.plus.data.GameDataUpdater
import com.mlbb.plus.ui.model.GameData
import com.mlbb.plus.ui.model.RoleTypes
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppUiState(
    val isDataReady: Boolean = GameData.isLoaded,
    val heroCount: Int = GameData.heroes.size,
    val itemCount: Int = GameData.items.size,
    val patchVersion: String = GameData.patchNotes.shortVersion,
    val selectedRole: String = "Roam",
    val selectedRoleType: String = RoleTypes.defaultTypeFor("Roam"),
    val autoStartLastRole: Boolean = false,
    val autoStartFromBackground: Boolean = false,
    val preferencesLoaded: Boolean = false,
    val overlayGranted: Boolean = false,
    val overlayRunning: Boolean = false,
    val dataUpdate: GameDataUpdateUiState = GameDataUpdateUiState()
)

/**
 * The game-data update state the Settings screen shows.
 *
 * [files] carries the per-file status (current, outdated patch, update available),
 * [lastCheckAt] when the source was read last and [lastError] why the last run failed.
 */
data class GameDataUpdateUiState(
    val isChecking: Boolean = false,
    val autoUpdateEnabled: Boolean = true,
    val lastCheckAt: Long = 0L,
    val lastError: String = "",
    val files: List<GameDataFileStatus> = emptyList(),
    val cataloguePatch: String = "",
    val message: String = ""
)

class AppViewModel : ViewModel() {

    /**
     * Logs anything a launched job throws. Cancellation is not an error and never reaches this
     * handler. Without it, one failed background read would crash the whole app.
     */
    private val jobErrors = CoroutineExceptionHandler { _, error ->
        AppLogger.log("AppViewModel job failed: ${error.javaClass.simpleName}: ${error.message}")
    }

    private val _uiState = MutableStateFlow(AppUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    fun loadPreferences(context: Context) {
        if (_uiState.value.preferencesLoaded) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedRole = prefs.getString(KEY_LAST_ROLE, "Roam") ?: "Roam"
        val validRole = savedRole.takeIf { it in RoleTypes.roles } ?: "Roam"
        val validTypes = RoleTypes.typesFor(validRole)
        val savedType = prefs.getString(KEY_LAST_ROLE_TYPE, RoleTypes.defaultTypeFor(validRole))
            ?: RoleTypes.defaultTypeFor(validRole)
        val validType = savedType.takeIf { it in validTypes } ?: validTypes.firstOrNull().orEmpty()
        val autoStart = prefs.getBoolean(KEY_AUTO_START, false)
        val autoStartFromBackground = prefs.getBoolean(KEY_AUTO_START_FROM_BACKGROUND, false)
        _uiState.update {
            it.copy(
                selectedRole = validRole,
                selectedRoleType = validType,
                autoStartLastRole = autoStart,
                autoStartFromBackground = autoStartFromBackground,
                preferencesLoaded = true
            )
        }
    }

    fun selectRole(role: String, context: Context? = null) {
        val validRole = role.takeIf { it in RoleTypes.roles } ?: "Roam"
        val validTypes = RoleTypes.typesFor(validRole)
        val currentType = _uiState.value.selectedRoleType
        val nextType = if (currentType in validTypes) currentType else validTypes.firstOrNull().orEmpty()
        _uiState.update {
            it.copy(selectedRole = validRole, selectedRoleType = nextType)
        }
        context?.let { persistRole(it, validRole, nextType) }
    }

    fun selectRoleType(roleType: String, context: Context? = null) {
        val currentRole = _uiState.value.selectedRole
        val validTypes = RoleTypes.typesFor(currentRole)
        val nextType = roleType.takeIf { it in validTypes } ?: validTypes.firstOrNull().orEmpty()
        _uiState.update { it.copy(selectedRoleType = nextType) }
        context?.let { persistRole(it, currentRole, nextType) }
    }

    fun setAutoStartLastRole(enabled: Boolean, context: Context? = null) {
        _uiState.update { it.copy(autoStartLastRole = enabled) }
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit {
                putBoolean(KEY_AUTO_START, enabled)
            }
    }

    fun setAutoStartFromBackground(enabled: Boolean, context: Context? = null) {
        _uiState.update { it.copy(autoStartFromBackground = enabled) }
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit {
                putBoolean(KEY_AUTO_START_FROM_BACKGROUND, enabled)
            }
    }

    fun refreshOverlayState(granted: Boolean, running: Boolean) {
        _uiState.update {
            it.copy(
                overlayGranted = granted,
                overlayRunning = running
            )
        }
    }

    fun refreshDataState() {
        viewModelScope.launch(jobErrors) {
            _uiState.update {
                it.copy(
                    isDataReady = GameData.isLoaded,
                    heroCount = GameData.heroes.size,
                    itemCount = GameData.items.size,
                    patchVersion = GameData.patchNotes.shortVersion
                )
            }
        }
    }

    /**
     * Reads the game-data status and publishes it to the Settings screen.
     *
     * The bundled files have to be parsed to learn which patch they describe, so this
     * runs off the main thread; the result is cached inside the store afterwards.
     */
    fun refreshGameDataStatus(context: Context) {
        viewModelScope.launch(jobErrors) {
            val snapshot = withContext(Dispatchers.IO) { statusSnapshot(context) }
            _uiState.update { it.copy(dataUpdate = mergeStatus(it.dataUpdate, snapshot)) }
        }
    }

    /**
     * Runs one update now: download, validate, install and reload the catalogue.
     *
     * The run is all-or-nothing, so a failure leaves the installed data untouched and
     * the bundled assets keep serving the app.
     */
    fun checkGameDataUpdates(context: Context) {
        if (_uiState.value.dataUpdate.isChecking) return
        _uiState.update {
            it.copy(dataUpdate = it.dataUpdate.copy(isChecking = true, lastError = "", message = ""))
        }
        viewModelScope.launch(jobErrors) {
            try {
                val result = withContext(Dispatchers.IO) { GameDataUpdater(context.applicationContext).update() }
                val message = when (result) {
                    is GameDataUpdateResult.Success ->
                        if (result.updated.isEmpty()) {
                            "Game data is up to date"
                        } else {
                            "Installed ${result.updated.size} updated file(s): ${result.updated.joinToString(", ")}"
                        }

                    is GameDataUpdateResult.Failed -> result.reason
                }
                val snapshot = withContext(Dispatchers.IO) { statusSnapshot(context) }
                _uiState.update {
                    it.copy(
                        dataUpdate = it.dataUpdate.copy(
                            isChecking = false,
                            lastError = (result as? GameDataUpdateResult.Failed)?.reason.orEmpty(),
                            message = message,
                            files = snapshot.files,
                            cataloguePatch = snapshot.cataloguePatch,
                            lastCheckAt = snapshot.lastCheckAt
                        )
                    )
                }
                refreshDataState()
            } finally {
                // Clear the in-progress flag even when the update or the reload throws.
                _uiState.update { it.copy(dataUpdate = it.dataUpdate.copy(isChecking = false)) }
            }
        }
    }

    /** Stores the player's choice and starts or stops the periodic check with it. */
    fun setAutoGameDataUpdates(enabled: Boolean, context: Context) {
        GameDataUpdateSettings.setAutoUpdateEnabled(context, enabled)
        GameDataUpdateScheduler.sync(context, enabled)
        _uiState.update { it.copy(dataUpdate = it.dataUpdate.copy(autoUpdateEnabled = enabled)) }
    }

    private fun statusSnapshot(context: Context): GameDataUpdateUiState {
        val store = GameDataOverlay.state(context.applicationContext)
        return GameDataUpdateUiState(
            isChecking = _uiState.value.dataUpdate.isChecking,
            autoUpdateEnabled = GameDataUpdateSettings.autoUpdateEnabled(context),
            lastCheckAt = store.lastCheckAt,
            lastError = store.lastError,
            files = GameDataStatus.files(context),
            cataloguePatch = GameDataOverlay.cataloguePatch(context)
        )
    }

    /** Folds a fresh snapshot into the state without losing what the screen is doing. */
    private fun mergeStatus(
        current: GameDataUpdateUiState,
        snapshot: GameDataUpdateUiState
    ): GameDataUpdateUiState = current.copy(
        autoUpdateEnabled = snapshot.autoUpdateEnabled,
        lastCheckAt = snapshot.lastCheckAt,
        lastError = snapshot.lastError,
        files = snapshot.files,
        cataloguePatch = snapshot.cataloguePatch
    )

    private fun persistRole(context: Context, role: String, roleType: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_LAST_ROLE, role)
            putString(KEY_LAST_ROLE_TYPE, roleType)
        }
    }

    companion object {
        const val PREFS_NAME = "mlbb_plus_prefs"
        const val KEY_LAST_ROLE = "last_role"
        const val KEY_LAST_ROLE_TYPE = "last_role_type"
        const val KEY_AUTO_START = "auto_start_last_role"
        const val KEY_AUTO_START_FROM_BACKGROUND = "auto_start_from_background"
    }
}

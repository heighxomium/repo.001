package com.mlbb.plus.ui.viewmodel

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mlbb.plus.security.IntegrityChecks
import com.mlbb.plus.security.IntegrityReport
import com.mlbb.plus.ui.model.GameDataSummary
import com.mlbb.plus.ui.model.GameDataAppStateProvider
import com.mlbb.plus.ui.model.RoleTypes
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppUiState(
    val isDataReady: Boolean = false,
    val heroCount: Int = 0,
    val itemCount: Int = 0,
    val patchVersion: String = "",
    val selectedRole: String = "Roam",
    val selectedRoleType: String = "",
    val autoStartLastRole: Boolean = false,
    val autoStartFromBackground: Boolean = false,
    val preferencesLoaded: Boolean = false,
    val overlayGranted: Boolean = false,
    val overlayRunning: Boolean = false,
    /** Null until the first background check finishes; see [AppViewModel.refreshIntegrity]. */
    val integrityReport: IntegrityReport? = null,
    val integrityRunning: Boolean = false
)

private fun AppUiState.withDataSummary(summary: GameDataSummary): AppUiState =
    copy(
        isDataReady = summary.isLoaded,
        heroCount = summary.heroCount,
        itemCount = summary.itemCount,
        patchVersion = summary.patchVersion
    )

class AppViewModel(
    // Injectable so unit tests can run probes deterministically and production can
    // receive the repository-backed summary/guide provider from the Activity factory.
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val appStateDataProvider: GameDataAppStateProvider
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AppUiState(
            selectedRoleType = RoleTypes.defaultTypeFor("Roam", appStateDataProvider.currentGuides())
        ).withDataSummary(appStateDataProvider.currentSummary())
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    /** Kept so the Settings "Run again" button can re-check the current install. */
    private var integrityChecks: IntegrityChecks? = null

    /**
     * The saved playstyle while it could not be validated, or null.
     *
     * A cold start loads preferences before any dataset exists (`MainActivity` loads on the first
     * approved emission, always after `onCreate`), so `RoleTypes.typesFor(...)` is empty and there
     * is nothing to check a saved archetype against. Keeping the unvalidated value here -- instead
     * of collapsing it to `""` and forgetting it -- is what lets [revalidateSelection] adopt it
     * once the guides arrive (P2.03).
     */
    private var unvalidatedSavedRoleType: String? = null

    /**
     * Root detection and the debugger probes do package-manager and disk I/O, so they
     * run on [Dispatchers.IO] and land in state on the main dispatcher. Repeated calls
     * are ignored while a run is in flight, so a fast resume/resume sequence cannot
     * queue duplicate work.
     *
     * [force] re-runs the probes (Settings "Run checks again"); without it a verdict
     * that is already in state is kept, so switching tabs never re-scans the device.
     */
    fun refreshIntegrity(context: Context, force: Boolean = false) {
        if (_uiState.value.integrityRunning) return
        if (!force && _uiState.value.integrityReport != null) return
        val checks = integrityChecks ?: IntegrityChecks(context.applicationContext).also { integrityChecks = it }
        _uiState.update { it.copy(integrityRunning = true) }
        viewModelScope.launch {
            // A failed probe must not surface as a crash. The report is left as it was,
            // which never invents a verified verdict: the policy only upgrades to
            // VERIFIED from a real signer/debugger/root evaluation.
            // Cancellation must propagate untouched: swallowing it would turn a cleared
            // ViewModel's cancellation into a normal completion.
            try {
                val report = withContext(ioDispatcher) { checks.run() }
                _uiState.update { it.copy(integrityReport = report) }
            } catch (cancellation: kotlinx.coroutines.CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                // Keep the previous report; the spinner still stops below.
            } finally {
                _uiState.update { it.copy(integrityRunning = false) }
            }
        }
    }

    fun loadPreferences(context: Context) {
        // Redundant launch gate (deliberate): one of several enforcement points, so no
        // single patched `if` brings a modified copy back to life.
        com.mlbb.plus.security.IntegrityGuard.assertUntampered(context)
        if (_uiState.value.preferencesLoaded) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedRole = prefs.getString(KEY_LAST_ROLE, "Roam") ?: "Roam"
        val validRole = savedRole.takeIf { it in RoleTypes.roles } ?: "Roam"
        val guides = appStateDataProvider.currentGuides()
        val validTypes = RoleTypes.typesFor(validRole, guides)
        val defaultType = RoleTypes.defaultTypeFor(validRole, guides)
        val savedType = prefs.getString(KEY_LAST_ROLE_TYPE, defaultType) ?: defaultType
        // No guides yet (a cold start): keep the saved value as-is and re-validate later. With
        // guides, an unknown value is still replaced by that role's first archetype.
        val validType = when {
            savedType.isBlank() -> validTypes.firstOrNull().orEmpty()
            validTypes.isEmpty() -> savedType.also { unvalidatedSavedRoleType = it }
            savedType in validTypes -> savedType
            else -> validTypes.firstOrNull().orEmpty()
        }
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
        val validTypes = RoleTypes.typesFor(validRole, appStateDataProvider.currentGuides())
        val currentType = _uiState.value.selectedRoleType
        val nextType = if (currentType in validTypes) currentType else validTypes.firstOrNull().orEmpty()
        _uiState.update {
            it.copy(selectedRole = validRole, selectedRoleType = nextType)
        }
        context?.let { persistRole(it, validRole, nextType) }
    }

    fun selectRoleType(roleType: String, context: Context? = null) {
        val currentRole = _uiState.value.selectedRole
        val validTypes = RoleTypes.typesFor(currentRole, appStateDataProvider.currentGuides())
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

    /**
     * Re-reads the data summary and re-validates the remembered playstyle against the guides.
     *
     * The second half is the P2.03 fix: `loadPreferences` runs before the dataset exists, and
     * nothing else re-ran the validation, so a cold start kept the blank sentinel and the overlay
     * opened the wrong archetype. This runs on the first approved emission, right after the
     * repository load, and again after any refresh.
     */
    fun refreshDataState() {
        val summary = appStateDataProvider.currentSummary()
        _uiState.update { it.withDataSummary(summary) }
        revalidateSelection()
    }

    /**
     * Adopts the saved playstyle once the guides make it checkable, and keeps the selection legal.
     *
     * Order of preference: the value the user chose this session, then the saved value that could
     * not be validated at load time, then the role's first archetype -- so a remembered choice
     * beats a default and a default beats a blank.
     */
    private fun revalidateSelection() {
        val guides = appStateDataProvider.currentGuides()
        if (guides.isEmpty()) return
        val state = _uiState.value
        val validTypes = RoleTypes.typesFor(state.selectedRole, guides)
        if (validTypes.isEmpty()) return
        val saved = unvalidatedSavedRoleType
        val nextType = when {
            state.selectedRoleType in validTypes -> state.selectedRoleType
            saved != null && saved in validTypes -> saved
            else -> validTypes.firstOrNull().orEmpty()
        }
        // Guides exist and produced a legal value, so the saved one has been dealt with: either it
        // was adopted as `nextType` or the generation no longer carries it.
        if (saved != null) unvalidatedSavedRoleType = null
        if (nextType != state.selectedRoleType) {
            _uiState.update { it.copy(selectedRoleType = nextType) }
        }
    }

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

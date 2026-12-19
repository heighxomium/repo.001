package com.mlbb.plus.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mlbb.plus.R
import com.mlbb.plus.ui.model.DatasetUpdateRunner
import com.mlbb.plus.ui.model.GameDataSnapshotGate
import com.mlbb.plus.ui.state.AccountActions
import com.mlbb.plus.ui.state.AccountUiState
import com.mlbb.plus.ui.state.DatasetAccessUiState
import com.mlbb.plus.ui.navigation.AppNavHost
import com.mlbb.plus.ui.navigation.AppNavigator
import com.mlbb.plus.ui.navigation.AppScreenCallbacks
import com.mlbb.plus.ui.navigation.AppSharedTransitionHost
import com.mlbb.plus.ui.navigation.AppShell
import com.mlbb.plus.ui.navigation.DetailRouteResolver
import com.mlbb.plus.ui.navigation.activeRoutes
import com.mlbb.plus.ui.navigation.hierarchyRoutes
import com.mlbb.plus.ui.navigation.isTopLevelDestination
import com.mlbb.plus.ui.navigation.owns
import com.mlbb.plus.ui.navigation.permitsProtectedContent
import com.mlbb.plus.ui.screens.AccessGate
import com.mlbb.plus.ui.theme.AppUiTheme
import com.mlbb.plus.ui.viewmodel.AppViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The app's composition root: theme, shell chrome, destination graph and the app-level effects.
 *
 * Split out of `MainActivity` so the Activity is only lifecycle and platform wiring (integrity
 * gate, repository load, overlay-service intent) and everything compositional lives here, where it
 * can be rendered by a Compose test rule without an Activity. State flows in from [viewModel] and
 * one immutable dataset view that the caller has already gated.
 *
 * Access (support/docs/temp/history.md#archive-private-dataset-contract §8): [access] is the single server-derived state.
 * The dataset reaches this function only through [snapshotGate], which returns an EMPTY snapshot
 * while locked, so a locked composition cannot render a hero, an item, a guide, a count or a
 * detail callback even if a screen forgot to check.
 *
 * The auth flow is closed (UX canvas ruling, 2026-12-15): only a state that permits protected
 * content composes [AppShell] and the destination graph at all. While locked the gate below is
 * the whole screen — no tabs, no rail, no snackbar host — and locking discards the navigation
 * back stack above Home, so re-approval lands on Home. [AppNavHost]'s per-destination refusal
 * remains underneath for any graph composed directly.
 */
/** A single idle value, so a caller that does not supply an account flow allocates nothing. */
private val IDLE_ACCOUNT: StateFlow<AccountUiState> = MutableStateFlow(AccountUiState.Idle)

@Composable
internal fun MLBBPlusApp(
    snapshotGate: GameDataSnapshotGate,
    viewModel: AppViewModel,
    accessFlow: StateFlow<DatasetAccessUiState>,
    onSignIn: (String, String, Boolean) -> Unit,
    onSignUp: (String, String, Boolean) -> Unit,
    onSignOut: () -> Unit,
    onRetryAccess: () -> Unit,
    onLaunchWidget: (String, String) -> Boolean,
    /**
     * "Continue with Google", with the form's "Remember me" answer. The platform (an Activity, not
     * this composition) obtains the token; this only carries the choice down to the gate.
     */
    onSignInWithGoogle: (Boolean) -> Unit = {},
    accountFlow: StateFlow<AccountUiState> = IDLE_ACCOUNT,
    accountActions: AccountActions = AccountActions()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Collected here rather than in the Activity so a lock recomposes exactly the surfaces that
    // depend on it, and so the function stays testable with a plain StateFlow.
    val access by accessFlow.collectAsStateWithLifecycle()
    val datasetUpdateState by DatasetUpdateRunner.state.collectAsStateWithLifecycle()
    // Recovery, confirmation and deletion. Collected here for the same reason as access: the gate
    // and the Settings account card are far apart in the tree, and one collected value keeps them
    // telling the same story.
    val account by accountFlow.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val overlayRunningMsg = stringResource(R.string.snackbar_overlay_running)
    val overlayPermissionMsg = stringResource(R.string.snackbar_permission_needed)
    val backgroundStartReturnedMsg = stringResource(R.string.snackbar_background_start_returned)

    var autoStartTriggeredThisSession by remember { mutableStateOf(false) }
    // "API source" links anywhere in the app land here. The tap navigates to Settings and bumps
    // this counter, which Settings answers by expanding Data status & troubleshooting and
    // scrolling to it; Settings then consumes it. A counter rather than a boolean so two taps in
    // a row are two arrivals, and so a recomposition cannot replay an arrival already answered.
    var openDataStatusRequest by remember { mutableStateOf(0) }

    val canShowDataset = access.permitsProtectedContent()
    // The gated view, read during composition rather than remembered.
    //
    // While locked this is EmptyGameDataSnapshot, which is also the value a never-loaded app
    // already handles, so the "loading" branch below still applies. It is deliberately *not*
    // memoised on `access`: MainActivity defers the load to the first approved emission, so the
    // frame that sees the approval is composed while the parse is still running. A snapshot
    // remembered against `access` captured that empty value and never looked again -- Home drew
    // its "no data" states with a full generation on disk. Both halves are observable (the gate's
    // lock and the repository's published snapshot), so a plain read follows them.
    val dataSnapshot = snapshotGate.snapshotForComposition()

    /** Starts the overlay for the current selection and reports the outcome as one snackbar. */
    fun launchOverlayForCurrentSelection() {
        val started = onLaunchWidget(uiState.selectedRole, uiState.selectedRoleType)
        if (started) {
            viewModel.refreshOverlayState(granted = true, running = true)
        }
        coroutineScope.launch {
            snackbarHostState.showSnackbar(
                if (started) overlayRunningMsg else overlayPermissionMsg
            )
        }
    }

    LaunchedEffect(Unit) {
        viewModel.loadPreferences(ctx)
        snapshotFlow { WidgetOverlayService.isRunning }
            .distinctUntilChanged()
            .collect { running ->
                viewModel.refreshOverlayState(
                    granted = Settings.canDrawOverlays(ctx),
                    running = running
                )
            }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshOverlayState(
                    granted = Settings.canDrawOverlays(ctx),
                    running = WidgetOverlayService.isRunning
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Integrity checks are cheap after the first run (the verdict is cached), but the
    // probes touch disk and the PackageManager, so they run once on IO after the first
    // frame instead of inside MainActivity.onCreate.
    LaunchedEffect(Unit) {
        viewModel.refreshIntegrity(ctx)
    }

    LaunchedEffect(
        uiState.autoStartLastRole,
        uiState.overlayGranted,
        uiState.overlayRunning,
        uiState.selectedRole,
        uiState.selectedRoleType,
        uiState.preferencesLoaded,
        canShowDataset
    ) {
        if (canShowDataset &&
            uiState.preferencesLoaded &&
            uiState.autoStartLastRole &&
            uiState.overlayGranted &&
            !uiState.overlayRunning &&
            !autoStartTriggeredThisSession
        ) {
            autoStartTriggeredThisSession = true
            val started = onLaunchWidget(uiState.selectedRole, uiState.selectedRoleType)
            if (started) {
                viewModel.refreshOverlayState(granted = true, running = true)
            }
        }
    }

    val navigator = remember(dataSnapshot.heroesById, dataSnapshot.itemsById, navController) {
        AppNavigator(
            navController = navController,
            detailRoutes = DetailRouteResolver(
                heroIds = dataSnapshot.heroesById.keys,
                itemIds = dataSnapshot.itemsById.keys
            )
        )
    }

    // Locking discards the back stack above Home (the closed gate's accepted cost): the graph
    // leaves the composition while locked, and without this reset a re-approval would reopen
    // whatever screen was open when the session went stale. Resetting as the lock lands keeps
    // the graph set on the controller, so the navigation is valid here.
    var wasUnlocked by remember { mutableStateOf(canShowDataset) }
    LaunchedEffect(canShowDataset) {
        if (!canShowDataset && wasUnlocked) {
            navigator.resetToHome()
        }
        wasUnlocked = canShowDataset
    }

    val callbacks = AppScreenCallbacks(
        onRoleChange = { role -> viewModel.selectRole(role, ctx) },
        onRoleTypeChange = { roleType -> viewModel.selectRoleType(roleType, ctx) },
        onLaunchWidget = {
            // Without the overlay permission there is nothing to launch: the guided setup
            // (Phase 3) walks the two Android permissions instead of the raw system intent
            // firing under a snackbar. With permission, the launch path is unchanged.
            if (!uiState.overlayGranted) navigator.openFloatingGuideSetup()
            else launchOverlayForCurrentSelection()
        },
        onBackgroundStartReturned = {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(backgroundStartReturnedMsg)
            }
        },
        onRunIntegrityChecks = { viewModel.refreshIntegrity(ctx, force = true) },
        onOpenDataStatus = {
            openDataStatusRequest += 1
            navigator.openDataStatus()
        },
        accountActions = accountActions,
        onRequestOverlayPermission = {
            ctx.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    "package:${ctx.packageName}".toUri()
                )
            )
        }
    )

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    // Two different questions: does the bottom bar show (this destination), and which tab stays
    // highlighted (this destination and its parents). See ui/navigation/AppNavigationState.kt.
    val destinationRoutes = currentDestination.activeRoutes()
    val tabRoutes = currentDestination.hierarchyRoutes()

    AppUiTheme {
        // Closed auth flow: the shell (tabs/rail) and the destination graph compose only while
        // the state permits protected content. While locked the gate is the whole screen, with
        // its safe-drawing insets standing in for the Scaffold padding the shell used to give it.
        if (!canShowDataset) {
            AccessGate(
                access = access,
                onSignIn = onSignIn,
                onSignUp = onSignUp,
                onSignOut = onSignOut,
                onRetryAccess = onRetryAccess,
                onSignInWithGoogle = onSignInWithGoogle,
                account = account,
                accountActions = accountActions,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            )
        } else {
            AppShell(
                isTopLevelDestination = isTopLevelDestination(destinationRoutes),
                selectedTab = { tab -> tab.owns(tabRoutes) },
                onTabSelected = { tab -> navigator.selectTab(tab) },
                snackbarHostState = snackbarHostState
            ) { padding ->
                // Only reachable while approved. The per-destination lock inside `AppNavHost`
                // stays as the layer underneath: a graph composed directly (preview, test, or a
                // future caller) still refuses protected destinations while locked.
                AppSharedTransitionHost {
                AppNavHost(
                    navController = navController,
                    navigator = navigator,
                    dataSnapshot = dataSnapshot,
                    uiState = uiState,
                    callbacks = callbacks,
                    access = access,
                    onSignIn = onSignIn,
                    onSignUp = onSignUp,
                    onSignOut = onSignOut,
                    onRetryAccess = onRetryAccess,
                    onSignInWithGoogle = onSignInWithGoogle,
                    openDataStatusRequest = openDataStatusRequest,
                    onOpenDataStatusConsumed = { openDataStatusRequest = 0 },
                    account = account,
                    isDataReady = uiState.isDataReady,
                    datasetUpdateState = datasetUpdateState,
                    onRetryDatasetSync = { DatasetUpdateRunner.start(ctx) },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding)
                )
                }
            }
        }
    }
}

package com.mlbb.plus.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.EmptyState
import com.mlbb.plus.ui.components.LoadingState
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.DatasetUpdateState
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.model.KnowledgeActionTarget
import com.mlbb.plus.ui.model.access.AccountActions
import com.mlbb.plus.ui.model.access.AccountUiState
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.screens.AccessGate
import com.mlbb.plus.ui.screens.LockedDestination
import com.mlbb.plus.ui.screens.HeroDetailScreen
import com.mlbb.plus.ui.screens.HeroesScreen
import com.mlbb.plus.ui.screens.HomeScreen
import com.mlbb.plus.ui.screens.ItemDetailScreen
import com.mlbb.plus.ui.screens.ItemsScreen
import com.mlbb.plus.ui.screens.KnowledgeBaseScreen
import com.mlbb.plus.ui.screens.PatchNotesScreen
import com.mlbb.plus.ui.screens.SettingsScreen
import com.mlbb.plus.ui.screens.AccountScreen
import com.mlbb.plus.ui.screens.DatasetsSettingsScreen
import com.mlbb.plus.ui.screens.FloatingGuideSettingsScreen
import com.mlbb.plus.ui.screens.FloatingGuideSetupScreen
import com.mlbb.plus.ui.screens.SecuritySettingsScreen
import com.mlbb.plus.ui.screens.SetupDiagnosticsScreen
import com.mlbb.plus.ui.viewmodel.AppUiState

/**
 * The app-level actions a destination needs, supplied by the composition root.
 *
 * Destinations get data in and actions out; they never reach for the ViewModel, the Context or the
 * NavController. Grouping the actions keeps [AppNavHost]'s signature to what a destination graph
 * actually depends on instead of one parameter per screen callback.
 */
internal class AppScreenCallbacks(
    val onRoleChange: (String) -> Unit,
    val onRoleTypeChange: (String) -> Unit,
    val onLaunchWidget: () -> Unit,
    val onBackgroundStartReturned: () -> Unit,
    val onRunIntegrityChecks: () -> Unit,
    val onRequestOverlayPermission: () -> Unit,
    val onOpenDataStatus: () -> Unit = {},
    /** Recovery, confirmation and deletion (P2.08). One implementation: the access runtime. */
    val accountActions: AccountActions = AccountActions()
)

/**
 * The destination graph, extracted from `MainActivity`.
 *
 * One immutable [GameDataSnapshot] feeds every destination, so a screen and the detail screen it
 * opens always describe the same generation. Navigation goes through [AppNavigator], which is the
 * only place that knows which hero/item ids the snapshot contains.
 *
 * Instant screen changes, no cross-fade: navigation here is a flat list -> detail structure, so a
 * fade communicates no hierarchy and only adds perceived latency on every screen change.
 */
@Composable
internal fun AppNavHost(
    navController: NavHostController,
    navigator: AppNavigator,
    dataSnapshot: GameDataSnapshot,
    uiState: AppUiState,
    callbacks: AppScreenCallbacks,
    access: DatasetAccessUiState,
    onSignIn: (String, String, Boolean) -> Unit,
    onSignUp: (String, String, Boolean) -> Unit,
    onSignOut: () -> Unit,
    onRetryAccess: () -> Unit,
    modifier: Modifier = Modifier,
    onSignInWithGoogle: (Boolean) -> Unit = {},
    openDataStatusRequest: Int = 0,
    onOpenDataStatusConsumed: () -> Unit = {},
    /** The account surface state; idle unless the user is resetting, confirming or deleting. */
    account: AccountUiState = AccountUiState.Idle,
    /** False until the repository has published its first snapshot; only Home shows it. */
    isDataReady: Boolean = true,
    datasetUpdateState: DatasetUpdateState = DatasetUpdateState(),
    onRetryDatasetSync: () -> Unit = {}
) {
    val liveHeroes = remember(dataSnapshot) { dataSnapshot.heroes.filter { it.isLive } }
    val activeItemCount = remember(dataSnapshot) { dataSnapshot.items.count { it.isActive } }
    // Destination-level enforcement (contract §8.3). Hiding a tab or a button is not the control:
    // a restored back stack, a deep link or a callback can still ask for a destination, so every
    // protected destination composes the lock screen instead unless the state is freshly approved.
    val canShowDataset = access.permitsProtectedContent
    val locked = LockedDestinationSlot(
        access = access,
        onSignIn = onSignIn,
        onSignUp = onSignUp,
        onSignOut = onSignOut,
        onRetryAccess = onRetryAccess,
        onSignInWithGoogle = onSignInWithGoogle,
        onBack = { navigator.back() },
        account = account,
        accountActions = callbacks.accountActions
    )

    NavHost(
        navController = navController,
        startDestination = AppRoute.HomeRoute,
        modifier = modifier,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None }
    ) {
        composable<AppRoute.HomeRoute> {
            // Production no longer reaches this branch while locked: `MLBBPlusApp` renders the
            // gate alone and does not compose this graph until the session is approved (closed
            // auth flow). The branch stays as the lock layer for a graph composed directly, in
            // which case Home carries the gate itself as it did under P2.02.
            when {
                !canShowDataset -> AccessGate(
                    access = access,
                    onSignIn = onSignIn,
                    onSignUp = onSignUp,
                    onSignOut = onSignOut,
                    onRetryAccess = onRetryAccess,
                    onSignInWithGoogle = onSignInWithGoogle,
                    account = account,
                    accountActions = callbacks.accountActions
                )

                !isDataReady -> DatasetSyncState(
                    updateState = datasetUpdateState,
                    onRetry = onRetryDatasetSync
                )

                else -> {
                    val selectedGuide = dataSnapshot.guides[uiState.selectedRole]
                    val selectedRoleTypeLabel = (selectedGuide?.type(uiState.selectedRoleType)
                        ?: selectedGuide?.types?.firstOrNull())?.shortLabel.orEmpty()
                    HomeScreen(
                        selectedRole = uiState.selectedRole,
                        selectedRoleTypeLabel = selectedRoleTypeLabel,
                        patchVersion = dataSnapshot.patchNotes.shortVersion,
                        overlayGranted = uiState.overlayGranted,
                        overlayRunning = uiState.overlayRunning,
                        onLaunchWidget = callbacks.onLaunchWidget,
                        onBackgroundStartReturned = callbacks.onBackgroundStartReturned,
                        onOpenGuideSettings = { navigator.openFloatingGuideSettings() },
                        liveHeroCount = liveHeroes.size,
                        itemCount = activeItemCount,
                        onOpenHeroes = { navigator.selectTab(AppTab.HEROES) },
                        onOpenItems = { navigator.selectTab(AppTab.ITEMS) },
                        onOpenPatchNotes = { navigator.selectTab(AppTab.PATCH) },
                        onOpenKnowledgeBase = { navigator.openKnowledgeBase() }
                    )
                }
            }
        }

        composable<AppRoute.HeroesRoute> {
            Protected(canShowDataset, locked) {
                if (!isDataReady) {
                    DatasetSyncState(updateState = datasetUpdateState, onRetry = onRetryDatasetSync)
                } else HeroesScreen(
                    heroes = liveHeroes,
                    patchVersion = dataSnapshot.patchNotes.shortVersion,
                    onHeroClick = { hero -> navigator.openHero(hero) },
                    onOpenDataStatus = callbacks.onOpenDataStatus
                )
            }
        }

        composable<AppRoute.HeroDetailRoute> { entry ->
          Protected(canShowDataset, locked) {
            val route = entry.toRoute<AppRoute.HeroDetailRoute>()
            val hero = dataSnapshot.heroesById[route.heroId]
            if (hero != null) {
                HeroDetailScreen(
                    hero = hero,
                    liveHeroes = liveHeroes,
                    academy = dataSnapshot.academy,
                    items = dataSnapshot.items,
                    itemsById = dataSnapshot.itemsById,
                    heroesById = dataSnapshot.heroesById,
                    onBack = { navigator.back() },
                    onHeroClick = { target -> navigator.openHero(target) },
                    onItemClick = { item -> navigator.openItem(item) },
                    onOpenDataStatus = callbacks.onOpenDataStatus
                )
            } else {
                // Reachable only through a restored back stack whose id the current snapshot no
                // longer carries: honest empty state plus a way out, never a blank screen.
                UnknownRecordState(icon = AppIcons.UserGroup, onBack = { navigator.back() })
            }
          }
        }

        composable<AppRoute.ItemsRoute> {
            Protected(canShowDataset, locked) {
                if (!isDataReady) {
                    DatasetSyncState(updateState = datasetUpdateState, onRetry = onRetryDatasetSync)
                } else ItemsScreen(
                    items = dataSnapshot.items,
                    academy = dataSnapshot.academy,
                    patchVersion = dataSnapshot.patchNotes.shortVersion,
                    onItemClick = { item -> navigator.openItem(item) }
                )
            }
        }

        composable<AppRoute.ItemDetailRoute> { entry ->
          Protected(canShowDataset, locked) {
            val route = entry.toRoute<AppRoute.ItemDetailRoute>()
            val item = dataSnapshot.itemsById[route.itemId]
            if (item != null) {
                ItemDetailScreen(
                    item = item,
                    items = dataSnapshot.items,
                    itemsById = dataSnapshot.itemsById,
                    heroesById = dataSnapshot.heroesById,
                    academy = dataSnapshot.academy,
                    onBack = { navigator.back() },
                    onItemClick = { target -> navigator.openItem(target) },
                    onHeroClick = { hero -> navigator.openHero(hero) },
                    onOpenDataStatus = callbacks.onOpenDataStatus
                )
            } else {
                UnknownRecordState(icon = AppIcons.LayerGroup, onBack = { navigator.back() })
            }
          }
        }

        composable<AppRoute.PatchRoute> {
            Protected(canShowDataset, locked) {
                if (!isDataReady) {
                    DatasetSyncState(updateState = datasetUpdateState, onRetry = onRetryDatasetSync)
                } else PatchNotesScreen(
                    notes = dataSnapshot.patchNotes,
                    heroesById = dataSnapshot.heroesById,
                    itemsById = dataSnapshot.itemsById,
                    liveHeroes = liveHeroes,
                    guides = dataSnapshot.guides,
                    onHeroClick = { heroId -> navigator.openHeroDetail(heroId) },
                    onItemClick = { itemId -> navigator.openItemDetail(itemId) }
                )
            }
        }

        composable<AppRoute.SettingsRoute> {
            SettingsScreen(
                overlayGranted = uiState.overlayGranted,
                integrityReport = uiState.integrityReport,
                access = access,
                onOpenFloatingGuide = { navigator.openFloatingGuideSettings() },
                onOpenDatasets = { navigator.openSettingsDatasets() },
                onOpenSecurity = { navigator.openSettingsSecurity() },
                onOpenSetup = { navigator.openSettingsSetup() },
                onOpenAccount = { navigator.openAccount() },
                onOpenKnowledgeBase = { navigator.openKnowledgeBase() }
            )
        }

        composable<AppRoute.SettingsFloatingGuideRoute> {
            FloatingGuideSettingsScreen(
                overlayGranted = uiState.overlayGranted,
                onOpenSystemSettings = callbacks.onRequestOverlayPermission,
                onOpenGuidedSetup = { navigator.openFloatingGuideSetup() },
                onBack = { navigator.back() },
                showGuideCard = canShowDataset,
                selectedRole = uiState.selectedRole,
                selectedRoleType = uiState.selectedRoleType,
                guide = if (canShowDataset) dataSnapshot.guides[uiState.selectedRole] else null,
                patchVersion = if (canShowDataset) dataSnapshot.patchNotes.shortVersion else "",
                heroesById = if (canShowDataset) dataSnapshot.heroesById else emptyMap(),
                onRoleChange = callbacks.onRoleChange,
                onRoleTypeChange = callbacks.onRoleTypeChange,
                onHeroClick = { heroId -> navigator.openHeroDetail(heroId) },
                onOpenDataStatus = callbacks.onOpenDataStatus
            )
        }

        composable<AppRoute.SettingsDatasetsRoute> {
          Protected(canShowDataset, locked) {
            DatasetsSettingsScreen(
                dataSnapshot = dataSnapshot,
                access = access,
                onSignOut = onSignOut,
                openDataStatusRequest = openDataStatusRequest,
                onOpenDataStatusConsumed = onOpenDataStatusConsumed,
                onBack = { navigator.back() }
            )
          }
        }

        composable<AppRoute.SettingsSecurityRoute> {
            SecuritySettingsScreen(
                report = uiState.integrityReport,
                running = uiState.integrityRunning,
                onRunAgain = callbacks.onRunIntegrityChecks,
                onBack = { navigator.back() }
            )
        }

        composable<AppRoute.SettingsSetupRoute> {
            SetupDiagnosticsScreen(
                overlayGranted = uiState.overlayGranted,
                integrityReport = uiState.integrityReport,
                accessLabelRes = access.labelRes,
                onOpenGuidedSetup = { navigator.openFloatingGuideSetup() },
                onBack = { navigator.back() }
            )
        }

        composable<AppRoute.FloatingGuideSetupRoute> {
            FloatingGuideSetupScreen(
                overlayGranted = uiState.overlayGranted,
                onOpenSystemSettings = callbacks.onRequestOverlayPermission,
                onBackgroundStartReturned = callbacks.onBackgroundStartReturned,
                onBack = { navigator.back() }
            )
        }

        composable<AppRoute.AccountRoute> {
            AccountScreen(
                access = access,
                account = account,
                accountActions = callbacks.accountActions,
                onSignOut = onSignOut,
                onBack = { navigator.back() }
            )
        }

        composable<AppRoute.KnowledgeBaseRoute> {
            Protected(canShowDataset, locked) {
                KnowledgeBaseScreen(
                    onBack = { navigator.back() },
                    onNavigate = { target ->
                        when (target) {
                            KnowledgeActionTarget.HEROES -> navigator.selectTab(AppTab.HEROES)
                            KnowledgeActionTarget.ITEMS -> navigator.selectTab(AppTab.ITEMS)
                            KnowledgeActionTarget.PATCH -> navigator.selectTab(AppTab.PATCH)
                        }
                    }
                )
            }
        }
    }
}

/** Both detail destinations share one empty state for an id this snapshot does not contain. */
@Composable
private fun UnknownRecordState(icon: ImageVector, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(
            icon = icon,
            titleRes = R.string.state_empty_title,
            messageRes = R.string.state_empty_message,
            actionLabelRes = R.string.action_back,
            onAction = onBack
        )
    }
}

/**
 * The locked content for one protected destination, resolved once per graph build.
 *
 * A local `@Composable` function cannot be declared inside [AppNavHost] (Kotlin has no local
 * annotated functions), and capturing the callbacks in a slot keeps every protected destination
 * reading the *same* lock screen instead of six copies that could drift apart.
 */
internal fun LockedDestinationSlot(
    access: DatasetAccessUiState,
    onSignIn: (String, String, Boolean) -> Unit,
    onSignUp: (String, String, Boolean) -> Unit,
    onSignOut: () -> Unit,
    onRetryAccess: () -> Unit,
    onBack: () -> Unit,
    onSignInWithGoogle: (Boolean) -> Unit = {},
    account: AccountUiState = AccountUiState.Idle,
    accountActions: AccountActions = AccountActions()
): @Composable () -> Unit = {
    LockedDestination(
        access = access,
        onSignIn = onSignIn,
        onSignUp = onSignUp,
        onSignOut = onSignOut,
        onRetryAccess = onRetryAccess,
        onBack = onBack,
        onSignInWithGoogle = onSignInWithGoogle,
        account = account,
        accountActions = accountActions
    )
}

/**
 * Composes [content] only while the session is freshly approved, and the lock screen otherwise.
 *
 * Every dataset-derived destination is wrapped in this, so the decision has exactly one
 * implementation: a restored back stack, a deep link or a stale callback all land on the lock
 * screen instead of rendering data the account may not see.
 */
@Composable
internal fun Protected(
    canShowDataset: Boolean,
    locked: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    if (canShowDataset) content() else locked()
}

@Composable
private fun DatasetSyncState(
    updateState: DatasetUpdateState,
    onRetry: () -> Unit
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            !updateState.running && !updateState.succeeded && updateState.message != null -> {
                EmptyState(
                    icon = AppIcons.Download,
                    titleRes = R.string.dataset_sync_failed_title,
                    messageRes = R.string.dataset_sync_failed_body,
                    actionLabelRes = R.string.dataset_sync_retry,
                    onAction = onRetry
                )
            }

            updateState.running -> {
                Column(
                    modifier = Modifier.padding(horizontal = AppDimens.Space24),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
                ) {
                    LoadingState()
                    Text(
                        text = stringResource(R.string.dataset_sync_downloading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            else -> LoadingState()
        }
    }
}

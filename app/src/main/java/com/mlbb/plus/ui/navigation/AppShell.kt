package com.mlbb.plus.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppTheme

/** Available width at which the five tabs move from a bottom bar to a navigation rail. */
internal val NavigationRailBreakpoint = 600.dp

/**
 * The app's chrome: navigation rail or bottom bar around one content slot, plus the snackbar host.
 *
 * Extracted from `MainActivity` so the shell owns window-inset and breakpoint decisions and the
 * destinations own nothing but their content. [selectedTab] is answered by
 * [AppTab.owns] over the current destination's hierarchy, and [isTopLevelDestination] decides
 * whether the bottom bar shows at all (a detail screen hides it; the rail stays).
 */
@Composable
internal fun AppShell(
    isTopLevelDestination: Boolean,
    selectedTab: (AppTab) -> Boolean,
    onTabSelected: (AppTab) -> Unit,
    snackbarHostState: SnackbarHostState,
    /** False while the session is locked: only Home and Settings are offered (AccessGate.kt). */
    canShowProtectedTabs: Boolean = true,
    content: @Composable (PaddingValues) -> Unit
) {
    val tabs = remember(canShowProtectedTabs) {
        if (canShowProtectedTabs) AppTab.entries else AppTab.entries.filter { tab -> tab.visibleWhileLocked() }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= NavigationRailBreakpoint
        Row(Modifier.fillMaxSize()) {
            if (useNavigationRail) {
                NavigationRail(
                    containerColor = AppTheme.colors.headerContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
                    ),
                    header = { Spacer(Modifier.height(AppDimens.Space12)) }
                ) {
                    tabs.forEach { tab ->
                        val selected = selectedTab(tab)
                        NavigationRailItem(
                            selected = selected,
                            onClick = { onTabSelected(tab) },
                            icon = { AppIcon(tab.icon, contentDescription = null) },
                            label = {
                                Text(
                                    text = stringResource(tab.labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            },
                            alwaysShowLabel = true,
                            modifier = Modifier.testTag(tab.testTag),
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = if (useNavigationRail) {
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
                } else {
                    WindowInsets.safeDrawing
                },
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavigationRail && isTopLevelDestination) {
                        NavigationBar(
                            containerColor = AppTheme.colors.headerContainer,
                            contentColor = MaterialTheme.colorScheme.primary,
                            tonalElevation = 3.dp
                        ) {
                            tabs.forEach { tab ->
                                val selected = selectedTab(tab)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { onTabSelected(tab) },
                                    icon = { AppIcon(tab.icon, contentDescription = null) },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    },
                                    alwaysShowLabel = true,
                                    modifier = Modifier.testTag(tab.testTag),
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        indicatorColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }
                    }
                }
            ) { padding ->
                content(padding)
            }
        }
    }
}

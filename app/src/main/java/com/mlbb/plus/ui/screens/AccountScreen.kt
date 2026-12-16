package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.model.access.AccountActions
import com.mlbb.plus.ui.model.access.AccountUiState
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.theme.AppDimens

/**
 * The Account destination (Phase 3): account management in its own screen, outside the
 * Settings preference list.
 *
 * The identity block answers "whose account is this, and may it use the datasets?" — the
 * access phase in one line — with sign-out directly under it, so signing out is never
 * buried behind a state the player is not in (the flat screen only showed sign-out inside
 * its locked card, which an approved account never saw). A signed-in account that is not
 * approved also gets the locked notice in the same card: the lock is part of its status,
 * not a separate screen.
 *
 * Deletion stays at the foot, in [DeleteAccountCard] as its own separated danger zone. It is
 * offered here, after a full sign-in — the shell (and so this destination) is only reachable
 * once the account is approved. An account that is not fully signed in yet never gets here:
 * the locked gate has no delete card, and its help dialog gives the owner's contact details
 * for a deletion request instead (owner decision). Signed out (or no access state at all)
 * fails closed to [LockedAccessCard].
 */
@Composable
internal fun AccountScreen(
    access: DatasetAccessUiState?,
    account: AccountUiState,
    accountActions: AccountActions = AccountActions(),
    onSignOut: () -> Unit = {},
    onBack: () -> Unit
) {
    val signedIn = access?.signedIn == true
    val datasetVisible = access?.permitsProtectedContent == true

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = stringResource(R.string.settings_account_title),
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(AppDimens.Space16),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = AppDimens.MaxContentWidth)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
            ) {
                if (!signedIn) {
                    LockedAccessCard(onSignOut = onSignOut)
                } else {
                    AppCard(modifier = Modifier.testTag("settings_account_identity")) {
                        Text(
                            text = stringResource(R.string.settings_account_signed_in),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(
                                access?.labelRes ?: R.string.access_state_signed_out
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!datasetVisible) {
                            Text(
                                text = stringResource(R.string.settings_locked_data_notice),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = AppDimens.Space8)
                            )
                        }
                        AppButton(
                            onClick = onSignOut,
                            modifier = Modifier
                                .padding(top = AppDimens.Space12)
                                .testTag("settings_sign_out_button")
                        ) {
                            Text(stringResource(R.string.access_sign_out))
                        }
                    }

                    // Deletion is for a fully signed-in (approved) account only — the same
                    // line the locked gate draws. A signed-in but not-yet-approved account
                    // that somehow lands here keeps identity and sign-out, but no delete
                    // card: its deletion route is the owner contact on the gate's help dialog.
                    if (datasetVisible) {
                        DeleteAccountCard(account = account, actions = accountActions)
                    }
                }
            }
        }
    }
}

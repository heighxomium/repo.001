package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.access.AccountActions
import com.mlbb.plus.ui.model.access.AccountNotice
import com.mlbb.plus.ui.model.access.AccountUiState
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.model.access.MIN_PASSWORD_LENGTH
import com.mlbb.plus.ui.model.access.reportedByRecovery
import com.mlbb.plus.ui.model.access.validCredentials
import com.mlbb.plus.ui.model.access.validEmail
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppTheme

/** Test tags the access tests (and a UI test) use to assert which state rendered. */
internal object AccessGateTags {
    const val ROOT = "access_gate"
    /** The sign-in card (form container), distinct from its submit button. */
    const val SIGN_IN = "access_sign_in"
    /** The status card's own tag, one per phase, so a test asserts exactly what it means. */
    const val STATUS = "access_status"
    const val CHECKING = "access_checking"
    const val DENIED = "access_denied"
    const val UNAVAILABLE = "access_unavailable"
    const val EMAIL = "access_email"
    const val PASSWORD = "access_password"
    const val SUBMIT = "access_submit"
    const val SIGN_OUT = "access_sign_out"
    const val RETRY = "access_retry"
    const val FORGOT = "access_forgot"
    const val RESEND_CONFIRMATION = "access_resend_confirmation"

    /** The password-reset request card and its own field and submit. */
    const val RECOVERY = "access_recovery"
    const val RECOVERY_EMAIL = "access_recovery_email"
    const val RECOVERY_SEND = "access_recovery_send"
    const val RECOVERY_BACK = "access_recovery_back"

    /** The card a device shows after a reset link opened it. */
    const val RESET = "access_reset"
    const val RESET_PASSWORD = "access_reset_password"
    const val RESET_SAVE = "access_reset_save"

    /** Non-blocking account notices: request accepted, password saved. */
    const val NOTICE = "access_account_notice"
}

/**
 * The locked application: everything the app can show without dataset content.
 *
 * Sign-in, sign-up, the access status, a retry action and sign-out. It never renders a hero, an
 * item, a guide, a count or a link into a protected destination, and it never claims an email is
 * verified: signup uses the temporary open policy (contract §9), which the copy says plainly.
 */
@Composable
internal fun AccessGate(
    access: DatasetAccessUiState,
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String) -> Unit,
    onSignOut: () -> Unit,
    onRetryAccess: () -> Unit,
    account: AccountUiState = AccountUiState.Idle,
    accountActions: AccountActions = AccountActions(),
    modifier: Modifier = Modifier
) {
    // Which half of the account surface is open. Reset replaces the sign-in form instead of
    // covering it, so only one email field is ever on screen and there is no ambiguity about
    // which request a typed address belongs to.
    var recoveryOpen by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .screenBackground()
            .testTag(AccessGateTags.ROOT)
    ) {
        AppTopBar(
            title = stringResource(R.string.access_title),
            subtitle = stringResource(R.string.access_subtitle),
            leadingIcon = AppIcons.ShieldHalved
        )
        Column(
            // weight(1f) bounds the scroll container to the space left under the top bar; without
            // it the column itself is scrollable but has no viewport, and content past the first
            // screen is never rendered (and never reachable by a test, or a user, without a scroll
            // gesture that has nowhere to go).
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppDimens.Space16, vertical = AppDimens.Space16),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space16),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(Modifier.widthIn(max = AppDimens.MaxContentWidth)) {
                StatusCard(access = access, onRetryAccess = onRetryAccess, onSignOut = onSignOut)
                when (account) {
                    // A device holding a reset link finishes the reset regardless of the access
                    // phase: it is the only screen that can make the account usable again.
                    AccountUiState.AwaitingNewPassword -> ResetPasswordCard(
                        actions = accountActions,
                        modifier = Modifier.padding(top = AppDimens.Space16)
                    )
                    AccountUiState.PasswordSaved -> {
                        NoticeCard(
                            title = null,
                            text = stringResource(R.string.access_reset_saved),
                            modifier = Modifier.padding(top = AppDimens.Space16)
                        )
                    }
                    else -> Unit
                }
                // The reset flow owns the account area while it runs: showing the sign-in form
                // beside it would put two password fields on one screen and invite the user to
                // sign in with the password they are in the middle of replacing.
                val accountTakesOver = account is AccountUiState.AwaitingNewPassword ||
                    account is AccountUiState.PasswordSaved
                if (access.requiresSignIn && !accountTakesOver) {
                    when {
                        // The request was accepted: show that, and only that, so the form cannot be
                        // submitted again by reflex into a rate limit.
                        account is AccountUiState.Sent && account.notice == AccountNotice.RECOVERY -> {
                            NoticeCard(
                                title = stringResource(R.string.access_recovery_sent_title),
                                text = stringResource(R.string.access_recovery_sent, account.email),
                                actionLabel = stringResource(R.string.access_recovery_back),
                                onAction = {
                                    recoveryOpen = false
                                    accountActions.cancelRecovery()
                                },
                                modifier = Modifier.padding(top = AppDimens.Space16)
                            )
                        }
                        recoveryOpen -> RecoveryCard(
                            working = account is AccountUiState.Working,
                            actions = accountActions,
                            onBack = {
                                recoveryOpen = false
                                accountActions.cancelRecovery()
                            },
                            modifier = Modifier.padding(top = AppDimens.Space16)
                        )
                        else -> SignInCard(
                            onSignIn = onSignIn,
                            onSignUp = onSignUp,
                            working = access.authWorking,
                            unconfirmed = access.authMessageRes == R.string.auth_error_email_not_confirmed,
                            onForgotPassword = { recoveryOpen = true },
                            onResendConfirmation = { email -> accountActions.resendConfirmation(email) }
                        )
                    }
                }
                if (access.authWorking) {
                    AppCard {
                        androidx.compose.foundation.layout.Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.padding(4.dp))
                            Text(stringResource(R.string.access_working), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                // A new confirmation email was requested from the unconfirmed-address state.
                if (account is AccountUiState.Sent && account.notice == AccountNotice.CONFIRMATION) {
                    NoticeCard(
                        title = null,
                        text = stringResource(R.string.access_confirmation_sent, account.email)
                    )
                }
                // Recovery failures are reported here; deletion failures belong to Settings, where
                // the action was taken, so one surface never explains the other one's error.
                if (account is AccountUiState.Failed && account.failure.reportedByRecovery) {
                    AppCard {
                        Text(
                            stringResource(account.failure.messageRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                access.authMessageRes?.let { message ->
                    AppCard {
                        Text(
                            stringResource(message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

/**
 * A short, non-blocking account message: a request the server accepted, or a password that was
 * saved. It never claims an email arrived, because the app cannot see the mail server.
 */
@Composable
private fun NoticeCard(
    title: String?,
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    AppCard(modifier = modifier.testTag(AccessGateTags.NOTICE)) {
        title?.let { SectionHeader(title = it) }
        Text(text = text, style = MaterialTheme.typography.bodyMedium)
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                modifier = Modifier.padding(top = AppDimens.Space4).testTag(AccessGateTags.RECOVERY_BACK)
            ) { Text(actionLabel) }
        }
    }
}

/**
 * Asking for a reset link. The copy states the limit plainly: the answer is the same whether or
 * not the address has an account (the server decides that), and no screen here confirms delivery.
 */
@Composable
private fun RecoveryCard(
    working: Boolean,
    actions: AccountActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var email by rememberSaveable { mutableStateOf("") }
    val canSend = validEmail(email) && !working
    AppCard(modifier = modifier.testTag(AccessGateTags.RECOVERY)) {
        SectionHeader(title = stringResource(R.string.access_recovery_title))
        Text(
            text = stringResource(R.string.access_recovery_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = AppDimens.Space8)
        )
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            enabled = !working,
            label = { Text(stringResource(R.string.access_email)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth().testTag(AccessGateTags.RECOVERY_EMAIL)
        )
        AppButton(
            onClick = { actions.requestRecovery(email) },
            enabled = canSend,
            modifier = Modifier.padding(top = AppDimens.Space12).testTag(AccessGateTags.RECOVERY_SEND)
        ) { Text(stringResource(R.string.access_recovery_send)) }
        TextButton(
            onClick = onBack,
            modifier = Modifier.padding(top = AppDimens.Space4).testTag(AccessGateTags.RECOVERY_BACK)
        ) { Text(stringResource(R.string.access_recovery_back)) }
    }
}

/**
 * The last step of a reset: a new password, submitted with the session the link handed back. The
 * field is not saved across a process death -- it is a password, and the same rule as sign-in
 * applies.
 */
@Composable
private fun ResetPasswordCard(actions: AccountActions, modifier: Modifier = Modifier) {
    var password by remember { mutableStateOf("") }
    AppCard(modifier = modifier.testTag(AccessGateTags.RESET)) {
        SectionHeader(title = stringResource(R.string.access_reset_title))
        Text(
            text = stringResource(R.string.access_reset_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = AppDimens.Space8)
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.access_reset_password)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth().testTag(AccessGateTags.RESET_PASSWORD)
        )
        AppButton(
            onClick = { actions.setNewPassword(password) },
            enabled = password.length >= MIN_PASSWORD_LENGTH,
            modifier = Modifier.padding(top = AppDimens.Space12).testTag(AccessGateTags.RESET_SAVE)
        ) { Text(stringResource(R.string.access_reset_save)) }
    }
}

@Composable
private fun StatusCard(access: DatasetAccessUiState, onRetryAccess: () -> Unit, onSignOut: () -> Unit) {
    val detail = when (access.phase) {
        DatasetAccessUiState.Phase.SIGNED_OUT -> R.string.access_state_signed_out_detail
        DatasetAccessUiState.Phase.CHECKING -> R.string.access_state_checking_detail
        DatasetAccessUiState.Phase.APPROVED -> R.string.access_state_approved_detail
        DatasetAccessUiState.Phase.DENIED -> R.string.access_state_denied_detail
        DatasetAccessUiState.Phase.UNAVAILABLE -> R.string.access_state_unavailable_detail
    }
    val tag = when (access.phase) {
        DatasetAccessUiState.Phase.CHECKING -> AccessGateTags.CHECKING
        DatasetAccessUiState.Phase.DENIED -> AccessGateTags.DENIED
        DatasetAccessUiState.Phase.UNAVAILABLE -> AccessGateTags.UNAVAILABLE
        else -> AccessGateTags.STATUS
    }
    AppCard(modifier = Modifier.testTag(tag)) {
        SectionHeader(title = stringResource(R.string.access_status_title))
        AppStatusBadge(
            text = stringResource(access.labelRes),
            color = when (access.phase) {
                DatasetAccessUiState.Phase.APPROVED -> AppTheme.colors.success
                DatasetAccessUiState.Phase.DENIED -> MaterialTheme.colorScheme.error
                else -> AppTheme.colors.warning
            }
        )
        Text(
            text = stringResource(detail),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = AppDimens.Space8)
        )
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(top = AppDimens.Space8),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            if (access.signedIn && access.phase != DatasetAccessUiState.Phase.APPROVED) {
                AppButton(onClick = onRetryAccess, modifier = Modifier.testTag(AccessGateTags.RETRY)) {
                    Text(stringResource(R.string.access_retry))
                }
            }
            if (access.signedIn) {
                TextButton(onClick = onSignOut, modifier = Modifier.testTag(AccessGateTags.SIGN_OUT)) {
                    Text(stringResource(R.string.access_sign_out))
                }
            }
        }
    }
}

@Composable
private fun SignInCard(
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String) -> Unit,
    working: Boolean = false,
    unconfirmed: Boolean = false,
    onForgotPassword: () -> Unit = {},
    onResendConfirmation: (String) -> Unit = {}
) {
    // The address is saved across configuration changes because it is not a secret and retyping it
    // is the annoying half. The password deliberately is not (P2.05): `rememberSaveable` writes to
    // Android's saved instance state, which outlives a rotation and a process restore, and the
    // encrypted session store promises a password is never persisted. What the user typed stays in
    // memory while the card is mounted, which is why the card is now kept mounted while a request
    // runs instead of being unmounted on the first emission of `authWorking`.
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    // The same predicate the manager pre-checks with (validCredentials): an empty or malformed
    // pair cannot be submitted, so the failure is refused before it costs a round trip instead of
    // arriving back as an error card.
    val canSubmit = validCredentials(email, password) && !working
    AppCard(modifier = Modifier.testTag(AccessGateTags.SIGN_IN).padding(top = AppDimens.Space16)) {
        SectionHeader(title = stringResource(R.string.access_sign_in_title))
        // Test-phase policy, stated plainly: signup does not confirm the address and new accounts
        // are approved automatically, so an account is not proof of who someone is.
        Text(
            text = stringResource(R.string.access_test_phase_notice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = AppDimens.Space8)
        )
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            enabled = !working,
            label = { Text(stringResource(R.string.access_email)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth().testTag(AccessGateTags.EMAIL)
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            enabled = !working,
            label = { Text(stringResource(R.string.access_password)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth().padding(top = AppDimens.Space8).testTag(AccessGateTags.PASSWORD)
        )
        AppButton(
            onClick = { onSignIn(email, password) },
            enabled = canSubmit,
            modifier = Modifier.padding(top = AppDimens.Space12).testTag(AccessGateTags.SUBMIT)
        ) {
            Text(stringResource(R.string.access_sign_in))
        }
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(top = AppDimens.Space4),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            // Same predicate: creating the account with a pair sign-in would refuse only moves
            // the identical rejection one round trip later.
            TextButton(onClick = { onSignUp(email, password) }, enabled = canSubmit) {
                Text(stringResource(R.string.access_sign_up))
            }
            // Recovery needs nothing typed here beyond the address, so it is offered without
            // waiting for a valid password: someone who forgot theirs cannot produce one.
            TextButton(
                onClick = onForgotPassword,
                enabled = !working,
                modifier = Modifier.testTag(AccessGateTags.FORGOT)
            ) {
                Text(stringResource(R.string.access_forgot_password))
            }
        }
        // Offered only when the server said the address itself is unconfirmed: the account exists,
        // so the useful action is another email, not a different password.
        if (unconfirmed) {
            TextButton(
                onClick = { onResendConfirmation(email) },
                enabled = validEmail(email) && !working,
                modifier = Modifier.testTag(AccessGateTags.RESEND_CONFIRMATION)
            ) {
                Text(stringResource(R.string.access_resend_confirmation))
            }
        }
    }
}

/**
 * The body of a protected destination reached while locked: a back action and the sign-in form,
 * never the destination's content. Restored back stacks and deep links land here too.
 */
@Composable
internal fun LockedDestination(
    access: DatasetAccessUiState,
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String) -> Unit,
    onSignOut: () -> Unit,
    onRetryAccess: () -> Unit,
    onBack: () -> Unit,
    account: AccountUiState = AccountUiState.Idle,
    accountActions: AccountActions = AccountActions(),
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        AppTopBar(
            title = stringResource(R.string.access_locked_title),
            subtitle = stringResource(R.string.access_locked_subtitle),
            onBack = onBack,
            leadingIcon = AppIcons.Lock
        )
        AccessGate(
            access = access,
            onSignIn = onSignIn,
            onSignUp = onSignUp,
            onSignOut = onSignOut,
            onRetryAccess = onRetryAccess,
            account = account,
            accountActions = accountActions,
            modifier = Modifier.padding(0.dp)
        )
    }
}

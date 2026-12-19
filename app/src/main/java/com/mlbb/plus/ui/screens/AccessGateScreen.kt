package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.state.AccountActions
import com.mlbb.plus.ui.state.AccountNotice
import com.mlbb.plus.ui.state.AccountUiState
import com.mlbb.plus.ui.state.DatasetAccessUiState
import com.mlbb.plus.ui.state.reportedByRecovery
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes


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
    const val CONTINUE = "access_continue"
    const val BACK_TO_EMAIL = "access_back_to_email"
    const val ENTERED_EMAIL = "access_entered_email"
    const val PASSWORD = "access_password"
    const val SUBMIT = "access_submit"
    const val SIGN_OUT = "access_sign_out"
    /** The one-line support entry for a locked device, which has no Settings tab to ask from. */
    const val HELP = "access_help"
    /** The contact dialog the help line opens, the owner's address in it, and its actions. */
    const val HELP_DIALOG = "access_help_dialog"
    const val HELP_CONTACT_EMAIL = "access_help_contact_email"
    const val HELP_EMAIL = "access_help_email"
    const val HELP_DIAGNOSTICS = "access_help_diagnostics"
    const val HELP_CLOSE = "access_help_close"
    const val RETRY = "access_retry"
    const val FORGOT = "access_forgot"

    /** The "Remember me" checkbox: whether the session survives a restart. */
    const val REMEMBER = "access_remember"

    /** The password field's eye: reveals what was typed, without leaving the field. */
    const val REVEAL = "access_reveal"
    const val RESEND_CONFIRMATION = "access_resend_confirmation"

    /** The outlined "Create account" action, the secondary action of the same form. */
    const val SIGN_UP = "access_sign_up"

    /** The "Continue with Google" button: the second sign-in path, beside the password form. */
    const val GOOGLE_SIGN_IN = "access_google_sign_in"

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

/** The gold ring the brand mark sits in, and the mark inside it. */
internal val BrandBadgeSize = 116.dp
internal val BrandMarkSize = 84.dp

/** Credential fields: matches the shared input radius from AppShapes. */
internal val AuthFieldShape = AppShapes.Input

/**
 * Supabase's own green, used only on the bolt in the footer.
 *
 * It is deliberately not a theme token: the app has no green of its own in the brand ramp, and
 * borrowing one of the semantic colours (success) for a third party's mark would make a semantic
 * colour mean two things. This is a brand colour, so it is written down as one.
 */
internal val SupabaseGreen = Color(0xFF3ECF8E)

/**
 * The locked application: everything the app can show without dataset content.
 *
 * Sign-in (by password or by Google), sign-up, the access status, a retry action and sign-out. It
 * never renders a hero, an item, a guide, a count or a link into a protected destination, and it
 * never claims an email is confirmed: signup uses the temporary open policy (contract §9), which
 * the copy says plainly.
 *
 * While locked this screen is the whole app (no shell, no Settings tab), so it also carries the
 * one Settings surface a locked-out user still needs: a "Need help?" line opening a dialog with
 * the app owner's contact details (and the same diagnostics report Settings offers).
 *
 * There is deliberately **no delete-account card here** (owner decision): deletion lives only on
 * the Account destination, reached after a full sign-in. Someone not fully signed in yet —
 * still being checked, denied, or offline — asks the owner to delete the account by contacting
 * them through that dialog instead.
 */
@Composable
internal fun AccessGate(
    access: DatasetAccessUiState,
    onSignIn: (String, String, Boolean) -> Unit,
    onSignUp: (String, String, Boolean) -> Unit,
    onSignOut: () -> Unit,
    onRetryAccess: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * "Continue with Google", with the form's own "Remember me" answer. The platform has already
     * obtained the token by the time this fires; this screen only reports the choice.
     */
    onSignInWithGoogle: (Boolean) -> Unit = {},
    account: AccountUiState = AccountUiState.Idle,
    accountActions: AccountActions = AccountActions()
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
        Column(
            // weight(1f) bounds the scroll container to the space the window gives it; without it
            // the column itself is scrollable but has no viewport, and content past the first
            // screen is never rendered (and never reachable by a test, or a user, without a scroll
            // gesture that has nowhere to go).
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = AppDimens.Space20, vertical = AppDimens.Space24),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = AppDimens.MaxContentWidth).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BrandBadge()
                // The status card belongs to a *signed-in* device: it answers "what did the server
                // say about this account". A signed-out device does not need it -- the sign-in card
                // says the same thing in its own subtitle, and two paragraphs about access on one
                // screen is how a lock screen starts to read like a warning.
                if (access.signedIn) {
                    StatusCard(
                        access = access,
                        onRetryAccess = onRetryAccess,
                        onSignOut = onSignOut,
                        modifier = Modifier.padding(top = AppDimens.Space24)
                    )
                }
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
                    AccountUiState.Confirmed -> {
                        NoticeCard(
                            title = null,
                            text = stringResource(R.string.access_confirmed),
                            modifier = Modifier.padding(top = AppDimens.Space16)
                        )
                    }
                    else -> Unit
                }
                // The reset flow owns the account area while it runs: showing the sign-in form
                // beside it would put two password fields on one screen and invite the user to
                // sign in with the password they are in the middle of replacing.
                val accountTakesOver = account is AccountUiState.AwaitingNewPassword ||
                    account is AccountUiState.PasswordSaved ||
                    account is AccountUiState.Confirmed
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
                            onSignInWithGoogle = onSignInWithGoogle,
                            working = access.authWorking,
                            unconfirmed = access.authMessageRes == R.string.auth_error_email_not_confirmed,
                            onForgotPassword = { recoveryOpen = true },
                            onResendConfirmation = { email -> accountActions.resendConfirmation(email) }
                        )
                    }
                }
                // A new confirmation email was requested from the unconfirmed-address state.
                if (account is AccountUiState.Sent && account.notice == AccountNotice.CONFIRMATION) {
                    NoticeCard(
                        title = null,
                        text = stringResource(R.string.access_confirmation_sent, account.email),
                        modifier = Modifier.padding(top = AppDimens.Space16)
                    )
                }
                // Recovery failures are reported here. Deletion failures are not: there is no
                // delete card on this gate (see the screen KDoc), so a deletion failure belongs
                // to the Account destination's card, the only surface that offers deletion.
                if (account is AccountUiState.Failed && account.failure.reportedByRecovery) {
                    AppCard(modifier = Modifier.padding(top = AppDimens.Space16)) {
                        Text(
                            stringResource(account.failure.messageRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                access.authMessageRes?.let { message ->
                    AppCard(modifier = Modifier.padding(top = AppDimens.Space16)) {
                        Text(
                            stringResource(message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                // Closed-gate relocation: with no shell there is no Settings tab while locked, so
                // the one surface only reachable there moves here — the help line, whose dialog
                // gives the owner's contact details. Deletion deliberately does not move here:
                // it lives on the Account destination after a full sign-in, and a not-yet-fully
                // signed-in account asks the owner to delete it via this line instead.
                NeedHelpLine(
                    accessLabel = stringResource(access.labelRes),
                    modifier = Modifier.padding(top = AppDimens.Space8)
                )
                PoweredByFooter(modifier = Modifier.padding(top = AppDimens.Space24))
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
    onSignIn: (String, String, Boolean) -> Unit,
    onSignUp: (String, String, Boolean) -> Unit,
    onSignOut: () -> Unit,
    onRetryAccess: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSignInWithGoogle: (Boolean) -> Unit = {},
    account: AccountUiState = AccountUiState.Idle,
    accountActions: AccountActions = AccountActions()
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
            onSignInWithGoogle = onSignInWithGoogle,
            account = account,
            accountActions = accountActions,
            modifier = Modifier.padding(0.dp)
        )
    }
}

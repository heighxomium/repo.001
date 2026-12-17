package com.mlbb.plus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppOutlinedButton
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.appAmbientWash
import com.mlbb.plus.ui.components.appHairlineColor
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcon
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
private val AuthFieldShape = AppShapes.Input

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
 * The sign-in form, laid out like a lock screen rather than a settings page: the brand mark above,
 * one bordered card, two fields that say what they want, the two decisions ("remember me", "forgot
 * password") on one line, and then the two actions with the primary one unmistakably first.
 *
 * The password form is not the only way in: the Google button above the fields starts the
 * platform's account chooser, and the rule under it marks the two paths as alternatives rather
 * than one as a fallback for the other. Everything about the *password* rules is unchanged — the
 * submit predicate, the saved email and the unsaved password are the same as before. The eye is
 * the one addition that needed care: it swaps the visual transformation only, so what is typed is
 * never copied anywhere.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SignInCard(
    onSignIn: (String, String, Boolean) -> Unit,
    onSignUp: (String, String, Boolean) -> Unit,
    onSignInWithGoogle: (Boolean) -> Unit = {},
    working: Boolean = false,
    unconfirmed: Boolean = false,
    onForgotPassword: () -> Unit = {},
    onResendConfirmation: (String) -> Unit = {}
) {
    // The address is saved across configuration changes because it is not a secret and retyping it
    // is the annoying half. The password deliberately is not (P2.05): `rememberSaveable` writes to
    // Android's saved instance state, which outlives a rotation and a process restore, and the
    // encrypted session store promises a password is never persisted. What the user typed stays in
    // memory while the card is mounted, which is why the card is kept mounted while a request runs
    // instead of being unmounted on the first emission of `authWorking`.
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    // Ticked by default: an unticked box would sign most people out at the next launch, and the
    // data they came for only loads with a session. Unticking it is a choice, not the baseline.
    var rememberMe by rememberSaveable { mutableStateOf(true) }
    var revealed by rememberSaveable { mutableStateOf(false) }
    // The same predicate the manager pre-checks with (validCredentials): an empty or malformed
    // pair cannot be submitted, so the failure is refused before it costs a round trip instead of
    // arriving back as an error card.
    val canSubmit = validCredentials(email, password) && !working
    // With edge-to-edge the keyboard shrinks the window but nothing scrolls the focused field
    // into view by itself, so focusing a field asks the scroll container to bring it on screen.
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    AppCard(
        modifier = Modifier.padding(top = AppDimens.Space24).testTag(AccessGateTags.SIGN_IN),
        shape = AppShapes.Spotlight,
        contentPadding = PaddingValues(0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(appAmbientWash())
                .padding(horizontal = AppDimens.Space20, vertical = AppDimens.Space24)
        ) {
            Text(
                text = stringResource(R.string.access_welcome_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = stringResource(R.string.access_welcome_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = AppDimens.Space6)
            )
            // The second way in, offered before the fields it is an alternative to. It does not
            // depend on what is typed: the credential comes from the device's Google account, so an
            // empty form is not a reason to disable it -- only a request already running is.
            AppOutlinedButton(
                onClick = { onSignInWithGoogle(rememberMe) },
                enabled = !working,
                leadingIcon = AppIcons.BrandGoogle,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppDimens.Space20)
                    .testTag(AccessGateTags.GOOGLE_SIGN_IN)
            ) {
                Text(stringResource(R.string.access_continue_with_google))
            }
            // Both paths end in the same account system, so the rule between them says the form below
            // is an alternative, not a fallback for the one that failed.
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = AppDimens.Space16),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Hairline(Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.access_or_divider),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = AppDimens.Space12)
                )
                Hairline(Modifier.weight(1f))
            }
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                enabled = !working,
                label = { Text(stringResource(R.string.access_email)) },
                placeholder = {
                    Text(
                        text = stringResource(R.string.access_email_placeholder),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                },
                leadingIcon = { AppIcon(AppIcons.Mail, contentDescription = null) },
                singleLine = true,
                shape = AuthFieldShape,
                colors = authFieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppDimens.Space20)
                    .bringIntoViewRequester(bringIntoViewRequester)
                    .onFocusEvent { focus ->
                        if (focus.isFocused) scope.launch { bringIntoViewRequester.bringIntoView() }
                    }
                    .testTag(AccessGateTags.EMAIL)
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                enabled = !working,
                label = { Text(stringResource(R.string.access_password)) },
                placeholder = {
                    Text(
                        text = pluralStringResource(
                            R.plurals.access_password_hint,
                            MIN_PASSWORD_LENGTH,
                            MIN_PASSWORD_LENGTH
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                },
                leadingIcon = { AppIcon(AppIcons.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(
                        onClick = { revealed = !revealed },
                        modifier = Modifier.testTag(AccessGateTags.REVEAL)
                    ) {
                        AppIcon(
                            icon = if (revealed) AppIcons.EyeOff else AppIcons.Eye,
                            contentDescription = stringResource(
                                if (revealed) R.string.access_password_hide else R.string.access_password_show
                            ),
                            size = AppDimens.IconSizeSmall
                        )
                    }
                },
                singleLine = true,
                shape = AuthFieldShape,
                colors = authFieldColors(),
                visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppDimens.Space12)
                    .bringIntoViewRequester(bringIntoViewRequester)
                    .onFocusEvent { focus ->
                        if (focus.isFocused) scope.launch { bringIntoViewRequester.bringIntoView() }
                    }
                    .testTag(AccessGateTags.PASSWORD)
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = AppDimens.Space12),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = AppDimens.TouchTargetMin)
                        .clip(AppShapes.Card)
                        .toggleable(
                            value = rememberMe,
                            enabled = !working,
                            role = Role.Checkbox,
                            onValueChange = { rememberMe = it }
                        )
                        .padding(end = AppDimens.Space8)
                        .testTag(AccessGateTags.REMEMBER),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                ) {
                    Checkbox(
                        checked = rememberMe,
                        onCheckedChange = null,
                        enabled = !working,
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary,
                            uncheckedColor = MaterialTheme.colorScheme.outline
                        )
                    )
                    Text(
                        text = stringResource(R.string.access_remember_me),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.weight(1f))
                // Recovery needs nothing typed here beyond the address, so it is offered without
                // waiting for a valid password: someone who forgot theirs cannot produce one.
                TextButton(
                    onClick = onForgotPassword,
                    enabled = !working,
                    modifier = Modifier.testTag(AccessGateTags.FORGOT)
                ) {
                    Text(
                        text = stringResource(R.string.access_forgot_password),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            AppButton(
                onClick = { onSignIn(email, password, rememberMe) },
                enabled = canSubmit,
                loading = working,
                modifier = Modifier.padding(top = AppDimens.Space8).testTag(AccessGateTags.SUBMIT)
            ) {
                Text(stringResource(R.string.access_sign_in))
            }
            // Same predicate: creating the account with a pair sign-in would refuse only moves the
            // identical rejection one round trip later.
            AppOutlinedButton(
                onClick = { onSignUp(email, password, rememberMe) },
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppDimens.Space10)
                    .testTag(AccessGateTags.SIGN_UP)
            ) {
                Text(stringResource(R.string.access_sign_up))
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
}

/**
 * One look for both credential fields: the card's corner radius is too big for a 48dp field, so
 * they get their own, and the gold only appears on the border of the field that has focus.
 */
@Composable
private fun authFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
    unfocusedBorderColor = appHairlineColor(),
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.35f),
    cursorColor = MaterialTheme.colorScheme.primary
)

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

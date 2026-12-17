package com.mlbb.plus.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.mlbb.plus.BuildConfig
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppOutlinedButton
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.SectionHeader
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
private val BrandBadgeSize = 116.dp
private val BrandMarkSize = 84.dp

/** Credential fields: matches the shared input radius from AppShapes. */
private val AuthFieldShape = AppShapes.Input

/**
 * Supabase's own green, used only on the bolt in the footer.
 *
 * It is deliberately not a theme token: the app has no green of its own in the brand ramp, and
 * borrowing one of the semantic colours (success) for a third party's mark would make a semantic
 * colour mean two things. This is a brand colour, so it is written down as one.
 */
private val SupabaseGreen = Color(0xFF3ECF8E)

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
 * The brand mark, in the gold ring a player sees before anything else: the app's own launcher
 * foreground (the HUD hexagon) inside a circle, with a soft gold halo behind it.
 *
 * It replaces the top bar on this screen. A locked app that greets you with "Access / Sign in to
 * load the game datasets" reads like an error page; the mark reads like the app, waiting.
 */
@Composable
private fun BrandBadge(modifier: Modifier = Modifier) {
    val gold = AppTheme.colors.gold
    Box(
        modifier = modifier
            .size(BrandBadgeSize)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(gold.copy(alpha = 0.20f), gold.copy(alpha = 0.02f))
                )
            )
            .border(width = 1.5.dp, color = gold.copy(alpha = 0.85f), shape = CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Image(
            // The adaptive icon's foreground layer, not the composed icon: the composed one carries
            // the launcher background, which would paint a square inside this circle.
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(BrandMarkSize)
        )
    }
}

/**
 * "powered by Supabase", as the sign-in mock has it: hairline, glyph, wordmark.
 *
 * The name is here on purpose and it is one string resource ([R.string.access_powered_by]): the
 * backend is a Supabase project, saying so costs nothing a reader cannot see in the network tab,
 * and swapping the wording (or dropping the line) is a one-line change if that ever stops being
 * true. The glyph keeps Supabase's green; the text stays in the app's own muted tone.
 */
@Composable
private fun PoweredByFooter(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
    ) {
        Hairline(Modifier.weight(1f))
        AppIcon(
            icon = AppIcons.Bolt,
            contentDescription = null,
            tint = SupabaseGreen,
            size = AppDimens.IconSizeSmall
        )
        Text(
            text = stringResource(R.string.access_powered_by),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Hairline(Modifier.weight(1f))
    }
}

/**
 * The locked device's one-line route to help: a "Need help?" line that opens a contact dialog,
 * because the gate is a lock screen, not a settings page. The dialog shows the app owner's
 * contact address (`access_help_contact_email`) — the route for someone who wants their account
 * deleted before they are fully signed in, since this gate deliberately offers no delete card —
 * and still offers the same diagnostics report Settings offers (`settings_support_*` strings,
 * [supportChooserIntent]) for a problem report. Someone who cannot sign in at all has no other
 * surface to ask from while the shell is withheld.
 */
@Composable
private fun NeedHelpLine(accessLabel: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var showContact by rememberSaveable { mutableStateOf(false) }
    val subject = stringResource(R.string.settings_support_subject, BuildConfig.VERSION_NAME)
    val report = stringResource(
        R.string.settings_support_template,
        BuildConfig.VERSION_NAME,
        accessLabel
    )
    val chooser = stringResource(R.string.settings_support_chooser)
    val contactEmail = stringResource(R.string.access_help_contact_email)
    TextButton(
        onClick = { showContact = true },
        modifier = modifier.testTag(AccessGateTags.HELP)
    ) {
        Text(stringResource(R.string.access_need_help))
    }
    if (showContact) {
        AlertDialog(
            onDismissRequest = { showContact = false },
            modifier = Modifier.testTag(AccessGateTags.HELP_DIALOG),
            title = { Text(stringResource(R.string.access_help_contact_title)) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.access_help_contact_body),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    // Selectable, so the address can be copied into any mail app even where no
                    // handler answers the Email action below.
                    SelectionContainer {
                        Text(
                            text = contactEmail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(top = AppDimens.Space8)
                                .testTag(AccessGateTags.HELP_CONTACT_EMAIL)
                        )
                    }
                    TextButton(
                        onClick = {
                            context.startActivity(supportChooserIntent(subject, report, chooser))
                            showContact = false
                        },
                        modifier = Modifier
                            .padding(top = AppDimens.Space8)
                            .testTag(AccessGateTags.HELP_DIAGNOSTICS)
                    ) {
                        Text(stringResource(R.string.settings_support_action))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$contactEmail")).apply {
                            putExtra(Intent.EXTRA_SUBJECT, subject)
                        }
                        // No mail handler, no crash: the dialog stays open with the address
                        // visible (and selectable) for the user to copy by hand.
                        if (runCatching { context.startActivity(mail) }.isSuccess) {
                            showContact = false
                        }
                    },
                    modifier = Modifier.testTag(AccessGateTags.HELP_EMAIL)
                ) {
                    Text(stringResource(R.string.access_help_email_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showContact = false },
                    modifier = Modifier.testTag(AccessGateTags.HELP_CLOSE)
                ) {
                    Text(stringResource(R.string.access_help_close))
                }
            }
        )
    }
}

@Composable
private fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(1.dp)
            .background(appHairlineColor())
    )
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
private fun StatusCard(
    access: DatasetAccessUiState,
    onRetryAccess: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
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
    AppCard(modifier = modifier.testTag(tag)) {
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
            // Retry only for a check that finished badly. While CHECKING the check itself is
            // running, so a retry beside the status would be a second signal inviting a
            // duplicate request; APPROVED has nothing to retry.
            if (access.signedIn &&
                (access.phase == DatasetAccessUiState.Phase.DENIED ||
                    access.phase == DatasetAccessUiState.Phase.UNAVAILABLE)
            ) {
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
                        text = stringResource(R.string.access_password_hint, MIN_PASSWORD_LENGTH),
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

package com.mlbb.plus.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mlbb.plus.BuildConfig
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.components.appHairlineColor
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.state.AccountActions
import com.mlbb.plus.ui.state.DatasetAccessUiState
import com.mlbb.plus.ui.state.MIN_PASSWORD_LENGTH
import com.mlbb.plus.ui.state.validEmail
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppTheme

/**
 * Locked-app brand chrome and account status/recovery cards split from `AccessGateScreen.kt` (Batch 4B).
 */
/**
 * The brand mark, in the gold ring a player sees before anything else: the app's own launcher
 * foreground (the HUD hexagon) inside a circle, with a soft gold halo behind it.
 *
 * It replaces the top bar on this screen. A locked app that greets you with "Access / Sign in to
 * load the game datasets" reads like an error page; the mark reads like the app, waiting.
 */
@Composable
internal fun BrandBadge(modifier: Modifier = Modifier) {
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
internal fun PoweredByFooter(modifier: Modifier = Modifier) {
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
internal fun NeedHelpLine(accessLabel: String, modifier: Modifier = Modifier) {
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
internal fun Hairline(modifier: Modifier = Modifier) {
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
internal fun NoticeCard(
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
internal fun RecoveryCard(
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
internal fun ResetPasswordCard(actions: AccountActions, modifier: Modifier = Modifier) {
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
internal fun StatusCard(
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
        if (access.signedIn && access.phase == DatasetAccessUiState.Phase.UNAVAILABLE) {
            Row(
                modifier = Modifier.padding(top = AppDimens.Space12),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = AppTheme.colors.warning
                )
                Text(
                    text = stringResource(R.string.access_state_retrying_auto),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = AppDimens.Space12),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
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

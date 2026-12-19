package com.mlbb.plus.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppOutlinedButton
import com.mlbb.plus.ui.components.appAmbientWash
import com.mlbb.plus.ui.components.appHairlineColor
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.state.MIN_PASSWORD_LENGTH
import com.mlbb.plus.ui.state.validCredentials
import com.mlbb.plus.ui.state.validEmail
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import kotlinx.coroutines.launch

/**
 * The sign-in form uses a single-field, two-step flow:
 * 1. Enter email (or continue with Google) and tap **Continue**.
 * 2. The same card switches to the password box with the entered email shown above it and a
 *    back button to change the address.
 *
 * The password rules are unchanged: `email` is saved across configuration changes, `password`
 * stays strictly in memory (`remember`, never `rememberSaveable`), and the card stays mounted
 * while a request runs.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SignInCard(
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
    var passwordStep by rememberSaveable { mutableStateOf(false) }
    // Ticked by default: an unticked box would sign most people out at the next launch, and the
    // data they came for only loads with a session. Unticking it is a choice, not the baseline.
    var rememberMe by rememberSaveable { mutableStateOf(true) }
    var revealed by rememberSaveable { mutableStateOf(false) }
    val canContinue = validEmail(email) && !working
    // The same predicate the manager pre-checks with (validCredentials): an empty or malformed
    // pair cannot be submitted, so the failure is refused before it costs a round trip instead of
    // arriving back as an error card.
    val canSubmit = validCredentials(email, password) && !working
    // With edge-to-edge the keyboard shrinks the window but nothing scrolls the focused field
    // into view by itself, so focusing a field asks the scroll container to bring it on screen.
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val passwordFocusRequester = remember { FocusRequester() }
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
            if (!passwordStep) {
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
                // The second way in, offered before the field it is an alternative to. It does not
                // depend on what is typed: the credential comes from the device's Google account, so
                // an empty form is not a reason to disable it -- only a request already running is.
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
                // Both paths end in the same account system, so the rule between them says the form
                // below is an alternative, not a fallback for the one that failed.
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
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { if (canContinue) passwordStep = true }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = AppDimens.Space20)
                        .bringIntoViewRequester(bringIntoViewRequester)
                        .onFocusEvent { focus ->
                            if (focus.isFocused) scope.launch { bringIntoViewRequester.bringIntoView() }
                        }
                        .testTag(AccessGateTags.EMAIL)
                )
                Row(
                    modifier = Modifier
                        .padding(top = AppDimens.Space12)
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
                AppButton(
                    onClick = { if (canContinue) passwordStep = true },
                    enabled = canContinue,
                    loading = working,
                    modifier = Modifier.padding(top = AppDimens.Space8).testTag(AccessGateTags.CONTINUE)
                ) {
                    Text(stringResource(R.string.access_continue))
                }
            } else {
                LaunchedEffect(Unit) {
                    runCatching { passwordFocusRequester.requestFocus() }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                ) {
                    IconButton(
                        onClick = {
                            password = ""
                            revealed = false
                            passwordStep = false
                        },
                        enabled = !working,
                        modifier = Modifier.testTag(AccessGateTags.BACK_TO_EMAIL)
                    ) {
                        AppIcon(
                            icon = AppIcons.ArrowLeft,
                            contentDescription = stringResource(R.string.access_back_to_email),
                            size = AppDimens.IconSize
                        )
                    }
                    Text(
                        text = stringResource(R.string.access_welcome_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = AppDimens.Space4, start = AppDimens.Space12),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                ) {
                    AppIcon(
                        icon = AppIcons.User,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = AppDimens.IconSizeSmall
                    )
                    Text(
                        text = email,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(AccessGateTags.ENTERED_EMAIL)
                    )
                }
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
                                    if (revealed) R.string.access_password_hide
                                    else R.string.access_password_show
                                ),
                                size = AppDimens.IconSizeSmall
                            )
                        }
                    },
                    singleLine = true,
                    shape = AuthFieldShape,
                    colors = authFieldColors(),
                    visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (canSubmit) onSignIn(email, password, rememberMe) }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = AppDimens.Space20)
                        .focusRequester(passwordFocusRequester)
                        .bringIntoViewRequester(bringIntoViewRequester)
                        .onFocusEvent { focus ->
                            if (focus.isFocused) scope.launch { bringIntoViewRequester.bringIntoView() }
                        }
                        .testTag(AccessGateTags.PASSWORD)
                )
                // Recovery needs nothing typed here beyond the address, so it is offered without
                // waiting for a valid password: someone who forgot theirs cannot produce one.
                TextButton(
                    onClick = onForgotPassword,
                    enabled = !working,
                    modifier = Modifier
                        .padding(top = AppDimens.Space4)
                        .align(Alignment.Start)
                        .testTag(AccessGateTags.FORGOT)
                ) {
                    Text(
                        text = stringResource(R.string.access_forgot_password),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                AppButton(
                    onClick = { onSignIn(email, password, rememberMe) },
                    enabled = canSubmit,
                    loading = working,
                    modifier = Modifier.padding(top = AppDimens.Space8).testTag(AccessGateTags.SUBMIT)
                ) {
                    Text(stringResource(R.string.access_sign_in))
                }
                // Same predicate: creating the account with a pair sign-in would refuse only moves
                // the identical rejection one round trip later.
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
            }
            // Offered only when the server said the address itself is unconfirmed: the account
            // exists, so the useful action is another email, not a different password.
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

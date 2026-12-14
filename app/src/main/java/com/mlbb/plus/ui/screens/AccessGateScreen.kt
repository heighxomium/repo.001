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
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.model.access.validCredentials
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
    modifier: Modifier = Modifier
) {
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
                if (access.requiresSignIn) {
                    // Kept mounted while a request runs, and disabled instead of removed
                    // (P2.05): unmounting the card threw away what the user typed, so a failed
                    // sign-in came back to two empty fields and had to be retyped.
                    SignInCard(onSignIn = onSignIn, onSignUp = onSignUp, working = access.authWorking)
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

@Composable
private fun StatusCard(access: DatasetAccessUiState, onRetryAccess: () -> Unit, onSignOut: () -> Unit) {
    val (label, detail, tag) = when (access.phase) {
        DatasetAccessUiState.Phase.SIGNED_OUT ->
            Triple(R.string.access_state_signed_out, R.string.access_state_signed_out_detail, AccessGateTags.STATUS)
        DatasetAccessUiState.Phase.CHECKING ->
            Triple(R.string.access_state_checking, R.string.access_state_checking_detail, AccessGateTags.CHECKING)
        DatasetAccessUiState.Phase.APPROVED ->
            Triple(R.string.access_state_approved, R.string.access_state_approved_detail, AccessGateTags.STATUS)
        DatasetAccessUiState.Phase.DENIED ->
            Triple(R.string.access_state_denied, R.string.access_state_denied_detail, AccessGateTags.DENIED)
        DatasetAccessUiState.Phase.UNAVAILABLE ->
            Triple(R.string.access_state_unavailable, R.string.access_state_unavailable_detail, AccessGateTags.UNAVAILABLE)
    }
    AppCard(modifier = Modifier.testTag(tag)) {
        SectionHeader(title = stringResource(R.string.access_status_title))
        AppStatusBadge(
            text = stringResource(label),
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
    working: Boolean = false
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
            modifier = Modifier.padding(0.dp)
        )
    }
}

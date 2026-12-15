package com.mlbb.plus.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.security.IntegrityReport
import com.mlbb.plus.security.IntegritySignal
import com.mlbb.plus.security.IntegrityVerdict
import com.mlbb.plus.security.SignerKind
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.SectionLabel
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme

/**
 * Settings → "SECURITY & INTEGRITY".
 *
 * One collapsible card reports what the runtime hardening lanes found on *this* install
 * (RASP debugger/debuggable signals, RootBeer indicators, signing key) and, when expanded,
 * the remaining lanes from support/docs/main/hardening.md with their current status — Play Integrity
 * is deferred, and native .so protection has nothing to protect yet. Collapsed by default, so
 * a clean install sees one line instead of a wall of findings.
 *
 * Nothing here blocks the app: MLBB Plus is an offline fan guide, so the card informs
 * the device owner and never phones home. The verdict text is plain language because
 * "test-signed build" is a fact about the build, not an error the player caused.
 */
@Composable
internal fun SecuritySection(
    report: IntegrityReport?,
    running: Boolean,
    onRunAgain: () -> Unit
) {
    val ext = AppTheme.colors
    var expanded by rememberSaveable { mutableStateOf(false) }
    SectionLabel(stringResource(R.string.security_section_label))
    AppCard(modifier = Modifier.testTag("settings_security_card")) {
        val verdict = report?.verdict ?: IntegrityVerdict.PENDING
        val tint = when {
            running -> ext.info
            verdict.isFullyVerified -> ext.success
            verdict == IntegrityVerdict.DEVICE_UNVERIFIED -> ext.warning
            // Re-signed, repackaged and edited-data copies are findings about the build
            // itself, not about the phone, so they get the strongest tint.
            verdict.isBuildFinding -> MaterialTheme.colorScheme.error
            verdict == IntegrityVerdict.PENDING -> ext.info
            // Test-signed, debug and unreadable-signature builds: informational, not an error.
            else -> ext.info
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AppDimens.TouchTargetMin)
                .clip(AppShapes.Card)
                .semantics { role = Role.Button }
                .clickable { expanded = !expanded }
                .testTag("settings_security_toggle"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(AppShapes.Card)
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                // ShieldHalf is the app's existing "protection" glyph (AppIcons.Shield and
                // ShieldHalved); a verified verdict tints it success rather than swapping it.
                AppIcon(
                    icon = AppIcons.ShieldHalved,
                    contentDescription = null,
                    tint = tint
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
            ) {
                Text(
                    text = stringResource(verdict.labelRes),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(verdict.detailRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (running) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = ext.info
                )
            }
            AppIcon(
                icon = AppIcons.ChevronDown,
                contentDescription = stringResource(
                    if (expanded) R.string.security_collapse_details else R.string.security_expand_details
                ),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }
            )
        }

        // Loud, and above the fold. A copy whose bundled files were edited keeps running
        // (`IntegrityGuard` refuses only what no honest install can produce), so this card is
        // the only place its owner can find out. The address is plain selectable text rather
        // than a link: the app opens no external intents at all today, and a hardened build is
        // the last place to add one.
        if (verdict.isBuildFinding) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppShapes.Card)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f))
                    .padding(AppDimens.Space12)
                    .testTag("settings_security_official_warning"),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
            ) {
                Text(
                    text = stringResource(R.string.security_official_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error
                )
                Text(
                    text = stringResource(R.string.security_official_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.security_official_download),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (expanded) {
            SecurityDetails(
                report = report,
                running = running,
                onRunAgain = onRunAgain
            )
        }
    }
}

/**
 * Expanded body of the security card: findings, signer, hardening lanes and the manual
 * re-run action. Separated from the header so the collapsed card stays a single row.
 */
@Composable
private fun SecurityDetails(
    report: IntegrityReport?,
    running: Boolean,
    onRunAgain: () -> Unit
) {
    val ext = AppTheme.colors
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
        // Findings are the "why": each row is one observation from a named lane.
        val findings = report?.findings.orEmpty()
        if (findings.isNotEmpty()) {
            findings.forEach { finding ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = stringResource(signalLabelRes(finding.signal)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(end = AppDimens.Space4)
                    )
                    Text(
                        text = finding.evidence,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // The signer line always shows, so a release tester can tell the committed test
        // key from a real upload key without opening a shell.
        Text(
            text = stringResource(signerLineRes(report?.signer)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = stringResource(R.string.security_hardening_lanes),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // Lanes that are not part of the runtime card yet, stated plainly rather than hidden.
        Column(
            modifier = Modifier.testTag("settings_hardening_lanes"),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            HardeningLaneRow(
                title = stringResource(R.string.security_lane_play_integrity_title),
                status = stringResource(R.string.security_lane_play_integrity_status),
                tint = ext.warning,
                detail = stringResource(R.string.security_lane_play_integrity_detail)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            HardeningLaneRow(
                title = stringResource(R.string.security_lane_so_obfuscation_title),
                status = stringResource(R.string.security_lane_so_obfuscation_status),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                detail = stringResource(R.string.security_lane_so_obfuscation_detail)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            HardeningLaneRow(
                title = stringResource(R.string.security_lane_resource_names_title),
                status = stringResource(R.string.security_lane_resource_names_status),
                tint = ext.info,
                detail = stringResource(R.string.security_lane_resource_names_detail)
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AppButton(
            onClick = onRunAgain,
            enabled = !running,
            modifier = Modifier.testTag("settings_security_run_again")
        ) {
            Text(
                text = stringResource(if (running) R.string.security_checking else R.string.security_run_again),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Text(
            text = stringResource(R.string.security_device_only),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun HardeningLaneRow(
    title: String,
    status: String,
    tint: Color,
    detail: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            AppStatusBadge(text = status, color = tint)
        }
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The label's resource, not its text: the caller has a [android.content.Context] (P3.06). */
@StringRes
internal fun signalLabelRes(signal: IntegritySignal): Int = when (signal) {
    IntegritySignal.SIGNER -> R.string.security_signal_signer
    IntegritySignal.BUNDLED_DATA -> R.string.security_signal_bundled_data
    IntegritySignal.ROOT -> R.string.security_signal_root
    IntegritySignal.DEBUG_ENABLED -> R.string.security_signal_debug_build
    IntegritySignal.DEBUGGER -> R.string.security_signal_debugger
    IntegritySignal.NATIVE_TRACER -> R.string.security_signal_native_tracer
}

/** The line's resource, not its text: the caller has a [android.content.Context] (P3.06). */
@StringRes
internal fun signerLineRes(signer: SignerKind?): Int = when (signer) {
    SignerKind.UPLOAD_KEY -> R.string.security_signer_upload_key
    SignerKind.SIGNING_KEY_MISMATCH -> R.string.security_signer_mismatch
    SignerKind.TEST_KEY -> R.string.security_signer_test_key
    SignerKind.UNKNOWN -> R.string.security_signer_unknown
    SignerKind.NON_RELEASE -> R.string.security_signer_non_release
    null -> R.string.security_signer_pending
}

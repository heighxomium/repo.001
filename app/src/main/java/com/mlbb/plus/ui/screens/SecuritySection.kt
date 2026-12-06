package com.mlbb.plus.ui.screens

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
 * the remaining lanes from docs/main/hardening.md with their current status — Play Integrity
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
    SectionLabel("SECURITY & INTEGRITY")
    AppCard(modifier = Modifier.testTag("settings_security_card")) {
        val verdict = report?.verdict ?: IntegrityVerdict.PENDING
        val tint = when {
            running -> ext.info
            verdict.isFullyVerified -> ext.success
            verdict == IntegrityVerdict.DEVICE_UNVERIFIED -> ext.warning
            // Re-signed and repackaged copies are findings about the build itself, not
            // about the phone, so they get the strongest tint.
            verdict == IntegrityVerdict.RESIGNED_BUILD ||
                verdict == IntegrityVerdict.REPACKAGED_BUILD -> MaterialTheme.colorScheme.error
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
                    text = verdict.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = verdict.detail,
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
                contentDescription = if (expanded) "Collapse security details" else "Expand security details",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }
            )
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
                        text = signalLabel(finding.signal),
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
            text = signerLine(report?.signer),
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
                title = "Play Integrity API",
                status = "DEFERRED",
                tint = ext.warning,
                detail = "Needs a Play-distributed install and a backend verdict check. " +
                    "Not applicable until MLBB Plus is on Play, so no client-only stand-in ships."
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            HardeningLaneRow(
                title = "Native .so obfuscation (O-MVLL / dProtect)",
                status = "NOT APPLICABLE",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                detail = "The one native source (the integrity sentinel) is a small parser " +
                    "whose value is where it runs, not how unreadable it is. Worth revisiting " +
                    "if real logic moves into C/C++."
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            HardeningLaneRow(
                title = "Resource & asset names",
                status = "EXTERNAL",
                tint = ext.info,
                detail = "R8 renames code and strips resources in release builds. AndResGuard " +
                    "and Obfuscapk run as opt-in post-build steps; see docs/main/hardening.md."
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AppButton(
            onClick = onRunAgain,
            enabled = !running,
            modifier = Modifier.testTag("settings_security_run_again")
        ) {
            Text(
                text = if (running) "Checking…" else "Run checks again",
                style = MaterialTheme.typography.labelLarge
            )
        }
        Text(
            text = stringResource(R.string.security_device_only) +
                "debug-build detection, and the installed signing certificate. " +
                "Nothing is uploaded. A renamed or re-signed copy of the app is stopped " +
                "at launch; every other result is informational.",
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

internal fun signalLabel(signal: IntegritySignal): String = when (signal) {
    IntegritySignal.SIGNER -> "Signer"
    IntegritySignal.ROOT -> "Root"
    IntegritySignal.DEBUG_ENABLED -> "Debug build"
    IntegritySignal.DEBUGGER -> "Java debugger"
    IntegritySignal.NATIVE_TRACER -> "Native tracer"
}

internal fun signerLine(signer: SignerKind?): String = when (signer) {
    SignerKind.UPLOAD_KEY -> "Signed with the upload key."
    SignerKind.SIGNING_KEY_MISMATCH ->
        "Signed with a different key than this release was built for — a modified copy."
    SignerKind.TEST_KEY -> "Signed with the committed test key (app/keystore) — testing and sideloading only."
    SignerKind.UNKNOWN -> "Signing certificate could not be read on this device."
    SignerKind.NON_RELEASE -> "Debug build: signed with a local debug key."
    null -> "Signing certificate is checked in the background."
}

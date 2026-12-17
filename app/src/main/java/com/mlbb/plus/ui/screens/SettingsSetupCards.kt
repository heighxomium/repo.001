package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.BackgroundStartSettings
import com.mlbb.plus.ui.OemFamily
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.IconTile
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppTheme

/**
 * The overlay-permission status card: live status, a hand-off to the Android screen that
 * owns the switch, and the steps for finding it there. Shared by the floating-guide
 * preferences subscreen (the permanent status + fix) and guided setup.
 */
@Composable
internal fun OverlayPermissionCard(overlayGranted: Boolean, onOpenSystemSettings: () -> Unit) {
    val ext = AppTheme.colors
    AppCard(modifier = Modifier.testTag("settings_overlay_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            val statusTint = if (overlayGranted) ext.success else ext.warning
            IconTile(
                icon = if (overlayGranted) AppIcons.CircleCheck else AppIcons.TriangleExclamation,
                size = 40.dp,
                iconSize = AppDimens.IconSize,
                tint = statusTint,
                containerColor = statusTint.copy(alpha = 0.16f)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = stringResource(
                        if (overlayGranted) R.string.settings_overlay_allowed_title
                        else R.string.settings_overlay_needed_title
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(
                        if (overlayGranted) R.string.settings_overlay_allowed_body
                        else R.string.settings_overlay_needed_body
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        AppButton(
            onClick = onOpenSystemSettings,
            modifier = Modifier.testTag("settings_overlay_permission_button")
        ) {
            Text(
                text = stringResource(
                    if (overlayGranted) R.string.settings_overlay_manage
                    else R.string.settings_overlay_open
                ),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Text(
            text = stringResource(R.string.settings_overlay_permission_steps),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * The autostart status card: an indicator, not a switch — the toggle lives in the phone's
 * security app (MIUI Autostart, HyperOS, EMUI…) and no public API can read or flip it, so
 * the card hands the player to the owning screen.
 */
@Composable
internal fun AutostartCard(onOpen: () -> Unit) {
    val ext = AppTheme.colors
    val oemFamily = remember { BackgroundStartSettings.detectedOemFamily() }
    AppCard(modifier = Modifier.testTag("settings_autostart_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            IconTile(
                icon = AppIcons.Rocket,
                size = 40.dp,
                iconSize = AppDimens.IconSize,
                tint = ext.info,
                containerColor = ext.info.copy(alpha = 0.16f)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = stringResource(R.string.settings_autostart_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_autostart_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        AppButton(
            onClick = onOpen,
            modifier = Modifier.testTag("settings_autostart_open_button")
        ) {
            Text(
                text = stringResource(R.string.settings_open_autostart),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Text(
            text = stringResource(autostartStepsRes(oemFamily)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The background-start (battery) status card: same indicator shape as [AutostartCard]. */
@Composable
internal fun BackgroundStartCard(allowed: Boolean, onOpen: () -> Unit) {
    val ext = AppTheme.colors
    val oemFamily = remember { BackgroundStartSettings.detectedOemFamily() }
    AppCard(modifier = Modifier.testTag("settings_background_start_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            val statusTint = if (allowed) ext.success else ext.warning
            IconTile(
                icon = if (allowed) AppIcons.CircleCheck else AppIcons.Bolt,
                size = 40.dp,
                iconSize = AppDimens.IconSize,
                tint = statusTint,
                containerColor = statusTint.copy(alpha = 0.16f)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = stringResource(
                        if (allowed) R.string.settings_background_allowed_title
                        else R.string.settings_background_blocked_title
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_battery_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        AppButton(
            onClick = onOpen,
            modifier = Modifier.testTag("settings_background_start_open_button")
        ) {
            Text(
                text = stringResource(R.string.settings_open_background),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Text(
            text = stringResource(batteryStepsRes(oemFamily)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun autostartStepsRes(family: OemFamily?): Int = when (family) {
    OemFamily.XIAOMI -> R.string.settings_autostart_steps_xiaomi
    OemFamily.OPLUS -> R.string.settings_autostart_steps_oplus
    OemFamily.VIVO -> R.string.settings_autostart_steps_vivo
    OemFamily.HUAWEI, OemFamily.HONOR -> R.string.settings_autostart_steps_huawei_honor
    OemFamily.TRANSSION -> R.string.settings_autostart_steps_transsion
    OemFamily.ASUS -> R.string.settings_autostart_steps_asus
    else -> R.string.settings_autostart_steps
}

private fun batteryStepsRes(family: OemFamily?): Int = when (family) {
    OemFamily.XIAOMI -> R.string.settings_battery_steps_xiaomi
    OemFamily.SAMSUNG -> R.string.settings_battery_steps_samsung
    OemFamily.OPLUS -> R.string.settings_battery_steps_oplus
    OemFamily.VIVO -> R.string.settings_battery_steps_vivo
    OemFamily.HUAWEI, OemFamily.HONOR -> R.string.settings_battery_steps_huawei_honor
    OemFamily.TRANSSION -> R.string.settings_battery_steps_transsion
    else -> R.string.settings_battery_steps
}

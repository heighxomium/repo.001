package com.mlbb.plus.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.security.IntegrityReport
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppExposedDropdown
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.FloatingGuideSettings
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.model.access.AccountActions
import com.mlbb.plus.ui.model.access.AccountUiState
import com.mlbb.plus.ui.model.access.reportedByDeletion
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons

/**
 * Feature-private sections of the Settings screen, split out of `SettingsScreen.kt`.
 *
 * The screen keeps its section order and the state each card needs; these are the cards
 * themselves: the collapsible section shell, the floating-guide display mode, and the data-health
 * rows. They are `internal` rather than `private` so tests in this package can render one card
 * against an injected snapshot instead of opening the whole screen.
 */

/**
 * The floating guide's three display modes, as one drop-down in the FLOATING GUIDE section.
 *
 * Exactly one mode is ever true and each needs an explanation, so this is a menu rather than a row
 * of chips: the field names the choice, the line under it says what the choice means.
 *
 * Writes go through [FloatingGuideSettings], and its `revision` is read here and inside the
 * overlay, so a change lands on a running guide immediately — no relaunch, and the game clock,
 * objective counts and enemy spell cooldowns carry straight across the switch.
 */
@Composable
internal fun WidgetDisplayModeCard() {
    val context = LocalContext.current
    val revision = FloatingGuideSettings.revision
    val selectedMode = remember(revision, context) { FloatingGuideSettings.widgetDisplayMode(context) }

    AppCard(modifier = Modifier.testTag("settings_widget_display_mode_card")) {
        Text(
            text = stringResource(R.string.guide_mode_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(R.string.guide_mode_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AppExposedDropdown(
            label = stringResource(R.string.guide_mode_field_label),
            selectedOption = selectedMode,
            options = FloatingGuideSettings.MODES,
            // displayFor is a plain (String) -> String the menu calls while it composes, not a
            // composable slot, so its labels come from the context rather than stringResource.
            displayFor = { mode -> context.getString(modeStrings(mode).first) },
            onSelect = { FloatingGuideSettings.setWidgetDisplayMode(context, it) },
            fieldModifier = Modifier.testTag("settings_widget_display_mode_menu")
        )
        // A drop-down can only ever show the one value that is true, so the chosen mode's own
        // explanation stays below it — the row of chips used to carry all three at once.
        Text(
            text = stringResource(modeStrings(selectedMode).second),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.guide_mode_applied),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Label + one-line description for a display mode; the menu lists them in `MODES` order. */
internal fun modeStrings(mode: String): Pair<Int, Int> = when (mode) {
    FloatingGuideSettings.MODE_SIMPLIFIED ->
        R.string.guide_mode_simplified to R.string.guide_mode_simplified_desc

    FloatingGuideSettings.MODE_MINI ->
        R.string.guide_mode_mini to R.string.guide_mode_mini_desc

    else -> R.string.guide_mode_full to R.string.guide_mode_full_desc
}

/**
 * The DATA STATUS & TROUBLESHOOTING section — the files this generation is built from, what the
 * loader skipped, and the app's only statement of where that data comes from.
 *
 * Every screen that renders provider data links here instead of printing a credit inline: the
 * "API source" link opens Settings with an incremented [openRequest] tick, which this section
 * answers by expanding. The caller owns the scroll and the consumption of the tick, so the
 * section stays usable on its own. [openRequest] is a counter rather than a boolean so arriving
 * twice in a row still counts as two arrivals.
 */
@Composable
internal fun DataFilesSection(
    dataSnapshot: GameDataSnapshot,
    openRequest: Int = 0,
    modifier: Modifier = Modifier
) {
    val ext = AppTheme.colors
    val notes = dataSnapshot.patchNotes
    val livePatch = notes.shortVersion
    var expanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(openRequest) {
        if (openRequest > 0) {
            expanded = true
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(AppDimens.Space10)) {
        AppCard(
            onClick = { expanded = !expanded },
            modifier = Modifier.testTag("settings_data_diagnostics_toggle")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_data_status_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.settings_data_status_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AppIcon(
                    icon = AppIcons.ChevronDown,
                    contentDescription = if (expanded) "Collapse diagnostics" else "Expand diagnostics",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Instant disclosure (no expand animation): the row content appears in place,
        // like the platform Settings apps.
        if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                val fullProfiles = dataSnapshot.heroes.count { it.hasFullProfile }
                val liveHeroes = dataSnapshot.heroes.count { it.isLive }
                val advancedHeroes = dataSnapshot.heroes.size - liveHeroes
                DataRow(
                    name = "heroes.json",
                    detail = "$liveHeroes live • $advancedHeroes advanced • $fullProfiles with full profile",
                    status = if (dataSnapshot.heroes.isEmpty()) "MISSING"
                    else if (dataSnapshot.heroesLatest) "LATEST"
                    else if (fullProfiles < dataSnapshot.heroes.size) "PARTIAL"
                    else "OK",
                    color = if (dataSnapshot.heroes.isEmpty()) MaterialTheme.colorScheme.error
                    else if (!dataSnapshot.heroesLatest && fullProfiles < dataSnapshot.heroes.size) ext.warning
                    else ext.success
                )
                DataRow(
                    name = "items.json",
                    detail = "${dataSnapshot.items.size} items",
                    status = if (dataSnapshot.items.isEmpty()) "MISSING" else if (dataSnapshot.itemsLatest) "LATEST" else "OK",
                    color = if (dataSnapshot.items.isEmpty()) MaterialTheme.colorScheme.error else ext.success
                )
                val adv = if (notes.advancedServer.hasContent) " • Advanced ${notes.advancedDisplayVersion}"
                else " • no Advanced / Nov 01 data in file"
                DataRow(
                    name = "patch_notes.json",
                    detail = "Patch $livePatch • ${notes.originalServer.heroChanges.size} hero / ${notes.originalServer.itemChanges.size} item changes$adv",
                    status = if (!notes.originalServer.hasContent) "MISSING" else if (notes.latest) "LATEST" else "OK",
                    color = if (notes.originalServer.hasContent) ext.success else MaterialTheme.colorScheme.error
                )
                RoleTypes.roles.forEach { role ->
                    val g = dataSnapshot.guides[role]
                    if (g == null) {
                        DataRow(
                            name = "${role.lowercase()}_guide.json",
                            detail = "Not found or invalid — overlay runs without a guide",
                            status = "MISSING",
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        val guidePatch = g.patch.substringBefore("-")
                        val older = guidePatch.isNotBlank() && guidePatch != livePatch
                        DataRow(
                            name = g.assetName,
                            detail = "${g.types.size} types • ${g.stepCount} steps • patch ${g.patch.ifBlank { "?" }}" +
                                (if (g.updated.isNotBlank()) " • ${g.updated}" else "") +
                                (if (older) " • older than $livePatch" else ""),
                            status = when {
                                older -> "OLDER"
                                g.latest -> "LATEST"
                                else -> "OK"
                            },
                            color = if (older) ext.warning else ext.success
                        )
                    }
                }
                // What the tolerant readers skipped while building this snapshot. Empty for a
                // validated generation; anything else is a record the loader could not use and
                // the reason why, instead of a silently short list.
                val diagnostics = dataSnapshot.diagnostics
                DataRow(
                    name = "loader diagnostics",
                    detail = if (diagnostics.isEmpty) {
                        "Every record in this generation parsed"
                    } else {
                        diagnostics.issues.take(3).joinToString("; ") { it.line } +
                            if (diagnostics.issueCount > 3) " • +${diagnostics.issueCount - 3} more" else ""
                    },
                    status = if (diagnostics.isEmpty) "OK" else "REVIEW",
                    color = if (diagnostics.isEmpty) ext.success else ext.warning,
                    modifier = Modifier.testTag("settings_data_issue_summary")
                )
                val missingPicks = dataSnapshot.guides.values
                    .flatMap { guide ->
                        guide.types.flatMap { type ->
                            type.heroes.filter { it.heroId == null }.map { it.name }
                        }
                    }
                    .distinct()
                    .sorted()
                val knownItemNames = dataSnapshot.items.map { it.name.trim().lowercase() }.toSet()
                val missingItems = dataSnapshot.guides.values
                    .flatMap { guide -> guide.types.flatMap { it.coreItems } }
                    .filter { it.trim().lowercase() !in knownItemNames }
                    .distinct()
                    .sorted()
                if (missingPicks.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_missing_hero_picks, missingPicks.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning
                    )
                }
                if (missingItems.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_missing_core_items, missingItems.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning
                    )
                }
                DataSourcesCredit()
            }
        }
    }
}

/**
 * The consolidated provider credit: the sentence Rone's hosted-API terms prescribe, followed by
 * what each source actually supplies. It used to be repeated at every point where provider data
 * appeared — the Heroes list, Home's tier row, nine Hero Detail sections, both Item Detail tabs
 * and the Game datasets card here in Settings. The owner moved it to this single block on
 * 2026-12-11, and reaffirmed that placement on 2026-12-14; support/docs/main/links.md §4 records the
 * trade-off, the terms wording it departs from, and the pending written consent.
 *
 * It is a card, like every other block in this screen, rather than a run of text at the end of the
 * diagnostics section: the block is the app's only statement of where its data comes from, and it
 * read as a footnote of the file list it happens to sit under.
 */
@Composable
internal fun DataSourcesCredit(modifier: Modifier = Modifier) {
    AppCard(modifier = modifier.testTag("settings_data_sources_credit")) {
        SectionHeader(title = stringResource(R.string.settings_data_sources_title))
        ProvenanceLine(text = stringResource(R.string.settings_data_sources_credit))
        ProvenanceLine(text = stringResource(R.string.settings_data_sources_rone))
        ProvenanceLine(text = stringResource(R.string.settings_data_sources_other))
    }
}

@Composable
internal fun DataRow(
    name: String,
    detail: String,
    status: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    AppCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AppStatusBadge(text = status, color = color)
        }
    }
}

/**
 * One expandable settings section in the shape of the SECURITY & INTEGRITY card: a
 * header row with an icon tile, title and one-line status summary, and a chevron that
 * rotates with the state. The section's controls live in [body] and render only while
 * expanded — collapsed by default, with the choice saved across a state restore — so
 * the whole section costs one row until the player opens it. Every control inside the
 * original cards keeps its tag and behaviour.
 */
@Composable
internal fun CollapsibleSettingsCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    toggleTestTag: String,
    body: @Composable ColumnScope.() -> Unit
) {
    AppCard(modifier = Modifier.testTag(testTag)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AppDimens.TouchTargetMin)
                .clip(AppShapes.Card)
                .semantics { role = Role.Button }
                .clickable(onClick = onToggle)
                .testTag(toggleTestTag),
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
                AppIcon(icon = icon, contentDescription = null, tint = tint)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AppIcon(
                icon = AppIcons.ChevronDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }
            )
        }
        if (expanded) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(content = body)
        }
    }
}

/**
 * The account cards: deletion and a diagnostics report (P2.08).
 *
 * Deletion is two steps and the second one is a deliberate choice, never a swipe or a single tap:
 * it removes the account on the server, its approval row and every dataset file on this device,
 * and no part of that is recoverable. The button is disabled while the request runs and the
 * failure copy says plainly that nothing was removed, because a destructive action that reports
 * success it did not have is worse than one that fails loudly.
 *
 * The report is the share sheet, not a fixed address: the owner changes where reports go without
 * a release, and the payload is only what this card names (app version and access phase). It
 * includes no email, token or dataset content, and while the app is locked the empty snapshot
 * means there is no dataset detail to include anyway.
 *
 * Settings shows both cards for a signed-in account. The gate reuses [DeleteAccountCard]
 * alone (plus one support line, see `AccessGateScreen.kt`): while locked there is no Settings
 * tab, and a signed-in but unapproved account must still be able to delete itself.
 */
@Composable
internal fun AccountSection(
    account: AccountUiState,
    actions: AccountActions,
    versionName: String,
    accessLabel: String,
    modifier: Modifier = Modifier
) {
    DeleteAccountCard(account = account, actions = actions, modifier = modifier)
    SupportCard(
        versionName = versionName,
        accessLabel = accessLabel,
        modifier = modifier.padding(top = AppDimens.Space16)
    )
}

/**
 * The two-step delete-account card, shared by Settings and the locked gate so the confirmation
 * flow exists exactly once. The `settings_delete_account*` tags are part of both surfaces'
 * contract (`AccountSectionTest` pins them here; the gate tests pin them there).
 */
@Composable
internal fun DeleteAccountCard(
    account: AccountUiState,
    actions: AccountActions,
    modifier: Modifier = Modifier
) {
    var confirmingDeletion by rememberSaveable { mutableStateOf(false) }
    val deleting = account is AccountUiState.Deleting

    AppCard(modifier = modifier.testTag("settings_account")) {
        SectionHeader(title = stringResource(R.string.settings_account_title))
        Text(
            text = stringResource(R.string.settings_delete_account_body),
            style = MaterialTheme.typography.bodyMedium
        )
        when {
            deleting -> AppButton(
                onClick = {},
                loading = true,
                destructive = true,
                modifier = Modifier.padding(top = AppDimens.Space12).testTag("settings_delete_account")
            ) { Text(stringResource(R.string.settings_delete_account_working)) }
            confirmingDeletion -> {
                Text(
                    text = stringResource(R.string.settings_delete_account_confirm_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = AppDimens.Space12)
                )
                AppButton(
                    onClick = { actions.deleteAccount() },
                    destructive = true,
                    modifier = Modifier.padding(top = AppDimens.Space8).testTag("settings_delete_account_confirm")
                ) { Text(stringResource(R.string.settings_delete_account_confirm)) }
                TextButton(
                    onClick = { confirmingDeletion = false },
                    modifier = Modifier.testTag("settings_delete_account_cancel")
                ) { Text(stringResource(R.string.settings_delete_account_cancel)) }
            }
            else -> AppButton(
                onClick = { confirmingDeletion = true },
                destructive = true,
                modifier = Modifier.padding(top = AppDimens.Space12).testTag("settings_delete_account")
            ) { Text(stringResource(R.string.settings_delete_account)) }
        }
        if (account is AccountUiState.Failed && account.failure.reportedByDeletion) {
            Text(
                text = stringResource(account.failure.messageRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = AppDimens.Space8)
            )
        }
        if (account is AccountUiState.Deleted) {
            Text(
                text = stringResource(R.string.settings_delete_account_done),
                style = MaterialTheme.typography.bodyMedium,
                color = AppTheme.colors.success,
                modifier = Modifier.padding(top = AppDimens.Space8)
            )
        }
    }
}

/**
 * The diagnostics-report card. The gate offers the same report as a single "Need help?" line
 * over [supportChooserIntent] instead of this whole card.
 */
@Composable
internal fun SupportCard(
    versionName: String,
    accessLabel: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val subject = stringResource(R.string.settings_support_subject, versionName)
    val report = stringResource(R.string.settings_support_template, versionName, accessLabel)
    val chooser = stringResource(R.string.settings_support_chooser)

    AppCard(modifier = modifier.testTag("settings_support")) {
        SectionHeader(title = stringResource(R.string.settings_support_title))
        Text(
            text = stringResource(R.string.settings_support_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AppButton(
            onClick = { context.startActivity(supportChooserIntent(subject, report, chooser)) },
            modifier = Modifier.padding(top = AppDimens.Space12).testTag("settings_support_action")
        ) { Text(stringResource(R.string.settings_support_action)) }
    }
}

/** The one support-report share intent, built from already-resolved strings by both callers. */
internal fun supportChooserIntent(subject: String, report: String, chooser: String): Intent {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, report)
    }
    return Intent.createChooser(send, chooser)
}

/**
 * Settings -> Advanced: the troubleshooting detail the player-facing cards shelter — the
 * dataset download log and the integrity detail (findings, signer, hardening lanes, re-run).
 * The summary surfaces stay where they are: this is their detail, not their replacement. The
 * DATASETS card keeps the update controls and the SECURITY & INTEGRITY card keeps the verdict
 * and its build-finding warning above the fold; Advanced is where a player who was told to
 * "send the log" or check the signer actually finds those things. Rendered for every
 * signed-in state, like the security summary it details — neither needs dataset approval.
 */
@Composable
internal fun SettingsAdvancedSection(
    report: IntegrityReport?,
    running: Boolean,
    onRunAgain: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    CollapsibleSettingsCard(
        title = stringResource(R.string.settings_advanced_title),
        subtitle = stringResource(R.string.settings_advanced_subtitle),
        icon = AppIcons.Sliders,
        tint = AppTheme.colors.info,
        expanded = expanded,
        onToggle = { expanded = !expanded },
        testTag = "settings_advanced_card",
        toggleTestTag = "settings_advanced_toggle"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
            DatasetDownloadLogSection()

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = stringResource(R.string.settings_advanced_integrity_detail),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SecurityDetails(report = report, running = running, onRunAgain = onRunAgain)
        }
    }
}

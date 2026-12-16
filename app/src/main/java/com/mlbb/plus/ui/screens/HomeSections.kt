package com.mlbb.plus.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.BackgroundStartSettings
import com.mlbb.plus.ui.rememberIgnoringBatteryOptimizations
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppExposedDropdown
import com.mlbb.plus.ui.components.AppOutlinedButton
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.SectionHeader
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.GuideTimelineStep
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.HeroPick
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons

/**
 * Feature-private sections of the Home screen, split out of `HomeScreen.kt`.
 *
 * The screen keeps its guide/role state, the role-and-playstyle selectors and the section order;
 * these are the panels they render: the role briefing, its pick chips, the mechanics card and the
 * dropdown the narrow-width selector layout uses. They are `internal` rather than `private` so
 * tests in this package can render one panel against injected guide data.
 */

@Composable
internal fun HomeRoleDropdown(
    labelRes: Int,
    selectedOption: String,
    options: List<String>,
    displayFor: (String) -> String,
    onSelect: (String) -> Unit,
    modifier: Modifier,
    testTag: String
) {
    AppExposedDropdown(
        label = stringResource(labelRes),
        selectedOption = selectedOption,
        options = options,
        displayFor = displayFor,
        onSelect = onSelect,
        modifier = modifier,
        fieldModifier = Modifier.testTag(testTag)
    )
}

@Composable
internal fun RolePanel(
    selectedRole: String,
    selectedRoleType: String,
    roles: List<String>,
    typeIds: List<String>,
    guide: GuideFile?,
    guideType: GuideType?,
    patchVersion: String,
    heroesById: Map<Int, Hero>,
    onRoleChange: (String) -> Unit,
    onRoleTypeChange: (String) -> Unit,
    overlayGranted: Boolean,
    overlayRunning: Boolean,
    onBackgroundStartReturned: () -> Unit,
    onHeroClick: (Int) -> Unit,
    onOpenDataStatus: () -> Unit = {}
) {
    val ext = AppTheme.colors
    val context = LocalContext.current
    // Resume-reactive: recomputes when the player returns from the settings screen.
    val batteryUnrestricted = rememberIgnoringBatteryOptimizations()
    // Fires when the player returns from the autostart / battery settings screen that the
    // background-start button below opens (registerForActivityResult contract).
    val backgroundStartLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { onBackgroundStartReturned() }
    val livePatch = patchVersion
    val guideStale = guide != null && guide.patch.isNotBlank() &&
        guide.patch.substringBefore("-") != livePatch

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.CardLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Brand-gradient accent strip: gold fading out to the right.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier.padding(AppDimens.Space16),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10)
                ) {
                    AppIcon(
                        icon = AppIcons.ShieldHalved,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        size = AppDimens.IconSize
                    )
                    Text(
                        text = stringResource(R.string.home_role_guide, selectedRole),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    AppStatusBadge(
                        text = if (overlayGranted) "PERMISSION ON" else "SETUP NEEDED",
                        color = if (overlayGranted) ext.success else ext.warning,
                        leadingIcon = if (overlayGranted) AppIcons.CircleCheck else AppIcons.TriangleExclamation
                    )
                }

                if (guide == null) {
                    Text(
                        text = stringResource(R.string.home_missing_guide, selectedRole.lowercase()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                    ) {
                        AppStatusBadge(
                            text = if (guideStale) {
                                stringResource(R.string.home_guide_stale_badge, guide.patch, livePatch)
                            } else {
                                stringResource(R.string.home_guide_patch_badge, guide.patch.ifBlank { livePatch })
                            },
                            color = if (guideStale) ext.warning else ext.success,
                            leadingIcon = if (guideStale) AppIcons.TriangleExclamation else AppIcons.CircleCheck
                        )
                        AppStatusBadge(
                            text = stringResource(R.string.home_guide_types, guide.types.size),
                            color = ext.info,
                            leadingIcon = AppIcons.LayerGroup
                        )
                        AppStatusBadge(
                            text = stringResource(R.string.home_guide_steps, guide.stepCount),
                            color = MaterialTheme.colorScheme.secondary,
                            leadingIcon = AppIcons.ListCheck
                        )
                        if (guide.updated.isNotBlank()) {
                            AppStatusBadge(
                                stringResource(R.string.home_guide_updated, guide.updated),
                                MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                HomeRoleSelectors(
                    selectedRole = selectedRole,
                    selectedRoleType = selectedRoleType,
                    roles = roles,
                    typeIds = typeIds,
                    typeLabelFor = { guide?.type(it)?.shortLabel ?: it },
                    onRoleChange = onRoleChange,
                    onRoleTypeChange = onRoleTypeChange
                )

                if (guideType != null) {
                    if (guideType.blurb.isNotBlank()) {
                        Text(
                            text = guideType.blurb,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (guideType.playstyle.isNotBlank()) {
                        Text(
                            text = guideType.playstyle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    GuideTypeBriefing(
                        guideType = guideType,
                        heroesById = heroesById,
                        onHeroClick = onHeroClick,
                        onOpenDataStatus = onOpenDataStatus
                    )
                }

                GuideTimelineSection(guide = guide, guideType = guideType)

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                    ) {
                        AppIcon(
                            icon = if (overlayGranted) AppIcons.CircleCheck else AppIcons.CircleInfo,
                            contentDescription = null,
                            tint = if (overlayGranted) ext.success else ext.warning,
                            size = 16.dp
                        )
                        Text(
                            text = if (overlayGranted) {
                                "The floating guide is allowed to appear over your game."
                            } else {
                                "To show the floating guide, tap Enable Widget and allow ‘Display over other apps’ in Android settings."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (overlayGranted) ext.success else ext.warning
                        )
                    }
                    // Background autostart / battery: vendor battery managers kill the overlay's
                    // foreground service unless the player allows it. Deep-link to the right
                    // screen (OEM autostart -> battery list -> app info, resolved via
                    // PackageManager in BackgroundStartSettings) — a settings redirect only,
                    // never the restricted REQUEST_IGNORE_BATTERY_OPTIMIZATIONS dialog.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                    ) {
                        AppIcon(
                            icon = if (batteryUnrestricted) AppIcons.CircleCheck else AppIcons.Bolt,
                            contentDescription = null,
                            tint = if (batteryUnrestricted) ext.success else ext.warning,
                            size = 16.dp
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                        ) {
                            Text(
                                text = if (batteryUnrestricted) {
                                    "Battery is unrestricted. If your phone also has a separate ‘Autostart’ switch (Xiaomi, Oppo, Vivo, Huawei, Samsung…), allow MLBB Plus there too."
                                } else {
                                    "To keep the floating guide running in the background, enable ‘Background autostart’ / ‘No battery restrictions’ for MLBB Plus, then return to this app."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (batteryUnrestricted) ext.success else ext.warning
                            )
                            AppOutlinedButton(
                                onClick = {
                                    val screen = BackgroundStartSettings.resolveBackgroundStart(context)
                                    runCatching { backgroundStartLauncher.launch(screen.intent) }
                                        .onFailure {
                                            // Last resort on exotic OEM builds that throw on start:
                                            // the app-info page is a system, always-exported screen.
                                            runCatching { context.startActivity(BackgroundStartSettings.appDetailsIntent(context)) }
                                        }
                                },
                                leadingIcon = AppIcons.Bolt
                            ) {
                                Text(stringResource(R.string.home_open_autostart_settings))
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                    ) {
                        AppIcon(
                            icon = if (overlayRunning) AppIcons.CircleFill else AppIcons.Circle,
                            contentDescription = null,
                            tint = if (overlayRunning) ext.success else MaterialTheme.colorScheme.onSurfaceVariant,
                            size = 10.dp
                        )
                        Text(
                            text = if (overlayRunning) "Overlay is currently running" else "Overlay is idle — ready to launch",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (overlayRunning) ext.success else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GuideTypeBriefing(
    guideType: GuideType,
    heroesById: Map<Int, Hero>,
    onHeroClick: (Int) -> Unit,
    onOpenDataStatus: () -> Unit = {}
) {
    val ext = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space10)) {
        if (guideType.winCondition.isNotBlank()) {
            BriefLine("WIN", guideType.winCondition, ext.success, AppIcons.Trophy)
        }
        if (guideType.loseCondition.isNotBlank()) {
            BriefLine("AVOID", guideType.loseCondition, MaterialTheme.colorScheme.error, AppIcons.CircleXmark)
        }

        if (guideType.heroes.isNotEmpty()) {
            // A chip whose guide note is blank falls back to the hero's tier, which is
            // provider data — so the pointer to the credit appears exactly when that
            // fallback is on screen, and not when every chip carries guide-authored text
            // (support/docs/main/links.md §4).
            val showsATier = guideType.heroes.any { pick ->
                pick.note.isBlank() && pick.heroId?.let { id -> heroesById[id] } != null
            }
            SectionHeader(title = "RECOMMENDED PICKS")
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
            ) {
                guideType.heroes.forEach { pick -> PickChip(pick, heroesById, onHeroClick) }
            }
            if (showsATier) {
                ApiSourceLink(
                    onOpenDataStatus = onOpenDataStatus,
                    modifier = Modifier.testTag("home_tier_api_source")
                )
            }
        }

        val loadout = buildList {
            if (guideType.blessing.isNotBlank()) add("Blessing" to guideType.blessing)
            if (guideType.emblem.isNotBlank()) add("Emblem" to guideType.emblem)
            if (guideType.battleSpells.isNotEmpty()) add("Spells" to guideType.battleSpells.joinToString(" • "))
            if (guideType.coreItems.isNotEmpty()) add("Core items" to guideType.coreItems.joinToString(" • "))
        }
        if (loadout.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppShapes.Card,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(AppDimens.Space12),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                ) {
                    loadout.forEach { (label, value) ->
                        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                            Text(
                                text = label.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BriefLine(label: String, text: String, color: Color, icon: ImageVector) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
        verticalAlignment = Alignment.Top
    ) {
        AppStatusBadge(text = label, color = color, leadingIcon = icon)
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun PickChip(
    pick: HeroPick,
    heroesById: Map<Int, Hero>,
    onHeroClick: (Int) -> Unit
) {
    val hero = pick.heroId?.let { heroesById[it] }
    Surface(
        modifier = Modifier
            .width(if (pick.note.isBlank()) 132.dp else 188.dp)
            .heightIn(min = AppDimens.TouchTargetMin)
            .clip(AppShapes.Card)
            .then(
                if (hero != null) {
                    Modifier
                        .clickable(role = Role.Button) { onHeroClick(hero.id) }
                        .testTag("home_pick_${hero.id}")
                } else {
                    Modifier
                }
            ),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(AppDimens.Space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            if (hero != null) {
                HeroImage(
                    hero = hero,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = pick.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (pick.note.isNotBlank()) {
                    Text(
                        text = pick.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (hero != null) {
                    Text(
                        text = stringResource(R.string.badge_hero_tier, hero.tier),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun MechanicsCard(guide: GuideFile, title: String) {
    var expanded by rememberSaveable(guide.role) { mutableStateOf(false) }

    AppCard(
        contentPadding = PaddingValues(0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    role = Role.Button
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
                .clickable { expanded = !expanded }
                .heightIn(min = 56.dp)
                .padding(horizontal = AppDimens.Space16, vertical = AppDimens.Space12)
                .testTag("home_mechanics_toggle"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (expanded) "Hide notes and rules"
                    else "${guide.mechanics.size} notes • ${guide.globalRules.size} rules of thumb",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AppIcon(
                icon = AppIcons.ChevronDown,
                contentDescription = if (expanded) "Collapse mechanics" else "Expand mechanics",
                tint = MaterialTheme.colorScheme.primary,
                size = AppDimens.IconSize
            )
        }

        // Instant disclosure, no expand animation: the content is a short list, the chevron
        // flip and the state description already communicate the change (platform Settings
        // apps disclose instantly, too).
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = AppDimens.Space16, end = AppDimens.Space16, bottom = AppDimens.Space16),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space10)
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                guide.mechanics.forEach { note ->
                    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                        Text(
                            text = note.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = note.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (guide.globalRules.isNotEmpty()) {
                    SectionHeader(title = "RULES OF THUMB")
                    guide.globalRules.forEach { rule ->
                        Text(
                            text = "• $rule",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

/**
 * The selected type's timeline as phase accordions, with a three-bullet TLDR on top.
 *
 * The steps were previously only rendered by the floating overlay; Home showed the briefing
 * (win/lose conditions, picks, loadout) but never the game-by-game plan behind it. Grouping is
 * over the published `phase` values in first-appearance order (the steps arrive sorted by start
 * time), and every line the accordions and the TLDR show is a selection over fields the guide
 * assets already carry — `decision`, `vision`, `checklist`, `dont`, the rules of thumb — so no
 * copy is authored here. A final accordion gathers every step's `dont` as the type's common
 * mistakes. Collapsed by default like the other disclosure cards; the choice is saveable and
 * keyed by role, type and phase so switching guides never leaks another type's open state.
 */
@Composable
internal fun GuideTimelineSection(guide: GuideFile?, guideType: GuideType?) {
    if (guideType == null || guideType.steps.isEmpty()) return
    val roleKey = guide?.role.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space10)) {
        SectionHeader(title = stringResource(R.string.home_guide_game_plan))

        val bullets = guideTldrBullets(guide, guideType)
        if (bullets.isNotEmpty()) {
            AppCard(modifier = Modifier.testTag("home_guide_tldr")) {
                Text(
                    text = stringResource(R.string.summary_tldr),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
                    bullets.forEach { bullet ->
                        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = bullet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        guideType.stepsByPhase().forEach { (phase, phaseSteps) ->
            val slug = guidePhaseSlug(phase)
            GuideAccordionCard(
                title = phase,
                subtitle = guidePhaseSubtitle(phaseSteps),
                cardTag = "home_guide_phase_$slug",
                toggleTag = "home_guide_phase_${slug}_toggle",
                bodyTag = "home_guide_phase_${slug}_body",
                stateKey = "$roleKey:${guideType.id}:$slug"
            ) {
                phaseSteps.forEach { step -> GuideStepRow(step) }
            }
        }

        val donts = guideType.steps.map { step -> step.dont.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (donts.isNotEmpty()) {
            GuideAccordionCard(
                title = stringResource(R.string.kb_common_mistakes),
                subtitle = pluralStringResource(R.plurals.home_guide_mistakes_count, donts.size, donts.size),
                cardTag = "home_guide_mistakes",
                toggleTag = "home_guide_mistakes_toggle",
                bodyTag = "home_guide_mistakes_body",
                stateKey = "$roleKey:${guideType.id}:mistakes"
            ) {
                donts.forEach { dont ->
                    Text(
                        text = stringResource(R.string.bullet_item, dont),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Steps grouped by their published phase, in first-appearance (timeline) order. */
internal fun GuideType.stepsByPhase(): List<Pair<String, List<GuideTimelineStep>>> {
    val grouped = LinkedHashMap<String, MutableList<GuideTimelineStep>>()
    steps.forEach { step ->
        val phase = step.phase.ifBlank { "Timeline" }
        grouped.getOrPut(phase) { mutableListOf() }.add(step)
    }
    return grouped.entries.map { entry -> entry.key to entry.value.toList() }
}

/** "Mid Game / Third Turtle" -> "mid_game_third_turtle", for stable test tags. */
internal fun guidePhaseSlug(phase: String): String =
    phase.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

/**
 * The TLDR is a selection, not authored copy: the first decision the timeline calls for, the
 * first vision priority, and the first rule of thumb, falling back to the first checklist item.
 * At most three bullets, de-duplicated; fewer when the guide carries fewer.
 */
internal fun guideTldrBullets(guide: GuideFile?, guideType: GuideType): List<String> {
    val steps = guideType.steps
    val candidates = listOf(
        steps.firstOrNull { step -> step.decision.isNotBlank() }?.decision,
        steps.firstOrNull { step -> step.vision.isNotBlank() }?.vision,
        guide?.globalRules?.firstOrNull(),
        steps.firstOrNull { step -> step.checklist.isNotEmpty() }?.checklist?.firstOrNull()
    )
    return candidates
        .filterNotNull()
        .map { text -> text.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(3)
}

/** "3 steps • 0:00-0:40 – 1:20-2:00" — the collapsed phase header's summary line. */
internal fun guidePhaseSubtitle(steps: List<GuideTimelineStep>): String {
    if (steps.isEmpty()) return ""
    val count = if (steps.size == 1) "1 step" else "${steps.size} steps"
    val first = steps.first().timeLabel.trim()
    val last = steps.last().timeLabel.trim()
    val range = when {
        first.isEmpty() -> ""
        last.isEmpty() || last == first -> first
        else -> "$first – $last"
    }
    return listOf(count, range).filter { it.isNotEmpty() }.joinToString(" • ")
}

/** One timeline step: clock, instruction, checklist, then the vision/decision/mistake lines. */
@Composable
private fun GuideStepRow(step: GuideTimelineStep) {
    val ext = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
        if (step.timeLabel.isNotBlank()) {
            Text(
                text = step.timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (step.description.isNotBlank()) {
            Text(
                text = step.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        step.checklist.forEach { item ->
            Text(
                text = stringResource(R.string.bullet_item, item),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        GuideStepLine(label = "VISION", text = step.vision, color = ext.info)
        GuideStepLine(label = "DECISION", text = step.decision, color = ext.success)
        GuideStepLine(label = "AVOID", text = step.dont, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun GuideStepLine(label: String, text: String, color: Color) {
    if (text.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * One disclosure card in the house pattern (MechanicsCard, SkillsCard): a full-width toggle row
 * with a rotating chevron and a spoken expanded state, the body composed only while open.
 */
@Composable
private fun GuideAccordionCard(
    title: String,
    subtitle: String,
    cardTag: String,
    toggleTag: String,
    bodyTag: String,
    stateKey: String,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(stateKey) { mutableStateOf(false) }
    AppCard(modifier = Modifier.testTag(cardTag)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    role = Role.Button
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
                .clickable { expanded = !expanded }
                .heightIn(min = AppDimens.TouchTargetMin)
                .testTag(toggleTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            AppIcon(
                icon = AppIcons.ChevronDown,
                contentDescription = stringResource(
                    if (expanded) R.string.action_collapse_named else R.string.action_expand_named,
                    title
                ),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppDimens.Space8)
                    .testTag(bodyTag),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                content()
            }
        }
    }
}

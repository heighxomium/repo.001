package com.mlbb.plus.ui.widgets

/*
 * The in-game roam widget: timer, objective tracker, enemy battle-spell cooldowns and the
 * role/type guide, plus the optional Voice Guide controls. The overlay engine lives in JetOverlay.kt.
 *
 * Roles: the header selector opens Role -> Type menus. The role loads
 * assets/<role>_guide.json; its type is one entry of that file's "roles" array. A role whose
 * file is missing or invalid still gets the timer, objective and spell tracker.
 * Schema and how to add a role: docs/main/overview.md ("What the widget reads").
 */

// Split by concern (every Kotlin file stays under 800 lines):
//   OverlayWidgets.kt     RoamGuideWidget, the card itself
//   WidgetLayout.kt       width + mini sizes, WidgetModeLayout
//   GuideModel.kt         guide JSON model, parsing, objective timers, toSpoken
//   EnemySpellTracker.kt  enemy spell tracker, lane helpers, picker
//   MiniSpellCluster.kt   mini mode's pentagon of lane circles
//   GuideControls.kt      OutlinedText, GuideControl
// These share one package, so a declaration used by more than one file is `internal`;
// a `private` top-level class must keep a name no other file in the package uses.

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mlbb.plus.R
import com.mlbb.plus.data.GameDataAssets
import com.mlbb.plus.tts.VoiceGuideManager
import com.mlbb.plus.ui.FloatingGuideSettings
import com.mlbb.plus.ui.model.GameData
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.theme.MLBBPlusColors
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.icons.AppIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal val GuideBackground = MLBBPlusColors.GithubBg.copy(alpha = 0.42f)
internal val GuideSurface = MLBBPlusColors.GithubCard.copy(alpha = 0.46f)
internal val GuideBorder = MLBBPlusColors.GithubBorder.copy(alpha = 0.48f)
private val GuideAccent = MLBBPlusColors.Blue
internal val GuideText = MLBBPlusColors.GithubText
internal val GuideMuted = MLBBPlusColors.GithubSecondary
private val GuideGold = MLBBPlusColors.Gold
internal val GuideRed = MLBBPlusColors.Red

/**
 * The roam guide card, in two rows.
 *
 * What it draws depends on [FloatingGuideSettings.widgetDisplayMode], read here as
 * [widgetModeLayout] and recomposed live through [FloatingGuideSettings.revision]:
 * **full** is the whole card described below, **simplified** is Row 1 alone (no −/+, no Row 2),
 * and **mini** swaps the card for [MiniSpellCluster] and starts the game clock by itself.
 *
 * Row 1, the header: < back to bubble | timer | role and plan (e.g. "E4") | turtle or lord
 * timer ("T 00:23") | guide + / - | voice On / Off | > spell tracker.
 *
 * The idle fade dims the card, the controls and the guide text, but the two timers (game
 * clock and objective) and the spell tracker cells never join it: they are the glanceable
 * readouts and always draw at full opacity.
 * The spell tracker is hidden by default. Opening it widens the card sideways to 70% of the screen;
 * it never makes the card taller.
 *
 * Row 2, the guide: the current step, shown while the guide is open (the + / - button).
 *
 * There are no voice transport controls. The coach reads each step once, automatically, when the
 * step begins, so there is nothing to replay, pause or skip.
 *
 * Width comes from [screenWidthDp] (the live overlay window), not from LocalConfiguration.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoamGuideWidget(
    role: String = "Roam",
    roleType: String = "",
    // Voice Guide coach. Null (the default) keeps previews and existing callers working,
    // and hides the On / Off control.
    voice: VoiceGuideManager? = null,
    // Width of the screen in dp. Defaults to the live overlay window (JetOverlay); tests pass a fixed value.
    screenWidthDp: Float = JetOverlay.screenWidthDp,
    spellsOpen: Boolean? = null,
    onSpellsOpenChange: (Boolean) -> Unit = {},
    // Collapse the whole guide back to the floating bubble. Handled by FloatingGuide
    // (it flips its own `expanded` flag); defaults to doing nothing for other callers.
    onCollapseToBubble: () -> Unit = {}
) {
    val context = LocalContext.current
    // The bubble reads the ring through LaneRing, so it must not outlive the widget that feeds it.
    DisposableEffect(Unit) {
        onDispose { LaneRing.publish(null) }
    }
    // Which of the three display modes Settings asks for. `revision` is snapshot state, so
    // flipping the mode in Settings recomposes this widget on the spot — the running game clock,
    // objective counts and spell cooldowns are hoisted below and survive the switch.
    val settingsRevision = FloatingGuideSettings.revision
    val displayMode = remember(settingsRevision, context) { FloatingGuideSettings.widgetDisplayMode(context) }
    val layout = remember(displayMode) { widgetModeLayout(displayMode) }

    // The catalogue revision. A downloaded update replaces the guide files, so the
    // guide cache is rebuilt when the data changes. The game clock, the objective
    // counters and the spell tracker keep their own state and are not affected.
    val dataRevision = GameData.revision
    // Dynamic roles: each role's JSON is parsed once and cached for the overlay's lifetime.
    val guideCache = remember(dataRevision) { HashMap<String, GuideData>() }
    val guideFor: (String) -> GuideData = { r -> guideCache.getOrPut(r) { loadGuide(context, r) } }
    // Which <role>_guide.json files actually exist (menu marks the missing ones).
    val assetNames = remember(context, dataRevision) { GameDataAssets.availableFiles(context) }
    // The launcher's role/type is only the START state; the in-widget selector changes it afterwards.
    val startRole = if (role in RoleTypes.roles) role else "Roam"
    var activeRole by remember { mutableStateOf(startRole) }
    var selectedPlanId by rememberSaveable { mutableStateOf(defaultPlanId(guideFor(startRole), roleType)) }
    LaunchedEffect(role, roleType) {
        // Re-launching from the app with another role/type re-targets the widget.
        activeRole = startRole
        selectedPlanId = defaultPlanId(guideFor(startRole), roleType)
    }
    LaunchedEffect(dataRevision) {
        // A downloaded update may have replaced the guide. Keep the chosen plan when
        // it still exists and fall back to the first one when it does not.
        val current = guideFor(activeRole)
        if (current.plans.none { it.id == selectedPlanId }) {
            selectedPlanId = defaultPlanId(current, selectedPlanId)
        }
    }
    val guide = guideFor(activeRole)
    val plans = guide.plans
    var elapsedSeconds by rememberSaveable { mutableIntStateOf(0) }
    var isRunning by rememberSaveable { mutableStateOf(false) }
    // Selector menu: 0 = closed, 1 = role list, 2 = type list for pendingRole.
    var menuStage by remember { mutableIntStateOf(0) }
    var pendingRole by remember { mutableStateOf(startRole) }
    // Row 2 (the guide) is open by default. The + / - button folds it. In simplified there is
    // no Row 2 at all, so the fold is skipped whatever the flag says (see widgetModeLayout).
    var guideOpen by rememberSaveable { mutableStateOf(true) }
    val guideRowVisible = layout.showsGuideRow && guideOpen
    var localSpellsOpen by rememberSaveable { mutableStateOf(false) }
    val trackerOpen = spellsOpen ?: localSpellsOpen
    // Enemy battle-spell cooldowns. The list lives here, not inside the tracker, so the card's
    // tracker and mini's lane cluster share one set of taps, and so switching display mode in
    // mid-game keeps every cooldown already running.
    val availableSpells = if (guide.spells.isEmpty()) fallbackSpells else guide.spells
    var trackedSpells by rememberSaveable(stateSaver = trackedSpellsSaver) {
        mutableStateOf(initialTrackedSpells(availableSpells, guide.spellDefaults))
    }
    var turtleSlain by rememberSaveable { mutableIntStateOf(0) }
    var lordSlain by rememberSaveable { mutableIntStateOf(0) }
    var lastSlainAt by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastSlainWasLord by rememberSaveable { mutableStateOf(false) }
    var previousObjective by remember { mutableStateOf<ObjectiveSnapshot?>(null) }

    // idle fade. Any touch on the overlay window bumps JetOverlay.touchTick;
    // we wake, then fade again after the idle delay. snapshotFlow reads the tick
    // outside composition so drags don't recompose the widget.
    var awake by remember { mutableStateOf(true) }
    val guideRowVisibleNow by rememberUpdatedState(guideRowVisible)
    val menuOpenNow by rememberUpdatedState(menuStage != 0)
    LaunchedEffect(Unit) {
        snapshotFlow { JetOverlay.touchTick.longValue }.collectLatest {
            awake = true
            delay(if (guideRowVisibleNow) EXPANDED_IDLE_MS else IDLE_FADE_MS)
            if (!menuOpenNow) awake = false
        }
    }
    // Menus are separate windows (touches in them never reach the overlay), so wake on
    // open and again on close to restart the idle timer.
    LaunchedEffect(menuStage) { JetOverlay.wake() }
    val fadeAlpha by animateFloatAsState(
        targetValue = if (awake) 1f else IDLE_ALPHA,
        animationSpec = tween(durationMillis = if (awake) 150 else 900),
        label = "idleFade"
    )

    // Width: compact while the spell tracker is hidden, 70% of the screen once it is open.
    // Only the width changes; the card height depends on the guide row alone.
    val expandedWidth = landscapeWidgetWidthDp(screenWidthDp)
    val compactWidth = minOf(HEADER_COMPACT_WIDTH_DP, expandedWidth)
    val cardWidth by animateDpAsState(
        targetValue = (if (trackerOpen) expandedWidth else compactWidth).dp,
        animationSpec = tween(durationMillis = 180),
        label = "cardWidth"
    )

    val selectedPlan = plans.firstOrNull { it.id == selectedPlanId } ?: plans.firstOrNull()
    // Plan number is 1-based within the role: "E4" is EXP, plan 4.
    val planNumber = selectedPlan?.let { plans.indexOf(it) + 1 } ?: 1
    val selectorLabel = "${roleLetter(activeRole)}$planNumber ▾"
    LaunchedEffect(isRunning) {
        while (isRunning) {
            delay(1_000L)
            if (elapsedSeconds < GAME_CLOCK_MAX_SECONDS) elapsedSeconds += 1 else isRunning = false
        }
    }
    // Mini has no timer cell to tap, so the clock starts when the widget opens: that is what
    // keeps the enemy spell cooldowns counting down while only the lane circles are on screen —
    // and while the widget is collapsed back to the bubble, since this composable stays
    // composed across a collapse. Nothing stops it: leaving mini is enough to reach the timer.
    LaunchedEffect(layout.autoStartsTimer) {
        if (layout.autoStartsTimer && !isRunning && elapsedSeconds < GAME_CLOCK_MAX_SECONDS) {
            isRunning = true
        }
    }

    // The step index drives both the displayed step and the auto-speak key.
    // Semantics: first step whose window contains the clock, else the last one.
    val currentStepIndex = selectedPlan?.steps?.indexOfFirst {
        elapsedSeconds >= it.startSeconds && elapsedSeconds < it.endSeconds
    }?.takeIf { it >= 0 } ?: (selectedPlan?.steps?.lastIndex ?: -1)
    val currentStep = selectedPlan?.steps?.getOrNull(currentStepIndex)
    val hasGuide = selectedPlan != null && currentStep != null

    // ---------------- Voice Guide (floating TTS coach) ----------------
    // Inert unless the service handed us a manager AND the player switched the feature on.
    // `voice` is null until the overlay host attaches a manager (and in previews), so
    // voiceOn proves both voiceState and voice are non-null.
    val voiceState = voice?.state
    val voiceOn = voiceState?.enabled == true
    val spokenSteps = remember(selectedPlan) {
        selectedPlan?.steps?.mapIndexed { index, step -> step.toSpoken(selectedPlan.id, index) }
            ?: emptyList()
    }
    val currentSpoken = spokenSteps.getOrNull(currentStepIndex)
    val coachIsSpeakingThisStep = voiceOn &&
        voiceState.phase == VoiceGuideManager.Phase.SPEAKING &&
        voiceState.speakingKey == currentSpoken?.key
    // Auto-speak once per step change. The key carries the plan id, the index
    // and the start time, so a recomposition or a 1 Hz clock tick cannot
    // re-trigger it, and switching plan or role always does.
    LaunchedEffect(currentSpoken?.key) {
        val step = currentSpoken ?: return@LaunchedEffect
        // Always register, even while the feature is off: the notification's
        // Play action then has a current step the moment the player turns it on.
        voice?.setCurrentStep(step)
        if (voiceOn) voice.onStepAdvanced(step)
    }

    val objective = computeObjective(elapsedSeconds, turtleSlain, lordSlain, lastSlainAt, lastSlainWasLord, guide.timers)
    val isTurtle = objective.type == ObjectiveType.TURTLE
    // "T 00:23" counts down to the turtle; "T UP" while it is alive (tap to mark it slain).
    val objectiveLetter = if (isTurtle) "T" else "L"
    val objectiveText = if (objective.isAlive) {
        "$objectiveLetter UP"
    } else {
        "$objectiveLetter ${formatGameTime(objective.secondsUntil)}"
    }
    // muted unless the objective is up or about to be. Gold/red now MEAN something.
    val urgent = objective.isAlive || objective.secondsUntil <= URGENT_SECONDS
    val objectiveColor = when {
        !urgent -> GuideMuted
        isTurtle -> GuideGold
        else -> GuideRed
    }
    // One gentle wake when the objective becomes urgent (not a constant glow).
    LaunchedEffect(objective.type, objective.count, urgent) {
        if (urgent) JetOverlay.wake()
    }
    // The step's own objective_contest is written for that moment of the game ("Second Turtle"),
    // so prefer it when the step is about the objective that is up. Otherwise use the role template.
    val stepAboutObjective = currentStep != null && currentStep.phase.contains(objective.label, ignoreCase = true)
    val contestText = (if (stepAboutObjective) currentStep.objectiveContest else null).takeUnless { it.isNullOrBlank() }
        ?: if (isTurtle) selectedPlan?.turtleContest.orEmpty() else selectedPlan?.lordContest.orEmpty()
    // The slain label names the LAST slain objective, not the next one.
    val objectiveDescription = if (!hasGuide) {
        "No guide data for $activeRole (${guideAssetFor(activeRole)} missing or invalid). " +
            "Timer, objective and spells still work."
    } else when {
        objective.isAlive -> contestText
        // countdown lives in the pill; no per-second text churn
        lastSlainAt != null -> "${if (lastSlainWasLord) "Lord" else "Turtle"} slain. " +
            "Next: ${objective.label}. Push, farm, or reset."
        else -> currentStep.description
    }
    // Width is set by spellsOpen only (see cardWidth above), not by the text length.
    // Step progress for timer background. Fixed value, no fillMaxHeight.
    val stepProgress = if (currentStep != null) {
        val span = (currentStep.endSeconds - currentStep.startSeconds).coerceAtLeast(1)
        ((elapsedSeconds - currentStep.startSeconds).toFloat() / span).coerceIn(0f, 1f)
    } else 0f

    // ---- Mini mode: the lane cluster in place of the card ----
    // Everything above — the game clock, the objective countdown, the shared cooldown list and
    // the voice coach — keeps running; only the pixels change. Returning early means the card is
    // never composed in mini, which is the point of the mode.
    if (layout.showsMiniCluster) {
        // The bubble out there is the rest state of this widget, so it gets the same countdowns:
        // one snapshot, rebuilt whenever a tap or a tick changes them. A publication rather than a
        // move, so RoamGuideWidget stays the single owner of `trackedSpells` (see LaneRing).
        val ringSnapshot = remember(trackedSpells, elapsedSeconds, availableSpells) {
            LaneRingSnapshot(laneRingSectors(availableSpells, trackedSpells, elapsedSeconds))
        }
        SideEffect { LaneRing.publish(ringSnapshot) }
        MiniSpellCluster(
            elapsedSeconds = elapsedSeconds,
            availableSpells = availableSpells,
            trackedSpells = trackedSpells,
            onTrackedSpellsChange = { trackedSpells = it },
            fadeAlpha = fadeAlpha,
            returnLabel = stringResource(R.string.guide_mini_return),
            onSpellUsed = { spellName, cooldownSeconds ->
                if (voiceOn) voice?.announceSpell(spellName, cooldownSeconds)
            },
            onReturnToBubble = onCollapseToBubble
        )
        return
    }
    // Card modes: the bubble goes back to being a plain shield, and the ring stops being painted.
    SideEffect { LaneRing.publish(null) }

    // Gap between the two widgets = exactly 1 physical pixel.
    // 1.dp is NOT 1px (at 3x density 1.dp = 3px), so convert 1px -> dp.
    val onePx = with(LocalDensity.current) { 1.toDp() }
    // The idle fade is applied per element from here on, not to this column: the two timers
    // and the spell cells must stay at full opacity while everything else dims (IDLE_ALPHA).
    Column(
        modifier = Modifier.width(cardWidth),
        verticalArrangement = Arrangement.spacedBy(onePx)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("overlay_card")
                .clip(RoundedCornerShape(12.dp))
                // The card chrome still fades when idle, but as colour alphas rather
                // than a layer alpha: a layer here would dim the timers and the spell
                // cells along with it, and those must stay at full opacity.
                .background(GuideBackground.copy(alpha = GuideBackground.alpha * fadeAlpha))
                .border(1.dp, GuideBorder.copy(alpha = GuideBorder.alpha * fadeAlpha), RoundedCornerShape(12.dp))
                .animateContentSize(animationSpec = tween(durationMillis = 180))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // ---- Row 1: the header ----
            // Fixed-width controls must fit the compact 360dp card's 344dp content area
            // (311dp of children + gaps today); the trailing spacer absorbs the slack and
            // keeps the 42dp accent spell toggle pinned to the right edge.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("overlay_header"),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // <: collapse the guide back to the floating bubble (chevron).
                // Parked beside the game timer, ahead of the role selector: | < | 00:01 | R2 | ...
                GuideControl(
                    "",
                    GuideMuted,
                    Modifier
                        .width(24.dp)
                        .testTag("overlay_collapse_button")
                        .graphicsLayer { alpha = fadeAlpha },
                    icon = AppIcons.ChevronLeft,
                    compact = true,
                    contentDescription = "Collapse the guide to the floating bubble",
                    onClick = onCollapseToBubble
                )

                // Timer: tap to start or pause the game clock. Always active: the game clock
                // never joins the idle fade, so it stays readable while everything else dims.
                val timerProgressWidth by animateFloatAsState(
                    targetValue = stepProgress,
                    animationSpec = tween(durationMillis = 250),
                    label = "timerProgress"
                )
                Box(
                    modifier = Modifier
                        .width(58.dp)
                        .height(26.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(GuideSurface)
                        .border(
                            1.dp,
                            if (isRunning) GuideAccent.copy(alpha = 0.65f) else GuideBorder,
                            RoundedCornerShape(9.dp)
                        )
                        .clickable { isRunning = !isRunning && elapsedSeconds < GAME_CLOCK_MAX_SECONDS }
                        .semantics { contentDescription = "Start or pause timer" }
                        .testTag("overlay_timer_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(timerProgressWidth)
                            .height(26.dp)
                            .background(GuideAccent.copy(alpha = 0.28f))
                            .align(Alignment.CenterStart)
                    )
                    OutlinedText(
                        text = formatGameTime(elapsedSeconds),
                        color = if (isRunning) GuideText else GuideMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }

                // Role and plan: "R1" roam plan 1, "E4" EXP plan 4. Tap to change.
                Box(
                    modifier = Modifier
                        .width(54.dp)
                        .graphicsLayer { alpha = fadeAlpha }
                ) {
                    GuideControl(
                        selectorLabel,
                        if (hasGuide) GuideAccent else GuideMuted,
                        Modifier
                            .fillMaxWidth()
                            .testTag("overlay_role_selector"),
                        maxLines = 1,
                        fontSize = 10.sp,
                        contentDescription = "Change role and plan: $activeRole ${selectedPlan?.label.orEmpty()}",
                        compact = true,
                        onClick = { menuStage = 1 }
                    )
                    DropdownMenu(
                        expanded = menuStage != 0,
                        onDismissRequest = { menuStage = 0 }
                    ) {
                        if (menuStage == 1) {
                            RoleTypes.roles.forEach { r ->
                                val hasFile = guideAssetFor(r) in assetNames
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (r == activeRole) {
                                                AppIcon(AppIcons.Check, contentDescription = null, tint = GuideAccent, size = 12.dp)
                                            }
                                            Text(
                                                text = r + (if (hasFile) "" else " · no guide"),
                                                color = if (hasFile) GuideText else GuideMuted,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    },
                                    onClick = {
                                        if (guideFor(r).plans.isEmpty()) {
                                            activeRole = r
                                            selectedPlanId = ""
                                            menuStage = 0
                                        } else {
                                            pendingRole = r
                                            menuStage = 2
                                        }
                                    }
                                )
                            }
                        } else if (menuStage == 2) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "‹ $pendingRole · pick plan",
                                        color = GuideMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                },
                                onClick = { menuStage = 1 }
                            )
                            guideFor(pendingRole).plans.forEach { plan ->
                                val isCurrent = pendingRole == activeRole && plan.id == selectedPlan?.id
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (isCurrent) {
                                                AppIcon(AppIcons.Check, contentDescription = null, tint = GuideAccent, size = 12.dp)
                                            }
                                            Text(
                                                text = plan.label,
                                                color = GuideText,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    },
                                    onClick = {
                                        activeRole = pendingRole
                                        selectedPlanId = plan.id
                                        menuStage = 0
                                    }
                                )
                            }
                        }
                    }
                }

                // Turtle or lord timer. Tap while it is up to mark it slain. Always active:
                // like the game clock, the objective countdown never joins the idle fade.
                val animatedObjColor by animateColorAsState(
                    targetValue = objectiveColor,
                    animationSpec = tween(durationMillis = 220),
                    label = "objectiveColor"
                )
                GuideControl(
                    objectiveText,
                    animatedObjColor,
                    modifier = Modifier
                        .width(56.dp)
                        .testTag("overlay_objective_button"),
                    background = animatedObjColor.copy(alpha = if (objective.isAlive) 0.24f else if (urgent) 0.16f else 0.08f),
                    borderColor = animatedObjColor.copy(alpha = if (urgent) 0.72f else 0.35f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    compact = true,
                    onClick = {
                        if (objective.isAlive) {
                            previousObjective = ObjectiveSnapshot(
                                turtleSlain,
                                lordSlain,
                                lastSlainAt,
                                lastSlainWasLord
                            )
                            lastSlainWasLord = !isTurtle
                            if (isTurtle) turtleSlain += 1 else lordSlain += 1
                            lastSlainAt = elapsedSeconds
                        }
                    },
                    contentDescription = if (objective.isAlive) {
                        "Mark ${objective.label} as slain"
                    } else {
                        "${objective.label} in ${formatGameTime(objective.secondsUntil)}"
                    }
                )

                // + / -: fold or open the guide (row 2). Simplified has no Row 2, so it has no
                // fold either — nothing here would know how to reopen a row that never exists.
                if (layout.showsGuideFold) {
                    GuideControl(
                        if (guideOpen) "−" else "+",
                        GuideMuted,
                        modifier = Modifier
                            .width(24.dp)
                            .testTag("overlay_guide_toggle")
                            .graphicsLayer { alpha = fadeAlpha },
                        fontSize = 14.sp,
                        compact = true,
                        contentDescription = if (guideOpen) "Collapse the guide" else "Expand the guide"
                    ) {
                        guideOpen = !guideOpen
                    }
                }

                // Voice mode On / Off. Turning it on downloads the selected voice once, as before.
                // Mini drops the control, not the feature: the global setting still speaks.
                if (voice != null && layout.showsVoiceControl) {
                    GuideControl(
                        if (voiceOn) "On" else "Off",
                        if (voiceOn) GuideAccent else GuideMuted,
                        Modifier
                            .width(32.dp)
                            .testTag("overlay_voice_toggle")
                            .graphicsLayer { alpha = fadeAlpha },
                        fontSize = 10.sp,
                        compact = true,
                        contentDescription = if (voiceOn) {
                            "Voice guide is on. Tap to turn it off."
                        } else {
                            "Voice guide is off. Tap to turn it on."
                        }
                    ) {
                        voice.setEnabled(!voiceOn)
                    }
                }

                // x exit is gone: the bubble is dismissed by dragging it onto the trash
                // target at the bottom of the screen (see FloatingGuide / JetOverlay).

                // Spell tracker. It stays composed while hidden, so its cooldowns survive
                // the toggle; only its slot is zero-width while closed. The cells are the
                // other always-active readout: they never join the idle fade.
                Box(
                    modifier = (if (trackerOpen) Modifier.weight(1f) else Modifier.width(0.dp))
                        .clipToBounds()
                ) {
                    EnemySpellTrackerWidget(
                        elapsedSeconds = elapsedSeconds,
                        spells = availableSpells,
                        trackedSpells = trackedSpells,
                        onTrackedSpellsChange = { trackedSpells = it },
                        onSpellUsed = { spellName, cooldownSeconds ->
                            if (voiceOn) voice.announceSpell(spellName, cooldownSeconds)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // While the tracker is closed its slot collapses, so this spacer takes the
                // slack and keeps the spell toggle pinned to the card's right edge.
                if (!trackerOpen) {
                    Spacer(modifier = Modifier.weight(1f))
                }

                // Chevron opens the spell tracker, the other way closes it. This is the
                // card's one accent-tinted pill so the expand affordance is obvious at a
                // glance, and it is 42dp wide so it is easy to hit with a thumb. Stays
                // compact so the header row height (and folded card height) is unchanged.
                GuideControl(
                    "",
                    GuideAccent,
                    Modifier
                        .width(42.dp)
                        .testTag("overlay_spell_toggle")
                        .graphicsLayer { alpha = fadeAlpha },
                    icon = if (trackerOpen) AppIcons.ChevronLeft else AppIcons.ChevronRight,
                    iconSize = 15.dp,
                    background = GuideAccent.copy(alpha = if (trackerOpen) 0.12f else 0.18f),
                    borderColor = GuideAccent.copy(alpha = 0.55f),
                    compact = true,
                    contentDescription = if (trackerOpen) "Hide spell tracker" else "Show spell tracker"
                ) {
                    localSpellsOpen = !trackerOpen
                    onSpellsOpenChange(!trackerOpen)
                }
            }

            // ---- Row 2: the guide (open by default; the + / - button folds it) ----
            // The whole row joins the idle fade; only the header's timers and spell cells
            // stay lit (see Row 1). Simplified never renders it at all (see widgetModeLayout).
            if (guideRowVisible) {
                if (objectiveDescription.isNotBlank()) {
                    OutlinedText(
                        text = objectiveDescription,
                        color = if (coachIsSpeakingThisStep) GuideGold else GuideText,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("overlay_guide_text")
                            .graphicsLayer { alpha = fadeAlpha }
                    )
                }
                // Clock corrections, kept small and only while the guide is open.
                FlowRow(
                    modifier = Modifier
                        .graphicsLayer { alpha = fadeAlpha }
                        .testTag("overlay_clock_row"),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    GuideControl("−10s", GuideMuted, compact = true) {
                        elapsedSeconds = (elapsedSeconds - 10).coerceAtLeast(0)
                    }
                    GuideControl("+10s", GuideMuted, compact = true) {
                        elapsedSeconds = (elapsedSeconds + 10).coerceAtMost(GAME_CLOCK_MAX_SECONDS)
                    }
                    GuideControl("Reset", GuideMuted, compact = true) {
                        elapsedSeconds = 0
                        isRunning = false
                        turtleSlain = 0
                        lordSlain = 0
                        lastSlainAt = null
                        lastSlainWasLord = false
                        previousObjective = null
                    }
                    if (previousObjective != null) {
                        GuideControl("Undo slain", GuideGold, compact = true, onClick = {
                            previousObjective?.let { snapshot ->
                                turtleSlain = snapshot.turtleSlain
                                lordSlain = snapshot.lordSlain
                                lastSlainAt = snapshot.lastSlainAt
                                lastSlainWasLord = snapshot.lastSlainWasLord
                            }
                            previousObjective = null
                        })
                    }
                }
            }
        }
    }
}

/** Role letter used in the selector: R, J, M, G or E. */
private fun roleLetter(role: String): String = when (role) {
    "Roam" -> "R"
    "Jungle" -> "J"
    "Mid" -> "M"
    "Gold" -> "G"
    "EXP" -> "E"
    else -> role.take(1).uppercase()
}

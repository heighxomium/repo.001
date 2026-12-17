package com.mlbb.plus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.appDividerColor
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideTimelineStep
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import java.util.Locale

/**
 * In-match timeline, role mechanics, and shared disclosure primitive split out of `HomeSections.kt`
 * so the plan/setup/overview sections and the timeline reference stay independently readable.
 */

/** Mechanics notes and the guide-wide rules of thumb, behind the same accordion as the phases. */
@Composable
internal fun MechanicsCard(guide: GuideFile, role: String, livePatch: String) {
    val patch = guide.patch.substringBefore("-").ifBlank { livePatch }
    HomeDisclosureCard(
        title = stringResource(R.string.home_mechanics_title, role.lowercase(Locale.ROOT)),
        subtitle = stringResource(R.string.home_plan_patch, patch),
        cardTag = "home_mechanics",
        toggleTag = "home_mechanics_toggle",
        bodyTag = "home_mechanics_body",
        stateKey = guide.role,
        headerMinHeight = 56.dp
    ) {
        guide.mechanics.forEach { note ->
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = note.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = note.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
                )
            }
        }
        if (guide.globalRules.isNotEmpty()) {
            HomeSubheading(stringResource(R.string.home_rules_title))
            guide.globalRules.forEach { rule ->
                Text(
                    text = stringResource(R.string.bullet_item, rule),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
                )
            }
        }
    }
}

internal fun hasHomeStrategy(guide: GuideFile?, guideType: GuideType?): Boolean =
    guideType?.steps?.isNotEmpty() == true ||
        guide?.let { it.mechanics.isNotEmpty() || it.globalRules.isNotEmpty() } == true

/**
 * One optional entry point for the longer in-game reference. The collapsed Home view stays focused
 * on choosing a role and launching; experienced players can open this for the timeline and notes.
 */
@Composable
internal fun HomeStrategyDisclosure(
    guide: GuideFile?,
    guideType: GuideType?,
    role: String,
    livePatch: String
) {
    val hasTimeline = guideType?.steps?.isNotEmpty() == true
    val hasMechanics = guide?.let { it.mechanics.isNotEmpty() || it.globalRules.isNotEmpty() } == true
    if (!hasHomeStrategy(guide, guideType)) return

    HomeDisclosureCard(
        title = stringResource(R.string.home_strategy_title),
        subtitle = stringResource(R.string.home_strategy_subtitle),
        cardTag = "home_strategy_details",
        toggleTag = "home_strategy_details_toggle",
        bodyTag = "home_strategy_details_body",
        stateKey = "strategy:${guide?.role.orEmpty()}:${guideType?.id.orEmpty()}",
        headerMinHeight = 56.dp
    ) {
        if (hasTimeline) GuideTimelineSection(guide = guide, guideType = guideType)
        if (hasMechanics && guide != null) {
            MechanicsCard(guide = guide, role = role, livePatch = livePatch)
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
 * mistakes. Collapsed by default like the other disclosure cards — the headers carry the phase
 * name, its clock range and its step count, so the collapsed column is a readable outline; the
 * choice is saveable and keyed by role, type and phase so switching guides never leaks another
 * type's open state.
 */
@Composable
internal fun GuideTimelineSection(guide: GuideFile?, guideType: GuideType?) {
    if (guideType == null || guideType.steps.isEmpty()) return
    val roleKey = guide?.role.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
        HomeSectionTitle(
            titleRes = R.string.home_guide_game_plan,
            trailing = pluralStringResource(R.plurals.home_phase_steps, guideType.steps.size, guideType.steps.size)
        )

        val bullets = guideTldrBullets(guide, guideType)
        if (bullets.isNotEmpty()) {
            // The "if you read one thing" surface: a filled container, no border, so it is
            // distinguishable from the accordions below by weight rather than by another outline.
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_guide_tldr"),
                shape = AppShapes.Card,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Column(
                    modifier = Modifier.padding(AppDimens.Space16),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                ) {
                    Text(
                        text = stringResource(R.string.summary_tldr),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    // Glyph and text stay separate nodes: the bullet is decoration, the bullet
                    // text is the sentence a reader (and a test) quotes back.
                    bullets.forEach { bullet ->
                        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = bullet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
                            )
                        }
                    }
                }
            }
        }

        guideType.stepsByPhase().forEach { (phase, phaseSteps) ->
            val slug = guidePhaseSlug(phase)
            HomeDisclosureCard(
                title = phase,
                subtitle = guidePhaseSubtitle(
                    phaseSteps,
                    pluralStringResource(R.plurals.home_phase_steps, phaseSteps.size, phaseSteps.size)
                ),
                cardTag = "home_guide_phase_$slug",
                toggleTag = "home_guide_phase_${slug}_toggle",
                bodyTag = "home_guide_phase_${slug}_body",
                stateKey = "$roleKey:${guideType.id}:$slug",
                marker = guidePhaseMarker(phaseSteps)
            ) {
                phaseSteps.forEach { step -> GuideStepRow(step) }
            }
        }

        val donts = guideType.steps.map { step -> step.dont.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (donts.isNotEmpty()) {
            HomeDisclosureCard(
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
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
internal fun guidePhaseSlug(phase: String): String = homeSlug(phase)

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

/**
 * The phase's start clock ("0:00") — the gutter marker that turns the collapsed accordion column
 * into a timeline. Empty when the steps carry no clock at all, in which case no gutter is drawn.
 */
internal fun guidePhaseMarker(steps: List<GuideTimelineStep>): String =
    steps.firstOrNull()?.timeLabel?.trim()?.substringBefore("-")?.trim().orEmpty()

/**
 * "3 steps • 0:00-0:40 – 1:20-2:00" — the collapsed phase header's summary line.
 *
 * `stepsLabel` is the localized plural ("3 steps"); when it is null the English form is built here,
 * which keeps this helper pure and its unit test unchanged.
 */
internal fun guidePhaseSubtitle(steps: List<GuideTimelineStep>, stepsLabel: String? = null): String {
    if (steps.isEmpty()) return ""
    val count = stepsLabel ?: if (steps.size == 1) "1 step" else "${steps.size} steps"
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
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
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
        GuideStepLine(labelRes = R.string.home_vision, text = step.vision, color = ext.info)
        GuideStepLine(labelRes = R.string.home_decision, text = step.decision, color = ext.success)
        GuideStepLine(
            labelRes = R.string.home_avoid,
            text = step.dont,
            color = MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun GuideStepLine(labelRes: Int, text: String, color: Color) {
    if (text.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = color
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** A section heading outside the cards: title, optional trailing count, spoken as a heading. */
@Composable
private fun HomeSectionTitle(titleRes: Int, trailing: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
    ) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Section heading inside an accordion body. */
@Composable
private fun HomeSubheading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() }
    )
}

/**
 * The house disclosure card, shared by the plan details, phase accordions and mechanics card.
 *
 * One focusable header row: the whole row is the target (≥48dp), the chevron is decorative
 * because the row already carries `stateDescription`, and the body animates open and closed with
 * the same duration the chevron rotates over, so the two cannot disagree. The state is keyed by
 * the caller so opening one guide never opens another's section.
 */
@Composable
internal fun HomeDisclosureCard(
    title: String,
    subtitle: String,
    cardTag: String,
    toggleTag: String,
    bodyTag: String,
    stateKey: String,
    marker: String? = null,
    headerMinHeight: Dp = AppDimens.TouchTargetMin,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(stateKey) { mutableStateOf(false) }
    val expandedText = stringResource(R.string.state_expanded)
    val collapsedText = stringResource(R.string.state_collapsed)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "chevron"
    )
    AppCard(modifier = Modifier.testTag(cardTag)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    role = Role.Button
                    stateDescription = if (expanded) expandedText else collapsedText
                }
                .clickable { expanded = !expanded }
                .heightIn(min = headerMinHeight)
                .testTag(toggleTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            if (marker != null) {
                Text(
                    text = marker,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // A gutter, not a fixed column: it grows with the text scale instead of
                    // clipping the clock (WCAG 1.4.4), and every phase shares the same left edge.
                    modifier = Modifier.widthIn(min = 44.dp)
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            AppIcon(
                icon = AppIcons.ChevronDown,
                // Decorative: the row already announces expanded/collapsed, and a described
                // chevron inside a merged clickable row would be announced twice.
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(chevronRotation)
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppDimens.Space8)
                    .testTag(bodyTag),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space12)
            ) {
                HorizontalDivider(color = appDividerColor())
                content()
            }
        }
    }
}

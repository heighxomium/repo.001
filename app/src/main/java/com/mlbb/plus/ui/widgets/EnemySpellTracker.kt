package com.mlbb.plus.ui.widgets

/* Enemy battle-spell tracker, lane helpers and the lane spell picker. See OverlayWidgets.kt for the file map. */

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mlbb.plus.R
import com.mlbb.plus.ui.theme.MLBBPlusColors
import com.mlbb.plus.ui.icons.AppIcons
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.mlbb.plus.ui.icons.AppIcon

internal val TrackerSurface = MLBBPlusColors.GithubCard.copy(alpha = 0.46f)
internal val TrackerSurfaceCooling = Color(0x663A2E0D)
internal val TrackerBorder = MLBBPlusColors.GithubBorder.copy(alpha = 0.50f)
internal val TrackerGold = MLBBPlusColors.Gold
private val TrackerMuted = MLBBPlusColors.GithubSecondary

internal data class TrackedSpell(val name: String, val cooldownSeconds: Int)
internal data class TrackedLaneSpell(
    val lane: String,
    val spell: TrackedSpell,
    val usedAtSeconds: Int? = null
)

// Save only Bundle-compatible primitives; the lane and spell data classes are not Parcelable.
internal val trackedSpellsSaver = listSaver<List<TrackedLaneSpell>, Any>(
    save = { lanes -> lanes.flatMap { listOf(it.lane, it.spell.name, it.spell.cooldownSeconds, it.usedAtSeconds ?: -1) } },
    restore = { values -> values.chunked(4).map { lane ->
        TrackedLaneSpell(lane[0] as String, TrackedSpell(lane[1] as String, lane[2] as Int),
            (lane[3] as Int).takeIf { it >= 0 })
    } }
)

// FALLBACK only: used when a guide file has no battle_spells block. The live values come from
// <role>_guide.json -> battle_spells.spells (Sprint went 100s -> 75s in 2.2.23; this table said 100).
internal val fallbackSpells = listOf(
    TrackedSpell("Aegis", 75),
    TrackedSpell("Arrival", 75),
    TrackedSpell("Execute", 90),
    TrackedSpell("Flicker", 120),
    TrackedSpell("Flameshot", 50),
    TrackedSpell("Inspire", 75),
    TrackedSpell("Petrify", 75),
    TrackedSpell("Purify", 90),
    TrackedSpell("Retribution", 35),
    TrackedSpell("Revitalize", 75),
    TrackedSpell("Sprint", 75),
    TrackedSpell("Vengeance", 75)
)


/** Seconds left as a short label that fits a 26 dp cell: always plain seconds ("108", "42"). */
internal fun shortCooldown(seconds: Int): String = seconds.toString()

/** The enemy lane key ("EXP", "JG", "MID", "GOLD", "ROAM") as its one-letter label. */
internal fun laneLetter(lane: String): String = when (lane) {
    "EXP" -> "E"
    "JG" -> "J"
    "MID" -> "M"
    "GOLD" -> "G"
    "ROAM" -> "R"
    else -> lane.take(1)
}

/**
 * Lane key -> the bundled lane emblem under assets/lanes/ (no extension). Internal, and paired with
 * `LaneRingTest.miniAndTheCardResolveTheSameFiveEmblems` plus the emblem check in
 * `scripts/validate_assets.py`: this mapping is how BOTH the card's tracker row and mini's pentagon
 * find their art, so a typo here quietly downgrades ten cells to letters.
 */
internal fun laneAssetName(lane: String): String = when (lane) {
    "EXP" -> "exp"
    "JG" -> "jungle"
    "MID" -> "mid"
    "GOLD" -> "gold"
    "ROAM" -> "roam"
    else -> lane.lowercase()
}

/**
 * The lane's MLBB emblem (assets/lanes/<lane>.webp) from the community achedon12/mlbb
 * lane visuals, quality-enhanced to 200x200 (4x Lanczos + unsharp) so the ~60px cell
 * rendering downsamples instead of upscales - sharp, not blurry. The emblems carry
 * their own dark rounded tile, so they render untinted inside the 22 dp cell. If the
 * asset is missing or fails to decode, the one-letter fallback keeps the cell legible.
 * Rendered by two shapes at the same 20 dp: the card's 22 dp tracker cell and mini's lane circle
 * inside a 44 dp circle (where a 7 sp lane name took the room a bigger tile used to have). One box
 * size is why the letter fallback needs no per-shape tuning. Decorative either way: the enclosing
 * cell already carries the lane's semantics.
 */
@Composable
internal fun LaneIcon(
    lane: String,
    fallbackLetter: String,
    modifier: Modifier = Modifier
) {
    var failed by remember(lane) { mutableStateOf(false) }
    if (failed) {
        OutlinedText(
            text = fallbackLetter,
            color = TrackerMuted,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = modifier
        )
    } else {
        AsyncImage(
            model = "file:///android_asset/lanes/${laneAssetName(lane)}.webp",
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = modifier,
            onState = { state -> failed = state is AsyncImagePainter.State.Error }
        )
    }
}

internal fun initialTrackedSpells(spells: List<TrackedSpell>, defaults: Map<String, String>) =
    listOf("EXP", "JG", "MID", "GOLD", "ROAM").map { lane ->
        val wanted = defaults[lane] ?: if (lane == "JG") "Retribution" else "Flicker"
        TrackedLaneSpell(lane, spells.firstOrNull { it.name == wanted } ?: spells.first())
    }

private fun formatCooldown(seconds: Int): String = "$seconds seconds"

/**
 * Seconds left on a lane's battle spell, 0 once it is ready again. Derived from game time
 * rather than wall-clock time, so pausing or correcting the game clock stays coherent.
 * Pure, and shared by the card's tracker row and mini's lane cluster.
 */
internal fun laneCooldownRemaining(cooldownSeconds: Int, usedAtSeconds: Int?, elapsedSeconds: Int): Int {
    val usedAt = usedAtSeconds ?: return 0
    return (cooldownSeconds - (elapsedSeconds - usedAt).coerceAtLeast(0)).coerceAtLeast(0)
}

/** Fraction of the cooldown already gone, for the cell's progress bar. 0f when ready. */
internal fun laneCooldownProgress(cooldownSeconds: Int, usedAtSeconds: Int?, elapsedSeconds: Int): Float {
    if (cooldownSeconds <= 0 || usedAtSeconds == null) return 0f
    return ((elapsedSeconds - usedAtSeconds).toFloat() / cooldownSeconds).coerceIn(0f, 1f)
}

/**
 * The five bubble-ring sectors, in [LANE_RING_ORDER] order, built from exactly the numbers the
 * cluster is drawing. Lives here rather than in LaneRing.kt because the lane spell types are private
 * to this file, and because reading them through the same two helpers the card reads them through
 * is what keeps the ring and the seconds from ever disagreeing.
 */
internal fun laneRingSectors(
    availableSpells: List<TrackedSpell>,
    trackedSpells: List<TrackedLaneSpell>,
    elapsedSeconds: Int
): List<LaneRingSector> = LANE_RING_ORDER.mapNotNull { lane ->
    val laneSpell = trackedSpells.firstOrNull { it.lane == lane } ?: return@mapNotNull null
    val spell = availableSpells.firstOrNull { it.name == laneSpell.spell.name } ?: laneSpell.spell
    val remaining = laneCooldownRemaining(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds)
    LaneRingSector(
        lane = lane,
        charge = laneRingCharge(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds),
        ready = laneRingIsReady(remaining),
        urgent = remaining in 1..LANE_RING_URGENT_SECONDS
    )
}

/**
 * Mini's bubble: the five lane names printed on the ring band, so a sector's clock position is not
 * the only thing saying which lane it is. Drawn as real text over the painted ring rather than as
 * part of the arc, because the arc is stroked geometry in [Modifier.laneRing] and text needs a
 * typeface, a shadow and a font scale — all of which OutlinedText already handles for the seconds.
 *
 * Only ever composed while the ring is up (see [showsLaneRing]), and positioned by the same
 * [lanePentagonOffsets] the pentagon uses, at the band's own centre radius: the two shapes put a
 * lane on the same angle on purpose, so they share the maths that says where that is.
 */
@Composable
internal fun LaneRingBandLabels(sectors: List<LaneRingSector>, modifier: Modifier = Modifier) {
    val radiusDp = (LANE_RING_SIZE / 2 - LANE_RING_BAND / 2).value
    val offsets = lanePentagonOffsets(radiusDp)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        sectors.forEach { sector ->
            val index = laneRingPositionIndex(sector.lane) ?: return@forEach
            val (offsetXDp, offsetYDp) = offsets[index]
            OutlinedText(
                text = laneShortLabel(sector.lane),
                // One ink for every state: the shadow is what separates it from the gold band and
                // from the game behind it, so the label does not need a colour of its own.
                color = GuideText,
                fontSize = RING_BAND_LABEL_SIZE,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.sp,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .offset(offsetXDp.dp, offsetYDp.dp)
                    .clearAndSetSemantics { }
            )
        }
    }
}

/** The lane cell for TalkBack, worded the same in the tracker row and in mini's cluster. */
internal fun laneSpellDescription(lane: String, spellName: String, remainingSeconds: Int): String =
    if (remainingSeconds > 0) {
        "$lane, $spellName, ${formatCooldown(remainingSeconds)} remaining. Tap to cancel cooldown; long-press to change spell."
    } else {
        "$lane, $spellName ready. Tap when used; long-press to change spell."
    }

/**
 * Compact enemy battle-spell cooldown tracker, one cell per lane. Tap a lane when its
 * enemy uses the selected spell; long-press to change spell. The cooldown is
 * derived from game time, so pausing or adjusting the game clock stays coherent.
 *
 * Width: this composable is intentionally width-agnostic — it fills whatever
 * its parent gives it. [RoamGuideWidget] places it in the header card (70% of
 * screen width in landscape), so each of the 5 cells is about one fifth of that.
 *
 * Stateless apart from its open menu: [trackedSpells] belongs to [RoamGuideWidget] so mini's
 * [MiniSpellCluster] counts down the same taps, and the two shapes can trade over a mode change
 * without dropping a running cooldown.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EnemySpellTrackerWidget(
    elapsedSeconds: Int,
    spells: List<TrackedSpell>,
    trackedSpells: List<TrackedLaneSpell>,
    onTrackedSpellsChange: (List<TrackedLaneSpell>) -> Unit,
    modifier: Modifier = Modifier,
    onSpellUsed: ((spellName: String, cooldownSeconds: Int) -> Unit)? = null
) {
    var openPickerLane by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // ENEMY / "Tap = used · Hold = change" header REMOVED.
        // Moved to ? help menu in Roam header. Saves one row + no clipping.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            trackedSpells.forEach { laneSpell ->
                // Cooldown always from the CURRENT guide's table (saved state may hold an older value).
                val spell = spells.firstOrNull { it.name == laneSpell.spell.name } ?: laneSpell.spell
                val remaining = laneCooldownRemaining(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds)
                val isCoolingDown = remaining > 0
                val progress = laneCooldownProgress(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds)

                Box(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (isCoolingDown) TrackerSurfaceCooling else TrackerSurface)
                            .border(
                                1.dp,
                                if (isCoolingDown) TrackerGold.copy(alpha = 0.55f) else TrackerBorder,
                                RoundedCornerShape(9.dp)
                            )
                            .combinedClickable(
                                onClick = {
                                    if (!isCoolingDown) {
                                        onSpellUsed?.invoke(spell.name, spell.cooldownSeconds)
                                    }
                                    onTrackedSpellsChange(
                                        trackedSpells.map { current ->
                                            if (current.lane == laneSpell.lane) {
                                                current.copy(usedAtSeconds = if (isCoolingDown) null else elapsedSeconds)
                                            } else current
                                        }
                                    )
                                },
                                onLongClick = { openPickerLane = laneSpell.lane },
                                onLongClickLabel = "Change ${laneSpell.lane} battle spell"
                            )
                            .semantics {
                                contentDescription = laneSpellDescription(laneSpell.lane, spell.name, remaining)
                            }
                            .testTag("overlay_spell_${laneSpell.lane.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        // One line per cell: while a cooldown runs, the seconds left replace
                        // the lane emblem (the gold border + progress bar already say
                        // "cooling"), so the row stays 22 dp tall. When ready, the lane's
                        // MLBB emblem (assets/lanes/<lane>.webp) identifies it. The bundled
                        // emblems are 200x200 quality-enhanced versions of the community
                        // lane visuals, so they stay sharp at cell density (no upscale).
                        if (isCoolingDown) {
                            OutlinedText(
                                text = shortCooldown(remaining),
                                color = TrackerGold.copy(alpha = 0.95f),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.3.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                        } else {
                            LaneIcon(
                                lane = laneSpell.lane,
                                fallbackLetter = laneLetter(laneSpell.lane),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (isCoolingDown) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .height(3.dp)
                                    .background(TrackerGold, RoundedCornerShape(2.dp))
                                    .align(Alignment.BottomStart)
                            )
                        }
                    }

                    LaneSpellPickerMenu(
                        expanded = openPickerLane == laneSpell.lane,
                        spells = spells,
                        selectedName = laneSpell.spell.name,
                        onDismiss = { openPickerLane = null },
                        onPick = { picked ->
                            onTrackedSpellsChange(
                                trackedSpells.map { current ->
                                    if (current.lane == laneSpell.lane) current.copy(spell = picked, usedAtSeconds = null)
                                    else current
                                }
                            )
                        }
                    )
                }
            }
        }
    }
}

/**
 * A menu's order is a presentation choice, not the data's: the roster ships spells in the order the
 * guide happens to list them, which makes a five-item picker a memory test. So pickers go A→Z by
 * name, case-insensitively, because "Flicker" must not jump above "Arrow" on a capital letter. Ties
 * keep their input order, since the sort is stable.
 */
internal fun <T> inPickerOrder(items: List<T>, nameOf: (T) -> String): List<T> =
    items.sortedBy { nameOf(it).lowercase() }

/**
 * The long-press menu that changes a lane's battle spell. Shared by the card's tracker row and
 * mini's lane cluster, so both shapes offer the same list from the same guide table, in the same
 * order — the alphabetical one [inPickerOrder] gives.
 */
@Composable
internal fun LaneSpellPickerMenu(
    expanded: Boolean,
    spells: List<TrackedSpell>,
    selectedName: String,
    onDismiss: () -> Unit,
    onPick: (TrackedSpell) -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        inPickerOrder(spells) { it.name }.forEach { spell ->
            val isSelected = spell.name == selectedName
            DropdownMenuItem(
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isSelected) {
                            AppIcon(AppIcons.Check, contentDescription = null, tint = TrackerGold, size = 12.dp)
                        }
                        Text(
                            text = "${spell.name} · ${spell.cooldownSeconds}s",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) TrackerGold else Color.Unspecified
                        )
                    }
                },
                onClick = {
                    onPick(spell)
                    onDismiss()
                }
            )
        }
    }
}

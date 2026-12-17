package com.mlbb.plus.ui.widgets

import com.mlbb.plus.ui.components.laneAssetName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * app/src/test/java/com/mlbb/plus/ui/widgets/LaneRingTest.kt
 *
 * The mini-mode lane ring, pinned as arithmetic rather than as a screenshot. These are the rules the
 * design canvas settled (design-canvas/mini-mode-03.html): a FULL sector means the enemy still has his
 * spell, both shapes read one countdown, the ring belongs to mini in landscape, and the pentagon's
 * geometry has to stay inside the circle it is drawn on.
 */
class LaneRingTest {

    private val cooldown = 120

    // ── The lane names printed on the band and in the cluster ──────────────────

    @Test
    fun theFiveLabelsSpellTheLanesTheWayTheHudDoes() {
        // The user asked for these five by name, and JGL is the one that differs from the data: the
        // guide files key jungle "JG", the HUD reads "JGL", so the label is where that is reconciled.
        assertEquals(
            listOf("ROAM", "JGL", "EXP", "GOLD", "MID"),
            LANE_RING_ORDER.map { laneShortLabel(it) }
        )
    }

    @Test
    fun everySpellingOfTheJungleKeyBecomesJgl() {
        // Roster files are hand-maintained JSON. Whatever a lane key's case or length, the label is
        // the same word, and no unknown key can smuggle a long word onto a 9 dp band.
        assertEquals("JGL", laneShortLabel("JG"))
        assertEquals("JGL", laneShortLabel("jgl"))
        assertEquals("JGL", laneShortLabel("Jungle"))
        // Four characters is all the band holds, so an unexpected key is truncated, not trusted.
        assertEquals("SUPP", laneShortLabel("Support"))
    }

    @Test
    fun aLabelIsNeverSoLongItLeaksOutOfTheBand() {
        // The fit is the reason for the ceiling: a 66° sector at the band's centre radius is ~27 dp of
        // arc, and four bold capitals at 6 sp are ~15 dp wide. Length is what a unit test can measure;
        // the glyph shapes are what a device has to confirm.
        (LANE_RING_ORDER + listOf("SUPPORT", "jungle", "MIDLANE")).forEach { lane ->
            val label = laneShortLabel(lane)
            assertTrue("$lane -> $label", label.length <= 4)
            assertTrue("labels are drawn uppercase", label == label.uppercase())
        }
    }

    @Test
    fun theBandLabelsSitOnTheBandNotInTheMiddle() {
        // The band names are centred on (outer radius - band / 2), the stroke centre of the
        // arc it is labelling: 23.5 dp on a 56 dp bubble with a 9 dp band. Off that number, the names
        // would drift onto the 26 dp shield or off the bubble's edge.
        val radius = (LANE_RING_SIZE / 2 - LANE_RING_BAND / 2).value
        assertEquals(23.5f, radius, 0.001f)
        assertTrue("inside the painted band", radius > (LANE_RING_SIZE - LANE_RING_BAND).value / 2f - 0.001f)
        assertEquals(
            "five names, five sector angles, one offset function",
            lanePentagonOffsets(radius).size,
            LANE_RING_ORDER.size
        )
    }

    // ── The lettering bent along the band (the user's ring mock) ───────────────

    @Test
    fun theMocksDividersSitBetweenTheLanes() {
        // Measured off the mock, clockwise from 12 o'clock: ROAM is centred on 12, so the dividers
        // fall half a step either side of every lane centre.
        val dividers = LANE_RING_ORDER.indices.map { (laneRingSectorCenterDeg(it) + 90f + LANE_RING_STEP_DEG / 2f) % 360f }
        assertEquals(listOf(36f, 108f, 180f, 252f, 324f), dividers)
    }

    @Test
    fun onlyTheTwoLowerLanesAreWrittenTheOtherWayRound() {
        // ROAM, JGL and MID read clockwise with their tops outward; EXP and GOLD sit on the lower
        // half, so they are flipped (tops toward the shield) and still read left to right.
        assertEquals(
            listOf(false, false, true, true, false),
            LANE_RING_ORDER.indices.map { laneRingLabelFlipped(it) }
        )
    }

    @Test
    fun upright_names_run_clockwise_and_flipped_names_run_counterclockwise() {
        val widths = listOf(4f, 4f, 4f, 4f)
        val upright = laneRingGlyphAnglesDeg(widths, tracking = 1f, radius = 20f, centerDeg = 0f, flipped = false)
        val flipped = laneRingGlyphAnglesDeg(widths, tracking = 1f, radius = 20f, centerDeg = 180f, flipped = true)
        assertTrue("ROAM-style: each letter further clockwise", upright.zipWithNext().all { (a, b) -> b > a })
        assertTrue("GOLD-style: each letter further counter-clockwise", flipped.zipWithNext().all { (a, b) -> b < a })
    }

    @Test
    fun aNameIsCentredOnItsSectorWhicheverWayItReads() {
        listOf(false, true).forEach { flipped ->
            val angles = laneRingGlyphAnglesDeg(listOf(5f, 3f, 5f), tracking = 1f, radius = 21f, centerDeg = 72f, flipped = flipped)
            assertEquals("symmetric glyphs straddle the sector centre", 72f, (angles.first() + angles.last()) / 2f, 0.001f)
            assertEquals("the middle glyph is dead on it", 72f, angles[1], 0.001f)
        }
    }

    @Test
    fun glyphSpacingIsArcLengthOverRadius() {
        // Two 4-wide glyphs and 2 of tracking: their centres are 6 apart along the arc, which at a
        // radius of 18 is 6 / 18 rad.
        val angles = laneRingGlyphAnglesDeg(listOf(4f, 4f), tracking = 2f, radius = 18f, centerDeg = 0f, flipped = false)
        assertEquals(6f / 18f * (180f / kotlin.math.PI.toFloat()), angles[1] - angles[0], 0.001f)
    }

    @Test
    fun nothingToLetterMeansNoAngles() {
        assertTrue(laneRingGlyphAnglesDeg(emptyList(), 1f, 20f, 0f, false).isEmpty())
        assertTrue(laneRingGlyphAnglesDeg(listOf(4f), 1f, 0f, 0f, false).isEmpty())
    }

    @Test
    fun capitalsAreCentredOnTheBandWhicheverWayUp() {
        // Upright: baseline on the inner side, tops reach out to the band's centre + half a cap.
        // Flipped: baseline on the outer side, tops reach in. Either way the capitals straddle 23.5.
        assertEquals(21.5f, laneRingLabelBaselineRadius(23.5f, 4f, flipped = false), 0.001f)
        assertEquals(25.5f, laneRingLabelBaselineRadius(23.5f, 4f, flipped = true), 0.001f)
    }

    @Test
    fun everyBandNameFitsInsideItsSectorEvenInWideCapitals() {
        // 0.8 em a glyph is wider than any bold sans-serif capital but M and W, so this is a ceiling.
        // Less the 6 degree divider, a sector has 60 degrees to spend.
        val em = RING_BAND_LABEL_SIZE.value
        val tracking = RING_BAND_LABEL_TRACKING.value
        val bandCentre = (LANE_RING_SIZE / 2 - LANE_RING_BAND / 2).value
        LANE_RING_ORDER.forEachIndexed { index, lane ->
            val flipped = laneRingLabelFlipped(index)
            val radius = laneRingLabelBaselineRadius(bandCentre, capHeight = em * 0.75f, flipped = flipped)
            val widths = laneShortLabel(lane).map { em * 0.8f }
            val angles = laneRingGlyphAnglesDeg(widths, tracking, radius, 0f, flipped)
            val halfGlyphDeg = (widths.first() / 2f / radius) * (180f / kotlin.math.PI.toFloat())
            val extent = kotlin.math.abs(angles.last() - angles.first()) + 2f * halfGlyphDeg
            assertTrue(
                "$lane spans $extent degrees of a ${LANE_RING_SECTOR_SPAN_DEG - 6f} degree budget",
                extent <= LANE_RING_SECTOR_SPAN_DEG - 6f
            )
        }
    }

    @Test
    fun partialLaneSnapshotsKeepEachLaneAtItsClockPosition() {
        assertEquals(
            listOf(0, 2, 3, 4),
            listOf("ROAM", "EXP", "GOLD", "MID").mapNotNull(::laneRingPositionIndex)
        )
        assertEquals(null, laneRingPositionIndex("UNKNOWN"))
    }

    // ── Rule 3: full means ready ───────────────────────────────────────────────

    @Test
    fun aLaneThatWasNeverUsedIsAlreadyFull() {
        assertEquals(
            "ready is the resting look, so an untouched lane paints a full sector",
            1f, laneRingCharge(cooldown, usedAtSeconds = null, elapsedSeconds = 0), 0f
        )
        assertEquals(1f, laneRingCharge(cooldown, null, elapsedSeconds = 600), 0f)
    }

    @Test
    fun theTapEmptiesItAndTheCooldownFillsItBackUp() {
        assertEquals("just used", 0f, laneRingCharge(cooldown, usedAtSeconds = 40, elapsedSeconds = 40), 0f)
        assertEquals(0.25f, laneRingCharge(cooldown, 40, elapsedSeconds = 70), 0.0001f)
        assertEquals(0.5f, laneRingCharge(cooldown, 40, elapsedSeconds = 100), 0.0001f)
        assertEquals("one second from ready is not ready", 0.9917f, laneRingCharge(cooldown, 40, elapsedSeconds = 159), 0.0001f)
        assertEquals("the moment the seconds run out it is full", 1f, laneRingCharge(cooldown, 40, elapsedSeconds = 160), 0.0001f)
    }

    @Test
    fun readyNeedsNoSpecialCaseBecauseFullIsAlreadyItsLook() {
        // The arc is gold at both ends of the wait and fullness is what carries the meaning, so
        // "ready" must not be a second thing to paint. Both ways of arriving at rest are covered:
        // a spell that was never used, and one whose seconds have run out or overshot the clamp.
        // Mini's lane circle used to carry an `if (!isCoolingDown) return` to stay bare; that
        // branch is gone precisely because these two lines are true.
        assertEquals(1f, laneRingCharge(cooldown, usedAtSeconds = null, elapsedSeconds = 30), 0f)
        assertEquals(1f, laneRingCharge(cooldown, usedAtSeconds = 10, elapsedSeconds = 130), 0f)
        assertEquals("the exact frame the seconds run out", 1f, laneRingCharge(cooldown, 10, 10 + cooldown), 0f)
    }

    @Test
    fun chargeIsClampedAtBothEnds() {
        // A rewind of the game clock puts elapsed behind the tap; a stale tap sits far past the end.
        assertEquals(0f, laneRingCharge(cooldown, usedAtSeconds = 100, elapsedSeconds = 20), 0f)
        assertEquals(1f, laneRingCharge(cooldown, usedAtSeconds = 10, elapsedSeconds = 5_000), 0f)
    }

    @Test
    fun theRingAndTheCardBarAreTheSameNumber() {
        // The guarantee behind "collapse loses nothing": while a cooldown runs, the bubble's sector and
        // the card's progress bar are one expression. Only the ready case differs, and only because the
        // bar has no reason to be full.
        for (usedAt in listOf(0, 40, 100)) {
            for (elapsed in listOf(0, 20, 40, 41, 100, 159, 160, 400)) {
                assertEquals(
                    "charge and progress must not disagree (usedAt=$usedAt elapsed=$elapsed)",
                    laneCooldownProgress(cooldown, usedAt, elapsed),
                    laneRingCharge(cooldown, usedAt, elapsed),
                    0.0001f
                )
            }
        }
        assertEquals(
            "ready: no bar, full sector",
            0f, laneCooldownProgress(cooldown, usedAtSeconds = null, elapsedSeconds = 90), 0f
        )
    }

    @Test
    fun aZeroCooldownNeverDividesByIt() {
        assertEquals(1f, laneRingCharge(0, usedAtSeconds = 5, elapsedSeconds = 5), 0f)
        assertEquals(1f, laneRingCharge(-1, 5, 9), 0f)
    }

    @Test
    fun readyIsAnythingWithNoSecondsLeft() {
        assertTrue(laneRingIsReady(0))
        assertTrue("the clamp can overshoot; still ready", laneRingIsReady(-1))
        assertFalse(laneRingIsReady(1))
    }

    @Test
    fun urgentWindowIsTheCardsOwnTenSeconds() {
        assertEquals(10, LANE_RING_URGENT_SECONDS)
    }

    // ── Both shapes, one clock ─────────────────────────────────────────────────

    @Test
    fun fiveLanesInMockOrderStartingAtTwelveOClock() {
        assertEquals(listOf("ROAM", "JG", "EXP", "GOLD", "MID"), LANE_RING_ORDER)
        assertEquals(-90f, laneRingSectorCenterDeg(0), 0.0001f)
        for (index in 1 until LANE_RING_ORDER.size) {
            assertEquals(
                "sectors are evenly spaced",
                LANE_RING_STEP_DEG,
                laneRingSectorCenterDeg(index) - laneRingSectorCenterDeg(index - 1),
                0.0001f
            )
        }
    }

    @Test
    fun sectorsLeaveAGapSoItReadsAsFiveLanesNotAProgressBar() {
        val gap = LANE_RING_STEP_DEG - LANE_RING_SECTOR_SPAN_DEG
        assertEquals("the mock's divisions are visible as gaps", 6f, gap, 0.0001f)
        assertEquals(
            "a sector starts half a span before its centre",
            -90f - LANE_RING_SECTOR_SPAN_DEG / 2f,
            laneRingSectorStartDeg(0),
            0.0001f
        )
        assertTrue("five sectors must not overrun the circle", LANE_RING_ORDER.size * LANE_RING_SECTOR_SPAN_DEG < 360f)
    }

    @Test
    fun thePentagonPutsEachLaneOnItsSectorsClockPosition() {
        val radius = 43f
        val offsets = lanePentagonOffsets(radius)
        assertEquals(LANE_RING_ORDER.size, offsets.size)
        assertEquals("ROAM straight up", 0f, offsets[0].first, 0.001f)
        assertEquals(-radius, offsets[0].second, 0.001f)
        assertTrue("JG right and above centre", offsets[1].first > 0 && offsets[1].second < 0)
        assertTrue("EXP right and below centre", offsets[2].first > 0 && offsets[2].second > 0)
        assertTrue("GOLD left and below centre", offsets[3].first < 0 && offsets[3].second > 0)
        assertTrue("MID left and above centre", offsets[4].first < 0 && offsets[4].second < 0)
        assertEquals("left/right symmetry", offsets[1].first, -offsets[4].first, 0.001f)
        assertEquals("the two lower lanes sit level", offsets[2].second, offsets[3].second, 0.001f)
        assertEquals(
            "every lane circle is the same distance from the centre",
            radius, kotlin.math.hypot(offsets[4].first.toDouble(), offsets[4].second.toDouble()).toFloat(), 0.001f
        )
    }

    @Test
    fun everyLaneCircleFitsInsideTheClusterCircle() {
        // MINI_CLUSTER_SIZE is a 134 dp circle, so 67 dp of radius, and each cell is 44 dp across.
        // A cell corner would clip; a cell *circle* must not, or the border gets guillotined.
        val clusterRadius = 67f
        val cellRadius = 22f
        val furthest = lanePentagonOffsets(43f)
            .maxOf { kotlin.math.hypot(it.first.toDouble(), it.second.toDouble()).toFloat() }
        assertTrue(
            "pentagon reach $furthest + cell $cellRadius must stay under the cluster radius $clusterRadius",
            furthest + cellRadius <= clusterRadius
        )
    }

    // ── Rule 1 and the portrait rule ───────────────────────────────────────────

    private fun sectors(cooling: Int): LaneRingSnapshot {
        val all = LANE_RING_ORDER.mapIndexed { index, lane ->
            LaneRingSector(
                lane = lane,
                charge = if (index < cooling) 0.5f else 1f,
                ready = index >= cooling,
                urgent = false
            )
        }
        return LaneRingSnapshot(all)
    }

    @Test
    fun theRingBelongsToMiniInLandscapeOnly() {
        val published = sectors(cooling = 2)
        assertTrue(showsLaneRing(landscape = true, mini = true, snapshot = published))
        assertFalse("portrait stays a plain bubble, as it does today", showsLaneRing(false, true, published))
        assertFalse("full and simplified read cooldowns off the card", showsLaneRing(true, false, published))
        assertFalse("no published snapshot, nothing to paint", showsLaneRing(true, true, null))
        assertFalse(
            "an empty snapshot would be a ring of nothing",
            showsLaneRing(true, true, LaneRingSnapshot(emptyList()))
        )
    }

    @Test
    fun theSnapshotCountsOnlyWhatIsActuallyCooling() {
        assertEquals(2, sectors(cooling = 2).coolingCount)
        assertEquals("all full is not all busy", 0, sectors(cooling = 0).coolingCount)
        assertEquals(5, sectors(cooling = 5).coolingCount)
    }

    @Test
    fun theSpokenLineSaysHowMuchIsOnAndScalesItsGrammar() {
        assertTrue(laneRingAnnouncement(0).contains("No enemy lane spells are on cooldown"))
        assertTrue("a bare count is a lie of omission", !laneRingAnnouncement(0).contains("0 enemy"))
        assertEquals(
            "Open the roam guide. 1 enemy lane spell on cooldown.",
            laneRingAnnouncement(1)
        )
        assertEquals(
            "Open the roam guide. 3 enemy lane spells on cooldown.",
            laneRingAnnouncement(3)
        )
    }

    // ── The emblems both shapes share ────────────────────────────────────────

    @Test
    fun miniAndTheCardResolveTheSameFiveEmblems() {
        // Mini's pentagon renders LaneIcon, so LANE_RING_ORDER must map onto the bundled files.
        // A miss here is invisible in review and loud in play: the cell quietly drops to a letter.
        val assets = LANE_RING_ORDER.map { laneAssetName(it) }
        assertEquals(listOf("roam", "jungle", "exp", "gold", "mid"), assets)
        assertEquals("five lanes, five distinct emblems", assets.toSet().size, LANE_RING_ORDER.size)
        assertTrue(
            "every lane key the widget can hold must resolve to a file, not fall through",
            assets.all { it.isNotBlank() && it == it.lowercase() && !it.contains(' ') }
        )
    }

    @Test
    fun anUnlistedLaneStillYieldsItsOwnLetter() {
        // laneAssetName falls through to the key itself, and LaneIcon then needs a letter to draw.
        assertEquals("support", laneAssetName("Support"))
    }
}

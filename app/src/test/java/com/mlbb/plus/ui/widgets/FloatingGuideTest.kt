package com.mlbb.plus.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingGuideTest {

    @Test
    fun guideOpensOnlyInLandscape() {
        assertTrue(guideOpen(landscape = true, expanded = true))
        assertFalse(guideOpen(landscape = true, expanded = false))
    }

    @Test
    fun portraitNeverShowsTheGuide_evenWhenExpanded() {
        // Rotating to portrait must hide the card, whatever the expanded flag says.
        assertFalse(guideOpen(landscape = false, expanded = true))
        assertFalse(guideOpen(landscape = false, expanded = false))
    }

    @Test
    fun offsetInsideScreenIsUnchanged() {
        assertEquals(10 to 200, clampedOffset(10, 200, screenWidthPx = 2400, screenHeightPx = 1080))
    }

    @Test
    fun offsetIsClampedWhenRotatingToNarrowerScreen() {
        // Saved in landscape at x = 1100 on a 2400 px wide screen. Portrait is 1080 px wide,
        // so the horizontal offset must be pulled back to 540.
        assertEquals(540 to 300, clampedOffset(1100, 300, screenWidthPx = 1080, screenHeightPx = 2400))
    }

    @Test
    fun offsetIsClampedVerticallyToTheScreenAndNegativeXIsKept() {
        assertEquals((-400) to 0, clampedOffset(-400, -50, screenWidthPx = 1200, screenHeightPx = 800))
        // The saved band is the whole screen, not the top half (P3.05): the drag may leave the
        // bubble anywhere it still fits, so only an off-screen offset is pulled back.
        assertEquals(0 to 800, clampedOffset(0, 9000, screenWidthPx = 1200, screenHeightPx = 800))
    }

    @Test
    fun aBubbleSavedInTheBottomHalfRestoresWhereItWasLeft() {
        // P3.05 regression: restore used to clamp y to screenHeight / 2, so a bubble dropped in
        // the bottom half jumped to the middle on the next show() or rotation.
        assertEquals(0 to 600, clampedOffset(0, 600, screenWidthPx = 1200, screenHeightPx = 800))
    }

    @Test
    fun aDragStopsWhereTheWindowStillFits() {
        // The drag writes the position the restore reads, so both must agree on the band.
        assertEquals(0..600, dragYRange(screenHeightPx = 800, viewHeightPx = 200))
        assertEquals(0..0, dragYRange(screenHeightPx = 800, viewHeightPx = 900))
    }
    @Test
    fun resizingKeepsLeftEdgeWhenThereIsRoom() {
        assertEquals(100, resizedWindowOffset(0, 360, 560, 1000))
        assertEquals(0, resizedWindowOffset(100, 560, 360, 1000))
    }

    @Test
    fun resizingPullsTrackerOnScreenNearEitherEdge() {
        assertEquals(220, resizedWindowOffset(300, 360, 560, 1000))
        assertEquals(-220, resizedWindowOffset(-400, 360, 560, 1000))
    }

    @Test
    fun dismissArmsOnlyNearTheTrashTarget() {
        // Bubble right on the target centre: armed. Far away: not armed.
        assertTrue(shouldArmDismiss(1200f, 1000f, 1200f, 1000f, density = 2f))
        assertFalse(shouldArmDismiss(200f, 300f, 1200f, 1000f, density = 2f))
    }

    @Test
    fun dismissArmRadiusIsGenerousAroundTheTarget() {
        // 72dp radius at density 2 = 144 px: a bubble released anywhere around the
        // target dismisses, like chat-head overlays. 100 px away is armed, 200 px is not.
        assertTrue(shouldArmDismiss(1300f, 1000f, 1200f, 1000f, density = 2f))
        assertFalse(shouldArmDismiss(1400f, 1000f, 1200f, 1000f, density = 2f))
    }
}

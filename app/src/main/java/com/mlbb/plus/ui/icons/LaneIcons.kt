package com.mlbb.plus.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import dev.seyfarth.tablericons.TablerIcons
import dev.seyfarth.tablericons.outlined.Coin
import dev.seyfarth.tablericons.outlined.Leaf
import dev.seyfarth.tablericons.outlined.Send
import dev.seyfarth.tablericons.outlined.Sword
import dev.seyfarth.tablericons.outlined.Star

// ============================================================
// MLBB Plus — spell-tracker lane glyphs (vector redraw).
//
// The tracker's five lane cells used bundled game-derived emblem
// bitmaps; at 20 dp they went blurry and they were not original art.
// They are redrawn here as Tabler Outlined glyphs tinted with a
// lane accent colour: sharp at any density, consistent with the
// app's 2dp-stroke icon language, and free of official game assets.
// ============================================================

/**
 * The five spell-tracker lane glyphs, keyed by the tracker's lane keys
 * ("EXP", "JG", "MID", "GOLD", "ROAM").
 */
object LaneIcons {
    val Exp get() = TablerIcons.Outlined.Sword
    val Jungle get() = TablerIcons.Outlined.Leaf
    val Mid get() = TablerIcons.Outlined.Star
    val Gold get() = TablerIcons.Outlined.Coin
    val Roam get() = TablerIcons.Outlined.Send

    /** Glyph for a lane key; unknown lanes fall back to Mid's star. */
    fun forLane(lane: String): ImageVector = when (lane) {
        "EXP" -> Exp
        "JG" -> Jungle
        "MID" -> Mid
        "GOLD" -> Gold
        "ROAM" -> Roam
        else -> Mid
    }

    /**
     * Lane accent colour for a lane key. Chosen bright enough to survive the
     * tracker's translucent dark cells at 18 dp with 2 dp strokes.
     */
    fun colorForLane(lane: String): Color = when (lane) {
        "EXP" -> LaneExp
        "JG" -> LaneJungle
        "MID" -> LaneMid
        "GOLD" -> LaneGold
        "ROAM" -> LaneRoam
        else -> LaneMid
    }

    // Lane accents (original palette, MLBB-lane-inspired hues).
    val LaneExp = Color(0xFFF2994A)      // orange — side-lane brawler
    val LaneJungle = Color(0xFF6FCF97)   // green — jungle
    val LaneMid = Color(0xFF56CCF2)      // sky — mid carry
    val LaneGold = Color(0xFFF2C94C)     // gold — economy
    val LaneRoam = Color(0xFFB4A0F5)     // violet — roam
}

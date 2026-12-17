package com.mlbb.plus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mlbb.plus.ui.model.HeroTier
import com.mlbb.plus.ui.model.TierBand
import com.mlbb.plus.ui.theme.AppTheme

/**
 * Hero tier chip, owned by the hero features instead of the generic design system.
 *
 * Its vocabulary is [HeroTier] rather than a caller-formatted string: the band decides the tint
 * and the label, so a screen cannot pass "S tier (maybe)" and get a chip that claims otherwise.
 * Moved out of `ui.components` because the tier bands are ranking-producer data, not a design
 * primitive (`support/docs/main/screens.md`).
 */
@Composable
internal fun HeroTierBadge(tier: HeroTier, modifier: Modifier = Modifier) {
    // A record with no published tier still renders a chip; the em dash is the honest label.
    val label = tier.display.ifBlank { "—" }
    val tint = heroTierColor(tier)
    Box(
        modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f))
            .border(1.dp, tint.copy(alpha = 0.48f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                letterSpacing = 0.2.sp,
                fontFeatureSettings = "tnum"
            ),
            color = tint,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Tint for a tier band. S+ and S share the gold band colour, as they always have; an
 * unrecognised label gets the neutral "no claim" colour rather than inventing a sixth tier.
 */
@Composable
internal fun heroTierColor(tier: HeroTier): Color {
    val ext = AppTheme.colors
    return when (tier.band) {
        TierBand.S_PLUS, TierBand.S -> ext.tierS
        TierBand.A -> ext.tierA
        TierBand.B -> ext.tierB
        // "C" is a real tier in the ranking data (22 of 133 heroes) and is offered as a
        // filter chip, so it needs its own tint rather than the "unknown tier" colour.
        TierBand.C -> ext.tierC
        TierBand.UNPUBLISHED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

package com.mlbb.plus.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import java.util.Locale

/**
 * Canonical lane key normalizer shared across screens and overlay widgets.
 *
 * Accepts both overlay short keys (`"EXP"`, `"JG"`, `"MID"`, `"GOLD"`, `"ROAM"`) and catalog
 * labels (`"EXP Lane"`, `"Jungle"`, `"Mid Lane"`, `"Gold Lane"`, `"Roam"`). Returns `null` when
 * [raw] is blank or unrecognized so callers can decide whether to hide an icon or show a fallback.
 */
internal fun normalizeLaneKey(raw: String?): String? {
    val clean = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (clean.isEmpty()) return null
    return when {
        clean == "exp" || clean.startsWith("exp ") || clean == "explane" -> "EXP"
        clean == "jg" || clean == "jgl" || clean == "jungle" || clean == "jungler" -> "JG"
        clean == "mid" || clean.startsWith("mid ") || clean == "midlane" -> "MID"
        clean == "gold" || clean.startsWith("gold ") || clean == "goldlane" -> "GOLD"
        clean == "roam" || clean.startsWith("roam ") || clean == "roamer" -> "ROAM"
        else -> null
    }
}

/**
 * Lane key -> the bundled lane emblem under `assets/lanes/` (no extension).
 *
 * Paired with `LaneRingTest.miniAndTheCardResolveTheSameFiveEmblems` plus the emblem check in
 * `support/scripts/validation/validate_assets.py`.
 */
internal fun laneAssetName(lane: String): String = when (lane) {
    "EXP" -> "exp"
    "JG" -> "jungle"
    "MID" -> "mid"
    "GOLD" -> "gold"
    "ROAM" -> "roam"
    else -> normalizeLaneKey(lane)?.let(::laneAssetName) ?: lane.lowercase(Locale.ROOT)
}

/**
 * Renders the bundled MLBB lane emblem (`assets/lanes/<lane>.webp`, 200×200 with alpha).
 *
 * Always decorative (`contentDescription = null`): the enclosing cell or row carries the lane's
 * spoken label. Falls back cleanly to [fallbackLetter] if decoding fails or the asset is missing.
 */
@Composable
internal fun LaneIcon(
    lane: String,
    fallbackLetter: String,
    modifier: Modifier = Modifier,
    fallbackColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    var failed by remember(lane) { mutableStateOf(false) }
    if (failed) {
        Box(
            modifier = modifier.clearAndSetSemantics {},
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = fallbackLetter,
                color = fallbackColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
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

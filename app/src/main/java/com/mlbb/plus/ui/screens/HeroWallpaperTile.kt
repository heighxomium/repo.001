package com.mlbb.plus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes

/**
 * Wallpaper-first grid tile (Batch 9 item 1.1): full-bleed 16:9 artwork with name, tier and
 * win rate over scrims. Falls back to the portrait tile when the wallpaper fails to decode.
 */
@Composable
internal fun HeroGridWallpaperTile(hero: Hero, wallpaper: String, onClick: () -> Unit) {
    var failed by remember(hero.id, wallpaper) { mutableStateOf(false) }
    if (failed) {
        HeroGridPortraitTile(hero, onClick)
        return
    }
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainer
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
            .padding(AppDimens.Space2)
            .testTag("hero_card_${hero.id}")
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
            shape = AppShapes.CardLarge,
            color = surfaceColor,
            border = appHairlineBorder()
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = assetModel("", wallpaper),
                    contentDescription = hero.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onState = { if (it is AsyncImagePainter.State.Error) failed = true }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.55f to surfaceColor.copy(alpha = 0.25f),
                                1.0f to surfaceColor
                            )
                        )
                )
                HeroTierBadge(
                    tier = hero.tierValue,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(AppDimens.Space6)
                )
                Text(
                    text = hero.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(AppDimens.Space8)
                )
                if (hero.hasLiveStats) {
                    Text(
                        text = percentText(hero.winRate),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(AppDimens.Space8)
                    )
                }
            }
        }
    }
}

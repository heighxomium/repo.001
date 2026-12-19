package com.mlbb.plus.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.ImageLoader
import coil3.request.ImageRequest
import com.mlbb.plus.ui.components.roleColor
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.Item
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * True when [value] is a path into the bundled asset tree, and nothing else.
 *
 * A dataset string is data, not a loader instruction: it may name a file inside this app's own
 * assets, and it may not name a scheme, an authority, a data blob or a parent-directory hop. This
 * is the client-side half of contract §8.4/§11 ("`AssetImage` is restricted to bundled-relative or
 * app-private file models so a dataset string cannot reach an arbitrary scheme or host"); the
 * producer validates its own hosts, but a downloaded generation never goes through that check.
 */
internal fun isBundledAssetPath(value: String): Boolean {
    val path = value.trim()
    if (path.isEmpty()) return false
    if (path.contains("://") || path.startsWith("//") || path.startsWith("data:")) return false
    return path.split('/').none { it == ".." }
}

/**
 * The only model this screen hands to Coil: a `file:///android_asset/…` path.
 *
 * A rejected dataset value falls back to the bundled default for its record rather than being
 * passed through, so a `https://tracker.example/x.png` (P2.06) cannot turn every portrait render
 * into a request to a host the dataset chose — the row shows the same tinted initial a missing
 * asset already shows.
 */
internal fun assetModel(imageFromJson: String, fallbackPath: String): String {
    val candidate = if (isBundledAssetPath(imageFromJson)) imageFromJson else fallbackPath
    val clean = candidate.trim().removePrefix("/")
    return "file:///android_asset/$clean"
}

/**
 * Loads a bundled portrait from assets, or shows a role/brand-tinted initial tile when the
 * asset is missing or fails to decode. [stateKey] resets the loading state when the asset changes.
 */
@Composable
private fun AssetPortrait(
    model: String,
    initial: String,
    tint: Color,
    modifier: Modifier,
    contentScale: ContentScale,
    contentDescription: String?,
    stateKey: Any,
    placeholderModel: String? = null
) {
    var state by remember(stateKey, model) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
    if (state is AsyncImagePainter.State.Error) {
        FallbackPortrait(initial = initial, tint = tint, modifier = modifier, contentDescription = contentDescription)
    } else {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            // Wallpaper placeholder behind the portrait until it decodes (Batch 9 item 0.6).
            // Decorative: cleared from semantics; the portrait carries the description.
            if (placeholderModel != null && state !is AsyncImagePainter.State.Success) {
                AsyncImage(
                    model = placeholderModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clearAndSetSemantics {}
                )
            }
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onState = { state = it }
            )
        }
    }
}

@Composable
fun HeroImage(
    hero: Hero,
    modifier: Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String = hero.name
) {
    AssetPortrait(
        model = assetModel(
            hero.image.ifBlank { hero.portrait },
            "heroes/portraits/${hero.slug.ifBlank { hero.id.toString() }}.webp"
        ),
        initial = hero.name.firstOrNull()?.uppercase(Locale.ROOT) ?: "?",
        tint = roleColor(hero.role),
        modifier = modifier,
        contentScale = contentScale,
        contentDescription = contentDescription,
        stateKey = hero.id,
        placeholderModel = hero.wallpaperPath?.let { assetModel("", it) }
    )
}

/**
 * Decorative landscape default-skin wallpaper layer (`heroes/wallpapers/{heroId}.webp`).
 *
 * Strictly loads through [assetModel] (`file:///android_asset/…`) and silently renders nothing
 * when the wallpaper bundle has not been fetched yet or a hero has no default `skin00` file.
 * Draws directional scrims in [surfaceColor] only after decode succeeds so foreground text
 * keeps high contrast in both light and dark themes.
 */
@Composable
fun HeroWallpaperBackdrop(
    hero: Hero,
    modifier: Modifier = Modifier,
    fadeBottom: Boolean = false,
    surfaceColor: Color = MaterialTheme.colorScheme.surfaceContainer
) {
    val path = hero.wallpaperPath ?: return
    val model = remember(hero.id, path) { assetModel("", path) }
    var state by remember(hero.id, model) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }
    if (state is AsyncImagePainter.State.Error) return

    Box(modifier = modifier.clearAndSetSemantics {}) {
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            modifier = Modifier.fillMaxSize(),
            onState = { state = it }
        )
        if (state is AsyncImagePainter.State.Success) {
            val endAlpha = if (fadeBottom) 0.48f else 0.54f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to surfaceColor,
                            0.42f to surfaceColor.copy(alpha = 0.88f),
                            0.74f to surfaceColor.copy(alpha = endAlpha + 0.14f),
                            1.0f to surfaceColor.copy(alpha = endAlpha)
                        )
                    )
            )
            if (fadeBottom) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.58f to surfaceColor.copy(alpha = 0.25f),
                                1.0f to surfaceColor
                            )
                        )
                )
            }
        }
    }
}

@Composable
fun ItemImage(
    item: Item,
    modifier: Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String = item.name
) {
    val primary = assetModel(item.image, "items/portraits/${item.id}.webp")
    val equipmentFallback = assetModel("", "icons/equipment/${item.id}.webp")
    val models = remember(item.id, primary, equipmentFallback) {
        if (item.id > 0 && equipmentFallback != primary) listOf(primary, equipmentFallback) else listOf(primary)
    }
    ChainedAssetPortrait(
        models = models,
        initial = item.name.firstOrNull()?.uppercase(Locale.ROOT) ?: "?",
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier,
        contentScale = contentScale,
        contentDescription = contentDescription,
        stateKey = item.id
    )
}

/**
 * Tries each bundled `file:///android_asset/…` [models] entry in order, degrading to
 * [FallbackPortrait] only after every candidate fails to decode.
 */
@Composable
internal fun ChainedAssetPortrait(
    models: List<String>,
    initial: String,
    tint: Color,
    modifier: Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String? = null,
    stateKey: Any
) {
    var index by remember(stateKey, models) { mutableStateOf(0) }
    val current = models.getOrNull(index)
    if (current == null) {
        FallbackPortrait(initial = initial, tint = tint, modifier = modifier, contentDescription = contentDescription)
    } else {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            AsyncImage(
                model = current,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onState = { state ->
                    if (state is AsyncImagePainter.State.Error) {
                        index += 1
                    }
                }
            )
        }
    }
}

/**
 * Renders a portrait for a patch-notes entry even when the APK catalogue lacks the item row:
 * tries `item.image` -> `items/portraits/{id}.webp` -> `icons/equipment/{id}.webp` -> initial tile.
 */
@Composable
internal fun PatchItemPortrait(
    item: Item?,
    itemId: Int,
    itemName: String,
    modifier: Modifier,
    contentDescription: String? = null
) {
    val models = remember(item?.id, item?.image, itemId) {
        if (itemId <= 0 && item == null) emptyList()
        else buildList {
            val id = item?.id ?: itemId
            add(assetModel(item?.image.orEmpty(), "items/portraits/$id.webp"))
            val eq = assetModel("", "icons/equipment/$id.webp")
            if (eq !in this) add(eq)
        }
    }
    ChainedAssetPortrait(
        models = models,
        initial = (item?.name ?: itemName).firstOrNull()?.uppercase(Locale.ROOT) ?: "?",
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier,
        contentDescription = contentDescription,
        stateKey = "patch_item_${item?.id ?: itemId}"
    )
}

/**
 * Loads a bundled dataset icon (`icons/<family>/<id>.webp`, support/docs/main/data.md
 * "Media datasets") and falls back to a tinted initial tile when the icon is
 * absent or fails to decode — the image generation is optional, so a generation
 * built before support/scripts/datasets/build_image_assets.py ran never breaks a row.
 */
@Composable
fun AssetIcon(
    path: String,
    initial: String,
    tint: Color,
    modifier: Modifier,
    contentDescription: String?,
    stateKey: Any
) {
    AssetPortrait(
        model = assetModel("", path),
        initial = initial,
        tint = tint,
        modifier = modifier,
        contentScale = ContentScale.Crop,
        contentDescription = contentDescription,
        stateKey = stateKey
    )
}

@Composable
private fun FallbackPortrait(
    initial: String,
    tint: Color,
    modifier: Modifier,
    contentDescription: String?
) {
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    BoxWithConstraints(
        modifier = modifier
            .background(
                Brush.linearGradient(
                    listOf(tint.copy(alpha = 0.62f), tint.copy(alpha = 0.24f), base)
                )
            )
            .then(
                if (!contentDescription.isNullOrBlank()) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier.clearAndSetSemantics {}
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        val side = minOf(maxWidth, maxHeight).value
        val basis = if (side.isFinite()) side else 48f
        Text(
            text = initial,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.ExtraBold,
            fontSize = (basis * 0.40f).coerceIn(12f, 36f).sp
        )
    }
}

@Composable
fun AssetImage(
    hero: Hero,
    modifier: Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String = hero.name
) {
    HeroImage(hero, modifier, contentScale, contentDescription)
}

@Composable
fun AssetImage(
    item: Item,
    modifier: Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String = item.name
) {
    ItemImage(item, modifier, contentScale, contentDescription)
}

/**
 * Preload bundled asset [models] through Coil's loader, off the main thread (Batch 9 item 0.6).
 * Used for the visible grid/list window; failures are ignored because AsyncImage remains
 * the fallback path whenever a preload misses.
 */
internal suspend fun preloadAssetModels(context: Context, models: List<String>) {
    if (models.isEmpty()) return
    val loader = ImageLoader.Builder(context.applicationContext).build()
    withContext(Dispatchers.IO) {
        models.forEach { model ->
            runCatching {
                loader.execute(ImageRequest.Builder(context).data(model).build())
            }
        }
    }
}

package com.mlbb.plus.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.mlbb.plus.ui.model.heroWallpaperPath
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Dominant sRGB color as a packed `0xAARRGGBB` int, via 4-bit-per-channel quantization.
 * Pure Kotlin (no Android types) so the rule is covered by fast JVM unit tests.
 * Pixels with alpha < 0x80 are skipped; the winning bucket's average color is returned.
 */
internal fun dominantArgb(pixels: IntArray): Int? {
    if (pixels.isEmpty()) return null
    val counts = IntArray(4096)
    val sums = LongArray(4096 * 3)
    pixels.forEach { argb ->
        if (argb ushr 24 < 0x80) return@forEach
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val bucket = ((r ushr 4) shl 8) or ((g ushr 4) shl 4) or (b ushr 4)
        counts[bucket] += 1
        sums[bucket * 3] += r
        sums[bucket * 3 + 1] += g
        sums[bucket * 3 + 2] += b
    }
    val best = counts.indices.maxByOrNull { counts[it] } ?: return null
    val count = counts[best]
    if (count == 0) return null
    val r = (sums[best * 3] / count).toInt()
    val g = (sums[best * 3 + 1] / count).toInt()
    val b = (sums[best * 3 + 2] / count).toInt()
    return 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
}

private val paletteCache = ConcurrentHashMap<Int, Int>()

/**
 * Dominant wallpaper color for [heroId], decoded off the main thread through Coil and
 * cached per hero id. Null when the wallpaper is missing or fails to decode, so callers
 * keep their theme fallback (graceful degradation, Batch 9 guardrail).
 */
internal suspend fun loadHeroPalette(context: Context, heroId: Int): Int? {
    paletteCache[heroId]?.let { return it }
    val path = heroWallpaperPath(heroId) ?: return null
    val bitmap = withContext(Dispatchers.IO) {
        runCatching {
            val loader = ImageLoader.Builder(context.applicationContext).build()
            val request = ImageRequest.Builder(context)
                .data("file:///android_asset/$path")
                .allowHardware(false)
                .build()
            val result = loader.execute(request)
            ((result as? SuccessResult)?.image as? BitmapDrawable)?.bitmap
        }.getOrNull()
    } ?: return null
    val sampled = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
    val pixels = IntArray(32 * 32)
    sampled.getPixels(pixels, 0, 32, 0, 0, 32, 32)
    val color = dominantArgb(pixels) ?: return null
    paletteCache[heroId] = color
    return color
}

/** Observe the dominant wallpaper color for [heroId]; null until loaded or when unavailable. */
@Composable
internal fun rememberHeroPalette(heroId: Int): State<Int?> {
    val context = LocalContext.current
    return produceState<Int?>(initialValue = null, key1 = heroId) {
        value = loadHeroPalette(context = context, heroId = heroId)
    }
}

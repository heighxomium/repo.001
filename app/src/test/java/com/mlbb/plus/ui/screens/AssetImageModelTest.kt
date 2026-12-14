package com.mlbb.plus.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P2.06: a dataset string may name a bundled asset, and nothing else.
 *
 * The contract (§8.4/§11) says `AssetImage` is restricted to bundled-relative models "so a dataset
 * string cannot reach an arbitrary scheme/host". Before this test the code did the opposite: it
 * passed `http://`, `https://`, `file://` and `content://` values straight to Coil, so a downloaded
 * generation could point a portrait at a tracker, at an arbitrary local file, or at a content
 * provider. These are pure functions, so the pin costs nothing.
 */
class AssetImageModelTest {

    @Test
    fun aRelativeAssetPathBecomesBundledAssetModel() {
        assertEquals(
            "file:///android_asset/heroes/portraits/alpha.webp",
            assetModel("heroes/portraits/alpha.webp", "heroes/portraits/fallback.webp")
        )
        // A leading slash is tolerated: it is still inside the asset tree.
        assertEquals(
            "file:///android_asset/items/portraits/1.webp",
            assetModel(imageFromJson = "/items/portraits/1.webp", fallbackPath = "items/portraits/0.webp")
        )
    }

    @Test
    fun everySchemeIsRejectedInFavourOfTheBundledFallback() {
        val rejected = listOf(
            "https://tracker.example/hero.webp",
            "http://tracker.example/hero.webp",
            "file:///data/data/com.mlbb.plus/files/secret.webp",
            "content://com.example.provider/hero.webp",
            "data:image/png;base64,AAAA",
            "//tracker.example/hero.webp",
            "heroes/../../files/secret.webp",
            "   "
        )
        rejected.forEach { value ->
            assertFalse("\"$value\" must not be accepted as a bundled path", isBundledAssetPath(value))
            assertEquals(
                "the fallback is what Coil sees for \"$value\"",
                "file:///android_asset/heroes/portraits/fallback.webp",
                assetModel(value, "heroes/portraits/fallback.webp")
            )
        }
    }

    @Test
    fun anAbsentDatasetValueUsesTheRecordsOwnBundledDefault() {
        assertEquals(
            "file:///android_asset/items/portraits/3047.webp",
            assetModel(imageFromJson = "", fallbackPath = "items/portraits/3047.webp")
        )
        assertTrue(isBundledAssetPath("icons/spell/123.webp"))
    }
}

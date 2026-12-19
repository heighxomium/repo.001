package com.mlbb.plus.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM tests for [dominantArgb]; the asset decoder itself needs a device and is CI/device-checked. */
class HeroPaletteTest {

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun dominantArgbHandlesEmptyTransparentAndSingleColorInputs() {
        assertNull(dominantArgb(intArrayOf()))
        // Fully transparent pixels are skipped, so nothing remains to dominate.
        assertNull(dominantArgb(intArrayOf(argb(0x00, 0xFF, 0x00, 0x00))))
        assertEquals(
            0xFFFF0000.toInt(),
            dominantArgb(intArrayOf(argb(0xFF, 0xFF, 0x00, 0x00)))
        )
    }

    @Test
    fun dominantArgbPicksTheLargestClusterAndAveragesWithinIt() {
        val red = argb(0xFF, 0xF0, 0x10, 0x10)
        val redVariant = argb(0xFF, 0xF2, 0x12, 0x12) // same 4-bit bucket as red
        val blue = argb(0xFF, 0x00, 0x00, 0xF0)
        val pixels = IntArray(101) { if (it < 100) red else blue }
        pixels[100] = blue
        val withVariant = pixels.copyOf(101).also { it[99] = redVariant }
        val dominant = dominantArgb(withVariant) ?: error("expected a dominant color")
        // The red bucket wins 100:1; the average stays inside the red bucket's range.
        val r = (dominant ushr 16) and 0xFF
        val g = (dominant ushr 8) and 0xFF
        val b = dominant and 0xFF
        assertTrue(r in 0xF0..0xF2)
        assertTrue(g in 0x10..0x12)
        assertTrue(b in 0x10..0x12)
    }

    @Test
    fun dominantArgbIgnoresMostlyTransparentPixels() {
        val opaqueGreen = argb(0xFF, 0x00, 0xF0, 0x00)
        val pixels = intArrayOf(argb(0x20, 0xFF, 0xFF, 0xFF), opaqueGreen, opaqueGreen)
        assertEquals(0xFF00F000.toInt(), dominantArgb(pixels))
    }
}

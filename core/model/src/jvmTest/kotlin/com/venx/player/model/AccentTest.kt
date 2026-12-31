package com.venx.player.model

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The colour a cover suggests, decided from pixels, proven without a phone or a picture. */
class AccentTest {

    private fun argb(r: Int, g: Int, b: Int, a: Int = 255) =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun image(width: Int, height: Int, fill: (Int, Int) -> Int): IntArray {
        val pixels = IntArray(width * height)
        for (y in 0 until height) for (x in 0 until width) pixels[y * width + x] = fill(x, y)
        return pixels
    }

    private fun hueOf(color: Int): Float {
        val r = ((color shr 16) and 0xFF) / 255.0
        val g = ((color shr 8) and 0xFF) / 255.0
        val b = (color and 0xFF) / 255.0
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val d = max - min
        if (d == 0.0) return -1f
        return when (max) {
            r -> (60 * (((g - b) / d) % 6)).toFloat()
            g -> (60 * (((b - r) / d) + 2)).toFloat()
            else -> (60 * (((r - g) / d) + 4)).toFloat()
        }.let { if (it < 0) it + 360f else it }
    }

    @Test
    fun `a red cover gives a red accent`() {
        val pixels = image(40, 40) { _, _ -> argb(200, 30, 30) }
        val accent = Accent.from(pixels, 40, 40)
        assertNotNull(accent)
        val hue = hueOf(accent!!)
        assertTrue("expected a red hue, got $hue", hue < 20f || hue > 340f)
    }

    @Test
    fun `a grey cover has no accent to give`() {
        val pixels = image(40, 40) { _, _ -> argb(128, 128, 128) }
        assertNull(Accent.from(pixels, 40, 40))
    }

    @Test
    fun `a black cover has no accent to give`() {
        val pixels = image(40, 40) { _, _ -> argb(0, 0, 0) }
        assertNull(Accent.from(pixels, 40, 40))
    }

    @Test
    fun `a small vivid object beats a large washed-out field`() {
        // A grey photograph with one bright green thing in it: the thing is what a person calls
        // the colour of the cover, and the rule has to agree with them.
        val pixels = image(40, 40) { x, y ->
            if (x in 18..21 && y in 18..21) argb(20, 220, 60) else argb(150, 145, 140)
        }
        val accent = Accent.from(pixels, 40, 40)
        assertNotNull(accent)
        val hue = hueOf(accent!!)
        assertTrue("expected a green hue, got $hue", hue in 100f..160f)
    }

    @Test
    fun `the accent is usable on either palette`() {
        val pixels = image(40, 40) { _, _ -> argb(10, 10, 200) }
        val accent = Accent.from(pixels, 40, 40)!!
        val value = maxOf((accent shr 16) and 0xFF, (accent shr 8) and 0xFF, accent and 0xFF) / 255.0
        assertTrue("an accent that is nearly black is not an accent, got $value", value >= 0.5)
    }

    @Test
    fun `an empty picture is not a crash`() {
        assertNull(Accent.from(IntArray(0), 0, 0))
    }
}

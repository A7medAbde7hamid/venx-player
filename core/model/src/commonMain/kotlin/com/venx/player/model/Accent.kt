package com.venx.player.model

/**
 * The colour a cover suggests, decided from its pixels.
 *
 * The rule is here rather than in the Android layer for the usual reason: it is a decision about
 * what counts as a cover's colour, not about how a picture is decoded, and a rule that lives in
 * the decode path can only be tested with a phone and a picture.
 *
 * What it does, in order:
 * 1. samples the pixels on a stride, so a 2000-pixel cover costs the same as a 200-pixel one;
 * 2. throws away the ones that cannot be an accent - nearly black, nearly white, and grey, which
 *    has no hue to take;
 * 3. buckets what is left by hue, and picks the bucket with the most weight, where weight is
 *    saturation times count: a small vivid area beats a large washed-out one, which is how a
 *    cover with one bright object in a grey photograph reads to a person;
 * 4. averages that bucket and then holds the result to a range of brightness and saturation that
 *    can actually be used as an accent on both the dark and the light palette.
 *
 * Null when nothing survives - a black-and-white cover, or one with no picture at all. A caller
 * that gets null keeps the palette's own accent, which is the honest answer: there was no colour
 * to take.
 */
object Accent {

    /** How far apart the samples are taken. Four is every sixteenth pixel. */
    private const val STRIDE = 4

    /** Twelve buckets of thirty degrees. Enough to tell red from orange, few enough to average. */
    private const val HUE_BUCKETS = 12

    /** Anything below this is shadow, not colour. */
    private const val MIN_VALUE = 0.18f

    /** Anything above this is a highlight, and reads as white rather than as a hue. */
    private const val MAX_VALUE = 0.94f

    /** Grey has no hue to take, and an accent taken from grey is grey. */
    private const val MIN_SATURATION = 0.22f

    /** What an accent has to be, so it reads as text and as a fill on either palette. */
    private const val OUT_SATURATION_MIN = 0.45f
    private const val OUT_SATURATION_MAX = 0.85f
    private const val OUT_VALUE_MIN = 0.55f
    private const val OUT_VALUE_MAX = 0.85f

    /**
     * The accent for a picture, as an ARGB int, or null when the picture has no colour worth
     * taking. [pixels] is row-major, as `Bitmap.getPixels` returns it.
     */
    fun from(pixels: IntArray, width: Int, height: Int): Int? {
        if (width <= 0 || height <= 0 || pixels.isEmpty()) return null
        val sums = DoubleArray(HUE_BUCKETS)
        val reds = DoubleArray(HUE_BUCKETS)
        val greens = DoubleArray(HUE_BUCKETS)
        val blues = DoubleArray(HUE_BUCKETS)

        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val index = y * width + x
                if (index < pixels.size) {
                    val pixel = pixels[index]
                    val a = (pixel ushr 24) and 0xFF
                    if (a >= 0x80) {
                        val r = ((pixel shr 16) and 0xFF) / 255.0
                        val g = ((pixel shr 8) and 0xFF) / 255.0
                        val b = (pixel and 0xFF) / 255.0
                        val hsv = toHsv(r, g, b)
                        if (hsv.value in MIN_VALUE..MAX_VALUE && hsv.saturation >= MIN_SATURATION) {
                            val bucket = ((hsv.hue / 360.0) * HUE_BUCKETS).toInt().coerceIn(0, HUE_BUCKETS - 1)
                            val weight = hsv.saturation
                            sums[bucket] += weight
                            reds[bucket] += r * weight
                            greens[bucket] += g * weight
                            blues[bucket] += b * weight
                        }
                    }
                }
                x += STRIDE
            }
            y += STRIDE
        }

        val best = sums.indices.maxByOrNull { sums[it] } ?: return null
        if (sums[best] <= 0.0) return null
        val weight = sums[best]
        val hsv = toHsv(reds[best] / weight, greens[best] / weight, blues[best] / weight)
        val saturation = hsv.saturation.coerceIn(OUT_SATURATION_MIN, OUT_SATURATION_MAX)
        val value = hsv.value.coerceIn(OUT_VALUE_MIN, OUT_VALUE_MAX)
        return fromHsv(hsv.hue, saturation, value)
    }

    private data class Hsv(val hue: Float, val saturation: Float, val value: Float)

    private fun toHsv(r: Double, g: Double, b: Double): Hsv {
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        val hue = when {
            delta == 0.0 -> 0f
            max == r -> (60 * (((g - b) / delta) % 6)).toFloat()
            max == g -> (60 * (((b - r) / delta) + 2)).toFloat()
            else -> (60 * (((r - g) / delta) + 4)).toFloat()
        }.let { if (it < 0) it + 360f else it }
        val saturation = if (max == 0.0) 0f else (delta / max).toFloat()
        return Hsv(hue, saturation, max.toFloat())
    }

    private fun fromHsv(hue: Float, saturation: Float, value: Float): Int {
        val c = (value * saturation).toDouble()
        val x = c * (1 - kotlin.math.abs((hue / 60f) % 2 - 1))
        val m = value - c
        val r: Double
        val g: Double
        val b: Double
        when {
            hue < 60f -> { r = c; g = x; b = 0.0 }
            hue < 120f -> { r = x; g = c; b = 0.0 }
            hue < 180f -> { r = 0.0; g = c; b = x }
            hue < 240f -> { r = 0.0; g = x; b = c }
            hue < 300f -> { r = x; g = 0.0; b = c }
            else -> { r = c; g = 0.0; b = x }
        }
        fun channel(v: Double) = ((v + m) * 255).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
}

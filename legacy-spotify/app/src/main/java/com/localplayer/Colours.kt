package com.localplayer

import kotlin.math.pow

private val FALLBACKS = intArrayOf(
    0xFFF2B705.toInt(), 0xFF1F6F78.toInt(), 0xFFF0698B.toInt(), 0xFFC9D8F0.toInt(),
    0xFF4A46A8.toInt(), 0xFF6BBF8A.toInt(), 0xFFF26B38.toInt()
)

/** For songs without a cover: always the same colour for the same [seed]. */
fun fallbackColour(seed: Int) = FALLBACKS[seed.mod(FALLBACKS.size)]

/** The strongest colour in a cover: the hue with the most colourful pixels, or the average if it is grey. */
fun coverColour(pixels: IntArray): Int {
    // One group for each twelfth of the colour wheel, then one for everything.
    val sums = Array(13) { LongArray(4) } // red, green, blue, weight
    for (pixel in pixels) {
        val r = pixel shr 16 and 255
        val g = pixel shr 8 and 255
        val b = pixel and 255
        val max = maxOf(r, g, b)
        val chroma = max - minOf(r, g, b)
        add(sums[12], r, g, b, 1)
        if (chroma < 40) continue
        val sixth = when (max) {
            r -> (g - b).toFloat() / chroma
            g -> 2 + (b - r).toFloat() / chroma
            else -> 4 + (r - g).toFloat() / chroma
        }
        add(sums[Math.round(sixth * 2).mod(12)], r, g, b, chroma)
    }
    val vivid = sums.take(12).maxByOrNull { it[3] }!!
    // Less than this is a speck, not the cover's colour.
    val from = if (vivid[3] > pixels.size * 5L) vivid else sums[12]
    val weight = from[3].coerceAtLeast(1)
    // Lifted a little, so a black cover still shows against the black screen.
    val (r, g, b) = List(3) { (from[it] / weight).toInt().coerceAtLeast(30) }
    return rgb(r, g, b)
}

private fun add(sum: LongArray, r: Int, g: Int, b: Int, weight: Int) {
    sum[0] += (r * weight).toLong()
    sum[1] += (g * weight).toLong()
    sum[2] += (b * weight).toLong()
    sum[3] += weight.toLong()
}

private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

fun luminance(colour: Int): Double {
    fun part(shift: Int): Double {
        val value = (colour shr shift and 255) / 255.0
        return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
}

/** Above this, black text reads better than white. */
fun isLight(colour: Int) = luminance(colour) > 0.18

/** White, or a near-black shade of the same colour: whichever can be read on [colour]. */
fun inkOn(colour: Int) =
    if (!isLight(colour)) 0xFFFFFFFF.toInt()
    else rgb((colour shr 16 and 255) / 24, (colour shr 8 and 255) / 24, (colour and 255) / 24)

package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColoursTest {
    private fun opaque(rgb: Int) = (0xFF shl 24) or rgb

    @Test
    fun picksTheVividColourOverAGreyMajority() {
        val cover = IntArray(100) { opaque(if (it < 30) 0xE02020 else 0x808080) }
        assertEquals(opaque(0xE02020), coverColour(cover))
    }

    @Test
    fun ignoresASpeckOfColour() {
        val cover = IntArray(1000) { opaque(if (it < 5) 0xFF0000 else 0x808080) }
        assertTrue((coverColour(cover) shr 16 and 255) in 0x80..0x84)
    }

    @Test
    fun copesWithAnEmptyCover() {
        coverColour(IntArray(0))
    }

    @Test
    fun textIsReadableOnEveryColour() {
        for (r in 0..255 step 15) for (g in 0..255 step 15) for (b in 0..255 step 15) {
            val ground = opaque((r shl 16) or (g shl 8) or b)
            val (dark, light) = listOf(luminance(ground), luminance(inkOn(ground))).sorted()
            val contrast = (light + 0.05) / (dark + 0.05)
            assertTrue("${Integer.toHexString(ground)} has $contrast", contrast >= 4.4)
        }
    }
}

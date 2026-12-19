package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteTest {
    private val red = 0xFFB02020.toInt()
    private val blue = 0xFF2040C0.toInt()

    @Test
    fun oneCoverStillGivesSixDifferentColours() {
        for (covers in listOf(emptyList(), listOf(red), listOf(red, red, red + 1), listOf(0xFF1E1E1E.toInt()))) {
            assertEquals(6, palette(covers).distinct().size)
        }
    }

    @Test
    fun keepsTheCoversOwnColours() {
        assertTrue(palette(listOf(red, blue)).containsAll(listOf(red, blue)))
    }

    @Test
    fun neverMoreThanSix() {
        assertEquals(6, palette(List(9) { 0xFF000000.toInt() or (it * 0x1A1A00 + 0x40) }).size)
    }
}

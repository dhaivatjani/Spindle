package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DialTest {
    @Test
    fun numbersTheScaleSparsely() {
        assertEquals(1, minutesPerMark(0))
        assertEquals(1, minutesPerMark(4 * 60_000))
        assertEquals(2, minutesPerMark(9 * 60_000))
        for (minutes in 1L..1000L) assertTrue(minutes / minutesPerMark(minutes * 60_000) <= 6)
    }
}

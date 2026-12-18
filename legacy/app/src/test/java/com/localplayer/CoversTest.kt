package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class CoversTest {
    @Test
    fun shrinksCoversWithoutGoingBelowTheTarget() {
        assertEquals(1, sampleSize(100, 100, 75))
        assertEquals(4, sampleSize(300, 300, 75))
        assertEquals(4, sampleSize(3000, 500, 100))
        assertEquals(1, sampleSize(0, 0, 75))
    }
}

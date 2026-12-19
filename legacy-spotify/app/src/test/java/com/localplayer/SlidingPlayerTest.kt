package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class SlidingPlayerTest {
    @Test
    fun letsGo() {
        fun goes(moved: Int, speed: Int) = goesOn(moved.toFloat(), speed.toFloat(), 1000, 750f)
        assertEquals(false, goes(moved = 200, speed = 0))
        assertEquals(true, goes(moved = 300, speed = 0))
        assertEquals("a flick needs no distance", true, goes(moved = 30, speed = 800))
        assertEquals("a flick back wins over distance", false, goes(moved = 900, speed = -800))
    }
}

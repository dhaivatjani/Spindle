package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class PauseTest {
    @Test
    fun waitsLongerEachTimeUpToADay() {
        assertEquals(60, pauseFor(retryAfter = 5, strikes = 1))
        assertEquals(240, pauseFor(retryAfter = 5, strikes = 3))
        assertEquals(500, pauseFor(retryAfter = 500, strikes = 1)) // Spotify's own wait wins when longer.
        assertEquals(86400, pauseFor(retryAfter = 5, strikes = 30))
    }
}

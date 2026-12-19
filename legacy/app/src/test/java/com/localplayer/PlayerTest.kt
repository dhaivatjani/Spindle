package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerTest {
    @Test
    fun stepsFollowThePlayOrder() {
        val shuffled = listOf(2, 0, 3, 1)
        assertEquals(3, stepInOrder(shuffled, 0, 1, wrap = false))
        assertEquals(2, stepInOrder(shuffled, 0, -1, wrap = false))
        assertEquals(INDEX_UNSET, stepInOrder(shuffled, 1, 1, wrap = false))
        assertEquals(INDEX_UNSET, stepInOrder(shuffled, 2, -1, wrap = false))
    }

    @Test
    fun repeatAllGoesRound() {
        assertEquals(0, stepInOrder(listOf(0, 1, 2), 2, 1, wrap = true))
        assertEquals(2, stepInOrder(listOf(0, 1, 2), 0, -1, wrap = true))
        assertEquals(INDEX_UNSET, stepInOrder(emptyList(), INDEX_UNSET, 1, wrap = true))
    }
}

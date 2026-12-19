package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class SongOrderTest {
    @Test
    fun customOrderKeepsItsPlacesAndAddsNewSongsLast() {
        assertEquals(listOf("c", "a", "b"), arrange(listOf("a", "b", "c"), listOf("c", "a", "b")))
        assertEquals("removed songs drop out", listOf("c", "b"), arrange(listOf("b", "c"), listOf("c", "a", "b")))
        assertEquals("new songs come last", listOf("b", "a", "d"), arrange(listOf("a", "b", "d"), listOf("b", "a")))
        assertEquals(listOf("a", "b"), arrange(listOf("a", "b"), emptyList()))
    }
}

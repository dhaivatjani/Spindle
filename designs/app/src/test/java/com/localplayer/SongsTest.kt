package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongsTest {
    @Test
    fun missingArtistTagsBecomeNull() {
        assertNull(artistOrNull(null))
        assertNull(artistOrNull(" "))
        assertNull(artistOrNull("<unknown>"))
        assertEquals("Björk", artistOrNull("Björk"))
    }
}

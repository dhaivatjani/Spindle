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

    @Test
    fun findsWhereASongIsOnItsVolume() {
        assertEquals(true to "Music/a.mp3", placeOnVolume("/storage/emulated/0/Music/a.mp3"))
        assertEquals(false to "Music/b/a.mp3", placeOnVolume("/storage/extSdCard/Music/b/a.mp3"))
        assertEquals(false to "a.mp3", placeOnVolume("/storage/1A2B-3C4D/a.mp3"))
        assertNull(placeOnVolume("/data/a.mp3"))
    }
}

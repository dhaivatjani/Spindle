package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchingTest {
    private fun song(title: String, artist: String?, seconds: Int, id: String = title) =
        Song(id, 0, title, artist, "", 0, 0, seconds * 1000L, 0)

    private fun find(title: String, artist: String, seconds: Int, vararg songs: Song) =
        Matcher(songs.toList()).find(Track(title, artist.split(", "), seconds * 1000L, null))

    private fun sure(title: String, artist: String, seconds: Int, song: Song) =
        find(title, artist, seconds, song).run { assertEquals(song, this.song); assertTrue(title, sure) }

    private fun maybe(title: String, artist: String, seconds: Int, song: Song) =
        find(title, artist, seconds, song).run { assertEquals(song, this.song); assertFalse(title, sure) }

    private fun missing(title: String, artist: String, seconds: Int, song: Song) =
        assertNull(title, find(title, artist, seconds, song).song)

    @Test
    fun sameSongWrittenDifferently() {
        sure("Akhar - From \"Lahoriye\" Soundtrack", "Amrinder Gill", 220, song("Akhar (From \"Lahoriye\" Soundtrack)", "Amrinder Gill, Jatinder Shah", 220))
        sure("Genda Phool", "Badshah, Payal Dev", 171, song("Genda Phool (feat. Payal Dev)", "Badshah, Payal Dev", 170))
        sure("You’re On Your Own, Kid", "Taylor Swift", 194, song("You're On Your Own, Kid", "Taylor Swift", 194))
        sure("Déjà Vu - 2011 Remaster", "Beyoncé", 240, song("Deja Vu", "Beyonce", 242))
        sure("Kala Chashma - MTV Unplugged Season 6", "Prem, Hardeep", 270, song("Kala Chashma (MTV Unplugged)", "Prem & Hardeep", 270))
        sure("दिल", "अरिजीत", 200, song("दिल", "अरिजीत", 200))
    }

    @Test
    fun vowelSignsMatterInOtherAlphabets() = missing("दिल", "अ", 200, song("दाल", "ब", 200))

    @Test
    fun anotherRecordingIsOnlyAMaybe() {
        maybe("All Too Well (Taylor's Version)", "Taylor Swift", 329, song("All Too Well", "Taylor Swift", 329))
        maybe("Batameez Dil", "Benny Dayal", 252, song("Batameez Dil (mtv Unplugged Version)", "Benny Dayal", 332))
        maybe("Red", "Taylor Swift", 223, song("Red", "Taylor Swift", 250))
    }

    @Test
    fun otherSpellingOrArtistIsOnlyAMaybe() {
        maybe("Rait Zaraa Si", "Arijit Singh", 291, song("Rait Zara Si", "Arijit Singh, Shashaa Tirupati", 291))
        maybe("Ilahi", "Arijit Singh", 229, song("Ilahi", null, 229))
    }

    @Test
    fun differentSongsStayMissing() {
        missing("Numb", "Linkin Park", 187, song("Doja", "Central Cee", 97))
        missing("Wait", "Maroon 5", 190, song("Wait", "M83", 343))
        missing("Ilahi", "Arijit Singh", 229, song("Reminder", "Arijit Singh", 229))
    }

    @Test
    fun picksTheRightRecording() {
        val plain = song("Haareya", "Arijit Singh", 208)
        val unplugged = song("Haareya (MTV Unplugged)", "Arijit Singh", 210)
        assertEquals(unplugged, find("Haareya - MTV Unplugged", "Arijit Singh", 209, plain, unplugged).song)
        assertEquals(plain, find("Haareya", "Arijit Singh", 210, unplugged, plain).song)
    }

    @Test
    fun asksAboutTheOneWithTheSameLength() {
        val solo = song("Girls Like You", "Maroon 5", 215)
        val duet = song("Girls Like You (feat. Cardi B) - Cardi B Version", "Maroon 5, Cardi B", 235)
        assertEquals(duet, find("Girls Like You (feat. Cardi B)", "Maroon 5, Cardi B", 235, solo, duet).song)
    }

    @Test
    fun artistsOnlyMatchByTheirOwnName() {
        assertTrue(sameName("Beyoncé", "beyonce"))
        assertTrue(sameName("Simon & Garfunkel", "Simon and Garfunkel"))
        assertTrue(sameName("100 RBH", "100RBH"))
        assertTrue(sameName("A.R. Rahman", "AR Rahman"))
        assertFalse(sameName("Arijit Singh", "Amit Trivedi"))
        assertFalse(sameName("Pritam Chakraborty", "Pritam"))
    }
}

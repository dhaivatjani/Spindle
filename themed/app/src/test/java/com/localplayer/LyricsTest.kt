package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsTest {
    @Test
    fun readsTimes() {
        val lyrics = parseLyrics("[ar:Someone]\r\n[00:01.50]One\r\n[00:10.5][01:04.123] Two\r\n[00:20]<00:20.10>Th<00:20.50>ree\r\n[00:30.00]")!!
        assertEquals(true, lyrics.timed)
        assertEquals(
            listOf(LyricLine(1_500, "One"), LyricLine(10_500, "Two"), LyricLine(20_000, "Three"), LyricLine(30_000, PAUSE), LyricLine(64_123, "Two")),
            lyrics.lines
        )
        assertEquals(listOf(-1, 0, 0, 1, 4), listOf(0L, 1_500, 10_499, 10_500, 999_999).map(lyrics::lineAt))
        assertEquals(listOf(1_000L, 0), parseLyrics("[offset:+500]\n[00:01.50]One\n[00:00.20]Early")!!.lines.map { it.at }.sortedDescending())
    }

    @Test
    fun readsPlainWords() {
        assertEquals(Lyrics(listOf("[Chorus]", "One", "", "Two").map { LyricLine(0, it) }, false), parseLyrics("[Chorus]\rOne\r\rTwo\n"))
        assertEquals(Lyrics(listOf("One", "Two").map { LyricLine(0, it) }, false), parseLyrics("[00:00.00]One\n[00:00.00]Two"))
        for (none in listOf("", "\n \n", "[00:00.00]")) assertNull(parseLyrics(none))
    }

    @Test
    fun picksTheSameRecording() {
        val song = Song("", 0, "Song (From \"Film\")", "Singer, Writer", "", 0, 0, 200_000, 0)
        fun found(seconds: Int, timed: String, plain: String = "", title: String = "Song", artist: String = "Writer") =
            FoundLyrics(title, artist, seconds * 1000L, timed, plain)
        assertEquals("near", bestLyrics(song, listOf(found(203, "far"), found(201, "near"), found(200, "", "plain"))))
        assertEquals("plain", bestLyrics(song, listOf(found(206, "late", "plain"))))
        assertNull(bestLyrics(song, listOf(
            found(200, "x", artist = "Stranger"), found(200, "x", title = "Other"), found(200, "x", title = "Song (Live)"), found(260, "x", "x"), found(200, "")
        )))
    }
}

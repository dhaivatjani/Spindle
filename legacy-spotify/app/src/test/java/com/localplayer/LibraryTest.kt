package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryTest {
    private fun song(
        title: String, artist: String?, album: Long = 1, track: Int = 0, length: Long = 0, added: Long = 0
    ) = Song("/$title", title.hashCode().toLong(), title, artist, "Album $album", album, track, length, added)

    private val a = song("Ae Dil", "Pritam, Arijit Singh", track = 2, length = 300, added = 1)
    private val b = song("Bulleya", "Pritam, Amit Mishra", track = 1, length = 100, added = 3)
    private val c = song("Closer", null, album = 2, length = 200, added = 2)
    private val library = Library(listOf(a, b, c))

    @Test
    fun groupsByEachArtist() {
        assertEquals(listOf("Amit Mishra", "Arijit Singh", "Pritam"), library.artists.map { it.title })
        assertEquals(listOf(a, b), library.artists.last().songs)
    }

    @Test
    fun albumsUseTrackOrderAndSharedArtist() {
        assertEquals(listOf(b, a), library.albums[0].songs)
        assertEquals("Pritam", library.albums[0].artist)
        assertNull(library.albums[1].artist)
    }

    @Test
    fun searchNeedsEveryWordInTheTitle() {
        assertEquals(listOf(a), library.search(" DIL  ae "))
        assertEquals("artists have their own tab", emptyList<Song>(), library.search("pritam"))
        assertEquals(emptyList<Song>(), library.search(" "))
    }

    @Test
    fun albumsMatchByTitle() {
        fun found(query: String) = library.albums.matching(query) { it.searchKey }.map { it.title }
        assertEquals(listOf("Album 1", "Album 2"), found("ALBUM"))
        assertEquals(emptyList<String>(), found("pritam"))
        assertEquals(emptyList<String>(), found(""))
    }

    @Test
    fun sorts() {
        assertEquals(listOf(b, a, c), Sort.ARTIST.apply(library.songs))
        assertEquals(listOf(b, c, a), Sort.ADDED.apply(library.songs))
        assertEquals(listOf(a, c, b), Sort.LENGTH.apply(library.songs))
    }

    @Test
    fun formatsDuration() {
        assertEquals("3:05", formatDuration(185_900))
        assertEquals("61:00", formatDuration(3_660_000))
    }
}

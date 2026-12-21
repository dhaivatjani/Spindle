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

    @Test
    fun groupSorts() {
        fun titles(sort: GroupSort) = sort.apply(library.artists).map { it.title }
        // Pritam has 2 songs (newest added 3), Arijit Singh and Amit Mishra 1 each (added 1 and 3).
        assertEquals(listOf("Amit Mishra", "Arijit Singh", "Pritam"), titles(GroupSort.NAME))
        assertEquals(listOf("Pritam", "Arijit Singh", "Amit Mishra"), titles(GroupSort.NAME_DESCENDING))
        assertEquals(listOf("Pritam", "Amit Mishra", "Arijit Singh"), titles(GroupSort.MOST_SONGS))
        assertEquals(listOf("Amit Mishra", "Arijit Singh", "Pritam"), titles(GroupSort.FEWEST_SONGS))
        assertEquals(listOf("Amit Mishra", "Pritam", "Arijit Singh"), titles(GroupSort.RECENT))
        assertEquals(listOf("Arijit Singh", "Amit Mishra", "Pritam"), titles(GroupSort.OLDEST))
    }

    @Test
    fun albumYears() {
        val old = Song("/o", 1, "O", null, "Old", 1, 0, 0, 0, year = 1999)
        val new = Song("/n", 2, "N", null, "New", 2, 0, 0, 0, year = 2020)
        val none = Song("/x", 3, "X", null, "Ageless", 3, 0, 0, 0)
        val albums = Library(listOf(new, none, old)).albums
        fun titles(sort: GroupSort) = sort.apply(albums).map { it.title }
        assertEquals(listOf("New", "Old", "Ageless"), titles(GroupSort.YEAR_NEWEST))
        assertEquals(listOf("Old", "New", "Ageless"), titles(GroupSort.YEAR_OLDEST)) // No year goes last both ways.
    }

    @Test
    fun songSorts() {
        fun titles(sort: Sort) = sort.apply(library.songs).map { it.title }
        assertEquals(listOf("Closer", "Bulleya", "Ae Dil"), titles(Sort.TITLE_DESCENDING))
        assertEquals(listOf("Ae Dil", "Closer", "Bulleya"), titles(Sort.OLDEST))
        assertEquals(listOf("Bulleya", "Closer", "Ae Dil"), titles(Sort.SHORTEST))
    }
}

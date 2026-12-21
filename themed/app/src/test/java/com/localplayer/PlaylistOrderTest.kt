package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistOrderTest {
    private val lists = listOf(
        SpotifyPlaylist("b", "beta", "", 10),
        SpotifyPlaylist("a", "Alpha", "", -1),
        SpotifyPlaylist("c", "Gamma", "", 3),
    )
    private val changed = mapOf("b" to "2024-05-01T10:00:00Z", "c" to "2025-01-01T00:00:00Z", "a" to "")

    private fun names(order: PlaylistOrder) = sortPlaylists(lists, order, changed).map { it.name }

    @Test
    fun sixOrders() {
        assertEquals(listOf("Alpha", "beta", "Gamma"), names(PlaylistOrder.NAME))
        assertEquals(listOf("Gamma", "beta", "Alpha"), names(PlaylistOrder.NAME_DESCENDING))
        assertEquals(listOf("Gamma", "beta", "Alpha"), names(PlaylistOrder.NEWEST)) // No date goes last.
        assertEquals(listOf("beta", "Gamma", "Alpha"), names(PlaylistOrder.OLDEST))
        assertEquals(listOf("beta", "Gamma", "Alpha"), names(PlaylistOrder.MOST_SONGS)) // Unknown count goes last.
        assertEquals(listOf("Gamma", "beta", "Alpha"), names(PlaylistOrder.FEWEST_SONGS))
    }
}

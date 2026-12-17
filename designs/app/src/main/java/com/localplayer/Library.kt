package com.localplayer

/** An album, artist or genre. [artist] is only set for albums whose songs share one. */
class Group(val key: String, val title: String, val artist: String?, val songs: List<Song>)

val byTitle = compareBy<Group, String>(String.CASE_INSENSITIVE_ORDER) { it.title }

/** [songs] must already be in title order. */
class Library(val songs: List<Song>, val genres: List<Group> = emptyList()) {
    val byId = songs.associateBy { it.id }

    val albums = songs.groupBy { it.albumId }.map { (id, members) ->
        val shared = members[0].artists.firstOrNull { name -> members.all { name in it.artists } }
        Group(id.toString(), members[0].album, shared, members.sortedBy { it.track })
    }.sortedWith(byTitle)

    val artists = songs.flatMap { song -> song.artists.map { it to song } }
        .groupBy({ it.first.lowercase() }, { it })
        .map { (key, pairs) -> Group(key, pairs[0].first, null, pairs.map { it.second }.distinct()) }
        .sortedWith(byTitle)

    /** Every word must appear in the title, artist or album. */
    fun search(query: String): List<Song> {
        val words = query.lowercase().split(' ').filter(String::isNotEmpty)
        return if (words.isEmpty()) emptyList() else songs.filter { song -> words.all { it in song.searchKey } }
    }
}

enum class Sort(val label: Int) {
    TITLE(R.string.sort_title),
    ARTIST(R.string.sort_artist),
    ADDED(R.string.sort_added),
    LENGTH(R.string.sort_length);

    fun apply(songs: List<Song>) = when (this) {
        TITLE -> songs
        ARTIST -> songs.sortedWith(
            compareBy<Song> { it.artist == null }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.artist.orEmpty() }
        )
        ADDED -> songs.sortedByDescending { it.added }
        LENGTH -> songs.sortedByDescending { it.durationMs }
    }
}

fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

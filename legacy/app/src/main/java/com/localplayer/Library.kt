package com.localplayer

/** An album, artist or genre. [artist] is only set for albums whose songs share one. */
class Group(val key: String, val title: String, val artist: String?, val songs: List<Song>) {
    val searchKey by lazy { title.lowercase() }
}

val byTitle = compareBy<Group, String>(String.CASE_INSENSITIVE_ORDER) { it.title }

/**
 * [songs] must already be in title order. Albums and artists are sorted out on first use: an old
 * phone takes seconds, and the songs can show meanwhile. [before] lends its own, for the same songs.
 */
class Library(val songs: List<Song>, val genres: List<Group> = emptyList(), before: Library? = null) {
    val byId: Map<String, Song> = before?.byId ?: songs.associateBy { it.id }

    val albums: List<Group> by before?.let { lazyOf(it.albums) } ?: lazy {
        songs.groupBy { it.albumId }.map { (id, members) ->
            val shared = members[0].artists.firstOrNull { name -> members.all { name in it.artists } }
            Group(id.toString(), members[0].album, shared, members.sortedBy { it.track })
        }.sortedWith(byTitle)
    }

    val artists: List<Group> by before?.let { lazyOf(it.artists) } ?: lazy {
        songs.flatMap { song -> song.artists.map { it to song } }
            .groupBy({ it.first.lowercase() }, { it })
            .map { (key, pairs) -> Group(key, pairs[0].first, null, pairs.map { it.second }.distinct()) }
            .sortedWith(byTitle)
    }

    fun withGenres(genres: List<Group>) = Library(songs, genres, this)

    /** By title only: artists and albums have search tabs of their own. */
    fun search(query: String) = songs.matching(query) { it.searchKey }
}

/** Those whose [key], in small letters, has every word of [query]. None for an empty query. */
fun <T> List<T>.matching(query: String, key: (T) -> String): List<T> {
    val words = query.lowercase().split(' ').filter(String::isNotEmpty)
    return if (words.isEmpty()) emptyList() else filter { each -> words.all { it in key(each) } }
}

/** [short] fits beside the sort button. */
enum class Sort(val label: Int, val short: Int) {
    TITLE(R.string.sort_title, R.string.short_a_z),
    ARTIST(R.string.sort_artist, R.string.short_artist),
    ADDED(R.string.sort_added, R.string.short_newest),
    LENGTH(R.string.sort_length, R.string.short_longest),
    TITLE_DESCENDING(R.string.sort_title_descending, R.string.short_z_a),
    OLDEST(R.string.sort_oldest, R.string.short_oldest),
    SHORTEST(R.string.sort_shortest, R.string.short_shortest);

    companion object {
        /** As the sort list shows them: each pair together. Saved choices keep the order above. */
        val menu = listOf(TITLE, TITLE_DESCENDING, ARTIST, ADDED, OLDEST, LENGTH, SHORTEST)
    }

    fun apply(songs: List<Song>) = when (this) {
        TITLE -> songs
        TITLE_DESCENDING -> songs.asReversed()
        ARTIST -> songs.sortedWith(
            compareBy<Song> { it.artist == null }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.artist.orEmpty() }
        )
        ADDED -> songs.sortedByDescending { it.added }
        LENGTH -> songs.sortedByDescending { it.durationMs }
        OLDEST -> songs.sortedBy { it.added }
        SHORTEST -> songs.sortedBy { it.durationMs }
    }
}

/** For the Playlists, Artists, Albums and Genres tabs. Ties go by name. The year orders are for albums. */
enum class GroupSort(val label: Int, val short: Int, val albumsOnly: Boolean = false) {
    NAME(R.string.group_sort_name, R.string.short_a_z),
    NAME_DESCENDING(R.string.group_sort_name_descending, R.string.short_z_a),
    MOST_SONGS(R.string.group_sort_most_songs, R.string.short_most),
    FEWEST_SONGS(R.string.group_sort_fewest_songs, R.string.short_fewest),
    RECENT(R.string.group_sort_recent, R.string.short_newest),
    YEAR_NEWEST(R.string.group_sort_year_newest, R.string.short_year_newest, albumsOnly = true),
    YEAR_OLDEST(R.string.group_sort_year_oldest, R.string.short_year_oldest, albumsOnly = true),
    OLDEST(R.string.group_sort_oldest, R.string.short_oldest);

    companion object {
        /** As the sort list shows them: each pair together. Saved choices keep the order above. */
        val menu = listOf(NAME, NAME_DESCENDING, RECENT, OLDEST, MOST_SONGS, FEWEST_SONGS, YEAR_NEWEST, YEAR_OLDEST)
    }

    // Not reversed() or thenComparing(): Android 5 lacks them.
    fun apply(groups: List<Group>): List<Group> = groups.sortedWith(when (this) {
        NAME -> byTitle
        NAME_DESCENDING -> compareByDescending(String.CASE_INSENSITIVE_ORDER, Group::title)
        MOST_SONGS -> compareByDescending<Group> { it.songs.size }.then(byTitle)
        FEWEST_SONGS -> compareBy<Group> { it.songs.size }.then(byTitle)
        RECENT -> compareByDescending<Group> { group -> group.songs.maxOfOrNull { it.added } ?: Long.MIN_VALUE }.then(byTitle)
        OLDEST -> compareBy<Group> { group -> group.songs.maxOfOrNull { it.added } ?: Long.MAX_VALUE }.then(byTitle)
        YEAR_NEWEST -> compareBy<Group, Int?>(nullsLast(reverseOrder()), ::yearOf).then(byTitle)
        YEAR_OLDEST -> compareBy<Group, Int?>(nullsLast(), ::yearOf).then(byTitle)
    })
}

/** An album's year: the newest its songs give; null if none gives one. */
fun yearOf(group: Group) = group.songs.maxOfOrNull { it.year }?.takeIf { it > 0 }

fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

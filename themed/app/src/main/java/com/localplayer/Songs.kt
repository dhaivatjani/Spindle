package com.localplayer

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore.Audio.Genres
import android.provider.MediaStore.Audio.Media
import android.provider.MediaStore.UNKNOWN_STRING
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

/** [id] is the file path: MediaStore's own ids change when the SD card is re-scanned. */
data class Song(
    val id: String,
    val storeId: Long,
    val title: String,
    val artist: String?,
    val album: String,
    val albumId: Long,
    val track: Int,
    val durationMs: Long,
    val added: Long,
    /** 0 if the tags give none. */
    val year: Int = 0
) {
    // shortcut: an artist with a comma in the name ("Tyler, The Creator") is split in two.
    val artists = artist?.split(", ", "; ")?.map(String::trim)?.filter(String::isNotEmpty).orEmpty()
    val searchKey = title.lowercase()
    val artUri: Uri by lazy {
        val art = albumArt(albumId)
        if (coverEdits == 0) art else art.buildUpon().appendQueryParameter("edit", coverEdits.toString()).build()
    }
    val mediaItem: MediaItem by lazy {
        MediaItem.Builder()
            .setMediaId(id)
            .setUri(ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, storeId))
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(title).setArtist(artist).setArtworkUri(artUri).build()
            )
            .build()
    }

    /** Marked, so later songs can line up behind it. shortcut: the mark is lost when the app closes. */
    fun queuedItem(): MediaItem = mediaItem.buildUpon().setMediaMetadata(
        mediaItem.mediaMetadata.buildUpon().setExtras(Bundle().apply { putBoolean(QUEUED, true) }).build()
    ).build()
}

private const val QUEUED = "queued"
val MediaItem.isQueued get() = mediaMetadata.extras?.getBoolean(QUEUED) == true

/** How often covers were edited since the app started. Android ignores it in the address. */
@Volatile
var coverEdits = 0

fun albumArt(albumId: Long): Uri =
    ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)

/** MediaStore reports missing artist tags as "<unknown>". */
fun artistOrNull(raw: String?) = raw?.takeUnless { it.isBlank() || it == UNKNOWN_STRING }

@Suppress("DEPRECATION") // DATA is still the only stable name for a file.
fun loadSongs(resolver: ContentResolver, only: String = "1", vararg values: String): List<Song> = buildList {
    resolver.query(
        Media.EXTERNAL_CONTENT_URI,
        arrayOf(
            Media.DATA, Media._ID, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.ALBUM_ID,
            Media.TRACK, Media.DURATION, Media.DATE_ADDED, Media.YEAR
        ),
        "${Media.IS_MUSIC} != 0 AND $only",
        values,
        "${Media.TITLE} COLLATE NOCASE"
    )?.use { row ->
        while (row.moveToNext()) {
            val song = Song(
                id = row.getString(0) ?: row.getString(1),
                storeId = row.getLong(1),
                title = row.getString(2).orEmpty(),
                artist = artistOrNull(row.getString(3)),
                album = row.getString(4).orEmpty(),
                albumId = row.getLong(5),
                track = row.getInt(6),
                durationMs = row.getLong(7),
                added = row.getLong(8),
                year = row.getInt(9)
            )
            song.mediaItem // Built here, off the main thread, so tapping a song is instant.
            add(song)
        }
    }
}

fun loadGenres(resolver: ContentResolver, songs: List<Song>): List<Group> {
    val byStoreId = songs.associateBy { it.storeId }
    val found = mutableMapOf<String, MutableSet<Song>>()
    resolver.query(
        Genres.EXTERNAL_CONTENT_URI, arrayOf(Genres._ID, Genres.NAME), null, null, null
    )?.use { genre ->
        while (genre.moveToNext()) {
            val name = artistOrNull(genre.getString(1)) ?: continue
            resolver.query(
                Genres.Members.getContentUri("external", genre.getLong(0)),
                arrayOf(Genres.Members.AUDIO_ID), null, null, null
            )?.use { member ->
                while (member.moveToNext()) {
                    byStoreId[member.getLong(0)]?.let { found.getOrPut(name) { mutableSetOf() }.add(it) }
                }
            }
        }
    }
    return found.map { (name, members) -> Group(name, name, null, songs.filter(members::contains)) }
        .sortedWith(byTitle)
}

package com.localplayer

import android.content.ContentResolver
import android.content.ContentUris
import android.annotation.TargetApi
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore.Audio.Media
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A song's file as Android's file picker service knows it, which is the only way to write to an SD card. */
class SongFile(val uri: Uri, val folder: Uri, val name: String)

/** "/storage/emulated/0/Music/a.mp3" is "Music/a.mp3" on the phone itself, "/storage/CARD/a.mp3" is "a.mp3" on a card. */
fun placeOnVolume(path: String): Pair<Boolean, String>? {
    val internal = Regex("/storage/emulated/\\d+/(.+)").matchEntire(path)
    if (internal != null) return true to internal.groupValues[1]
    return Regex("/storage/[^/]+/(.+)").matchEntire(path)?.let { false to it.groupValues[1] }
}

/** Whether a song can be saved now. Before Android 5 the app writes to the card itself, with no folder to ask for. */
fun canSave(resolver: ContentResolver, path: String) = Build.VERSION.SDK_INT < 21 || findSongFile(resolver, path) != null

/** Finds the song in the folders the user has opened to this app, or null if none holds it. */
@TargetApi(21)
fun findSongFile(resolver: ContentResolver, path: String): SongFile? {
    val (internal, place) = placeOnVolume(path) ?: return null
    for (permission in resolver.persistedUriPermissions) {
        if (!permission.isWritePermission) continue
        val tree = permission.uri
        val volume = DocumentsContract.getTreeDocumentId(tree).substringBefore(':')
        if ((volume == "primary") != internal) continue
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, "$volume:$place")
        val found = runCatching { // Throws for anything outside the opened folder.
            resolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.useCursor { it.moveToFirst() }
        }.getOrNull() == true
        if (found) return SongFile(
            uri,
            DocumentsContract.buildDocumentUriUsingTree(tree, "$volume:${place.substringBeforeLast('/', "")}"),
            place.substringAfterLast('/')
        )
    }
    return null
}

fun openSong(resolver: ContentResolver, song: Song): InputStream =
    resolver.openInputStream(ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, song.storeId))
        ?: throw IOException("No file for ${song.id}")

/**
 * Writes a complete copy next to the song and only then swaps the two, so a full card, a flat battery
 * or a pulled card cannot leave half a song. It also lets the song keep playing from the old file.
 */
@TargetApi(21) // Only reaches the document calls on Android 5 and later.
fun saveTag(resolver: ContentResolver, song: Song, changes: Map<Field, String>, cover: ByteArray?) {
    if (Build.VERSION.SDK_INT < 21) return saveTagInPlace(resolver, song, changes, cover)
    val file = findSongFile(resolver, song.id) ?: throw IOException("No access to ${song.id}")
    val tag = openSong(resolver, song).use(Id3::read).with(changes, cover)
    val copy = DocumentsContract.createDocument(resolver, file.folder, "application/octet-stream", "${file.name}.new")
        ?: throw IOException("Could not create a copy")
    var old: Uri? = null
    try {
        resolver.openFileDescriptor(copy, "w")!!.use { target ->
            val written = FileOutputStream(target.fileDescriptor).let { out ->
                openSong(resolver, song).use { copyWithTag(it, tag, out) }.also { out.fd.sync() }
            }
            if (target.statSize != written) throw IOException("Only ${target.statSize} of $written bytes arrived")
        }
        old = DocumentsContract.renameDocument(resolver, file.uri, "${file.name}.old")
            ?: throw IOException("Could not move the old file")
        DocumentsContract.renameDocument(resolver, copy, file.name) ?: throw IOException("Could not name the new file")
    } catch (e: Exception) {
        old?.let { DocumentsContract.renameDocument(resolver, it, file.name) }
        runCatching { DocumentsContract.deleteDocument(resolver, copy) }
        throw e
    }
    runCatching { DocumentsContract.deleteDocument(resolver, old) }
}

/** The same safe swap, straight on the file, which Android 4 still allows with the storage permission. */
private fun saveTagInPlace(resolver: ContentResolver, song: Song, changes: Map<Field, String>, cover: ByteArray?) {
    val file = File(song.id)
    val tag = openSong(resolver, song).use(Id3::read).with(changes, cover)
    val copy = File("${file.path}.new")
    val old = File("${file.path}.old")
    try {
        val written = FileOutputStream(copy).use { out ->
            openSong(resolver, song).use { copyWithTag(it, tag, out) }.also { out.fd.sync() }
        }
        if (copy.length() != written) throw IOException("Only ${copy.length()} of $written bytes arrived")
        if (!file.renameTo(old)) throw IOException("Could not move the old file")
        if (!copy.renameTo(file)) {
            old.renameTo(file)
            throw IOException("Could not name the new file")
        }
    } catch (e: Exception) {
        copy.delete()
        throw e
    }
    old.delete()
}

/** Has Android read the files again, and waits for it. */
fun rescan(context: Context, paths: List<String>) {
    val left = CountDownLatch(paths.size)
    MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ -> left.countDown() }
    left.await(30, TimeUnit.SECONDS)
}

/** Old Androids keep the first cover an album ever had. Without it they take a new one from the songs. */
fun forgetAlbumCovers(resolver: ContentResolver, songs: List<Song>) {
    if (Build.VERSION.SDK_INT < 29) for (uri in songs.map { albumArt(it.albumId) }.distinct()) {
        resolver.delete(uri, null, null)
    }
    coverEdits++ // Gives every cover a new address, so no remembered picture is used.
}

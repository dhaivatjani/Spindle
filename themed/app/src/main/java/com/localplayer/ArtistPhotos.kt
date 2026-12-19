package com.localplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import android.widget.ImageView
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** [link] is the artist's page on Spotify, which has to be offered beside the picture. */
class ArtistPhoto(val picture: Bitmap, val link: Uri)

private const val DAY = 24 * 60 * 60 * 1000L

/** For large photos: two days from the last visit, and never over two weeks. */
fun mayKeepPhoto(now: Long, visited: Long, fetched: Long) = now - visited in 0..2 * DAY && now - fetched in 0..14 * DAY

/** A new look shows up as a new address for the large photo. Nothing found keeps the old picture: small ones are never thrown away. */
fun oldPictureStays(hadPicture: Boolean, oldLarge: String?, newLarge: String?) = hadPicture && (newLarge == null || newLarge == oldLarge)

/** What is kept of an artist. No [link] means Spotify does not know them. The [large] photo is only an address. */
private class Saved(val fetched: Long, val link: String, val large: String, val small: ByteArray)

/**
 * Spotify's pictures of artists. Use it on the main thread. Small ones are kept for good and
 * [PhotoJob] checks them every two weeks; large ones only stay for a while after a visit.
 */
class ArtistPhotos(context: Context, private val spotify: Spotify) {
    private val disk = worker()
    private val network = worker() // Its own, so saved photos need not wait for new ones.
    private val main = Handler(Looper.getMainLooper())
    private val known = object : LruCache<String, ArtistPhoto>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ArtistPhoto) = value.picture.byteCount
    }
    private val unknown = HashSet<String>()

    /** Each file was last changed when its artist was last seen. */
    private val folder = folder(context)

    @Volatile
    private var kept = false

    /** Until when Spotify told us to leave it alone. */
    @Volatile
    private var pausedUntil = 0L

    /** Whether photos may show, so the credit should too. */
    val available get() = spotify.loggedIn || kept

    init {
        disk.execute {
            File(context.cacheDir, "artists").deleteRecursively() // Where they lived before.
            kept = !folder.list().isNullOrEmpty()
            for (large in folder.listFiles { _, name -> name.endsWith(LARGE) }.orEmpty()) {
                if (!runCatching { isFresh(large) }.getOrDefault(false)) large.delete()
            }
        }
    }

    private fun worker() =
        ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, LinkedBlockingQueue(), ThreadPoolExecutor.DiscardPolicy())

    /** For list rows, after their usual cover was set: puts the artist's photo over it. Null clears a reused row. */
    fun into(view: ImageView, artist: String?, size: Int) {
        view.setTag(R.id.cover, artist)
        if (artist != null) load(artist, size, { view.getTag(R.id.cover) == artist }) {
            view.tag = it.link // So the usual cover does not come over it.
            view.setImageBitmap(it.picture)
        }
    }

    /** Calls [done] only if there is a photo. Without a [size] it is the large one. */
    fun load(artist: String, size: Int?, wanted: () -> Boolean, done: (ArtistPhoto) -> Unit) {
        val file = fileOf(folder, artist)
        val key = "$artist@$size"
        known.get(key)?.let {
            disk.execute { touch(file) }
            return done(it)
        }
        if (artist in unknown) return
        fun show(photo: ArtistPhoto?) = main.post {
            if (photo == null) unknown += artist
            else {
                known.put(key, photo)
                if (wanted()) done(photo)
            }
        }
        disk.execute {
            if (!wanted()) return@execute
            val saved = read(file)
            touch(file)
            if (saved?.link?.isEmpty() == true) show(null)
            else saved?.let { runCatching { photo(it, file, size, mayDownload = false) }.getOrNull() }?.let(::show)
                ?: if (spotify.loggedIn) network.execute {
                    if (!wanted()) return@execute
                    runCatching {
                        // Another row may have fetched it meanwhile.
                        val artistNow = read(file) ?: if (System.currentTimeMillis() < pausedUntil) return@execute else {
                            Thread.sleep(300) // Spotify minds bursts.
                            fetch(spotify, artist, file)
                        }
                        show(if (artistNow.link.isEmpty()) null else photo(artistNow, file, size, mayDownload = true))
                    }.onFailure {
                        Log.w("ArtistPhotos", it)
                        if (it is HttpError && it.code == 429) pausedUntil = System.currentTimeMillis() + it.waitSeconds * 1000
                    }
                } else Unit
        }
    }

    private fun photo(saved: Saved, file: File, size: Int?, mayDownload: Boolean): ArtistPhoto? {
        val jpeg = if (size != null) saved.small else {
            val large = File(file.path + LARGE)
            if (large.isFile) large.readBytes()
            else if (!mayDownload || !spotify.loggedIn) return null
            else download(saved.large).also { bytes -> write(large) { it.write(bytes) } }
        }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)
        options.inSampleSize = if (size == null) 1 else sampleSize(options.outWidth, options.outHeight, size)
        options.inJustDecodeBounds = false
        val picture = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options) ?: throw IOException("Unreadable photo")
        return ArtistPhoto(picture, Uri.parse(saved.link))
    }

    fun close() {
        disk.shutdownNow()
        network.shutdownNow()
    }

    companion object {
        private const val LARGE = "-large"

        private fun folder(context: Context) = File(context.filesDir, "artists")

        private fun fileOf(folder: File, artist: String) = File(folder, UUID.nameUUIDFromBytes(artist.toByteArray()).toString())

        /** On logging out. The small ones stay, as asked. */
        fun forget(context: Context) = folder(context).listFiles { _, name -> name.endsWith(LARGE) }?.forEach { it.delete() }

        /**
         * Looks up every artist in [artists] not checked since [since], pausing between them.
         * Stops when [stop] says so, and throws when Spotify or the network fails. True once all are done.
         */
        fun update(context: Context, spotify: Spotify, artists: List<String>, since: Long, stop: () -> Boolean): Boolean {
            val folder = folder(context)
            for (artist in artists) {
                if (stop()) return false
                val file = fileOf(folder, artist)
                if ((read(file)?.fetched ?: 0) >= since) continue
                try {
                    fetch(spotify, artist, file)
                } catch (e: HttpError) {
                    if (e.code == 429 || e.code >= 500) throw e
                    Log.w("ArtistPhotos", "Skipped $artist", e) // One bad photo must not stop the rest.
                }
                Thread.sleep(1000) // Everyone with this app shares one limit.
            }
            return true
        }

        private fun fetch(spotify: Spotify, artist: String, file: File): Saved {
            val old = read(file)
            val page = spotify.artist(artist)
            val now = System.currentTimeMillis()
            val saved = when {
                oldPictureStays(old?.link?.isNotEmpty() == true, old?.large, page?.large) ->
                    Saved(now, page?.link ?: old!!.link, page?.large ?: old!!.large, old!!.small)
                page == null -> Saved(now, "", "", ByteArray(0))
                else -> Saved(now, page.link, page.large, download(page.small)).also {
                    File(file.path + LARGE).delete() // Belonged to the last look.
                }
            }
            write(file) {
                it.writeLong(saved.fetched)
                it.writeUTF(saved.link)
                it.writeUTF(saved.large)
                it.write(saved.small)
            }
            return saved
        }

        /** Null if there is none. */
        private fun read(file: File): Saved? = runCatching {
            DataInputStream(file.inputStream().buffered()).use {
                Saved(it.readLong(), it.readUTF(), it.readUTF(), it.readBytes())
            }
        }.getOrNull()

        private fun isFresh(file: File): Boolean {
            val details = File(file.path.removeSuffix(LARGE))
            val fetched = DataInputStream(details.inputStream()).use { it.readLong() }
            return mayKeepPhoto(System.currentTimeMillis(), file.lastModified(), fetched)
        }

        private fun touch(file: File) {
            for (each in listOf(file, File(file.path + LARGE))) each.setLastModified(System.currentTimeMillis())
        }

        /** A full phone should not stop the photo from showing. */
        private fun write(file: File, content: (DataOutputStream) -> Unit) {
            val new = File(file.path + ".new") // Never leaves half a file.
            runCatching {
                file.parentFile?.mkdirs()
                DataOutputStream(new.outputStream().buffered()).use(content)
                new.renameTo(file)
            }.onFailure { new.delete() }
        }
    }
}

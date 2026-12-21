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

/** shortcut: a developer's pause while testing other things. Saved photos still show; set false to fetch again. */
const val FETCH_PAUSED = false

/** When name matching last got better (spaces and dots stopped mattering): "not found" from before then is asked again. */
const val MATCHING_CHANGED = 1797876000000L // 21 December 2026, 23:30 in India.

/** The "fetched" time of a photo the person picked, or of "no photo" they asked for: never checked again. */
const val PICKED = Long.MAX_VALUE

/** For large photos: two days from the last visit, and never over two weeks. */
fun mayKeepPhoto(now: Long, visited: Long, fetched: Long) = now - visited in 0..2 * DAY && now - fetched in 0..14 * DAY

/** A new look shows up as a new address for the large photo. Nothing found keeps the old picture: small ones are never thrown away. */
fun oldPictureStays(hadPicture: Boolean, oldLarge: String?, newLarge: String?) = hadPicture && (newLarge == null || newLarge == oldLarge)

/** What is kept of an artist. No [link] means Spotify does not know them. The [large] photo is only an address. */
private class Saved(val fetched: Long, val link: String, val large: String, val small: ByteArray) {
    /** A "not found" from older matching rules, so not to be trusted. */
    val stale get() = link.isEmpty() && fetched < MATCHING_CHANGED
}

/**
 * Spotify's pictures of artists. Use it on the main thread. Small ones are kept for good and
 * [PhotoJob] checks them every week; large ones only stay for a while after a visit.
 */
class ArtistPhotos(private val context: Context, private val spotify: Spotify) {
    private val disk = worker()
    private val network = worker() // Its own, so saved photos need not wait for new ones.
    private val main = Handler(Looper.getMainLooper())
    private val known = object : LruCache<String, ArtistPhoto>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ArtistPhoto) = value.picture.byteCount
    }
    private val unknown = HashSet<String>()

    /** Each file was last changed when its artist was last seen. */
    private val folder = folder(context)

    /** Until when Spotify told us to leave it alone. */
    @Volatile
    private var pausedUntil = 0L

    /** Whether photos may show, so the credit should too. */
    val available get() = spotify.loggedIn && PhotoWork.showing(context)

    private val fetching get() = PhotoWork.fetching(context) && !FETCH_PAUSED

    /** Only one count at a time: every render asks. */
    private val counting = java.util.concurrent.atomic.AtomicBoolean()

    init {
        disk.execute {
            File(context.cacheDir, "artists").deleteRecursively() // Where they lived before.
            for (large in folder.listFiles { _, name -> name.endsWith(LARGE) }.orEmpty()) {
                if (!runCatching { isFresh(large) }.getOrDefault(false)) large.delete()
            }
        }
    }

    private fun worker() =
        ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, LinkedBlockingQueue(), ThreadPoolExecutor.DiscardPolicy())

    /** For list rows, after their usual cover was set: puts the artist's photo over it. Null clears a reused row. */
    fun into(view: ImageView, artist: String?, size: Int) {
        view.setTag(R.id.artist_photo, artist)
        if (artist != null && available) load(artist, size, { view.getTag(R.id.artist_photo) == artist }) {
            view.tag = it.link // So the usual cover does not come over it.
            view.setImageBitmap(it.picture)
        }
    }

    /** Calls [done] only if there is a photo. Without a [size] it is the large one. */
    fun load(artist: String, size: Int?, wanted: () -> Boolean, done: (ArtistPhoto) -> Unit) {
        if (!available) return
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
            if (saved?.link?.isEmpty() == true && !saved.stale) show(null)
            else saved?.let { runCatching { photo(it, file, size, mayDownload = false) }.getOrNull() }?.let(::show)
                ?: if (fetching) network.execute {
                    if (!wanted()) return@execute
                    runCatching {
                        // Another row may have fetched it meanwhile.
                        val artistNow = read(file)?.takeUnless { it.stale } ?: if (System.currentTimeMillis() < pausedUntil) return@execute else {
                            Thread.sleep(3000) // Spotify minds bursts: a few hundred quick ones bring a day's break.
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
            else if (!mayDownload || !fetching) return null
            else download(saved.large).also { bytes -> write(large) { it.write(bytes) } }
        }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)
        options.inSampleSize = if (size == null) 1 else sampleSize(options.outWidth, options.outHeight, size)
        options.inJustDecodeBounds = false
        val picture = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options) ?: throw IOException("Unreadable photo")
        return ArtistPhoto(picture, Uri.parse(saved.link))
    }

    /** On the main thread: how many of [artists] were looked up, and which of those Spotify does not know. */
    fun progress(artists: List<String>, done: (checked: Int, missing: List<String>) -> Unit) {
        if (!counting.compareAndSet(false, true)) return
        disk.execute {
            var checked = 0
            val missing = mutableListOf<String>()
            for (artist in artists) {
                val saved = headOf(fileOf(folder, artist))?.takeUnless { it.stale } ?: continue
                checked++
                if (saved.link.isEmpty() && saved.fetched != PICKED) missing += artist
            }
            counting.set(false)
            main.post { done(checked, missing) }
        }
    }

    /** After [pick]: drops what is remembered of [artist], so their rows look again. */
    fun forget(artist: String) {
        unknown -= artist
        known.snapshot().keys.filter { it.startsWith("$artist@") }.forEach { known.remove(it) }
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
            // Old "not found" answers first: they are likely found now.
            val (stale, rest) = artists.partition { headOf(fileOf(folder, it))?.stale == true }
            for (artist in stale + rest) {
                if (stop()) return false
                val file = fileOf(folder, artist)
                val saved = headOf(file)
                if (saved != null && saved.fetched >= since && !saved.stale) continue
                try {
                    fetch(spotify, artist, file)
                } catch (e: HttpError) {
                    if (e.code == 429 || e.code >= 500) throw e
                    Log.w("ArtistPhotos", "Skipped $artist", e) // One bad photo must not stop the rest.
                }
                Thread.sleep(4000) // Everyone with this app shares one small limit.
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
            keep(file, saved)
            return saved
        }

        /** The person's own pick for [artist], found on Spotify by hand. No [page] means no photo, and no more asking. */
        fun pick(context: Context, artist: String, page: ArtistPage?) {
            val file = fileOf(folder(context), artist)
            val saved = if (page == null) Saved(PICKED, "", "", ByteArray(0)) else Saved(PICKED, page.link, page.large, download(page.small))
            File(file.path + LARGE).delete()
            keep(file, saved)
        }

        private fun keep(file: File, saved: Saved) = write(file) {
            it.writeLong(saved.fetched)
            it.writeUTF(saved.link)
            it.writeUTF(saved.large)
            it.write(saved.small)
        }

        /** Null if there is none. */
        private fun read(file: File): Saved? = runCatching {
            DataInputStream(file.inputStream().buffered()).use {
                Saved(it.readLong(), it.readUTF(), it.readUTF(), it.readBytes())
            }
        }.getOrNull()

        /** Without the photos, so going through a thousand artists stays quick. Null if never looked up. */
        private fun headOf(file: File): Saved? = runCatching {
            DataInputStream(file.inputStream().buffered()).use { Saved(it.readLong(), it.readUTF(), "", ByteArray(0)) }
        }.getOrNull()

        private fun isFresh(file: File): Boolean {
            val details = File(file.path.removeSuffix(LARGE))
            val fetched = DataInputStream(details.inputStream()).use { it.readLong() }
            val now = System.currentTimeMillis()
            return mayKeepPhoto(now, file.lastModified(), minOf(fetched, now)) // A pick has no real date.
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

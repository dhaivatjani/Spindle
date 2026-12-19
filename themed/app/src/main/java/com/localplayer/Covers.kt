package com.localplayer

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.LruCache
import android.widget.ImageView
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** Largest power-of-two shrink that keeps the short side at least [target] pixels. */
fun sampleSize(width: Int, height: Int, target: Int): Int {
    var sample = 1
    while (minOf(width, height) / (sample * 2) >= target) sample *= 2
    return sample
}

/** Loads album covers off the main thread; callbacks arrive on it. */
class Covers(private val resolver: ContentResolver) {
    private val workers = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    /** For list rows: starts with a placeholder and skips covers that have already scrolled away. */
    fun into(view: ImageView, uri: Uri?, size: Int) {
        if (view.tag != null && view.tag == uri) return
        view.tag = uri
        view.setImageResource(R.drawable.ic_no_cover)
        load(uri, size, { view.tag == uri }) { if (it != null) view.setImageBitmap(it) }
    }

    fun load(uri: Uri?, size: Int, wanted: () -> Boolean, done: (Bitmap?) -> Unit) {
        if (uri == null || uri in missing) return done(null)
        val key = "$uri@$size"
        cache.get(key)?.let { return done(it) }
        workers.execute {
            if (!wanted()) return@execute
            val bitmap = runCatching { decode(uri, size) }.getOrNull()
            if (bitmap == null) missing.add(uri) else cache.put(key, bitmap)
            main.post { if (wanted()) done(bitmap) }
        }
    }

    fun close() {
        workers.shutdownNow()
    }

    private fun decode(uri: Uri, size: Int) =
        if (uri.isPlaylistCover) drawPlaylistCover(resolver, uri, size) else decodeCover(resolver, uri, size)

    /** Outlives the screen, so reopening the app while music plays shows covers at once. */
    private companion object {
        val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.byteCount
        }
        val missing: MutableSet<Uri> = Collections.synchronizedSet(HashSet<Uri>())
    }
}

fun decodeCover(resolver: ContentResolver, uri: Uri, size: Int): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
    options.inSampleSize = sampleSize(options.outWidth, options.outHeight, size)
    options.inJustDecodeBounds = false
    return resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
}

/** As a file no larger than needed. */
fun jpeg(picture: Bitmap): ByteArray {
    val scale = 1000f / maxOf(picture.width, picture.height)
    val small = if (scale >= 1) picture else Bitmap.createScaledBitmap(
        picture, (picture.width * scale).toInt().coerceAtLeast(1), (picture.height * scale).toInt().coerceAtLeast(1), true
    )
    return ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}

/** A picture the person chose, turned upright: cameras only note which way they were held. */
@SuppressLint("ExifInterface") // The library is for reading streams, and this reads a file.
fun readPicture(context: Context, uri: Uri): Bitmap {
    val resolver = context.contentResolver
    if (Build.VERSION.SDK_INT >= 28) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(sampleSize(info.size.width, info.size.height, 800))
        }
    }
    val copy = File.createTempFile("picture", null, context.cacheDir)
    try {
        resolver.openInputStream(uri)!!.use { from -> copy.outputStream().use(from::copyTo) }
        val picture = decodeCover(resolver, Uri.fromFile(copy), 800) ?: throw IOException("Not a picture: $uri")
        val turn = when (ExifInterface(copy.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return picture
        }
        return Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { postRotate(turn) }, true)
    } finally {
        copy.delete()
    }
}

/** The colour that stands for a [cover], or one that goes with its [uri] if it has none. */
fun colourOf(cover: Bitmap?, uri: Uri?): Int {
    if (cover == null) return fallbackColour(uri.hashCode())
    val pixels = IntArray(24 * 24)
    Bitmap.createScaledBitmap(cover, 24, 24, true).getPixels(pixels, 0, 24, 0, 0, 24, 24)
    return coverColour(pixels)
}

/**
 * Gives the notification and system controls a small cover. Media3 otherwise passes on the full
 * picture, and shrinking that on the main thread froze a Galaxy J2 on every song change.
 */
@OptIn(UnstableApi::class)
class SmallCoverLoader(private val resolver: ContentResolver) : BitmapLoader {
    private val worker = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    override fun supportsMimeType(mimeType: String) = true

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = worker.submit(Callable {
        val cover = decodeCover(resolver, uri, SIZE) ?: throw IOException("No cover at $uri")
        Bitmap.createScaledBitmap(cover, SIZE, SIZE, true)
    })

    // Songs here only ever carry a link to their cover, never the picture itself.
    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = worker.submit(Callable {
        BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IOException("Unreadable cover")
    })

    fun close() {
        worker.shutdownNow()
    }

    private companion object {
        const val SIZE = 256
    }
}

/** Takes the biggest square that fits, so the cover shrinks before the controls do. */
class SquareImageView(context: Context, attrs: AttributeSet?) : ImageView(context, attrs) {
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val side = minOf(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec))
        val square = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY)
        super.onMeasure(square, square)
    }
}

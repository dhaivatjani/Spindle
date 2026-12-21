package com.localplayer

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private const val SCHEME = "playlist"
private const val SIDE = 1000f
private const val BLACK = 0xFF000000.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()

/** The pictures a playlist can have, drawn on a square of [SIDE] in the six colours of a [palette]. */
enum class PlaylistDesign(val label: Int, val draw: Pen.() -> Unit) {
    GLOW(R.string.cover_glow, {
        listOf(Triple(850f, 120f, 620f), Triple(120f, 250f, 600f), Triple(800f, 760f, 640f), Triple(250f, 900f, 560f), Triple(500f, 480f, 400f))
            .forEachIndexed { i, (x, y, r) -> glow(x, y, r, colours[i + 1]) }
    }),
    WAVES(R.string.cover_waves, {
        for (i in 1..5) shape(colours[i]) {
            moveTo(0f, SIDE)
            for (x in 0..1000 step 10) {
                val turn = x / SIDE * 2 * PI * (0.68 + 0.12 * i) + (i - 1) * 1.5
                lineTo(x.toFloat(), 35f + i * 165 + 70 * sin(turn).toFloat())
            }
            lineTo(SIDE, SIDE)
        }
    }),
    RINGS(R.string.cover_rings, { for (i in 0..5) circle(820f, 180f, 880f - i * 145, colours[(i + 1) % 6]) }),
    STRIPES(R.string.cover_stripes, {
        // Each covers all that is left, so no gaps show between them.
        for (i in 1..5) shape(colours[i]) {
            val x = i * SIDE / 3
            moveTo(x, 0f); lineTo(2 * SIDE, 0f); lineTo(2 * SIDE, SIDE); lineTo(x - SIDE, SIDE)
        }
    }),
    RAYS(R.string.cover_rays, {
        for (i in 0 until 18) shape(colours[i % 6]) {
            moveTo(500f, SIDE)
            for (turn in listOf(i / 18.0, (i + 1.1) / 18)) {
                lineTo(500 + 1600 * cos(turn * 2 * PI).toFloat(), SIDE + 1600 * sin(turn * 2 * PI).toFloat())
            }
        }
        circle(500f, SIDE, 210f, colours[2])
    }),
    TILES(R.string.cover_tiles, {
        for (i in 0 until 16) {
            val x = i % 4 * 250f
            val y = i / 4 * 250f
            val colour = i * 5 + i / 4
            canvas.save()
            canvas.clipRect(x, y, x + 250, y + 250)
            canvas.drawColor(colours[colour % 6])
            val corner = "0213310212030231"[i] - '0'
            circle(x + corner % 2 * 250, y + corner / 2 * 250, 250f, colours[(colour + 2) % 6])
            canvas.restore()
        }
    }),
    PETALS(R.string.cover_petals, {
        for (i in 0 until 10) {
            canvas.save()
            canvas.rotate(36f * i, 500f, 440f)
            paint.color = colours[1 + i % 5] and 0xCDFFFFFF.toInt()
            canvas.drawOval(RectF(405f, 30f, 595f, 450f), paint)
            canvas.restore()
        }
        circle(500f, 440f, 70f, colours[0])
    }),
    PEAKS(R.string.cover_peaks, {
        circle(720f, 250f, 135f, colours[1])
        for (i in 0..3) shape(colours[i + 2]) {
            val top = 400f + i * 150
            moveTo(0f, SIDE)
            lineTo(0f, top + 120)
            var x = -80f + i * 70
            var step = 0
            while (x < SIDE + 400) {
                lineTo(x, if (step % 2 == 0) top else top + 190)
                x += 190 + 30 * ((i + step++) % 3)
            }
            lineTo(x, SIDE)
        }
    }),
    BARS(R.string.cover_bars, {
        listOf(380f, 620f, 480f, 800f, 560f, 880f, 680f, 430f, 590f).forEachIndexed { i, height ->
            val x = i * SIDE / 9
            paint.color = colours[1 + i % 5]
            canvas.drawRoundRect(RectF(x + 12, SIDE - height, x + SIDE / 9 - 12, SIDE + 90), 46f, 46f, paint)
        }
    }),
    ARCHES(R.string.cover_arches, {
        for (arch in 0..1) for (i in 0..3) {
            val x = 250f + 500 * arch
            val r = 235f - i * 55
            circle(x, 400f, r, colours[1 + (i + 2 * arch) % 5])
            canvas.drawRect(x - r, 400f, x + r, SIDE, paint)
        }
    }),
    DOTS(R.string.cover_dots, {
        for (row in 0..7) for (column in 0..7) {
            circle(62f + column * 125, 62f + row * 125, 16 + (column + 7 - row) * 3.1f, colours[1 + (column + row) / 3 % 5])
        }
    }),
    PRISM(R.string.cover_prism, {
        val edge = listOf(0f to 0f, 420f to 0f, SIDE to 0f, SIDE to 330f, SIDE to SIDE, 520f to SIDE, 0f to SIDE, 0f to 480f)
        val middle = 560f to 390f
        fun triangle(colour: Int, vararg corners: Pair<Float, Float>) = shape(colour) {
            corners.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
        }
        paint.style = Paint.Style.FILL_AND_STROKE // Closes the hairlines between them.
        paint.strokeWidth = 2f
        for (i in edge.indices) {
            val a = edge[i]
            val b = edge[(i + 1) % edge.size]
            val fold = (a.first + b.first + middle.first) / 3 to (a.second + b.second + middle.second) / 3
            val colour = colours[i % 6]
            triangle(colour, a, b, middle)
            triangle(mix(colour, WHITE, 0.16f), a, fold, middle)
            triangle(mix(colour, BLACK, 0.18f), b, fold, middle)
        }
    });

    class Pen(val canvas: Canvas, val colours: List<Int>) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

        fun circle(x: Float, y: Float, r: Float, colour: Int) {
            paint.color = colour
            canvas.drawCircle(x, y, r, paint)
        }

        fun glow(x: Float, y: Float, r: Float, colour: Int) {
            paint.shader = RadialGradient(
                x, y, r, intArrayOf(colour, colour and 0x80FFFFFF.toInt(), colour and 0xFFFFFF),
                floatArrayOf(0.25f, 0.6f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, SIDE, SIDE, paint)
        }

        fun shape(colour: Int, outline: Path.() -> Unit) {
            paint.color = colour
            canvas.drawPath(Path().apply(outline).apply { close() }, paint)
        }
    }

    companion object {
        /** What a playlist has until another is chosen. */
        fun usual(name: String) = entries[name.hashCode().mod(entries.size)]
    }
}

fun mix(a: Int, b: Int, part: Float): Int {
    fun channel(shift: Int) = between(a shr shift and 255, b shr shift and 255, part).toInt() shl shift
    return BLACK or channel(16) or channel(8) or channel(0)
}

/** Six colours from those of the songs' covers, filled up with shades, so that neighbours stand apart. */
fun palette(covers: List<Int>): List<Int> {
    fun apart(a: Int, b: Int) = listOf(16, 8, 0).sumOf { kotlin.math.abs((a shr it and 255) - (b shr it and 255)) }
    val own = mutableListOf<Int>()
    for (colour in covers) if (own.none { apart(it, colour) < 40 }) own += colour
    if (own.isEmpty()) own += fallbackColour(0)
    val all = own.take(6).toMutableList()
    var i = 0
    while (all.size < 6) {
        val round = i / own.size
        all += mix(own[i++ % own.size], if (round % 2 == 0) WHITE else BLACK, 0.3f + 0.1f * round)
    }
    all.sortBy(::luminance)
    return listOf(0, 3, 5, 1, 4, 2).map(all::get)
}

/** Stands for a cover that [Covers] draws. Changes with all that the picture shows. [title] may be left out. */
fun playlistCover(design: PlaylistDesign, title: String?, songs: List<Song>, heart: Boolean = false): Uri =
    Uri.Builder().scheme(SCHEME).authority(design.name).apply {
        if (title != null) appendQueryParameter("title", title)
        if (heart) appendQueryParameter("heart", "1")
        for (art in songs.take(6).mapNotNull { it.artUri }.distinct()) appendQueryParameter("art", art.toString())
    }.build()

val Uri.isPlaylistCover get() = scheme == SCHEME

private val known = ConcurrentHashMap<Uri, Int>()

fun drawPlaylistCover(resolver: ContentResolver, cover: Uri, size: Int): Bitmap {
    val colours = palette(cover.getQueryParameters("art").map(Uri::parse).map { art ->
        known.getOrPut(art) { colourOf(runCatching { decodeCover(resolver, art, 24) }.getOrNull(), art) }
    })
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(size / SIDE, size / SIDE)
    canvas.drawColor(colours[0])
    PlaylistDesign.valueOf(cover.authority!!).draw(PlaylistDesign.Pen(canvas, colours))
    if (cover.getQueryParameter("heart") != null) heart(canvas)
    cover.getQueryParameter("title")?.let { write(canvas, it) }
    return bitmap
}

/** Favourites' mark: a white heart a fifth as wide as the cover, in its middle, with a light shadow. */
private fun heart(canvas: Canvas) {
    val width = SIDE / 5
    val shape = Path()
    for (i in 0 until 240) {
        val t = 2 * PI * i / 240
        val x = 16 * sin(t).pow(3)
        val y = 13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t)
        val px = (SIDE / 2 + x * width / 34).toFloat()
        val py = (SIDE / 2 - y * width / 34 + width * 0.04).toFloat()
        if (i == 0) shape.moveTo(px, py) else shape.lineTo(px, py)
    }
    shape.close()
    canvas.drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = WHITE
        setShadowLayer(width / 14, 0f, width / 20, 0x33000000)
    })
}

private fun write(canvas: Canvas, title: String) {
    canvas.drawRect(0f, 440f, SIDE, SIDE, Paint().apply {
        shader = LinearGradient(0f, 440f, 0f, SIDE, 0, 0xB8000000.toInt(), Shader.TileMode.CLAMP)
    })
    val pen = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = WHITE
        typeface = Typeface.DEFAULT_BOLD
    }
    @Suppress("DEPRECATION") // The replacement needs Android 6.
    fun lay(size: Int): StaticLayout {
        pen.textSize = size.toFloat()
        return StaticLayout(title, pen, 880, Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false)
    }
    val size = (96 downTo 48 step 8).firstOrNull { size ->
        lay(size).lineCount <= 3 && title.split(' ').all { pen.measureText(it) <= 880 }
    } ?: 48
    val text = lay(size)
    canvas.translate(60f, SIDE - 60 - text.height)
    text.draw(canvas)
}

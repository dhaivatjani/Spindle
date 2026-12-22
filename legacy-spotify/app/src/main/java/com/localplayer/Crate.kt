package com.localplayer

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** Crate: songs are record spines, each in the colour of its own cover. */
object Crate : Design {
    private const val LOADING = 0xFF26262B.toInt()
    private val colours = HashMap<Uri, Int>()


    override fun bindRow(view: View, covers: Covers, uri: Uri?, coverSize: Int, playing: Boolean) {
        val cover = view.findViewById<ImageView>(R.id.cover)
        cover.visibility = if (playing) View.VISIBLE else View.GONE
        if (playing) covers.into(cover, uri, coverSize * 2)
        val title = view.findViewById<TextView>(R.id.title)
        title.isSingleLine = !playing
        title.maxLines = if (playing) 2 else 1
        title.textSize = if (playing) 22f else 18f
        view.findViewById<View>(R.id.playing_mark).visibility = if (playing) View.VISIBLE else View.GONE
        colourFrom(view, covers, uri)
    }

    /** All in the album's one colour, so the current song swaps it with its text to stand out. */
    override fun bindTrack(view: View, covers: Covers, uri: Uri?, playing: Boolean) {
        view.setTag(R.id.playing_mark, playing)
        colourFrom(view, covers, uri)
    }

    override fun bindTile(view: View, covers: Covers, uri: Uri?, coverSize: Int) {
        super.bindTile(view, covers, uri, coverSize)
        colourFrom(view, covers, uri)
    }

    private fun colourFrom(view: View, covers: Covers, uri: Uri?) {
        view.tag = uri
        val known = if (uri == null) fallbackColour(0) else colours[uri]
        paintRow(view, known ?: LOADING)
        if (known == null && uri != null) covers.load(uri, 32, { view.tag == uri }) { bitmap ->
            val colour = colourOf(bitmap, uri)
            colours[uri] = colour
            paintRow(view, colour)
        }
    }

    private fun paintRow(view: View, colour: Int) {
        val swapped = view.getTag(R.id.playing_mark) == true
        val ground = if (swapped) inkOn(colour) else colour
        val ink = if (swapped) colour else inkOn(colour)
        @Suppress("DEPRECATION")
        view.setBackgroundDrawable(
            if (Build.VERSION.SDK_INT >= 21) RippleDrawable(ColorStateList.valueOf(ink and 0x33FFFFFF), ColorDrawable(ground), null)
            else StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), LayerDrawable(arrayOf(ColorDrawable(ground), ColorDrawable(ink and 0x33FFFFFF))))
                addState(intArrayOf(), ColorDrawable(ground))
            }
        )
        view.findViewById<TextView?>(R.id.track)?.setTextColor(ink)
        view.findViewById<PlayingBars?>(R.id.playing_mark)?.colour = ink
        view.findViewById<TextView>(R.id.title).setTextColor(ink)
        view.findViewById<TextView>(R.id.artist).setTextColor(ink)
        view.findViewById<ImageView>(R.id.more).setColorFilter(ink)
        view.findViewById<ImageView?>(R.id.handle)?.setColorFilter(ink) // Tiles have none.
    }

    override fun showSong(sheet: View, mini: View, cover: Bitmap?, uri: Uri?) {
        val colour = colourOf(cover, uri)
        for (part in listOf(sheet, mini)) {
            part.setBackgroundColor(colour)
            ink(part, inkOn(colour))
        }
    }

    private fun ink(view: View, ink: Int) {
        when (view) {
            is LyricsList -> view.ink = ink
            is RecyclerView -> Unit // The queue's rows have colours of their own.
            is ViewGroup -> for (i in 0 until view.childCount) ink(view.getChildAt(i), ink)
            is TextView -> view.setTextColor(ink)
            is ImageButton -> view.setColorFilter(ink)
            is InkedBar -> view.ink = ink
        }
    }
}

abstract class InkedBar(context: Context, attrs: AttributeSet?) : ScrubBar(context, attrs) {
    var ink = 0xFFFFFFFF.toInt()
        set(value) {
            field = value
            invalidate()
        }
}

/** The whole block is the progress bar. The times flip colour as the song passes under them. */
class CrateScrub(context: Context, attrs: AttributeSet?) : InkedBar(context, attrs) {
    init {
        paint.typeface = Fonts.create(context, "sans-serif-black", Typeface.NORMAL)
        paint.textSize = 24 * resources.displayMetrics.scaledDensity
    }

    override fun onDraw(canvas: Canvas) {
        paint.color = ink and 0x24FFFFFF
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        times(canvas, playedX, width.toFloat(), ink)
        paint.color = ink
        canvas.drawRect(0f, 0f, playedX, height.toFloat(), paint)
        times(canvas, 0f, playedX, if (isLight(ink)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
    }

    private fun times(canvas: Canvas, from: Float, to: Float, colour: Int) {
        canvas.save()
        canvas.clipRect(from, 0f, to, height.toFloat())
        paint.color = colour
        val y = height - dp(14f)
        canvas.drawText(formatDuration(shownMs), dp(20f), y, paint)
        val length = formatDuration(lengthMs)
        canvas.drawText(length, width - dp(20f) - paint.measureText(length), y, paint)
        canvas.restore()
    }
}

class MiniProgress(context: Context, attrs: AttributeSet?) : InkedBar(context, attrs) {
    override fun onDraw(canvas: Canvas) {
        paint.color = ink and 0x24FFFFFF
        canvas.drawRect(0f, 0f, playedX, height.toFloat(), paint)
    }
}

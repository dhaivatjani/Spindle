package com.localplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

private const val BLUE = 0xFF8FD3FF.toInt()
private const val TRACK = 0xFF3A3A42.toInt()

/** Big type: words carry everything, and the only picture is the cover of the playing song. */
object Design {
    fun showTab(tabs: ViewGroup, index: Int) = Unit
    fun bindRow(view: View, covers: Covers, uri: Uri?, coverSize: Int, playing: Boolean) = Unit
    fun showSong(sheet: View, mini: View, cover: Bitmap?, uri: Uri?) = Unit
}

open class ThinLine(context: Context, attrs: AttributeSet?) : ScrubBar(context, attrs) {
    override fun onDraw(canvas: Canvas) {
        paint.color = TRACK
        canvas.drawRect(0f, 0f, width.toFloat(), dp(3f), paint)
        paint.color = BLUE
        canvas.drawRect(0f, 0f, playedX, dp(3f), paint)
    }
}

class Scrub(context: Context, attrs: AttributeSet?) : ThinLine(context, attrs) {
    init {
        paint.textSize = 18 * resources.displayMetrics.scaledDensity
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.color = 0xFFFFFFFF.toInt()
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(formatDuration(shownMs), dp(20f), dp(28f), paint)
        paint.color = 0xFFA6A6AE.toInt()
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(formatDuration(lengthMs), width - dp(20f), dp(28f), paint)
    }
}

/** As big as the title allows: three lines at most, never breaking a word. One line while the queue is open. */
class SheetTitle(context: Context, attrs: AttributeSet?) : TextView(context, attrs) {
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val room = MeasureSpec.getSize(widthSpec)
        val lines = if (isActivated) 1 else 3
        val size = if (isActivated) 34 else SIZES.firstOrNull { fits(it, room, lines) } ?: SIZES.last
        if (maxLines != lines) maxLines = lines
        val pixels = size * resources.displayMetrics.scaledDensity
        if (textSize != pixels) setTextSize(TypedValue.COMPLEX_UNIT_PX, pixels)
        super.onMeasure(widthSpec, heightSpec)
    }

    @Suppress("DEPRECATION") // The replacement needs Android 6.
    private fun fits(size: Int, room: Int, lines: Int): Boolean {
        val trial = TextPaint(paint).apply { textSize = size * resources.displayMetrics.scaledDensity }
        if (text.split(' ').any { trial.measureText(it) > room }) return false
        val layout = StaticLayout(text, trial, room, Layout.Alignment.ALIGN_NORMAL, lineSpacingMultiplier, 0f, false)
        return layout.lineCount <= lines && layout.height <= 190 * resources.displayMetrics.density
    }

    override fun setActivated(activated: Boolean) {
        super.setActivated(activated)
        requestLayout()
    }
}

private val SIZES = 84 downTo 28 step 4

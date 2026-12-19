package com.localplayer

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Build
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
object BigType : Design {
    /** In landscape the tabs share one short bar with the buttons. */
    override fun arrange(tabs: ViewGroup, landscape: Boolean) {
        val height = (if (landscape) 48 else 84) * tabs.resources.displayMetrics.density
        for (i in 0 until tabs.childCount) {
            val tab = tabs.getChildAt(i) as TextView
            tab.textSize = if (landscape) 36f else 68f
            tab.layoutParams = tab.layoutParams.also { it.height = height.toInt() }
        }
    }

    override fun bindRow(view: View, covers: Covers, uri: Uri?, coverSize: Int, playing: Boolean) = Unit
}

open class ThinLine(context: Context, attrs: AttributeSet?) : ScrubBar(context, attrs) {
    override fun onDraw(canvas: Canvas) {
        paint.color = TRACK
        canvas.drawRect(0f, 0f, width.toFloat(), dp(3f), paint)
        paint.color = BLUE
        canvas.drawRect(0f, 0f, playedX, dp(3f), paint)
    }
}

class BigScrub(context: Context, attrs: AttributeSet?) : ThinLine(context, attrs) {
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

/**
 * In Big Type, as big as the title allows: three lines at most, never breaking a word, and one line
 * while the queue is open. The other themes use it as plain text.
 */
class SheetTitle(context: Context, attrs: AttributeSet?) : TextView(context, attrs) {
    private val big = resources.getBoolean(R.bool.big_title)
    private var shownLines = -1

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        if (!big) return super.onMeasure(widthSpec, heightSpec)
        val room = MeasureSpec.getSize(widthSpec)
        val lines = if (isActivated) 1 else 3
        val size = if (isActivated) 34 else SIZES.firstOrNull { fits(it, room, lines) } ?: SIZES.last
        if (shownLines != lines) {
            shownLines = lines
            maxLines = lines
        }
        val pixels = size * resources.displayMetrics.scaledDensity
        if (textSize != pixels) setTextSize(TypedValue.COMPLEX_UNIT_PX, pixels)
        super.onMeasure(widthSpec, heightSpec)
    }

    private val spacing get() = if (Build.VERSION.SDK_INT >= 16) lineSpacingMultiplier else 1f

    @Suppress("DEPRECATION") // The replacement needs Android 6.
    private fun fits(size: Int, room: Int, lines: Int): Boolean {
        val trial = TextPaint(paint).apply { textSize = size * resources.displayMetrics.scaledDensity }
        if (text.split(' ').any { trial.measureText(it) > room }) return false
        val layout = StaticLayout(text, trial, room, Layout.Alignment.ALIGN_NORMAL, spacing, 0f, false)
        // In landscape the buttons below need the rest of the height.
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        // A quarter of a short screen at most, so the title leaves the cover room.
        val tallest = (if (landscape) 100 else 190).coerceAtMost(resources.configuration.screenHeightDp / 4)
        return layout.lineCount <= lines && layout.height <= tallest * resources.displayMetrics.density
    }

    override fun setActivated(activated: Boolean) {
        super.setActivated(activated)
        requestLayout()
    }
}

private val SIZES = 84 downTo 28 step 4

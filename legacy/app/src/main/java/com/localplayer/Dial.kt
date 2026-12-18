package com.localplayer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView

private const val INK = 0xFF14252B.toInt()
private const val RED = 0xFFC8261B.toInt()

/** Dial: a pocket radio. A red needle shows the open tab and the place in the song. */
object Dial : Design {
    override fun tabMarker(tabs: ViewGroup) = TabNeedle(tabs.childCount, tabs.resources.displayMetrics.density)

    override fun bindRow(view: View, covers: Covers, uri: Uri?, coverSize: Int, playing: Boolean) {
        covers.into(view.findViewById<ImageView>(R.id.cover), uri, coverSize)
        view.findViewById<View>(R.id.playing_mark).visibility = if (playing) View.VISIBLE else View.GONE
    }

}

/** The scale under the tabs, with the needle below the open one. */
class TabNeedle(private val count: Int, private val density: Float) : TabMarker() {
    private val paint = Paint()

    override fun draw(canvas: Canvas) {
        val tab = bounds.width().toFloat() / count
        val bottom = bounds.bottom.toFloat()
        paint.color = INK
        paint.strokeWidth = density
        for (i in 1 until count * 8) {
            val x = i * tab / 8
            canvas.drawLine(x, bottom - density * (if (i % 8 == 4) 14 else 7), x, bottom, paint)
        }
        paint.color = RED
        paint.strokeWidth = density * 3
        val x = (at + 0.5f) * tab
        canvas.drawLine(x, bottom - density * 18, x, bottom, paint)
    }
}

/** Minutes between numbers on the scale, so that only a few are needed. */
fun minutesPerMark(lengthMs: Long): Int {
    val minutes = lengthMs / 60_000
    return listOf(1, 2, 5, 10, 15, 30, 60).firstOrNull { minutes / it <= 6 } ?: (minutes / 6).toInt()
}

/** The song as a tuning scale, marked in real minutes. */
class DialScrub(context: Context, attrs: AttributeSet?) : ScrubBar(context, attrs) {
    private val bold = Fonts.create(context, "sans-serif-condensed", Typeface.BOLD)
    private val plain = Fonts.create(context, "sans-serif-condensed", Typeface.NORMAL)
    private val sp = resources.displayMetrics.scaledDensity

    override fun onDraw(canvas: Canvas) {
        val left = paddingLeft.toFloat()
        val right = width - paddingRight.toFloat()
        val scale = dp(34f)

        paint.color = INK
        paint.typeface = bold
        paint.textSize = 17 * sp
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(formatDuration(shownMs), left, dp(24f), paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(formatDuration(lengthMs), right, dp(24f), paint)

        paint.strokeWidth = dp(1f)
        canvas.drawLine(left, scale, right, scale, paint)
        if (lengthMs > 0) {
            paint.typeface = plain
            paint.textSize = 14 * sp
            paint.textAlign = Paint.Align.CENTER
            val mark = minutesPerMark(lengthMs)
            val small = mark * 10_000L // Six small steps to each number.
            for (i in 0..(lengthMs / small).toInt()) {
                val x = left + trackWidth * (i * small) / lengthMs
                canvas.drawLine(x, scale, x, scale + dp(if (i % 6 == 0) 20f else 10f), paint)
                if (i % 6 == 0) canvas.drawText((i / 6 * mark).toString(), x, height - dp(9f), paint)
            }
        }
        paint.color = RED
        paint.strokeWidth = dp(4f)
        canvas.drawLine(left + playedX, dp(28f), left + playedX, scale + dp(24f), paint)
    }
}

class MiniDial(context: Context, attrs: AttributeSet?) : ScrubBar(context, attrs) {
    override fun onDraw(canvas: Canvas) {
        paint.color = INK
        paint.strokeWidth = dp(1f)
        val inset = dp(2f)
        val track = width - inset * 2
        for (i in 0..30) {
            val x = inset + track * i / 30
            canvas.drawLine(x, dp(4f), x, dp(if (i % 5 == 0) 18f else 11f), paint)
        }
        paint.color = RED
        paint.strokeWidth = dp(3f)
        val x = inset + playedX * track / trackWidth
        canvas.drawLine(x, 0f, x, height.toFloat(), paint)
    }
}

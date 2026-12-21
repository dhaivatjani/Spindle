package com.localplayer

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.widget.ImageView

/** A cover that can carry a [mark] in its corner. Android 4.0 has no overlay to put one on top. */
open class MarkedCover(context: Context, attrs: AttributeSet?) : ImageView(context, attrs) {
    var mark: Drawable? = null
        set(value) {
            if (field === value) return
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val mark = mark ?: return
        val side = minOf(width, height)
        val logo = side * 0.11f
        val edge = side * 0.04f
        val scale = logo / 112 // The picture is 160px: a 112px logo with 24px around it for the shadow.
        val left = width - edge - logo - 24 * scale
        val top = height - edge - logo - 24 * scale
        mark.setBounds(left.toInt(), top.toInt(), (left + 160 * scale).toInt(), (top + 160 * scale).toInt())
        mark.draw(canvas)
    }
}

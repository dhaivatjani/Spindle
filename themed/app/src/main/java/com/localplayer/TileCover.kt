package com.localplayer

import android.content.Context
import android.util.AttributeSet
import android.widget.ImageView

/** A cover as wide as its place: square, or half as high when [wide]. Never much over half the screen. */
class TileCover(context: Context, attrs: AttributeSet?) : ImageView(context, attrs) {
    var wide = false
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        val height = if (wide) width / 2 else minOf(width, resources.displayMetrics.heightPixels * 6 / 10)
        setMeasuredDimension(width, height)
    }
}

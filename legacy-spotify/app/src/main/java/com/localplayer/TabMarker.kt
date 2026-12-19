package com.localplayer

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.ViewGroup

/** The place at [part] of the way from [from] to [to]. */
fun between(from: Int, to: Int, part: Float) = from + (to - from) * part

/** Drawn behind the tabs to point at the open one, or between two while swiping. */
abstract class TabMarker : Drawable() {
    protected var at = -1f
        private set
    private var target: Int? = null
    private var animator: ValueAnimator? = null

    /** Follows a finger. */
    fun place(tab: Float) {
        animator?.cancel()
        target = null
        at = tab
        invalidateSelf()
    }

    /** Glides there, except the first time. */
    fun moveTo(tab: Int) {
        if (tab == target) return
        if (at < 0) place(tab.toFloat())
        animator?.cancel()
        target = tab
        animator = ValueAnimator.ofFloat(at, tab.toFloat()).apply {
            duration = 250
            addUpdateListener {
                at = it.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Still abstract before Android 10")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A line under the open tab, as wide as its name. */
class TabLine(private val tabs: ViewGroup, colour: Int) : TabMarker() {
    private val density = tabs.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour }

    override fun draw(canvas: Canvas) {
        val from = tabs.getChildAt(at.toInt()) ?: return
        val to = tabs.getChildAt(at.toInt() + 1) ?: from
        val part = at - at.toInt()
        val bottom = bounds.bottom.toFloat()
        val line = RectF(between(from.left, to.left, part), bottom - 3 * density, between(from.right, to.right, part), bottom)
        canvas.drawRoundRect(line, 2 * density, 2 * density, paint)
    }
}

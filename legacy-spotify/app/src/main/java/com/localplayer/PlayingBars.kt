package com.localplayer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin

/** Marks the current song: three bars that dance while it plays and sink to their base while it is paused. */
class PlayingBars(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    @Suppress("DEPRECATION") // The replacement needs Android 6.
    private val paint = Paint().apply { color = resources.getColor(R.color.accent) }
    var colour
        get() = paint.color
        set(value) {
            paint.color = value
            invalidate()
        }

    private val still = Build.VERSION.SDK_INT >= 17 &&
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    private var level = 0f
    private var drawnAt = 0L

    var moving = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val now = if (still) 0 else SystemClock.uptimeMillis()
        val step = if (still) 1f else (now - drawnAt).coerceAtMost(32) / 300f
        drawnAt = now
        level = (if (moving) level + step else level - step).coerceIn(0f, 1f)
        val unit = width / 24f
        for (i in 0..2) {
            val wave = 0.55 + 0.45 * sin(now * SPEEDS[i] + i * 2)
            val tall = (3 + 13 * level * wave).toFloat()
            canvas.drawRect((4 + 6 * i) * unit, (20 - tall) * unit, (8 + 6 * i) * unit, 20 * unit, paint)
        }
        if (!still && (moving || level > 0)) {
            if (Build.VERSION.SDK_INT >= 16) postInvalidateOnAnimation() else postInvalidateDelayed(16)
        }
    }

    // Nothing is drawn while hidden, which also ends the loop above.
    override fun onVisibilityChanged(changed: View, visibility: Int) {
        super.onVisibilityChanged(changed, visibility)
        invalidate()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        invalidate()
    }

    private companion object {
        val SPEEDS = doubleArrayOf(0.0085, 0.0115, 0.0070) // Radians for each millisecond.
    }
}

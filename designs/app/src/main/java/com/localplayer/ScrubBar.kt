package com.localplayer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.os.Bundle
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.SeekBar
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.TimeBar
import java.util.concurrent.CopyOnWriteArraySet

/** A song position that can be dragged. Each design only draws it. */
@OptIn(UnstableApi::class)
abstract class ScrubBar(context: Context, attrs: AttributeSet?) : View(context, attrs), TimeBar {
    private val listeners = CopyOnWriteArraySet<TimeBar.OnScrubListener>()
    private var scrubbing = false
    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    protected var shownMs = 0L
        private set
    protected var lengthMs = 0L
        private set

    /** Where the song is, in pixels from the left edge of the track. */
    protected val playedX get() = if (lengthMs <= 0) 0f else trackWidth * shownMs / lengthMs
    protected val trackWidth get() = (width - paddingLeft - paddingRight).toFloat()

    protected fun dp(value: Float) = value * resources.displayMetrics.density

    override fun addListener(listener: TimeBar.OnScrubListener) {
        listeners.add(listener)
    }

    override fun removeListener(listener: TimeBar.OnScrubListener) {
        listeners.remove(listener)
    }

    override fun setPosition(position: Long) {
        if (scrubbing || position == shownMs) return
        shownMs = position
        invalidate()
    }

    override fun setDuration(duration: Long) {
        val known = duration.coerceAtLeast(0) // An unknown length is a large negative number.
        if (known == lengthMs) return
        lengthMs = known
        invalidate()
    }

    /** The controls then update once a second, which is enough here. */
    override fun getPreferredUpdateDelay() = Long.MAX_VALUE
    override fun setBufferedPosition(bufferedPosition: Long) = Unit
    override fun setKeyTimeIncrement(time: Long) = Unit
    override fun setKeyCountIncrement(count: Int) = Unit
    override fun setAdGroupTimesMs(times: LongArray?, played: BooleanArray?, count: Int) = Unit

    @SuppressLint("ClickableViewAccessibility") // Screen readers use the scroll actions below.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || lengthMs <= 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                scrubbing = true
                moveTo(event.x)
                for (each in listeners) each.onScrubStart(this, shownMs)
            }
            MotionEvent.ACTION_MOVE -> if (scrubbing) {
                moveTo(event.x)
                for (each in listeners) each.onScrubMove(this, shownMs)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (scrubbing) {
                scrubbing = false
                val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                for (each in listeners) each.onScrubStop(this, shownMs, cancelled)
            }
        }
        return true
    }

    private fun moveTo(x: Float) {
        shownMs = (((x - paddingLeft) / trackWidth).coerceIn(0f, 1f) * lengthMs).toLong()
        invalidate()
    }

    private fun step(direction: Int): Boolean {
        if (!isEnabled || lengthMs <= 0) return false
        for (each in listeners) each.onScrubStart(this, shownMs)
        shownMs = (shownMs + direction * 10_000).coerceIn(0, lengthMs)
        for (each in listeners) each.onScrubStop(this, shownMs, false)
        invalidate()
        return true
    }

    override fun onKeyDown(code: Int, event: KeyEvent) = when (code) {
        KeyEvent.KEYCODE_DPAD_LEFT -> step(-1)
        KeyEvent.KEYCODE_DPAD_RIGHT -> step(1)
        else -> super.onKeyDown(code, event)
    }

    @Suppress("DEPRECATION") // The replacement constants do the same.
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = SeekBar::class.java.name
        info.contentDescription = formatDuration(shownMs)
        if (lengthMs <= 0) return
        info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?) = when (action) {
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> step(1)
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> step(-1)
        else -> super.performAccessibilityAction(action, arguments)
    }
}

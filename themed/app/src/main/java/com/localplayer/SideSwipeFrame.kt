package com.localplayer

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs

/** How much of the width a song must be slid before letting go queues it. */
const val QUEUE_AT = 0.4f

/**
 * Something that follows a finger sideways. If it [leaves], a flick is enough to send it off the screen.
 * Otherwise it always springs back, and only counts if it got as far as [QUEUE_AT].
 */
class SideDrag(val leaves: Boolean, val move: (dx: Float) -> Unit, val done: (went: Boolean) -> Unit)

/** Turns sideways drags over the list into tab changes and queued songs. Up and down still scroll. */
class SideSwipeFrame(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val flingSpeed = 500 * resources.displayMetrics.density
    private val tracker = VelocityTracker.obtain()
    private var animator: ValueAnimator? = null
    private var drag: SideDrag? = null
    private var direction = 0
    private var watching = false
    private var pointer = 0
    private var startX = 0f
    private var startY = 0f
    private var moved = 0f

    /** Gets [NEXT] for a finger going left or [PREVIOUS] for right, and where it started. */
    var onDrag: (direction: Int, x: Float, y: Float) -> SideDrag? = { _, _, _ -> null }

    /** Picks up what is under a finger that stays put, to be slid right. */
    var onHold: (x: Float, y: Float) -> SideDrag? = { _, _ -> null }

    private val hold = Runnable {
        val held = onHold(startX, startY) ?: return@Runnable
        watching = false
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        drag = held
        direction = PREVIOUS
        moved = 14 * resources.displayMetrics.density // Peeks out, to show that it can slide now.
        startX -= moved
        held.move(moved)
    }

    private fun stopWatching() {
        watching = false
        removeCallbacks(hold)
    }

    // The list asks for this once it scrolls.
    override fun requestDisallowInterceptTouchEvent(disallow: Boolean) {
        if (disallow) stopWatching()
        super.requestDisallowInterceptTouchEvent(disallow)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animator?.end()
                tracker.clear()
                pointer = event.getPointerId(0)
                startX = event.x
                startY = event.y
                watching = true
                postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (watching) {
                val dx = event.x - startX
                val dy = event.y - startY
                if (maxOf(abs(dx), abs(dy)) > touchSlop) {
                    stopWatching() // Decided once for each touch.
                    if (abs(dx) > abs(dy)) {
                        direction = if (dx < 0) NEXT else PREVIOUS
                        drag = onDrag(direction, startX, startY)
                        startX = event.x // Starts from here, so it does not jump.
                        moved = 0f
                    }
                }
            }
        }
        tracker.addMovement(event)
        val held = drag
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            stopWatching()
            if (held != null && animator == null) settle(held, false) // Held, but never slid.
        }
        return held != null
    }

    @SuppressLint("ClickableViewAccessibility") // The tabs and the song's menu do the same.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val drag = drag ?: return super.onTouchEvent(event)
        if (animator != null) return true
        tracker.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dx = event.getX(event.findPointerIndex(pointer)) - startX
                moved = if (direction == NEXT) dx.coerceIn(-width.toFloat(), 0f) else dx.coerceIn(0f, width.toFloat())
                drag.move(moved)
            }
            MotionEvent.ACTION_CANCEL -> settle(drag, false)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                if (event.getPointerId(event.actionIndex) == pointer) {
                    tracker.computeCurrentVelocity(1000)
                    settle(
                        drag,
                        if (drag.leaves) goesOn(abs(moved), tracker.getXVelocity(pointer) * -direction, width, flingSpeed)
                        else abs(moved) >= width * QUEUE_AT
                    )
                }
        }
        return true
    }

    private fun settle(drag: SideDrag, goes: Boolean) {
        val end = if (goes && drag.leaves) -direction * width.toFloat() else 0f
        animator = ValueAnimator.ofFloat(moved, end).apply {
            duration = 220
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener { drag.move(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    animator = null
                    this@SideSwipeFrame.drag = null
                    drag.done(goes)
                }
            })
            start()
        }
    }
}

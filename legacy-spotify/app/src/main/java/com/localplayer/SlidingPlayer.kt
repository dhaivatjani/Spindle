package com.localplayer

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs

/** Where the player goes when a finger lets go: [moved] and [speed] are positive towards the other end. */
fun goesOn(moved: Float, speed: Float, height: Int, flingSpeed: Float) =
    if (abs(speed) > flingSpeed) speed > 0 else moved > height / 4

/** Holds the library and the player, which follows a finger up from the mini player and back down. */
class SlidingPlayer(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs) {
    private val library by lazy { findViewById<View>(R.id.library) }
    private val mini by lazy { findViewById<View>(R.id.mini) }
    private val sheet by lazy { findViewById<View>(R.id.sheet) }
    private val scrolling by lazy { listOf<View>(findViewById(R.id.queue_list), findViewById(R.id.lyrics_list)) }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val flingSpeed = 500 * resources.displayMetrics.density
    private val tracker = VelocityTracker.obtain()
    private var watching = false
    private var pulling = false
    private var pointer = 0
    private var startX = 0f
    private var startY = 0f
    private var startedAt = 0f

    var onOpening: () -> Unit = {}

    /** Whether the player is open or on its way there. */
    var isOpen = false
        private set

    fun move(open: Boolean, animate: Boolean = true) {
        if (open == isOpen) return
        if (open) prepareToOpen()
        settle(open, 0f, animate)
    }

    private fun prepareToOpen() {
        if (sheet.visibility != VISIBLE) sheet.translationY = height.toFloat()
        onOpening()
    }

    private fun settle(open: Boolean, speed: Float, animate: Boolean = true) {
        isOpen = open
        pulling = false
        show()
        val target = if (open) 0f else height.toFloat()
        val arrived = {
            if (isOpen == open && !pulling) (if (open) library else sheet).visibility = if (open) INVISIBLE else GONE
        }
        sheet.animate().cancel()
        if (!animate) {
            sheet.translationY = target
            return arrived()
        }
        val distance = abs(target - sheet.translationY)
        val unhurried = 150 + 200 * distance / height.coerceAtLeast(1)
        // EASE_OUT starts at five times its average speed, so this carries on as fast as the finger went.
        val carriedOn = if (speed > 0) 5000 * distance / speed else unhurried
        sheet.animate().translationY(target).setDuration(minOf(unhurried, carriedOn).toLong().coerceAtLeast(120))
            .setInterpolator(EASE_OUT).setListener(object : AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                // Once only, as withEndAction would, which needs Android 4.1.
                override fun onAnimationEnd(animation: Animator) {
                    sheet.animate().setListener(null)
                    if (!cancelled) arrived()
                }
            })
    }

    private fun show() {
        library.visibility = VISIBLE
        sheet.visibility = VISIBLE
    }

    // The scrub bar and the queue's dragged songs ask not to be interrupted, so those never get here.
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracker.clear()
                pointer = event.getPointerId(0)
                startX = event.x
                startY = event.y
                pulling = false
                watching = isOpen || isOver(mini, event)
            }
            MotionEvent.ACTION_MOVE -> if (watching) {
                val dx = event.x - startX
                val dy = event.y - startY
                if (maxOf(abs(dx), abs(dy)) > touchSlop) {
                    watching = false // Decided once for each touch.
                    val rightWay = if (isOpen) dy > 0 && scrolling.none { isOver(it, startX, startY) && it.canScrollVertically(-1) }
                    else dy < 0
                    if (rightWay && abs(dy) > abs(dx)) startPulling(event.y)
                }
            }
        }
        tracker.addMovement(event)
        return pulling
    }

    private fun startPulling(y: Float) {
        if (!isOpen) prepareToOpen()
        pulling = true
        sheet.animate().cancel()
        show()
        startY = y // Starts from here, so it does not jump.
        startedAt = sheet.translationY
    }

    @SuppressLint("ClickableViewAccessibility") // Tapping the mini player or the arrow does the same job.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!pulling) return super.onTouchEvent(event)
        tracker.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val y = event.getY(event.findPointerIndex(pointer))
                sheet.translationY = (startedAt + y - startY).coerceIn(0f, height.toFloat())
            }
            MotionEvent.ACTION_CANCEL -> settle(isOpen, 0f)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                if (event.getPointerId(event.actionIndex) == pointer) letGo()
        }
        return true
    }

    private fun letGo() {
        tracker.computeCurrentVelocity(1000)
        val towards = if (isOpen) 1 else -1
        val speed = tracker.getYVelocity(pointer) * towards
        val moved = if (isOpen) sheet.translationY else height - sheet.translationY
        val goes = goesOn(moved, speed, height, flingSpeed)
        settle(if (goes) !isOpen else isOpen, if (goes) speed else -speed)
    }

    private fun isOver(view: View, event: MotionEvent) = isOver(view, event.x, event.y)

    private fun isOver(view: View, x: Float, y: Float): Boolean {
        if (!view.isShown) return false
        val here = IntArray(2).also(::getLocationInWindow)
        val there = IntArray(2).also(view::getLocationInWindow)
        val left = there[0] - here[0]
        val top = there[1] - here[1]
        return x >= left && x < left + view.width && y >= top && y < top + view.height
    }

    private companion object {
        val EASE_OUT = DecelerateInterpolator(2.5f)
    }
}

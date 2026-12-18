package com.localplayer

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs

const val NEXT = 1
const val PREVIOUS = -1

/**
 * Slides a song's cover (or the whole mini player) with the finger, the neighbouring song following
 * right behind. [current] shows the current song; [peek] is only visible while something is moving.
 */
@SuppressLint("ClickableViewAccessibility") // The next and previous buttons do the same job.
class SongSwiper(
    private val frame: View,
    private val current: View,
    private val peek: View,
    private val otherGestures: GestureDetector?,
    /** Puts the neighbouring song into [peek]; returns false when there is no such song. */
    private val fillPeek: (direction: Int) -> Boolean,
    /** Must copy what [peek] shows into [current], then change the song. */
    private val onSwiped: (direction: Int) -> Unit
) {
    private val touchSlop = ViewConfiguration.get(frame.context).scaledTouchSlop
    private val flingSpeed = 500 * frame.resources.displayMetrics.density
    private var animator: ValueAnimator? = null
    private var speed: VelocityTracker? = null
    private var startX = 0f
    private var startY = 0f
    private var dragging = false
    private var direction = 0
    private var hasNeighbour = false

    init {
        frame.setOnTouchListener { _, event -> onTouch(event) }
    }

    private fun onTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animator?.end()
                startX = event.x
                startY = event.y
                speed = VelocityTracker.obtain()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - startX
                if (!dragging && abs(dx) > touchSlop && abs(dx) > abs(event.y - startY)) {
                    dragging = true
                    startX = event.x // Starts from here, so it does not jump.
                }
                if (dragging) drag(event.x - startX)
            }
        }
        speed?.addMovement(event)
        if (!dragging) otherGestures?.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            speed?.computeCurrentVelocity(1000)
            val velocity = speed?.xVelocity ?: 0f
            speed?.recycle()
            speed = null
            if (dragging) release(velocity, event.actionMasked == MotionEvent.ACTION_CANCEL)
            dragging = false
        }
        return true
    }

    private fun drag(dx: Float) {
        val towards = if (dx < 0) NEXT else PREVIOUS
        if (towards != direction) {
            direction = towards
            hasNeighbour = fillPeek(towards)
            peek.scaleX = current.scaleX
            peek.scaleY = current.scaleY
            peek.visibility = if (hasNeighbour) View.VISIBLE else View.INVISIBLE
        }
        place(if (hasNeighbour) dx else dx / 4) // Resists at either end of the queue.
    }

    private fun release(velocity: Float, cancelled: Boolean) {
        val moved = current.translationX
        val going = hasNeighbour && !cancelled && moved * direction < 0 &&
            if (abs(velocity) > flingSpeed) velocity * direction < 0 else abs(moved) > frame.width / 3
        val swiped = direction
        animate(moved, if (going) -swiped * frame.width.toFloat() else 0f) {
            if (going) onSwiped(swiped)
        }
    }

    /**
     * For song changes from a button or the end of a song: the old one leaves as the new one arrives.
     * [swap] must copy [current] into [peek], then put the new song into [current].
     */
    fun slideIn(towards: Int, swap: () -> Unit) {
        animator?.end()
        swap()
        peek.scaleX = current.scaleX
        peek.scaleY = current.scaleY
        peek.visibility = View.VISIBLE
        direction = -towards // The old song now sits on the other side.
        animate(towards * frame.width.toFloat(), 0f) {}
    }

    private fun place(x: Float) {
        current.translationX = x
        peek.translationX = x + direction * frame.width
    }

    private fun animate(from: Float, to: Float, then: () -> Unit) {
        place(from)
        animator = ValueAnimator.ofFloat(from, to).apply {
            duration = 280
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener { place(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    animator = null
                    then()
                    direction = 0
                    current.translationX = 0f
                    peek.visibility = View.INVISIBLE
                }
            })
            start()
        }
    }

    val isDragging get() = dragging
}

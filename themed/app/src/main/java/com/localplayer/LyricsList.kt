package com.localplayer

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.style.AlignmentSpan
import android.text.style.RelativeSizeSpan
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.text.BidiFormatter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

/** A song's words. With times, the line being sung is bright and stays in view, and a tap on a line plays from there. */
class LyricsList(context: Context, attrs: AttributeSet?) : RecyclerView(context, attrs) {
    private class Line(val text: TextView) : ViewHolder(text)
    private class Note(view: View) : ViewHolder(view)

    private val rows = LinearLayoutManager(context)
    private var lyrics = Lyrics(emptyList(), false)
    private var current = -1

    /** A title and a detail shown in place of the words. */
    private var note: Pair<Int, Int>? = null

    /** Until when the list stays where a finger left it. */
    private var heldUntil = 0L

    var onPick: (Long) -> Unit = {}

    /** The colour of the words where the ground changes with the cover. Null keeps the look's own. */
    var ink: Int? = null
        set(value) {
            if (field == value) return
            field = value
            lines.notifyDataSetChanged()
        }

    private val lines = object : Adapter<ViewHolder>() {
        override fun getItemCount() = if (note != null) 1 else lyrics.lines.size

        override fun getItemViewType(position: Int) = if (note != null) R.layout.lyric_note else R.layout.lyric_line

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(context).inflate(viewType, parent, false)
            if (viewType == R.layout.lyric_note) return Note(view)
            val line = Line(view as TextView)
            line.text.setOnClickListener {
                val picked = lyrics.lines.getOrNull(line.bindingAdapterPosition) ?: return@setOnClickListener
                heldUntil = 0
                onPick(picked.at)
            }
            return line
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            note?.let { (title, detail) ->
                val texts = listOf(R.id.note_title to title, R.id.note_detail to detail)
                for ((id, text) in texts) holder.itemView.findViewById<TextView>(id).run {
                    setText(text)
                    ink?.let(::setTextColor)
                }
                ink?.let {
                    val icon = holder.itemView.findViewById<ImageView>(R.id.note_icon)
                    icon.setColorFilter(it)
                    (icon.background.mutate() as GradientDrawable).setColor(it and 0x1FFFFFFF)
                }
            }
            if (holder !is Line) return
            holder.text.text = words(lyrics.lines[position])
            ink?.let(holder.text::setTextColor)
            holder.text.isClickable = lyrics.timed
            holder.text.animate().cancel()
            holder.text.alpha = brightness(position)
        }
    }

    init {
        layoutManager = rows
        itemAnimator = null // It would fight over the lines' brightness.
        adapter = lines
    }

    private fun brightness(position: Int) = if (!lyrics.timed || position == current) 1f else 0.45f

    fun show(next: Lyrics) {
        // The same words again, now with their pronunciation: the list stays where it is.
        if (next.lines.isEmpty() || next.lines.map { it.text } != lyrics.lines.map { it.text }) return fill(next, null)
        lyrics = next
        lines.notifyDataSetChanged()
    }

    /** The line, and small below it how to say it. */
    private fun words(line: LyricLine): CharSequence {
        if (lyrics.lines.all { it.sound == null }) return line.text
        return SpannableStringBuilder(line.text).apply {
            if (line.sound != null) append("\n").append(line.sound)
            // Urdu starts at the right, where its pronunciation would be hard to follow.
            val end = if (line.sound != null) line.text.length + 1 else length
            if (BidiFormatter.getInstance().isRtl(line.text)) setSpan(AlignmentSpan.Standard(Layout.Alignment.ALIGN_OPPOSITE), 0, end, 0)
            if (line.sound != null) setSpan(RelativeSizeSpan(0.7f), end, length, 0)
        }
    }

    /** For when there are no words to show. */
    fun say(title: Int, detail: Int) = fill(Lyrics(emptyList(), false), title to detail)

    private fun fill(next: Lyrics, message: Pair<Int, Int>?) {
        stopScroll()
        lyrics = next
        note = message
        current = -1
        heldUntil = 0
        lines.notifyDataSetChanged()
        scrollToPosition(0)
    }

    /** Moves on to the line sung at [position]. Cheap to call often. */
    fun follow(position: Long) {
        if (!lyrics.timed) return
        val now = SystemClock.uptimeMillis()
        if (scrollState == SCROLL_STATE_DRAGGING) heldUntil = now + HOLD
        val next = lyrics.lineAt(position)
        val back = heldUntil != 0L && now >= heldUntil // The finger has been gone a while.
        if (next == current && !back) return
        val before = current
        current = next
        for (changed in setOf(before, next)) {
            findViewHolderForAdapterPosition(changed)?.itemView?.run { animate().alpha(brightness(changed)).setDuration(250) }
        }
        if (now < heldUntil) return
        heldUntil = 0
        bringIn(next.coerceAtLeast(0))
    }

    private fun bringIn(line: Int) {
        if (abs(line - rows.findFirstVisibleItemPosition()) > FAR) rows.scrollToPositionWithOffset(line, height / 3)
        else rows.startSmoothScroll(object : LinearSmoothScroller(context) {
            /** A third of the way down, so the next lines show too. */
            override fun calculateDtToFit(viewStart: Int, viewEnd: Int, boxStart: Int, boxEnd: Int, snap: Int) =
                boxStart + (boxEnd - boxStart) / 3 - viewStart

            override fun calculateTimeForDeceleration(dx: Int) = 400
        }.apply { targetPosition = line })
    }

    private companion object {
        const val HOLD = 3000L
        const val FAR = 20
    }
}

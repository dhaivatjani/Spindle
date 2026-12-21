package com.localplayer

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView

/** The Up next list. Songs are dragged by their handle or a long press; the current song stays first. */
class QueueAdapter(
    val looks: RowAdapter,
    private val onPlay: (Int) -> Unit,
    private val onMove: (from: Int, to: Int) -> Unit
) : RecyclerView.Adapter<QueueAdapter.Holder>() {
    class Holder(view: View) : RecyclerView.ViewHolder(view)

    private var rows = emptyList<Row.OfSong>()
    private var waiting: List<Row.OfSong>? = null
    private var dragging = false

    fun show(next: List<Row.OfSong>) {
        if (dragging) {
            waiting = next
            return
        }
        val before = rows
        rows = next
        looks.playingId = next.firstOrNull()?.song?.id
        // Touches only the rows that differ; redrawing them all made the list flicker.
        DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = before.size
            override fun getNewListSize() = next.size
            override fun areItemsTheSame(old: Int, new: Int) = before[old].song.id == next[new].song.id
            override fun areContentsTheSame(old: Int, new: Int) =
                before[old].queueIndex == next[new].queueIndex && (old == 0) == (new == 0)
        }).dispatchUpdatesTo(this)
    }

    override fun getItemCount() = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(looks.newView(parent)).also { holder ->
        holder.itemView.setBackgroundResource(R.drawable.queue_row)
        holder.itemView.setOnClickListener {
            rows.getOrNull(holder.bindingAdapterPosition)?.let { onPlay(it.queueIndex) }
        }
        @SuppressLint("ClickableViewAccessibility") // The row's menu has Move up and Move down.
        holder.itemView.findViewById<View>(R.id.handle).setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) dragger.startDrag(holder)
            false
        }
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        looks.bind(holder.itemView, rows[position])
        holder.itemView.isActivated = position == 0
        holder.itemView.findViewById<View>(R.id.handle).visibility = if (position == 0) View.INVISIBLE else View.VISIBLE
    }

    val dragger = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
        ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
    ) {
        private var before = emptyList<Row.OfSong>()
        private var start = 0

        override fun getDragDirs(list: RecyclerView, holder: RecyclerView.ViewHolder) =
            if (holder.bindingAdapterPosition == 0) 0 else super.getDragDirs(list, holder)

        override fun onSelectedChanged(holder: RecyclerView.ViewHolder?, state: Int) {
            super.onSelectedChanged(holder, state)
            if (holder == null || state != ItemTouchHelper.ACTION_STATE_DRAG) return
            dragging = true
            before = rows
            start = holder.bindingAdapterPosition
            holder.itemView.isPressed = false
            holder.itemView.isSelected = true
        }

        override fun onMove(
            list: RecyclerView, holder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder
        ): Boolean {
            val from = holder.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (from < 0 || to < 1) return false
            rows = rows.toMutableList().apply { add(to, removeAt(from)) }
            notifyItemMoved(from, to)
            return true
        }

        override fun clearView(list: RecyclerView, holder: RecyclerView.ViewHolder) {
            super.clearView(list, holder)
            holder.itemView.isSelected = false
            if (!dragging) return
            dragging = false
            val end = holder.bindingAdapterPosition
            // If the song changed during the drag, the old positions no longer hold.
            val changed = waiting
            waiting = null
            if (changed != null) list.post { show(changed) }
            else if (end >= 0 && end != start) {
                val from = before[start].queueIndex
                val to = before[end].queueIndex
                list.post { onMove(from, to) }
            }
        }

        override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) = Unit
    })
}

/** A playlist's songs to put in order by their handles, for Edit order. Nothing is saved until the caller asks. */
class OrderAdapter(private val looks: RowAdapter, initial: List<Song>) : RecyclerView.Adapter<QueueAdapter.Holder>() {
    val songs = initial.toMutableList()

    override fun getItemCount() = songs.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = QueueAdapter.Holder(looks.newView(parent)).also { holder ->
        holder.itemView.setBackgroundResource(R.drawable.queue_row)
        @SuppressLint("ClickableViewAccessibility") // The song menus have Move up and Move down.
        holder.itemView.findViewById<View>(R.id.handle).setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) dragger.startDrag(holder)
            false
        }
    }

    override fun onBindViewHolder(holder: QueueAdapter.Holder, position: Int) {
        looks.bind(holder.itemView, Row.OfSong(songs[position]))
        holder.itemView.findViewById<View>(R.id.handle).visibility = View.VISIBLE
        holder.itemView.findViewById<View>(R.id.more).visibility = View.GONE // Its menu belongs to the page.
    }

    val dragger = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
        override fun onSelectedChanged(holder: RecyclerView.ViewHolder?, state: Int) {
            super.onSelectedChanged(holder, state)
            if (holder != null && state == ItemTouchHelper.ACTION_STATE_DRAG) holder.itemView.isSelected = true
        }

        override fun onMove(list: RecyclerView, holder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            val from = holder.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (from < 0 || to < 0) return false
            songs.add(to, songs.removeAt(from))
            notifyItemMoved(from, to)
            return true
        }

        override fun clearView(list: RecyclerView, holder: RecyclerView.ViewHolder) {
            super.clearView(list, holder)
            holder.itemView.isSelected = false
        }

        override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) = Unit
    })
}

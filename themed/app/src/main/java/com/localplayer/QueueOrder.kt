package com.localplayer

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder

/** Where "Add to queue" puts a song: after the current one and any that were queued by hand before it. */
fun queueSpot(current: Int, count: Int, isQueued: (Int) -> Boolean): Int {
    var spot = current + 1
    while (spot < count && isQueued(spot)) spot++
    return spot
}

/**
 * Media3's own shuffle drops added songs at random places. This one keeps an added song right
 * after the one before it in the queue, so "Play next" works while shuffling.
 */
@OptIn(UnstableApi::class)
class QueueOrder(private val order: List<Int>) :
    ShuffleOrder by DefaultShuffleOrder(order.toIntArray(), 0) {

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder {
        val added = (insertionIndex until insertionIndex + insertionCount).toList()
        if (order.isEmpty()) return QueueOrder(added.shuffled())
        val shifted = order.map { if (it >= insertionIndex) it + insertionCount else it }
        val at = shifted.indexOf(insertionIndex - 1) + 1
        return QueueOrder(shifted.take(at) + added + shifted.drop(at))
    }

    /**
     * While shuffling, the moved song takes the play position of the song at [newIndexFrom].
     * shortcut: the app only ever moves one song; a longer block keeps its play positions.
     */
    override fun cloneAndMove(indexFrom: Int, indexToExclusive: Int, newIndexFrom: Int): ShuffleOrder {
        val count = indexToExclusive - indexFrom
        val moved = order.toMutableList()
        if (count == 1) {
            val to = order.indexOf(newIndexFrom)
            moved.remove(indexFrom)
            moved.add(to, indexFrom)
        }
        val indexes = order.indices.toMutableList()
        val block = List(count) { indexes.removeAt(indexFrom) }
        indexes.addAll(newIndexFrom, block) // Now indexes[new] == old.
        val newIndex = IntArray(order.size).also { indexes.forEachIndexed { new, old -> it[old] = new } }
        return QueueOrder(moved.map { newIndex[it] })
    }

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder = QueueOrder(
        order.filter { it !in indexFrom until indexToExclusive }
            .map { if (it >= indexToExclusive) it - (indexToExclusive - indexFrom) else it }
    )

    override fun cloneAndClear(): ShuffleOrder = QueueOrder(emptyList())

    companion object {
        /** Shuffles with [current] first, so every other song is still to come. */
        fun startingAt(current: Int, count: Int) =
            QueueOrder(listOf(current) + ((0 until count) - current).shuffled())
    }
}

package com.localplayer

/** Where "Add to queue" puts a song: after the current one and any that were queued by hand before it. */
fun queueSpot(current: Int, count: Int, isQueued: (Int) -> Boolean): Int {
    var spot = current + 1
    while (spot < count && isQueued(spot)) spot++
    return spot
}

/**
 * The play order while shuffling. It keeps an added song right after the one before it in the
 * queue, so "Play next" works while shuffling.
 */
class QueueOrder(val order: List<Int>) {

    fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): QueueOrder {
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
    fun cloneAndMove(indexFrom: Int, indexToExclusive: Int, newIndexFrom: Int): QueueOrder {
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

    fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int) = QueueOrder(
        order.filter { it !in indexFrom until indexToExclusive }
            .map { if (it >= indexToExclusive) it - (indexToExclusive - indexFrom) else it }
    )

    companion object {
        /** Shuffles with [current] first, so every other song is still to come. */
        fun startingAt(current: Int, count: Int) =
            QueueOrder(listOf(current) + ((0 until count) - current).shuffled())
    }
}

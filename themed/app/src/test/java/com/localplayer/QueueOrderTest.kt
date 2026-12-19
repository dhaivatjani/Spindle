package com.localplayer

import androidx.media3.exoplayer.source.ShuffleOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueOrderTest {
    private fun ShuffleOrder.played() = generateSequence(firstIndex.takeIf { it >= 0 }) { i ->
        getNextIndex(i).takeIf { it >= 0 }
    }.toList()

    @Test
    fun currentSongComesFirstAndNothingIsLost() {
        val played = QueueOrder.startingAt(3, 10).played()
        assertEquals(3, played.first())
        assertEquals((0 until 10).toList(), played.sorted())
    }

    @Test
    fun playNextFollowsTheCurrentSong() {
        assertEquals(listOf(2, 3, 0, 4, 1), QueueOrder(listOf(2, 0, 3, 1)).cloneAndInsert(3, 1).played())
    }

    @Test
    fun aWholeAlbumPlaysNextInItsOwnOrder() {
        assertEquals(listOf(2, 3, 4, 5, 0, 6, 1), QueueOrder(listOf(2, 0, 3, 1)).cloneAndInsert(3, 3).played())
    }

    @Test
    fun queuedSongsLineUpBehindEachOther() {
        assertEquals(3, queueSpot(2, 6) { false })
        assertEquals(5, queueSpot(2, 6) { it in 3..4 })
        assertEquals("a song queued earlier in the list does not count", 3, queueSpot(2, 6) { it in listOf(1, 4) })
        assertEquals(6, queueSpot(5, 6) { true })
    }

    /** Moves song number [from] to the place of [to] and lists the songs, by old number, as they now play. */
    private fun playedAfterMove(order: List<Int>, from: Int, to: Int): List<Int> {
        val songs = order.indices.toMutableList().apply { add(to, removeAt(from)) }
        return QueueOrder(order).cloneAndMove(from, from + 1, to).played().map { songs[it] }
    }

    @Test
    fun movingTakesThePlaceOfTheOtherSong() {
        assertEquals(listOf(2, 3, 1, 0, 4), playedAfterMove(listOf(2, 0, 3, 1, 4), from = 0, to = 1)) // Down.
        assertEquals(listOf(2, 4, 0, 3, 1), playedAfterMove(listOf(2, 0, 3, 1, 4), from = 4, to = 0)) // Up.
    }

    @Test
    fun removingKeepsTheRestInOrder() {
        assertEquals(listOf(2, 0, 1), QueueOrder(listOf(3, 1, 0, 2)).cloneAndRemove(1, 2).played())
    }

    @Test
    fun newQueueAfterClearing() {
        val empty = QueueOrder(listOf(1, 0)).cloneAndRemove(0, 2)
        assertEquals(listOf(0, 1, 2), empty.cloneAndInsert(0, 3).played().sorted())
    }
}

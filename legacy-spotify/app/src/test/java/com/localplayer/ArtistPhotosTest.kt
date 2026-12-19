package com.localplayer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistPhotosTest {
    private val day = 24 * 60 * 60 * 1000L
    private val now = 100 * day

    @Test
    fun goesTwoDaysAfterTheLastVisit() {
        assertTrue(mayKeepPhoto(now, visited = now - day, fetched = now - 5 * day))
        assertFalse(mayKeepPhoto(now, visited = now - 2 * day - 1, fetched = now - 2 * day - 1))
    }

    @Test
    fun goesAfterTwoWeeksHoweverOftenVisited() {
        assertFalse(mayKeepPhoto(now, visited = now, fetched = now - 14 * day - 1))
    }

    @Test
    fun aClockSetBackKeepsNothingForGood() {
        assertFalse(mayKeepPhoto(now, visited = now + day, fetched = now + day))
    }

    @Test
    fun aSmallPhotoIsOnlyReplacedByANewLook() {
        assertTrue(oldPictureStays(hadPicture = true, oldLarge = "a", newLarge = "a"))
        assertTrue(oldPictureStays(hadPicture = true, oldLarge = "a", newLarge = null)) // Not found this time.
        assertFalse(oldPictureStays(hadPicture = true, oldLarge = "a", newLarge = "b"))
        assertFalse(oldPictureStays(hadPicture = false, oldLarge = null, newLarge = "b"))
    }
}

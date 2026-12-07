package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.1: how the news' stories stand together, as Chrome's feed (FeedShape). */
class FeedShapeTest {
    @Test
    fun theStoriesAreOneCardWithItsCornersOnTheFirstAndTheLast() {
        // No room between two stories: in Chrome 158 one runs straight on into the next one's picture.
        assertEquals(0, FeedShape.GAP)
        assertEquals(RowCorners.FIRST, FeedShape.corners(0, 5))
        assertEquals(RowCorners.MIDDLE, FeedShape.corners(1, 5))
        assertEquals(RowCorners.MIDDLE, FeedShape.corners(3, 5))
        assertEquals(RowCorners.LAST, FeedShape.corners(4, 5))
        // One story alone is the whole card.
        assertEquals(RowCorners.SINGLE, FeedShape.corners(0, 1))
    }

    @Test
    fun theCardStaysOpenAtItsEndWhileMoreStoriesAreToCome() {
        assertEquals(RowCorners.FIRST, FeedShape.corners(0, 5, more = true))
        assertEquals(RowCorners.MIDDLE, FeedShape.corners(4, 5, more = true))
        // The only one so far: the card's top corners, not its bottom ones.
        assertEquals(RowCorners.FIRST, FeedShape.corners(0, 1, more = true))
    }

    @Test
    fun storiesKeptApartAreCardsOfTheirOwn() {
        for (i in 0 until 5) assertEquals(RowCorners.SINGLE, FeedShape.corners(i, 5, more = i % 2 == 0, gap = 12))
    }

    @Test
    fun theSecondStoryAndEveryThirdAfterItHaveTheirPictureAcrossTheCard() {
        assertEquals(listOf(1, 4, 7, 10), (0 until 12).filter { FeedShape.large(it, hasPicture = true) })
        // As Chrome 158's feed starts: a story with a small picture, then one with a large one.
        assertFalse(FeedShape.large(0, hasPicture = true))
        assertTrue(FeedShape.large(1, hasPicture = true))
    }

    @Test
    fun aStoryWithoutAPictureIsNeverLarge() {
        for (i in 0 until 12) assertFalse(FeedShape.large(i, hasPicture = false))
    }
}

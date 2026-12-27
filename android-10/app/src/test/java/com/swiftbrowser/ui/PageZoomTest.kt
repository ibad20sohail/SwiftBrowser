package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.1: the picture that moves between a page and its card as the tab grid opens and closes (PageZoom). */
class PageZoomTest {
    /** The owner's phone: the page under a 56 dp bar, and the first card's picture as Chrome has it (px, 2 px a dp). */
    private val page = PageZoom.Spot(0f, 161f, 720f, 1650f)
    private val card = PageZoom.Spot(40f, 369f, 336f, 717f, cornerTop = 24f, cornerBottom = 40f)

    @Test
    fun aNewTabsPictureIsItsCardOnArrivalAndOnLeaving() {
        // Coming: the page's picture alone at first, the card's look (its logo) on arrival.
        assertEquals(0f, PageZoom.markShare(0f, 0f, coming = true), 0f)
        assertEquals(0f, PageZoom.markShare(0f, PageZoom.MARK_FROM, coming = true), 0f)
        assertEquals(1f, PageZoom.markShare(0f, 1f, coming = true), 0f)
        // Leaving: the card at first, the page's picture alone well before it fills the page.
        assertEquals(1f, PageZoom.markShare(1f, 0f, coming = false), 0f)
        assertEquals(0f, PageZoom.markShare(1f, PageZoom.MARK_UNTIL, coming = false), 0f)
        assertEquals(0f, PageZoom.markShare(1f, 1f, coming = false), 0f)
        // Turned back half way: on from where it was, no jump.
        assertEquals(0.5f, PageZoom.markShare(0.5f, 0f, coming = false), 0f)
        assertEquals(0.5f, PageZoom.markShare(0.5f, 0f, coming = true), 0f)
        assertEquals(1f, PageZoom.markShare(0.5f, 1f, coming = true), 0f)
    }

    @Test
    fun itStartsOnThePageAndEndsInItsCard() {
        assertEquals(page, PageZoom.between(page, card, 0f))
        assertEquals(card, PageZoom.between(page, card, 1f))
    }

    @Test
    fun itsPlaceSizeAndCornersGoTogether() {
        val half = PageZoom.between(page, card, 0.5f)
        assertEquals(20f, half.left, 1e-3f)
        assertEquals(265f, half.top, 1e-3f)
        assertEquals(528f, half.right, 1e-3f)
        assertEquals(1183.5f, half.bottom, 1e-3f)
        assertEquals(508f, half.width, 1e-3f)
        assertEquals(918.5f, half.height, 1e-3f)
        // Square on the page, the card's own corners in the card: half of them half the way.
        assertEquals(12f, half.cornerTop, 1e-3f)
        assertEquals(20f, half.cornerBottom, 1e-3f)
    }

    @Test
    fun growingBackIsTheSameWayTheOtherWayRound() {
        for (f in floatArrayOf(0f, 0.1f, 0.37f, 0.5f, 0.9f, 1f)) {
            val shrinking = PageZoom.between(page, card, f)
            val growing = PageZoom.between(card, page, 1f - f)
            assertEquals(shrinking.left, growing.left, 1e-2f)
            assertEquals(shrinking.top, growing.top, 1e-2f)
            assertEquals(shrinking.right, growing.right, 1e-2f)
            assertEquals(shrinking.bottom, growing.bottom, 1e-2f)
            assertEquals(shrinking.cornerBottom, growing.cornerBottom, 1e-2f)
        }
    }

    @Test
    fun itNeverLeavesTheWayBetweenTheTwo() {
        var last = page
        for (i in 1..20) {
            val now = PageZoom.between(page, card, i / 20f)
            // Shrinking: every side moves inwards, step by step.
            assertTrue(now.left >= last.left && now.top >= last.top && now.right <= last.right && now.bottom <= last.bottom)
            assertTrue(now.width > 0f && now.height > 0f)
            last = now
        }
    }

    @Test
    fun aNewTabsBlankPageGrowsFromTheButton() {
        // The 40 dp New tab button, 16 dp from the side, its corners 12 dp.
        val button = PageZoom.Spot(32f, 65f, 112f, 145f, 24f, 24f)
        val third = PageZoom.between(button, page, 1f / 3)
        assertTrue(third.width > button.width && third.width < page.width)
        assertEquals(16f, third.cornerTop, 1e-3f)
        assertEquals(page, PageZoom.between(button, page, 1f))
    }

    @Test
    fun theEasingStartsAndEndsWhereItShould() {
        assertEquals(0f, PageZoom.emphasized(0f), 0f)
        assertEquals(1f, PageZoom.emphasized(1f), 0f)
        assertEquals(0f, PageZoom.emphasized(-1f), 0f)
        assertEquals(1f, PageZoom.emphasized(2f), 0f)
    }

    @Test
    fun theEasingIsMaterialsEmphasizedOne() {
        // Its two curves meet a sixth of the time in, 40% of the way.
        assertEquals(0.4f, PageZoom.emphasized(1f / 6), 0.01f)
        // Most of the way in the first third of the time, then a long settle.
        assertTrue(PageZoom.emphasized(1f / 3) > 0.8f)
        assertTrue(PageZoom.emphasized(0.5f) > 0.93f)
        assertTrue(PageZoom.emphasized(0.5f) < 0.97f)
        assertTrue(PageZoom.emphasized(0.05f) < 0.05f)
    }

    @Test
    fun theEasingNeverGoesBackOrPastTheEnd() {
        var last = 0f
        for (i in 0..1000) {
            val now = PageZoom.emphasized(i / 1000f)
            assertTrue("at $i", now >= last - 1e-4f)
            assertTrue("at $i", now in 0f..1f)
            last = now
        }
    }

    @Test
    fun aPictureTallEnoughIsAsWideAsItsCard() {
        // Swift's pictures are 300 wide and up to 360 tall; a card's place is 148 by 174 dp.
        assertEquals(1f, PageZoom.zoomInCard(300, 360, 296f, 348f), 0f)
        // Exactly as tall as the place: still no bigger.
        assertEquals(1f, PageZoom.zoomInCard(300, 300, 300f, 300f), 0f)
    }

    @Test
    fun aPictureTooShortFillsItsCardAndLosesItsSides() {
        // A page pictured on a turned phone: 300 by 135 fills a 296 by 348 place only when drawn 2.6 times as big.
        val zoom = PageZoom.zoomInCard(300, 135, 296f, 348f)
        assertEquals(348f / (135f * 296f / 300f), zoom, 1e-4f)
        // Drawn that big it is exactly as tall as its place.
        assertEquals(348f, 135f * (296f / 300f) * zoom, 1e-2f)
    }

    @Test
    fun nothingToDrawIsNoZoom() {
        assertEquals(1f, PageZoom.zoomInCard(0, 100, 296f, 348f), 0f)
        assertEquals(1f, PageZoom.zoomInCard(300, 0, 296f, 348f), 0f)
        assertEquals(1f, PageZoom.zoomInCard(300, 360, 0f, 348f), 0f)
    }

    @Test
    fun onThePageThePictureIsAsWideAsThePageAndZoomsOnlyInItsCard() {
        val wide = card.copy(zoom = 2f)
        assertEquals(1f, PageZoom.between(page, wide, 0f).zoom, 0f)
        assertEquals(1.5f, PageZoom.between(page, wide, 0.5f).zoom, 1e-4f)
        assertEquals(2f, PageZoom.between(page, wide, 1f).zoom, 0f)
    }

    private val white = 0xFFFFFFFF.toInt()
    private val dark = 0xFF101418.toInt()
    private val red = 0xFFCC2020.toInt()

    @Test
    fun underAPagesPictureThePageGoesOnInItsOwnColour() {
        // A white page whose picture ends across a photo: most of its bottom row is still the page.
        assertEquals(white, PageZoom.bandColour(intArrayOf(white, white, red, dark, white, white, white, red, white), dark))
        // A dark site in the light look: dark, not Swift's own light page colour.
        assertEquals(dark, PageZoom.bandColour(intArrayOf(dark, dark, dark, white, dark, dark, dark, dark, dark), white))
    }

    @Test
    fun coloursASavedPictureShiftedALittleCountAsOne() {
        val nearlyWhite = 0xFFFAFCF8.toInt()
        val band = PageZoom.bandColour(intArrayOf(red, white, nearlyWhite, red, white, dark, nearlyWhite, dark, dark), red)
        assertTrue(band == white || band == nearlyWhite)
    }

    @Test
    fun withNoPictureItIsThePagesColourAndAlwaysSolid() {
        assertEquals(dark, PageZoom.bandColour(IntArray(0), dark))
        assertEquals(white, PageZoom.bandColour(intArrayOf(0x00FFFFFF), dark))
    }

    @Test
    fun theTimesAreChromes() {
        assertEquals(325L, PageZoom.MS)
        // A closed card goes, and the others move up, in 150 to 200 ms.
        assertTrue(PageZoom.CARD_MS in 150L..200L)
        // The wait for the page's picture is shorter than the move itself.
        assertTrue(PageZoom.PICTURE_WAIT_MS < PageZoom.MS)
    }
}

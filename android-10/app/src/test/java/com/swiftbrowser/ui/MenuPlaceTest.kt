package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.2: where a menu opens: in a bar's corner, or over what it was opened from (MenuPlace). */
class MenuPlaceTest {
    // A phone 2000 px tall: the status bar ends at 80, Android's bottom bar starts at 1900; a bar is
    // 150 px tall and a menu keeps 16 px from the room's ends.
    private val top = 80
    private val bottom = 1900
    private val edge = 16
    private val bar = 150

    private fun place(anchorTop: Int, anchorBottom: Int, height: Int) =
        MenuPlace.place(anchorTop, anchorBottom, top, bottom, height, edge, bar)

    @Test
    fun aTopBarsButtonOpensItInTheTopCorner() {
        // The three dots as tall as the bar, and a smaller button in its middle: the same place.
        assertEquals(MenuPlace.Place(96, fromBottom = false, corner = true), place(80, 230, 900))
        assertEquals(MenuPlace.Place(96, fromBottom = false, corner = true), place(102, 208, 900))
        // The bar half slid off the top of the screen.
        assertEquals(MenuPlace.Place(96, fromBottom = false, corner = true), place(5, 155, 900))
    }

    @Test
    fun aBottomBarsButtonOpensItInTheBottomCorner() {
        // Its bottom edge the margin above Android's bar: 1900 - 16 - 900.
        assertEquals(MenuPlace.Place(984, fromBottom = true, corner = true), place(1750, 1900, 900))
        assertEquals(MenuPlace.Place(984, fromBottom = true, corner = true), place(1772, 1878, 900))
        assertEquals(MenuPlace.Place(984, fromBottom = true, corner = true), place(1825, 1975, 900))
    }

    @Test
    fun aButtonFurtherDownOpensItWithItsTopAtTheButtonsTop() {
        // The first row under a top bar, and one in the middle of the screen.
        assertEquals(MenuPlace.Place(230, fromBottom = false, corner = false), place(230, 370, 600))
        assertEquals(MenuPlace.Place(900, fromBottom = false, corner = false), place(900, 1040, 600))
        // It just fits: its bottom edge is the margin above Android's bar.
        assertEquals(MenuPlace.Place(1284, fromBottom = false, corner = false), place(1284, 1424, 600))
    }

    @Test
    fun withNoRoomBelowItsBottomIsAtTheButtonsBottom() {
        // One pixel too low to fit below: 1425 - 600.
        assertEquals(MenuPlace.Place(825, fromBottom = true, corner = false), place(1285, 1425, 600))
        // The last row above a bottom bar.
        assertEquals(MenuPlace.Place(1140, fromBottom = true, corner = false), place(1600, 1740, 600))
    }

    @Test
    fun fittingNeitherWayItGoesWhereThereIsMoreRoomAndStaysInside() {
        // 1500 tall: from a button in the upper half it reaches down to the margin above Android's bar.
        val low = place(500, 640, 1500)
        assertEquals(MenuPlace.Place(384, fromBottom = false, corner = false), low)
        // From one in the lower half it reaches up to the margin under the status bar.
        val high = place(1300, 1440, 1500)
        assertEquals(MenuPlace.Place(96, fromBottom = true, corner = false), high)
    }

    @Test
    fun itIsAlwaysWhollyInsideTheRoom() {
        for (height in listOf(0, 150, 600, 1200, 1788)) {
            for (anchorTop in -200..2100 step 37) {
                for (tall in listOf(60, 140, 700)) {
                    val p = place(anchorTop, anchorTop + tall, height)
                    assertTrue("top $anchorTop, $tall tall, a menu of $height", p.top >= top + edge)
                    assertTrue("top $anchorTop, $tall tall, a menu of $height", p.top + height <= bottom - edge)
                }
            }
        }
    }

    @Test
    fun aMenuAsTallAsTheRoomStartsAtItsTop() {
        // The panel is never made taller than the room less its margins: it scrolls.
        assertEquals(96, place(900, 1040, 1788).top)
        // Even told a taller one, it doesn't start above the room.
        assertEquals(96, place(900, 1040, 3000).top)
        assertEquals(96, place(1750, 1900, 3000).top)
    }

    @Test
    fun aTallCardIsABarsButtonOnlyWhenItIsWithinABarOfTheEdge() {
        // A tab's card right under the grid's bar, and the last one above the bottom of the screen.
        assertFalse(place(230, 830, 700).corner)
        assertFalse(place(1250, 1850, 700).corner)
        // Its top at the card's top where that fits, its bottom at the card's bottom where it doesn't: 1850 - 700.
        assertEquals(MenuPlace.Place(230, fromBottom = false, corner = false), place(230, 830, 700))
        assertEquals(MenuPlace.Place(1150, fromBottom = true, corner = false), place(1250, 1850, 700))
    }
}

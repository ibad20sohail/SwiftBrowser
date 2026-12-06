package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.2.0: the new tab page's numbers (HomeMeasures) add up to the places measured on Chrome 158, on
 * a phone 360 dp wide with Chrome's 56 dp address bar: all in dp, from the screen's left and from
 * the page's top (the address bar's lower edge).
 */
class HomeMeasuresTest {
    private val screen = 360
    private val bar = 56

    @Test
    fun theLogoStandsWhereChromesDoes() {
        // Its room starts 76 dp under the address bar's top and is 180 dp wide in the middle.
        assertEquals(76, bar + HomeMeasures.TOP_SPACE)
        assertEquals(90, (screen - HomeMeasures.LOGO_WIDTH) / 2)
        // Swift's round logo fits that room.
        assertTrue(HomeMeasures.LOGO_MARK <= HomeMeasures.LOGO_HEIGHT)
    }

    @Test
    fun theSearchBoxAndWhatIsInItStandWhereChromesDo() {
        // Its top 120 dp under the address bar.
        assertEquals(120, HomeMeasures.TOP_SPACE + HomeMeasures.LOGO_HEIGHT + HomeMeasures.SEARCH_ABOVE)
        val left = HomeMeasures.SEARCH_SIDE
        val right = screen - HomeMeasures.SEARCH_SIDE
        // The icon 39 dp from the screen's left, the hint from 77 dp.
        val icon = left + HomeMeasures.SEARCH_ICON_START
        assertEquals(39, icon)
        assertEquals(77, icon + HomeMeasures.SEARCH_ICON + HomeMeasures.SEARCH_TEXT_GAP)
        // Voice search from 237 dp and the QR scanner from 285 dp, each 48 dp wide, 8 dp from the box's end.
        val qr = right - HomeMeasures.SEARCH_END - HomeMeasures.SEARCH_BUTTON
        assertEquals(285, qr)
        assertEquals(237, qr - HomeMeasures.SEARCH_BUTTON)
        // The buttons and the icon fit the box's height.
        assertTrue(HomeMeasures.SEARCH_BUTTON <= HomeMeasures.SEARCH_HEIGHT)
        assertTrue(HomeMeasures.SEARCH_ICON <= HomeMeasures.SEARCH_HEIGHT)
    }

    @Test
    fun theTwoRoundButtonsAreAsWideAsChromes() {
        // 32 to 176 dp and 184 to 328 dp.
        val each = (screen - 2 * HomeMeasures.PILLS_SIDE - HomeMeasures.PILL_GAP) / 2
        assertEquals(144, each)
        assertEquals(176, HomeMeasures.PILLS_SIDE + each)
        assertEquals(184, HomeMeasures.PILLS_SIDE + each + HomeMeasures.PILL_GAP)
        assertEquals(328, screen - HomeMeasures.PILLS_SIDE)
    }

    @Test
    fun theFirstCardStandsWhereChromesTilesCardDoes() {
        // From the page's top: the logo, the search box, the two buttons 204 dp down, the first card 276 dp down.
        val buttons = HomeMeasures.TOP_SPACE + HomeMeasures.LOGO_HEIGHT + HomeMeasures.SEARCH_ABOVE + HomeMeasures.SEARCH_HEIGHT + HomeMeasures.PILLS_ABOVE
        assertEquals(204, buttons)
        assertEquals(276, buttons + HomeMeasures.PILL_HEIGHT + HomeMeasures.PARTS_ABOVE)
        // Every card keeps 12 dp above itself; the buttons keep the rest of the first card's room under themselves.
        assertTrue(HomeMeasures.PARTS_ABOVE > HomeMeasures.PART_GAP)
        // The cards are 328 dp wide there.
        assertEquals(328, screen - 2 * HomeMeasures.PART_SIDE)
    }

    @Test
    fun onAWideScreenTheCardsAreNoWiderThanBefore() {
        assertEquals(640, HomeMeasures.MAX_WIDTH - 2 * HomeMeasures.PART_SIDE)
    }

    @Test
    fun anIncognitoTabsPageHasChromesMarkAndMargins() {
        // A 72 dp mark 32 dp from the side and from the page's top; the words 28 dp from the sides.
        assertEquals(72, HomeMeasures.INCOGNITO_ICON)
        assertEquals(HomeMeasures.INCOGNITO_ICON_SIDE, HomeMeasures.INCOGNITO_TOP)
        assertEquals(304, screen - 2 * HomeMeasures.INCOGNITO_TEXT_SIDE)
    }
}

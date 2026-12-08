package com.swiftbrowser.ui

import com.swiftbrowser.ui.SwitcherPanes.Mode
import com.swiftbrowser.ui.SwitcherPanes.Pane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.1: the tab grid's panes, and what it shows in each (SwitcherPanes). */
class SwitcherPanesTest {
    @Test
    fun theGridOpensOnThePaneOfTheOpenTab() {
        assertEquals(Pane.TABS, SwitcherPanes.opening(incognitoTab = false))
        assertEquals(Pane.INCOGNITO, SwitcherPanes.opening(incognitoTab = true))
    }

    @Test
    fun incognitoHasAButtonOnlyWhileIncognitoTabsAreOpenAndItComesFirst() {
        assertEquals(listOf(Pane.TABS, Pane.GROUPS), SwitcherPanes.buttons(0))
        assertEquals(listOf(Pane.INCOGNITO, Pane.TABS, Pane.GROUPS), SwitcherPanes.buttons(1))
        assertEquals(listOf(Pane.INCOGNITO, Pane.TABS, Pane.GROUPS), SwitcherPanes.buttons(12))
    }

    @Test
    fun pinnedTabsHaveTheirStripInAPaneOfTabsOnly() {
        assertTrue(SwitcherPanes.pinnedStrip(Pane.TABS, Mode.PANE))
        assertTrue(SwitcherPanes.pinnedStrip(Pane.INCOGNITO, Mode.PANE))
        assertFalse(SwitcherPanes.pinnedStrip(Pane.GROUPS, Mode.PANE))
        for (m in listOf(Mode.GROUP, Mode.INACTIVE, Mode.SEARCH)) assertFalse(SwitcherPanes.pinnedStrip(Pane.TABS, m))
    }

    @Test
    fun theIncognitoPaneGoesWithItsLastTab() {
        assertEquals(Pane.TABS, SwitcherPanes.shown(Pane.INCOGNITO, 0))
        assertEquals(Pane.INCOGNITO, SwitcherPanes.shown(Pane.INCOGNITO, 1))
        // The others are always there.
        for (n in 0..2) {
            assertEquals(Pane.TABS, SwitcherPanes.shown(Pane.TABS, n))
            assertEquals(Pane.GROUPS, SwitcherPanes.shown(Pane.GROUPS, n))
        }
    }

    @Test
    fun aPaneComesInFromTheSideItsButtonIsOn() {
        assertEquals(Motion.FORWARD, SwitcherPanes.direction(Pane.TABS, Pane.GROUPS))
        assertEquals(Motion.BACK, SwitcherPanes.direction(Pane.GROUPS, Pane.TABS))
        assertEquals(Motion.BACK, SwitcherPanes.direction(Pane.TABS, Pane.INCOGNITO))
        assertEquals(Motion.FORWARD, SwitcherPanes.direction(Pane.INCOGNITO, Pane.GROUPS))
    }

    @Test
    fun aPaneHasTheBarAndTheSearchBoxUnderIt() {
        val bars = SwitcherPanes.bars(Mode.PANE)
        assertTrue(bars.top && bars.search)
        assertFalse(bars.sub || bars.back)
    }

    @Test
    fun aSearchHasOnlyItsBoxWithAWayBack() {
        val bars = SwitcherPanes.bars(Mode.SEARCH)
        assertTrue(bars.search && bars.back)
        assertFalse(bars.top || bars.sub)
    }

    @Test
    fun aGroupAndTheInactiveTabsHaveTheirOwnBarAndNoSearchBox() {
        for (mode in listOf(Mode.GROUP, Mode.INACTIVE)) {
            val bars = SwitcherPanes.bars(mode)
            assertTrue(bars.sub)
            assertFalse(bars.top || bars.search || bars.back)
        }
    }

    @Test
    fun thereIsAlwaysExactlyOneBarAtTheTop() {
        for (mode in Mode.entries) {
            val bars = SwitcherPanes.bars(mode)
            // The grid's own, a group's, or (in a search) the search box with its Back arrow.
            assertEquals(1, listOf(bars.top, bars.sub, bars.back).count { it })
        }
    }

    @Test
    fun tabsAreCardsUnlessTheListWasAskedFor() {
        for (pane in listOf(Pane.TABS, Pane.INCOGNITO)) {
            for (mode in Mode.entries) {
                assertFalse(SwitcherPanes.rows(pane, mode, asList = false))
                assertTrue(SwitcherPanes.rows(pane, mode, asList = true))
            }
        }
    }

    @Test
    fun theTabGroupsPaneIsAlwaysAListButAGroupOpenedFromItShowsCards() {
        assertTrue(SwitcherPanes.rows(Pane.GROUPS, Mode.PANE, asList = false))
        assertFalse(SwitcherPanes.rows(Pane.GROUPS, Mode.GROUP, asList = false))
        assertFalse(SwitcherPanes.rows(Pane.GROUPS, Mode.SEARCH, asList = false))
        assertTrue(SwitcherPanes.rows(Pane.GROUPS, Mode.GROUP, asList = true))
    }

    /** 3.2.3: by the width (dp between the grid's side paddings): 344 a phone upright, 809 the owner's turned. */
    @Test
    fun cardsAreTwoAcrossOnAPhoneAndFiveTurnedRowsOneAndTwo() {
        assertEquals(2, SwitcherPanes.columns(rows = false, 344f))
        assertEquals(5, SwitcherPanes.columns(rows = false, 809f))
        assertEquals(1, SwitcherPanes.columns(rows = true, 344f))
        assertEquals(1, SwitcherPanes.columns(rows = true, 584f))
        assertEquals(2, SwitcherPanes.columns(rows = true, 809f))
        // Never none.
        assertEquals(1, SwitcherPanes.columns(rows = true, 0f))
        assertEquals(2, SwitcherPanes.columns(rows = false, 0f))
    }

    @Test
    fun aTurnedPhonesBarsAreShorter() {
        assertTrue(SwitcherPanes.compactBars(360))
        assertTrue(SwitcherPanes.compactBars(411))
        assertFalse(SwitcherPanes.compactBars(640))
        assertFalse(SwitcherPanes.compactBars(800))
        // Not known yet: as usual.
        assertFalse(SwitcherPanes.compactBars(0))
        assertEquals(8, SwitcherPanes.searchGap(false))
        assertEquals(4, SwitcherPanes.searchGap(true))
        // No taller than the bar's 48 dp buttons need.
        assertEquals(48, SwitcherPanes.BAR_COMPACT)
        assertEquals(56, SwitcherPanes.BAR)
    }

    @Test
    fun cardsCanBeDraggedAmongAPanesTabsAndInsideAGroupOnly() {
        assertTrue(SwitcherPanes.canArrange(Pane.TABS, Mode.PANE))
        assertTrue(SwitcherPanes.canArrange(Pane.INCOGNITO, Mode.PANE))
        assertTrue(SwitcherPanes.canArrange(Pane.TABS, Mode.GROUP))
        assertTrue(SwitcherPanes.canArrange(Pane.GROUPS, Mode.GROUP))
        // Not in the list of groups, a search or the inactive tabs: holding a card there opens its menu.
        assertFalse(SwitcherPanes.canArrange(Pane.GROUPS, Mode.PANE))
        for (pane in Pane.entries) {
            assertFalse(SwitcherPanes.canArrange(pane, Mode.SEARCH))
            assertFalse(SwitcherPanes.canArrange(pane, Mode.INACTIVE))
        }
    }

    @Test
    fun theSearchBoxSaysWhichTabsItSearches() {
        assertEquals("Search your tabs", SwitcherPanes.searchHint(Pane.TABS))
        assertEquals("Search your tabs", SwitcherPanes.searchHint(Pane.GROUPS))
        assertEquals("Search your incognito tabs", SwitcherPanes.searchHint(Pane.INCOGNITO))
    }
}

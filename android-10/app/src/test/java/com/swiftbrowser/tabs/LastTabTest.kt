package com.swiftbrowser.tabs

import com.swiftbrowser.tabs.LastTab.Back
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.3: what follows when the open tab closes, and Back on the tab grid (LastTab). */
class LastTabTest {
    private data class T(val id: Long, val used: Long)

    private fun next(parent: Long?, siblings: List<T>, others: List<T> = emptyList()) =
        LastTab.next(parent, siblings, others, { it.id }, { it.used })

    @Test
    fun theTabThatOpenedItShowsFirst() {
        assertEquals(T(2, 10), next(2, listOf(T(1, 50), T(2, 10), T(3, 40))))
    }

    @Test
    fun elseTheOneUsedLastOfThoseListedWithIt() {
        assertEquals(T(1, 50), next(null, listOf(T(1, 50), T(2, 10), T(3, 40))))
        // Its opener closed already.
        assertEquals(T(3, 60), next(9, listOf(T(1, 50), T(3, 60))))
    }

    @Test
    fun theLastIncognitoTabGoesBackToTheNormalTabUsedLast() {
        assertEquals(T(5, 30), next(null, emptyList(), listOf(T(4, 20), T(5, 30))))
    }

    @Test
    fun withNoTabLeftNoneShowsAndNoNewOneIsMade() {
        assertNull(next(null, emptyList()))
        assertNull(next(1, emptyList(), emptyList()))
    }

    @Test
    fun backInTheGrid() {
        // Out of a group, the inactive tabs or a search first, tab or no tab.
        assertEquals(Back.STEP, LastTab.back(inPane = false, hasTab = true))
        assertEquals(Back.STEP, LastTab.back(inPane = false, hasTab = false))
        // Then the grid goes, to the open tab.
        assertEquals(Back.CLOSE_GRID, LastTab.back(inPane = true, hasTab = true))
        // With no tab open there is nothing to go back to: Swift goes to the background.
        assertEquals(Back.LEAVE, LastTab.back(inPane = true, hasTab = false))
    }

    @Test
    fun aTabOpenedFromOutsideTheEmptyGridShowsOverIt() {
        assertTrue(LastTab.closesGrid(forNoTab = true, open = true, inPane = true))
        // The grid opened with tabs, or already gone (its own New tab or card closed it).
        assertFalse(LastTab.closesGrid(forNoTab = false, open = true, inPane = true))
        assertFalse(LastTab.closesGrid(forNoTab = true, open = false, inPane = true))
        // A new tab group from the grid shows its tabs there.
        assertFalse(LastTab.closesGrid(forNoTab = true, open = true, inPane = false))
    }

    @Test
    fun noStrayBlankTabAtAStartOrARebuild() {
        // A tab to show: always first.
        for (rebuilt in listOf(false, true)) for (intent in listOf(false, true)) assertTrue(LastTab.tabFirst(true, rebuilt, intent))
        // None saved, a plain start: one new tab, as ever.
        assertTrue(LastTab.tabFirst(hasTab = false, rebuiltWithNoTab = false, intentOpensTab = false))
        // Opened for a link or a new tab: only that one is made.
        assertFalse(LastTab.tabFirst(hasTab = false, rebuiltWithNoTab = false, intentOpensTab = true))
        // Rebuilt (a change of look) while no tab was open: the empty grid again.
        assertFalse(LastTab.tabFirst(hasTab = false, rebuiltWithNoTab = true, intentOpensTab = false))
    }

    @Test
    fun theEmptyGridDoesntMoveInWhileSwiftIsLeft() {
        assertTrue(LastTab.gridMoves(leaving = false))
        assertFalse(LastTab.gridMoves(leaving = true))
    }
}

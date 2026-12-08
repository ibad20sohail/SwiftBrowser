package com.swiftbrowser.tabs

import com.swiftbrowser.tabs.TabHistory.Page
import com.swiftbrowser.tabs.TabHistory.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.4: the pages holding the menu's Back or Forward lists (TabHistory). */
class TabHistoryTest {
    private fun pages(n: Int) = (0 until n).map { Page("https://site.test/$it", "Page $it") }

    @Test
    fun backListsTheEarlierPagesNearestFirst() {
        val steps = TabHistory.back(Snapshot(pages(4), 2), home = false)
        assertEquals(listOf(1, 0), steps.map { it.index })
        assertEquals(listOf(-1, -2), steps.map { it.steps })
        assertEquals("Page 1", steps[0].title)
    }

    @Test
    fun forwardListsTheLaterPagesNearestFirst() {
        val steps = TabHistory.forward(Snapshot(pages(5), 1))
        assertEquals(listOf(2, 3, 4), steps.map { it.index })
        assertEquals(listOf(1, 2, 3), steps.map { it.steps })
    }

    @Test
    fun nothingAtEitherEnd() {
        assertTrue(TabHistory.back(Snapshot(pages(3), 0), home = false).isEmpty())
        assertTrue(TabHistory.forward(Snapshot(pages(3), 2)).isEmpty())
        assertTrue(TabHistory.back(null, home = false).isEmpty())
        assertTrue(TabHistory.forward(null).isEmpty())
    }

    @Test
    fun atMostFifteen() {
        val back = TabHistory.back(Snapshot(pages(40), 39), home = true)
        assertEquals(TabHistory.MAX, back.size)
        assertEquals(38, back.first().index)
        assertEquals(24, back.last().index)
        assertEquals(TabHistory.MAX, TabHistory.forward(Snapshot(pages(40), 0)).size)
    }

    @Test
    fun theNewTabPageItWasOpenedFromComesLast() {
        val steps = TabHistory.back(Snapshot(pages(3), 2), home = true)
        assertEquals(listOf(1, 0, TabHistory.HOME), steps.map { it.index })
        assertEquals(-3, steps.last().steps)
        // On its first page: only the new tab page.
        assertEquals(listOf(TabHistory.HOME), TabHistory.back(Snapshot(pages(1), 0), home = true).map { it.index })
        assertEquals(listOf(TabHistory.HOME), TabHistory.back(null, home = true).map { it.index })
    }

    @Test
    fun aBadIndexListsNothing() {
        assertTrue(TabHistory.back(Snapshot(pages(2), 5), home = false).isEmpty())
        assertTrue(TabHistory.forward(Snapshot(pages(2), -1)).isEmpty())
    }

    @Test
    fun aStepIsOnlyTakenIfTheHistoryStillHasThatPage() {
        val step = TabHistory.back(Snapshot(pages(3), 2), home = false).first()
        assertTrue(TabHistory.stillThere(Snapshot(pages(3), 2), step))
        // Another page took its place, it's the page on screen now, or the history is shorter.
        assertFalse(TabHistory.stillThere(Snapshot(listOf(pages(3)[0], Page("https://other.test/", ""), pages(3)[2]), 2), step))
        assertFalse(TabHistory.stillThere(Snapshot(pages(3), 1), step))
        assertFalse(TabHistory.stillThere(Snapshot(pages(1), 0), step))
        assertFalse(TabHistory.stillThere(null, step))
    }
}

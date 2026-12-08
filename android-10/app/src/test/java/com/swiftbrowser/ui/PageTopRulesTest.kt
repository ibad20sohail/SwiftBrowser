package com.swiftbrowser.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.5: the "Back to the top" button over web pages (PageTopRules). */
class PageTopRulesTest {
    private val screen = 1000f

    /** Scrolls a fresh page down to [to] in steps of half a screen, by the user. */
    private fun PageTopRules.down(to: Float, from: Float = 0f) {
        var y = from
        while (y < to) {
            y = minOf(to, y + 500f)
            scrolled(y, screen, byUser = true)
        }
    }

    @Test
    fun itShowsWhenScrollingUpAfterGoingFarDown() {
        val r = PageTopRules()
        r.down(4000f)
        assertFalse(r.shown)
        // A tiny move up isn't enough; a little more is.
        assertFalse(r.scrolled(3950f, screen, true))
        assertTrue(r.scrolled(3850f, screen, true))
    }

    @Test
    fun notAfterOnlyALittleWayDown() {
        val r = PageTopRules()
        r.down(2500f)
        assertFalse(r.scrolled(2000f, screen, true))
    }

    @Test
    fun scrollingDownAgainPutsItAway() {
        val r = PageTopRules()
        r.down(4000f)
        assertTrue(r.scrolled(3800f, screen, true))
        assertFalse(r.scrolled(3850f, screen, true))
        // Up again from where it turned: a little way again.
        assertFalse(r.scrolled(3800f, screen, true))
        assertTrue(r.scrolled(3700f, screen, true))
    }

    @Test
    fun itGoesNearTheTopAndNeedsTheLongWayAgain() {
        val r = PageTopRules()
        r.down(4000f)
        assertTrue(r.scrolled(2000f, screen, true))
        assertFalse(r.scrolled(500f, screen, true))
        r.down(2500f, from = 500f)
        assertFalse(r.scrolled(2000f, screen, true))
    }

    @Test
    fun onlyTheUsersOwnScrollingBringsIt() {
        val r = PageTopRules()
        r.down(4000f)
        assertFalse(r.scrolled(3500f, screen, byUser = false))
        // Shown, a page moving itself down a little (the address bar coming back) leaves it.
        assertTrue(r.scrolled(3300f, screen, true))
        assertTrue(r.scrolled(3356f, screen, byUser = false))
    }

    @Test
    fun putAwayItComesBackOnlyWithMoreScrollingUp() {
        val r = PageTopRules()
        r.down(4000f)
        assertTrue(r.scrolled(3800f, screen, true))
        r.hide()
        assertFalse(r.shown)
        assertFalse(r.scrolled(3780f, screen, true))
        assertTrue(r.scrolled(3650f, screen, true))
    }

    @Test
    fun tappedItStaysAwayOnTheWayUp() {
        val r = PageTopRules()
        r.down(5000f)
        assertTrue(r.scrolled(4800f, screen, true))
        r.sent()
        assertFalse(r.shown)
        // The page sliding up, however it is reported.
        assertFalse(r.scrolled(4000f, screen, true))
        assertFalse(r.scrolled(3000f, screen, false))
        // The user took it down again instead: the usual rules.
        assertFalse(r.scrolled(3200f, screen, true))
        assertTrue(r.scrolled(3000f, screen, true))
    }

    @Test
    fun aNewPageStartsAgain() {
        val r = PageTopRules()
        r.down(4000f)
        assertTrue(r.scrolled(3800f, screen, true))
        r.reset()
        assertFalse(r.shown)
        // The new page at its top, a short way down and back: nothing.
        r.down(1500f)
        assertFalse(r.scrolled(1200f, screen, true))
    }

    @Test
    fun noScreenYetChangesNothing() {
        val r = PageTopRules()
        assertFalse(r.scrolled(5000f, 0f, true))
    }

    /** 3.2.5: the address bar coming back shifts the page down a little on the way up: the count goes on. */
    @Test
    fun thePagesOwnShiftOnTheWayUpDoesntStartAgain() {
        val r = PageTopRules()
        val screen = 2000f
        var y = 0f
        while (y < 4 * screen) { y += 300f; r.scrolled(y, screen, byUser = true) }
        // Up by the user a little, then the bar snaps in (the page moves 150 down by itself), then up again.
        y -= 120f; r.scrolled(y, screen, byUser = true)
        y += 150f; r.scrolled(y, screen, byUser = false)
        y -= 120f
        assertTrue(r.scrolled(y, screen, byUser = true))
    }
}

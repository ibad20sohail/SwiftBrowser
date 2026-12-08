package com.swiftbrowser.ui

/**
 * 3.2.5: when the "Back to the top" button shows over a web page (PageTop): once the page has been
 * scrolled far down (more than [FAR_SCREENS] screens) and the user then scrolls back up a little
 * ([UP_SHARE] of a screen), as Chrome's own does. It goes again when the page is scrolled down, or
 * is back near its top. Only the user's own scrolling brings it (not a page moving itself); the
 * caller hides it after a while without scrolling, in full screen, on the new tab page and while
 * typing. Plain rules, tested on the PC (PageTopRulesTest).
 */
internal class PageTopRules {
    /** Whether the button should show now. */
    var shown = false
        private set

    /** The page was scrolled far down since it was last near its top. */
    private var wentFar = false

    /** Where the page was last, and the furthest down it went since it last moved up (screen pixels; -1 nothing yet). */
    private var lastY = -1f
    private var lowest = 0f

    /** 3.2.5: how far the user has moved the page up since they last moved it down (screen pixels). */
    private var upSoFar = 0f

    /**
     * The page is now [y] screen pixels down, on a screen [screen] pixels tall; [byUser]: the user
     * moved it (a finger or a fling). Says whether the button should show.
     */
    fun scrolled(y: Float, screen: Float, byUser: Boolean): Boolean {
        if (screen <= 0f) return shown
        val last = lastY
        lastY = y
        if (y < screen * NEAR_TOP_SCREENS) {
            wentFar = false
            shown = false
            sending = false
            lowest = y
            upSoFar = 0f
            return false
        }
        // On its way up after a tap: not again on the way, unless the user takes the page down.
        if (sending) {
            if (byUser && last >= 0f && y > last) sending = false else return false
        }
        if (y > screen * FAR_SCREENS) wentFar = true
        // The way back up is what the user's own moves up add up to since they last went down: the
        // page shifting by itself (the address bar coming back in on the way up) neither adds to it
        // nor starts it again, or the button never came.
        when {
            last < 0f -> upSoFar = 0f
            y > last -> if (byUser) {
                upSoFar = 0f
                // Going down again: out of the way.
                shown = false
            }
            y < last -> if (byUser) {
                upSoFar += last - y
                if (wentFar && upSoFar >= screen * UP_SHARE) shown = true
            }
        }
        lowest = y
        return shown
    }

    /** It was put away (a while without scrolling, or tapped): it comes back when the page is scrolled up again. */
    fun hide() {
        shown = false
        lowest = lastY.coerceAtLeast(0f)
        upSoFar = 0f
    }

    /** It was tapped: the page goes up to its top, and the button goes until it is scrolled down again. */
    fun sent() {
        shown = false
        sending = true
    }

    /** Tapped, the page is on its way up. */
    private var sending = false

    /** A new page or another tab: from the start. */
    fun reset() {
        shown = false
        sending = false
        wentFar = false
        lastY = -1f
        lowest = 0f
        upSoFar = 0f
    }

    companion object {
        /** How far down a page has to have been (in screens). */
        const val FAR_SCREENS = 3f

        /** How far back up the user has to scroll for it (a share of a screen). */
        const val UP_SHARE = 0.1f

        /** Nearer the top than this (in screens) it isn't needed. */
        const val NEAR_TOP_SCREENS = 1f

        /** It goes after this long without scrolling (ms). */
        const val IDLE_MS = 3000L
    }
}

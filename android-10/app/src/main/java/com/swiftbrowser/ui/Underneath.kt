package com.swiftbrowser.ui

import android.view.View

/**
 * 3.2.2: what lies under something that covers it (the tab grid, an open menu) isn't there for a
 * screen reader either: TalkBack could wander into buttons nobody can see. The views underneath go
 * quiet with [hide], and each gets back what it had with [restore], when the cover goes.
 */
class Underneath {
    private val quiet = ArrayList<Pair<View, Int>>()

    /** [views] and everything in them say nothing to a screen reader; one that is quiet for this already keeps what was noted for it. */
    fun hide(views: List<View>) {
        for (v in views) {
            if (quiet.any { it.first === v }) continue
            quiet += v to v.importantForAccessibility
            v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
    }

    /** Every view as it was before [hide]. */
    fun restore() {
        for ((v, was) in quiet) v.importantForAccessibility = was
        quiet.clear()
    }
}

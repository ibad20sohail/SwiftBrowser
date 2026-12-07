package com.swiftbrowser.ui

/**
 * 3.2.2: where a [ChromeMenu] opens, from where the thing it was opened from is. The three dots of
 * a top or bottom bar open it in that corner of the screen, as before. Anything further down a
 * screen (the three dots of a bookmark, a download, a day of history or a news story, a tab's card
 * that was held) opens it over itself, as Chrome does: the menu's top edge at the thing's top, or,
 * where it wouldn't fit below that, its bottom edge at the thing's bottom. Wherever it goes, it stays
 * inside the room clear of Android's bars, the usual margin from its edges.
 *
 * Plain numbers (pixels down the window), no Android classes: the unit tests cover it.
 */
object MenuPlace {
    /**
     * [top]: where the panel's top edge goes. [fromBottom]: it grows upwards, out of its bottom
     * corner. [corner]: it is in the corner of the screen, as a bar's menu is.
     */
    data class Place(val top: Int, val fromBottom: Boolean, val corner: Boolean)

    /**
     * The place of a panel [height] tall opened from something that reaches from [anchorTop] to
     * [anchorBottom], in the room from [clearTop] to [clearBottom] (clear of Android's bars), kept
     * [edge] from the room's ends. [bar]: how tall a top or bottom bar is: a button within that much
     * of the room's top or bottom end is a bar's.
     */
    fun place(anchorTop: Int, anchorBottom: Int, clearTop: Int, clearBottom: Int, height: Int, edge: Int, bar: Int): Place {
        val first = clearTop + edge
        // A panel taller than the room starts at its top (it is never made that tall: it scrolls).
        val last = maxOf(first, clearBottom - edge - height)
        // A bar's button (the bar may be sliding off the screen: only its inner edge counts).
        if (anchorBottom <= clearTop + bar) return Place(first, fromBottom = false, corner = true)
        if (anchorTop >= clearBottom - bar) return Place(last, fromBottom = true, corner = true)
        val fitsBelow = anchorTop + height <= clearBottom - edge
        val fitsAbove = anchorBottom - height >= first
        // Fitting neither way, it goes where there is more room and reaches as far as it may.
        val up = !fitsBelow && (fitsAbove || anchorTop - clearTop > clearBottom - anchorBottom)
        val top = if (up) anchorBottom - height else anchorTop
        return Place(top.coerceIn(first, last), fromBottom = up, corner = false)
    }
}

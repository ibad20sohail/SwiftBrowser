package com.swiftbrowser.ui

import kotlin.math.roundToInt

/**
 * 3.2.1: the shape of a tab's card in the tab grid, as measured in Chrome (dp): on a phone 360 dp
 * wide the grid is two cells of 172 by 234 dp, 8 dp from the screen's sides; a card is 8 dp inside
 * its cell (156 by 218 dp) with corners of 24 dp; under its 40 dp head the page's picture, 4 dp
 * inside the card's sides and bottom (148 by 174 dp), with corners of 12 dp at its top and, to
 * follow the card's own, 20 dp at its bottom. The layouts (item_tab_card and the others) have the
 * same numbers; TabCardsTest keeps the two together.
 */
object TabCards {
    /** How far the grid's cells keep from the screen's sides. */
    const val GRID_SIDE = 8

    /** How far a card is inside its cell. */
    const val MARGIN = 8

    /** A card's corners (a list row's too). */
    const val RADIUS = Ui.R_LARGE

    /** The head: the site's icon, the title and the close button. */
    const val HEAD = 40

    /** How far the picture is inside the card's sides and bottom. */
    const val GAP = 4

    /** The picture's corners: small at its top; at its bottom the card's own less the gap between them. */
    const val PICTURE_TOP = Ui.R_SMALL
    const val PICTURE_BOTTOM = RADIUS - GAP

    /** The picture's height for its width (the top of the page is shown): Chrome's on a phone, and Swift's shorter one on a wide screen, so a whole row of cards fits. */
    const val ASPECT = 174f / 148f
    const val ASPECT_WIDE = 0.72f

    /** How many cards across: two, three on a wide screen. */
    fun across(wide: Boolean): Int = if (wide) 3 else 2

    /**
     * The picture's height (px) in a grid [gridWidth] px wide between its side paddings, on a screen
     * with [density] px a dp: its width times [ASPECT], so cards scale with the screen and the
     * picture keeps its shape.
     */
    fun pictureHeight(gridWidth: Int, density: Float, wide: Boolean): Int {
        val pictureWidth = gridWidth / across(wide) - (2 * (MARGIN + GAP) * density).toInt()
        return (pictureWidth * if (wide) ASPECT_WIDE else ASPECT).roundToInt().coerceAtLeast(1)
    }
}

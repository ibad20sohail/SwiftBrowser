package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.2.0: a tab card's shape in the tab grid, as measured in Chrome (TabCards), in the code and in the layouts. */
class TabCardsTest {
    /** The owner's phone: 720 px wide, 2 px a dp. */
    private val density = 2f
    private val gridWidth = 720 - (2 * TabCards.GRID_SIDE * density).toInt()

    @Test
    fun onAPhoneThePictureIsChromes148By174Dp() {
        val pictureWidth = gridWidth / 2 - (2 * (TabCards.MARGIN + TabCards.GAP) * density).toInt()
        assertEquals(296, pictureWidth)
        assertEquals(348, TabCards.pictureHeight(gridWidth, density, wide = false))
    }

    @Test
    fun theCardIs156By218DpInACellOf172By234() {
        val cell = gridWidth / TabCards.across(false)
        assertEquals(344, cell)
        val margins = (2 * TabCards.MARGIN * density).toInt()
        assertEquals(312, cell - margins)
        // Its head, its picture, and the gap under the picture.
        val card = ((TabCards.HEAD + TabCards.GAP) * density).toInt() + TabCards.pictureHeight(gridWidth, density, false)
        assertEquals(436, card)
        assertEquals(468, card + margins)
    }

    @Test
    fun cardsGrowWithTheScreenAndThePictureKeepsItsShape() {
        for ((width, px) in listOf(1080 to 3f, 1080 to 2.75f, 1440 to 3.5f, 600 to 1.5f, 480 to 1.5f)) {
            val grid = width - (2 * TabCards.GRID_SIDE * px).toInt()
            val pictureWidth = grid / 2 - (2 * (TabCards.MARGIN + TabCards.GAP) * px).toInt()
            // Chrome's 174 for 148, to the nearest pixel.
            assertEquals("$width px", pictureWidth * 174f / 148f, TabCards.pictureHeight(grid, px, false).toFloat(), 0.51f)
        }
    }

    @Test
    fun aWideScreenHasThreeCardsAcrossWithShorterPictures() {
        assertEquals(2, TabCards.across(false))
        assertEquals(3, TabCards.across(true))
        val grid = 1650 - (2 * TabCards.GRID_SIDE * density).toInt()
        val pictureWidth = grid / 3 - (2 * (TabCards.MARGIN + TabCards.GAP) * density).toInt()
        val height = TabCards.pictureHeight(grid, density, wide = true)
        assertEquals(pictureWidth * TabCards.ASPECT_WIDE, height.toFloat(), 0.51f)
        // Wider than tall, so a row of cards and the bars fit on a turned phone.
        assertTrue(height < pictureWidth)
    }

    @Test
    fun aScreenTooNarrowForCardsStillGivesThemSomeHeight() {
        assertEquals(1, TabCards.pictureHeight(0, density, false))
        assertTrue(TabCards.pictureHeight(40, density, true) >= 1)
    }

    @Test
    fun thePicturesBottomCornersFollowTheCardsOwn() {
        assertEquals(24, TabCards.RADIUS)
        assertEquals(12, TabCards.PICTURE_TOP)
        // The card's corner less the 4 dp between the two.
        assertEquals(20, TabCards.PICTURE_BOTTOM)
    }

    /** The app's resources, from where the unit tests happen to run. */
    private fun layout(name: String): String =
        File(listOf("src/main/res", "app/src/main/res").first { File(it).isDirectory }, "layout/$name.xml").readText()

    @Test
    fun theCardsLayoutsHaveTheSameMeasures() {
        for (name in listOf("item_tab_card", "item_group_card")) {
            val xml = layout(name)
            // The card inside its cell, its head, and its picture inside its sides and bottom.
            assertTrue(name, xml.contains("android:layout_margin=\"${TabCards.MARGIN}dp\""))
            assertTrue(name, xml.contains("android:layout_height=\"${TabCards.HEAD}dp\""))
            for (side in listOf("Start", "End", "Bottom")) {
                assertTrue("$name $side", xml.contains("android:layout_margin$side=\"${TabCards.GAP}dp\""))
            }
        }
    }

    @Test
    fun theGridKeepsItsCellsFromTheScreensSides() {
        val xml = layout("view_tab_switcher")
        assertTrue(xml.contains("android:paddingStart=\"${TabCards.GRID_SIDE}dp\""))
        assertTrue(xml.contains("android:paddingEnd=\"${TabCards.GRID_SIDE}dp\""))
    }

    @Test
    fun aListsRowsLineUpWithTheCards() {
        // A row is as far from the screen's side as a card: the grid's side and its own margin.
        val xml = layout("item_tab_row")
        assertTrue(xml.contains("android:layout_marginStart=\"${TabCards.MARGIN}dp\""))
        assertTrue(xml.contains("android:layout_marginEnd=\"${TabCards.MARGIN}dp\""))
    }
}

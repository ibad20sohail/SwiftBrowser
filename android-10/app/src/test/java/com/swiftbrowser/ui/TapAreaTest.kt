package com.swiftbrowser.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.3: a small button's finger-sized place (TapArea), as the × on a tab's card has it. */
class TapAreaTest {
    /** 2 px a dp, as on the owner's phone. */
    private val dp = 2

    @Test
    fun theCrossInACardsCornerGets48DpInwardWithoutMoving() {
        // A 156 by 218 dp card; its 40 dp close button in the top right corner.
        val w = 156 * dp
        val h = 218 * dp
        val button = intArrayOf(w - 40 * dp, 0, w, 40 * dp)
        val area = TapArea.grow(button[0], button[1], button[2], button[3], 48 * dp, w, h)
        assertArrayEquals(intArrayOf(w - 48 * dp, 0, w, 48 * dp), area)
        // The button itself is inside it.
        assertTrue(area[0] <= button[0] && area[1] <= button[1] && area[2] >= button[2] && area[3] >= button[3])
    }

    @Test
    fun aButtonInTheMiddleGrowsEvenly() {
        assertArrayEquals(intArrayOf(98, 48, 194, 144), TapArea.grow(100, 50, 192, 142, 96, 400, 400))
    }

    @Test
    fun anOddDifferenceStillReachesTheLeast() {
        val area = TapArea.grow(10, 10, 121, 121, 132, 500, 500)
        assertTrue(area[2] - area[0] >= 132 && area[3] - area[1] >= 132)
    }

    @Test
    fun aButtonBigEnoughStaysAsItIs() {
        assertArrayEquals(intArrayOf(10, 20, 110, 120), TapArea.grow(10, 20, 110, 120, 96, 300, 300))
    }

    @Test
    fun theRowsCrossAt48DpIsAlreadyBigEnough() {
        // A list row 64 dp tall: its 48 dp × at the end.
        val area = TapArea.grow(300 * dp, 8 * dp, 348 * dp, 56 * dp, 48 * dp, 348 * dp, 64 * dp)
        assertArrayEquals(intArrayOf(300 * dp, 8 * dp, 348 * dp, 56 * dp), area)
    }
}

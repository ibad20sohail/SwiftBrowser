package com.swiftbrowser.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageWidthsTest {
    private val gb = 1_000_000_000L

    @Test
    fun widthsAndGapsFillTheBar() {
        val w = StorageWidths.widths(longArrayOf(30, 20, 10, 0, 40, 100), 412, 4, 8)
        // Five parts show, with four gaps between them.
        assertEquals(0, w[3])
        assertEquals(412 - 4 * 4, w.sum())
        // In proportion to their sizes: 30, 20, 10, 40 and 100 of 200.
        assertEquals(59, w[0])
        assertEquals(40, w[1])
        assertEquals(20, w[2])
        assertEquals(79, w[4])
        assertEquals(198, w[5])
    }

    @Test
    fun aTinyPartStillShowsAsADot() {
        // 50 MB of music on a 32 GB phone: well under a pixel, shown as wide as the bar is high.
        val w = StorageWidths.widths(longArrayOf(3 * gb, 8 * gb, 50_000_000, gb, 13 * gb, 7 * gb), 300, 2, 8)
        assertEquals(8, w[2])
        assertTrue(w.all { it >= 8 })
        assertEquals(300 - 5 * 2, w.sum())
        // The others share what is left in proportion (the biggest stays the biggest).
        assertEquals(4, w.indices.maxByOrNull { w[it] })
    }

    @Test
    fun nothingToShowOrNoRoom() {
        assertArrayEquals(IntArray(3), StorageWidths.widths(longArrayOf(0, 0, 0), 300, 2, 8))
        assertArrayEquals(IntArray(2), StorageWidths.widths(longArrayOf(5, 5), 0, 2, 8))
        // One part fills the bar.
        assertArrayEquals(intArrayOf(0, 300), StorageWidths.widths(longArrayOf(0, 9), 300, 2, 8))
        // Too narrow for each at its smallest: the same width each.
        val w = StorageWidths.widths(longArrayOf(1, 1000, 1), 22, 2, 8)
        assertEquals(18, w.sum())
        assertTrue(w.all { it == 6 })
    }
}

package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** 3.2.4: labels get more lines when the phone's text is made large (LargeText). */
class LargeTextTest {
    @Test
    fun theUsualSizesKeepTheirLines() {
        for (scale in floatArrayOf(0.85f, 1f, 1.15f)) {
            assertEquals(1, LargeText.lines(1, scale))
            assertEquals(3, LargeText.lines(3, scale))
        }
    }

    @Test
    fun largeTextDoublesThem() {
        for (scale in floatArrayOf(1.3f, 1.5f, 1.8f, 2f)) {
            assertEquals(2, LargeText.lines(1, scale))
            assertEquals(6, LargeText.lines(3, scale))
        }
    }

    @Test
    fun noLimitStaysNoLimit() {
        assertEquals(0, LargeText.lines(0, 2f))
    }
}

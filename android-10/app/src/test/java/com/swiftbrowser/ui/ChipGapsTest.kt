package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** 3.2.5: the gaps between chips on wrapped lines (ChipGaps). */
class ChipGapsTest {
    @Test
    fun linesOfUsualChipsNeedNoMoreRoom() {
        // 40 dp chips: 4 dp of touch room above and below already make the 8 dp gap.
        assertEquals(0f, ChipGaps.lineSpacing(40f), 0.01f)
    }

    @Test
    fun smallerOrBiggerChipsKeepTheSameGap() {
        // 32 dp chips have 8 dp of touch room each side: already more than the gap.
        assertEquals(0f, ChipGaps.lineSpacing(32f), 0.01f)
        // 44 dp: 2 dp each side, 4 dp more between lines.
        assertEquals(4f, ChipGaps.lineSpacing(44f), 0.01f)
        // As tall as a finger or taller (no touch room): the whole gap.
        assertEquals(8f, ChipGaps.lineSpacing(48f), 0.01f)
        assertEquals(8f, ChipGaps.lineSpacing(60f), 0.01f)
    }
}

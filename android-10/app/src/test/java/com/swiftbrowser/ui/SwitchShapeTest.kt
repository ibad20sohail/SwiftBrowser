package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.0: Material 3's switch in numbers (SwitchShape), as Chrome draws it. */
class SwitchShapeTest {
    @Test
    fun theThumbIsSmallOffBiggerOnAndBiggestPressed() {
        assertEquals(16f, SwitchShape.thumb(position = 0f, press = 0f), 0f)
        assertEquals(24f, SwitchShape.thumb(position = 1f, press = 0f), 0f)
        // Pressed, it is 28 dp wherever it is.
        assertEquals(28f, SwitchShape.thumb(position = 0f, press = 1f), 0f)
        assertEquals(28f, SwitchShape.thumb(position = 1f, press = 1f), 0f)
    }

    @Test
    fun theThumbGrowsAsItSlides() {
        assertEquals(20f, SwitchShape.thumb(position = 0.5f, press = 0f), 0.001f)
        var last = 0f
        for (i in 0..10) {
            val size = SwitchShape.thumb(i / 10f, 0f)
            assertTrue(size > last)
            last = size
        }
        // Half pressed while off: half-way from 16 to 28.
        assertEquals(22f, SwitchShape.thumb(position = 0f, press = 0.5f), 0.001f)
    }

    @Test
    fun theThumbSlidesFromOneRoundEndToTheOther() {
        // Its middle is half the track's height from the end it rests at.
        assertEquals(16f, SwitchShape.thumbCentre(0f), 0f)
        assertEquals(36f, SwitchShape.thumbCentre(1f), 0f)
        assertEquals(26f, SwitchShape.thumbCentre(0.5f), 0.001f)
    }

    @Test
    fun theThumbNeverLeavesTheTrack() {
        for (press in listOf(0f, 0.5f, 1f)) {
            for (i in 0..10) {
                val position = i / 10f
                val half = SwitchShape.thumb(position, press) / 2f
                val centre = SwitchShape.thumbCentre(position)
                assertTrue(centre - half >= 0f)
                assertTrue(centre + half <= SwitchShape.WIDTH)
                assertTrue(SwitchShape.thumb(position, press) <= SwitchShape.HEIGHT)
            }
        }
    }

    @Test
    fun drawnAsBigAsChromes() {
        // Material's switch is 52 x 32 dp; Chrome's, measured on the phone, 41.6 x 25.6 dp.
        assertEquals(52f, SwitchShape.WIDTH, 0f)
        assertEquals(32f, SwitchShape.HEIGHT, 0f)
        assertEquals(41.6f, SwitchShape.WIDTH * SwitchShape.SCALE, 0.01f)
        assertEquals(25.6f, SwitchShape.HEIGHT * SwitchShape.SCALE, 0.01f)
        // Its thumb there: 12.8 dp off, 19.2 dp on; the border 1.6 dp.
        assertEquals(12.8f, SwitchShape.thumb(0f, 0f) * SwitchShape.SCALE, 0.01f)
        assertEquals(19.2f, SwitchShape.thumb(1f, 0f) * SwitchShape.SCALE, 0.01f)
        assertEquals(1.6f, SwitchShape.OUTLINE * SwitchShape.SCALE, 0.01f)
        // In its place of the full size, 16 dp from the card's edge, the track ends 21.2 dp from that edge.
        assertEquals(21.2f, Ui.ROW_INSET + SwitchShape.WIDTH * (1f - SwitchShape.SCALE) / 2f, 0.01f)
    }
}

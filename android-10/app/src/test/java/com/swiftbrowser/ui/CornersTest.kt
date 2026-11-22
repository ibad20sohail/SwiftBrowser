package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.0.5: corners that nest (Corners.nested), and the one change of page (Motion and res/anim). */
class CornersTest {
    private val sizes = setOf(Ui.R_XSMALL, Ui.R_SMALL, Ui.R_MEDIUM, Ui.R_LARGE)

    @Test
    fun anInnerCornerIsTheOuterCornerLessTheGap() {
        // A card's picture inside it: 22 - 8.
        assertEquals(14, Corners.nested(22, 8))
        // A card inside a sheet.
        assertEquals(22, Corners.nested(30, 8))
        // Nothing between them: the same corner.
        assertEquals(30, Corners.nested(30, 0))
    }

    @Test
    fun betweenTwoSizesItIsTheNearestOneAndTheSmallerOnATie() {
        // 22 - 5 = 17: the nearest of the four sizes is 14.
        assertEquals(14, Corners.nested(22, 5))
        // 22 - 4 = 18, as far from 14 as from 22: the smaller keeps inside the outer corner.
        assertEquals(14, Corners.nested(22, 4))
        // 22 - 11 = 11, as far from 8 as from 14: the smaller.
        assertEquals(8, Corners.nested(22, 11))
    }

    @Test
    fun eightIsTheSmallest() {
        // A small picture in a tile: 14 - 8 = 6 would be a size the app doesn't have.
        assertEquals(Ui.R_XSMALL, Corners.nested(14, 8))
        assertEquals(Ui.R_XSMALL, Corners.nested(14, 40))
    }

    @Test
    fun everyAnswerIsOneOfTheFourSizes() {
        for (outer in 0..40) for (gap in 0..40) {
            assertTrue(sizes.contains(Corners.nested(outer, gap)))
        }
    }

    /** The app's resources, from where the unit tests happen to run. */
    private fun anim(name: String): String =
        File(listOf("src/main/res", "app/src/main/res").first { File(it).isDirectory }, "anim/$name.xml").readText()

    @Test
    fun windowAnimationsTakeAsLongAsEveryOtherPageChange() {
        for (name in listOf("swift_open_enter", "swift_close_exit", "swift_hold")) {
            assertTrue(name, anim(name).contains("android:duration=\"${Motion.PAGE_MS}\""))
        }
    }

    @Test
    fun theWindowsDistanceIsThePageDistanceOnAPhone() {
        // 8% of a 360 dp wide phone.
        assertEquals(Motion.PAGE_SLIDE_DP.toFloat(), 360 * 0.08f, 1f)
        assertTrue(anim("swift_open_enter").contains("android:fromXDelta=\"8%\""))
        assertTrue(anim("swift_close_exit").contains("android:toXDelta=\"8%\""))
    }
}

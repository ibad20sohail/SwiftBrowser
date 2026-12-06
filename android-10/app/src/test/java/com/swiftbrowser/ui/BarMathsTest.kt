package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.0: where the address pill is in the bar, on a page, while typing and between the two (BarMaths). */
class BarMathsTest {
    /** The phone the bar was measured on: 360 by 56 dp at two pixels a dp. */
    private val density = 2f
    private val width = 720
    private val height = 112

    /** Chrome's buttons: Home (48 dp) before the address; New tab (52), the tabs and the menu (48 each) after it. */
    private val left = 96
    private val right = 296

    private fun pill(shape: Float, leftButtons: Int = left, rightButtons: Int = right) =
        BarMaths.pill(width, height, leftButtons, rightButtons, shape, density)

    @Test
    fun onAPageThePillFillsTheRoomBetweenTheButtons() {
        val p = pill(0f)
        // From 48 to 212 dp, 40 dp tall in the middle of the bar, fully round.
        assertEquals(96, p.left)
        assertEquals(424, p.right)
        assertEquals(16, p.top)
        assertEquals(96, p.bottom)
        assertEquals(40f, p.radius, 0.001f)
    }

    @Test
    fun whileTypingTheBoxIsNearlyAsWideAsTheScreen() {
        val p = pill(1f)
        // 8 dp from the sides, 48 dp tall, corners of 16 dp.
        assertEquals(16, p.left)
        assertEquals(704, p.right)
        assertEquals(8, p.top)
        assertEquals(104, p.bottom)
        assertEquals(32f, p.radius, 0.001f)
    }

    @Test
    fun onTheWayItIsBetweenTheTwo() {
        val p = pill(0.5f)
        assertEquals(56, p.left)
        assertEquals(564, p.right)
        assertEquals(12, p.top)
        assertEquals(100, p.bottom)
        assertEquals(36f, p.radius, 0.001f)
        // It only ever grows on the way to the box.
        var before = pill(0f)
        for (step in 1..10) {
            val now = pill(step / 10f)
            assertTrue(now.left <= before.left && now.right >= before.right && now.top <= before.top && now.bottom >= before.bottom)
            before = now
        }
    }

    @Test
    fun withoutButtonsOnASideThePillKeepsTheBoxsDistanceFromTheEdge() {
        val p = pill(0f, leftButtons = 0, rightButtons = 0)
        assertEquals(16, p.left)
        assertEquals(704, p.right)
        // And it stays put there while it becomes the box.
        assertEquals(16, pill(0.5f, leftButtons = 0, rightButtons = 0).left)
    }

    @Test
    fun theBoxIsTheSameWhateverTheButtons() {
        val few = pill(1f, leftButtons = 0, rightButtons = 96)
        val many = pill(1f, leftButtons = 200, rightButtons = 296)
        assertEquals(few.left, many.left)
        assertEquals(few.right, many.right)
    }

    @Test
    fun aShapeOutOfRangeIsOneOfTheTwoEnds() {
        assertEquals(pill(0f).left, pill(-1f).left)
        assertEquals(pill(1f).right, pill(2f).right)
    }

    @Test
    fun buttonsWiderThanTheBarLeaveAPillOfNoWidth() {
        val p = BarMaths.pill(200, height, 150, 150, 0f, density)
        assertEquals(p.left, p.right)
    }

    @Test
    fun whatIsInThePillMovesWithIt() {
        // The status icon: 4 dp into the pill, 16 dp into the box (the middle of its first 56 dp).
        assertEquals(8, BarMaths.px(BarMaths.PILL_ICON_GAP, BarMaths.BOX_ICON_GAP, 0f, density))
        assertEquals(32, BarMaths.px(BarMaths.PILL_ICON_GAP, BarMaths.BOX_ICON_GAP, 1f, density))
        assertEquals(20, BarMaths.px(BarMaths.PILL_ICON_GAP, BarMaths.BOX_ICON_GAP, 0.5f, density))
        // So the address starts 32 dp into the pill and 56 dp into the box: gap, 24 dp of icon, gap.
        assertEquals(32, 2 * BarMaths.PILL_ICON_GAP + Ui.ICON_IN_BOX)
        assertEquals(56, 2 * BarMaths.BOX_ICON_GAP + Ui.ICON_IN_BOX)
        // The room after the address at the pill's round end goes as the box's buttons take that end.
        assertEquals(16, BarMaths.px(BarMaths.PILL_TEXT_END, 0, 0f, density))
        assertEquals(0, BarMaths.px(BarMaths.PILL_TEXT_END, 0, 1f, density))
    }
}

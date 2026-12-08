package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** 3.2.5: a pressed button's corners (PressShape). */
class PressShapeTest {
    @Test
    fun aPillGetsLessRoundWhenPressed() {
        // A 48 high pill with 24 corners: a third less round, back to 24 at rest.
        assertEquals(24f, PressShape.radius(24f, 48f, 0f), 0.01f)
        assertEquals(24f * 0.65f, PressShape.radius(24f, 48f, 1f), 0.01f)
        // Corners set bigger than the shape (999) count as fully round.
        assertEquals(24f * 0.65f, PressShape.radius(999f, 48f, 1f), 0.01f)
    }

    @Test
    fun aRoundedRectangleGetsRounderButNeverPastRound() {
        assertEquals(12f * 1.3f, PressShape.radius(12f, 56f, 1f), 0.01f)
        assertEquals(12f, PressShape.radius(12f, 56f, 0f), 0.01f)
        // 18 on a 44 high button would pass round (22): it stops there.
        assertEquals(22f, PressShape.radius(18f, 44f, 1f), 0.01f)
        // 20 of 22 is near enough round to count as a pill.
        assertEquals(20f * 0.65f, PressShape.radius(20f, 44f, 1f), 0.01f)
    }

    @Test
    fun aSpringPastEitherEndStaysAShape() {
        // Bouncing back past rest: a pill can't get rounder than round, nor any corner below 0.
        assertEquals(24f, PressShape.radius(24f, 48f, -0.2f), 0.01f)
        assertEquals(12f * 0.94f, PressShape.radius(12f, 56f, -0.2f), 0.01f)
        assertEquals(0f, PressShape.radius(4f, 48f, -10f), 0.01f)
    }

    @Test
    fun aShapeOfNoSizeKeepsItsCorners() {
        assertEquals(16f, PressShape.radius(16f, 0f, 1f), 0.01f)
        assertEquals(0f, PressShape.radius(0f, 48f, 1f), 0.01f)
    }
}

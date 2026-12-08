package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.5: a menu's rows coming in one after another (MenuStagger). */
class MenuStaggerTest {
    @Test
    fun rowsFollowEachOtherAtTheUsualStep() {
        assertEquals(0L, MenuStagger.delay(0, 8))
        assertEquals(MenuStagger.STEP_MS, MenuStagger.delay(1, 8))
        assertEquals(7 * MenuStagger.STEP_MS, MenuStagger.delay(7, 8))
    }

    @Test
    fun everythingIsInWithinTheTotalHoweverManyRows() {
        for (rows in 1..40) {
            val last = MenuStagger.delay(rows - 1, rows) + MenuStagger.ROW_MS
            assertTrue("$rows rows end at $last", last <= MenuStagger.TOTAL_MS)
        }
    }

    @Test
    fun oneRowHasNoWait() {
        assertEquals(0L, MenuStagger.step(1))
        assertEquals(0L, MenuStagger.delay(0, 1))
    }
}

package com.swiftbrowser.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfCheckRulesTest {
    private val day = 24L * 3600 * 1000
    private val mb = 1024L * 1024

    @Test
    fun dueOnceAWeek() {
        val now = 1_000 * day
        assertTrue(SelfCheckRules.due(now, 0L))
        assertFalse(SelfCheckRules.due(now, now - 6 * day))
        assertTrue(SelfCheckRules.due(now, now - 7 * day))
        // The phone's clock went back: not a week of waiting for nothing.
        assertTrue(SelfCheckRules.due(now, now + day))
    }

    @Test
    fun onlyGrowthOverTwoHundredMegabytesIsSaid() {
        assertEquals(0L, SelfCheckRules.growth(before = 0L, now = 900 * mb))
        assertEquals(0L, SelfCheckRules.growth(before = 300 * mb, now = 500 * mb))
        assertEquals(250 * mb, SelfCheckRules.growth(before = 300 * mb, now = 550 * mb))
        assertEquals(0L, SelfCheckRules.growth(before = 800 * mb, now = 300 * mb))
    }

    @Test
    fun temporaryFilesUnchangedForAWeekGo() {
        val now = 1_000 * day
        val files = listOf("old" to now - 8 * day, "week" to now - 7 * day, "new" to now - 2 * day, "unknown" to 0L)
        assertEquals(listOf("old", "week"), SelfCheckRules.oldTemp(files, now))
    }

    @Test
    fun theEnginesOwnFoldersAreNeverTouched() {
        // Its cache (cache/<profile>/cache2) and temporary folder are its own business.
        assertFalse(SelfCheckRules.TEMP_FOLDERS.any { it.contains("cache2") || it == "gecko_temp" })
    }
}

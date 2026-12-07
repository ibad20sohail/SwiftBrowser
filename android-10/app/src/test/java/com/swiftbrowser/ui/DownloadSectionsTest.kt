package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSectionsTest {
    private val now = 1_800_000_000_000L
    private val minute = 60_000L
    private val day = 24 * 60 * minute

    @Test
    fun aDownloadOnItsWayIsJustNowHoweverOldItIs() {
        assertTrue(DownloadSections.justNow(active = true, created = now - 5 * day, now = now, watched = false))
        assertTrue(DownloadSections.justNow(active = true, created = now, now = now, watched = false))
    }

    @Test
    fun aFinishedOneIsJustNowForHalfAnHour() {
        assertTrue(DownloadSections.justNow(active = false, created = now, now = now, watched = false))
        assertTrue(DownloadSections.justNow(active = false, created = now - 29 * minute, now = now, watched = false))
        assertFalse(DownloadSections.justNow(active = false, created = now - 30 * minute, now = now, watched = false))
        assertFalse(DownloadSections.justNow(active = false, created = now - 2 * day, now = now, watched = false))
    }

    @Test
    fun oneWatchedOnItsWayKeepsItsPlaceWhenItFinishes() {
        assertTrue(DownloadSections.justNow(active = false, created = now - 5 * 60 * minute, now = now, watched = true))
    }

    @Test
    fun oneFromAClockSetAheadIsNotJustNow() {
        assertFalse(DownloadSections.justNow(active = false, created = now + day, now = now, watched = false))
    }

    @Test
    fun theUsageLineReadsAsChromes() {
        val format = { bytes: Long -> "$bytes B" }
        assertEquals("Using 208 B of 115000 B", DownloadSections.usage(208, 115_000, format))
        assertEquals("Using 0 B of 115000 B", DownloadSections.usage(0, 115_000, format))
    }

    @Test
    fun aStorageOfUnknownSizeIsLeftOut() {
        val format = { bytes: Long -> "$bytes B" }
        assertEquals("Using 208 B", DownloadSections.usage(208, 0, format))
        assertEquals("Using 208 B", DownloadSections.usage(208, -1, format))
    }

    @Test
    fun aSizeNotKnownYetCountsAsNothing() {
        // A torrent whose size isn't known yet says -1.
        assertEquals("Using 0 B of 10 B", DownloadSections.usage(-1, 10) { "$it B" })
    }

    @Test
    fun theFiltersShowWhenThereIsSomethingToTellApart() {
        assertFalse(DownloadSections.filtersShow(kinds = 0, chosen = false))
        assertFalse(DownloadSections.filtersShow(kinds = 1, chosen = false))
        assertTrue(DownloadSections.filtersShow(kinds = 2, chosen = false))
        assertTrue(DownloadSections.filtersShow(kinds = 3, chosen = false))
    }

    @Test
    fun aChosenFilterAlwaysShowsSoThereIsAWayBack() {
        assertTrue(DownloadSections.filtersShow(kinds = 0, chosen = true))
        assertTrue(DownloadSections.filtersShow(kinds = 1, chosen = true))
    }
}

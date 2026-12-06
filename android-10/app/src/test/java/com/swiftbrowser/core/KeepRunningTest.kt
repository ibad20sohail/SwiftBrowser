package com.swiftbrowser.core

import com.swiftbrowser.download.Downloads
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepRunningTest {
    @Test
    fun xiaomisPhonesAreKnownByAnyOfTheirNames() {
        // The Redmi 12C says maker "Xiaomi" and brand "Redmi"; a POCO says brand "POCO".
        assertTrue(KeepRunning.isXiaomi("Xiaomi", "Redmi"))
        assertTrue(KeepRunning.isXiaomi("Xiaomi", "POCO"))
        assertTrue(KeepRunning.isXiaomi("Xiaomi", "Xiaomi"))
        // Either name is enough, however it is written.
        assertTrue(KeepRunning.isXiaomi("XIAOMI", "something"))
        assertTrue(KeepRunning.isXiaomi("something", "redmi"))
        assertTrue(KeepRunning.isXiaomi(null, " Poco "))
    }

    @Test
    fun otherPhonesAreNot() {
        assertFalse(KeepRunning.isXiaomi("motorola", "motorola"))
        assertFalse(KeepRunning.isXiaomi("samsung", "samsung"))
        assertFalse(KeepRunning.isXiaomi("Google", "google"))
        // The whole name, not a part of one.
        assertFalse(KeepRunning.isXiaomi("Xiaomi Communications", "mi"))
        assertFalse(KeepRunning.isXiaomi("", ""))
        assertFalse(KeepRunning.isXiaomi(null, null))
    }

    @Test
    fun theHintIsForADownloadThatTakesAWhile() {
        // Still going a moment after it started (or waiting its turn, or for Wi-Fi).
        assertTrue(KeepRunning.hintSuits(Downloads.RUNNING, ownUpdate = false, savedPage = false))
        assertTrue(KeepRunning.hintSuits(Downloads.QUEUED, ownUpdate = false, savedPage = false))
        // A small file is there already; a failed or paused one has nothing for Android to stop.
        assertFalse(KeepRunning.hintSuits(Downloads.DONE, ownUpdate = false, savedPage = false))
        assertFalse(KeepRunning.hintSuits(Downloads.FAILED, ownUpdate = false, savedPage = false))
        assertFalse(KeepRunning.hintSuits(Downloads.PAUSED, ownUpdate = false, savedPage = false))
        // Swift's own update shows its progress where the hint would be; a page being saved isn't a download.
        assertFalse(KeepRunning.hintSuits(Downloads.RUNNING, ownUpdate = true, savedPage = false))
        assertFalse(KeepRunning.hintSuits(Downloads.RUNNING, ownUpdate = false, savedPage = true))
    }
}

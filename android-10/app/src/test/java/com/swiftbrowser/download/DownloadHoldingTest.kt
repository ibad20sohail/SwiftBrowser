package com.swiftbrowser.download

import com.swiftbrowser.download.DownloadHolding.AfterStop
import com.swiftbrowser.download.DownloadHolding.Asked
import com.swiftbrowser.download.DownloadHolding.Stop
import com.swiftbrowser.download.DownloadHolding.Way
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadHoldingTest {
    @Test
    fun belowAndroid14TheServiceHoldsThemAsBefore() {
        for (asked in Asked.entries) {
            assertEquals(Way.SERVICE, DownloadHolding.choose(29, asked, onScreen = true, jobsAllowed = true))
            assertEquals(Way.SERVICE, DownloadHolding.choose(33, asked, onScreen = true, jobsAllowed = true))
        }
    }

    @Test
    fun onAndroid14TheJobIsAskedForWhileSwiftIsOnScreen() {
        assertEquals(Way.ASK_FOR_JOB, DownloadHolding.choose(34, Asked.NO, onScreen = true, jobsAllowed = true))
        assertEquals(Way.ASK_FOR_JOB, DownloadHolding.choose(36, Asked.NO, onScreen = true, jobsAllowed = true))
    }

    @Test
    fun theServiceWhenTheJobCantBeAskedFor() {
        // Out of sight (Android refuses it then), or Android doesn't let Swift run such jobs.
        assertEquals(Way.SERVICE, DownloadHolding.choose(34, Asked.NO, onScreen = false, jobsAllowed = true))
        assertEquals(Way.SERVICE, DownloadHolding.choose(34, Asked.NO, onScreen = true, jobsAllowed = false))
        assertEquals(Way.SERVICE, DownloadHolding.choose(34, Asked.NO, onScreen = false, jobsAllowed = false))
    }

    @Test
    fun aJobAskedForIsWaitedForNotAskedForTwice() {
        for (onScreen in listOf(true, false)) {
            assertEquals(Way.WAIT_FOR_JOB, DownloadHolding.choose(34, Asked.STARTING, onScreen, jobsAllowed = true))
            assertEquals(Way.WAIT_FOR_JOB, DownloadHolding.choose(34, Asked.WAITS_FOR_CONNECTION, onScreen, jobsAllowed = true))
        }
        // One that doesn't start is dropped, and the service holds them instead.
        assertEquals(Way.DROP_JOB_FOR_SERVICE, DownloadHolding.choose(34, Asked.STUCK, onScreen = true, jobsAllowed = true))
        assertEquals(Way.DROP_JOB_FOR_SERVICE, DownloadHolding.choose(34, Asked.STUCK, onScreen = false, jobsAllowed = true))
    }

    @Test
    fun whereTheJobAskedForIs() {
        assertEquals(Asked.NO, DownloadHolding.asked(pending = false, executing = false, needsConnection = false, msSinceAsked = 100))
        assertEquals(Asked.STARTING, DownloadHolding.asked(pending = true, executing = true, needsConnection = false, msSinceAsked = null))
        assertEquals(Asked.WAITS_FOR_CONNECTION, DownloadHolding.asked(pending = true, executing = false, needsConnection = true, msSinceAsked = 60_000))
        // A moment after asking it may not have started yet.
        assertEquals(Asked.STARTING, DownloadHolding.asked(pending = true, executing = false, needsConnection = false, msSinceAsked = 0))
        assertEquals(Asked.STARTING, DownloadHolding.asked(pending = true, executing = false, needsConnection = false, msSinceAsked = 9_999))
        // Later, or asked by an earlier run of Swift, it is held back.
        assertEquals(Asked.STUCK, DownloadHolding.asked(pending = true, executing = false, needsConnection = false, msSinceAsked = 10_000))
        assertEquals(Asked.STUCK, DownloadHolding.asked(pending = true, executing = false, needsConnection = false, msSinceAsked = null))
    }

    @Test
    fun theJobHoldsOnlyWhatNeedsHoldingAndNotTwice() {
        assertTrue(DownloadHolding.jobHolds(serviceHolds = false, needed = true))
        // Nothing downloads any more by the time it starts, or the service took them meanwhile: it ends.
        assertFalse(DownloadHolding.jobHolds(serviceHolds = false, needed = false))
        assertFalse(DownloadHolding.jobHolds(serviceHolds = true, needed = true))
        assertFalse(DownloadHolding.jobHolds(serviceHolds = true, needed = false))
    }

    @Test
    fun whenAndroidStopsTheJob() {
        // The connection went: everything waits for it, and the job comes back with it.
        assertEquals(AfterStop.AGAIN_WITH_CONNECTION, DownloadHolding.afterStop(Stop.NETWORK))
        // The user stopped it: everything pauses until resumed.
        assertEquals(AfterStop.PAUSE, DownloadHolding.afterStop(Stop.USER))
        // Swift dropped it: the service takes over.
        assertEquals(AfterStop.HOLD_AGAIN, DownloadHolding.afterStop(Stop.SWIFT))
        // Anything else: paused as when Android stops the service, going on when Swift is opened.
        assertEquals(AfterStop.PAUSE_UNTIL_OPENED, DownloadHolding.afterStop(Stop.OTHER))
    }
}

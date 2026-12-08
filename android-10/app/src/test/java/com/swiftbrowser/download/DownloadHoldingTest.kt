package com.swiftbrowser.download

import com.swiftbrowser.download.DownloadHolding.AfterStop
import com.swiftbrowser.download.DownloadHolding.Asked
import com.swiftbrowser.download.DownloadHolding.JobStart
import com.swiftbrowser.download.DownloadHolding.Stop
import com.swiftbrowser.download.DownloadHolding.Way
import org.junit.Assert.assertEquals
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
    fun onAndroid14TheJobIsAskedForWithTheServiceWhileSwiftIsOnScreen() {
        // The service starts while Swift is on screen, as before: nothing is left holding nothing if the
        // job is held back and Swift is left at once.
        assertEquals(Way.JOB_AND_SERVICE, DownloadHolding.choose(34, Asked.NO, onScreen = true, jobsAllowed = true))
        assertEquals(Way.JOB_AND_SERVICE, DownloadHolding.choose(36, Asked.NO, onScreen = true, jobsAllowed = true))
    }

    @Test
    fun theServiceAloneWhenTheJobCantBeAskedFor() {
        // Out of sight (Android refuses it then), or Android doesn't let Swift run such jobs.
        assertEquals(Way.SERVICE, DownloadHolding.choose(34, Asked.NO, onScreen = false, jobsAllowed = true))
        assertEquals(Way.SERVICE, DownloadHolding.choose(34, Asked.NO, onScreen = true, jobsAllowed = false))
        assertEquals(Way.SERVICE, DownloadHolding.choose(34, Asked.NO, onScreen = false, jobsAllowed = false))
    }

    @Test
    fun aJobAskedForIsNeverAskedForTwiceNorDropped() {
        for (onScreen in listOf(true, false)) {
            assertEquals(Way.WAIT_FOR_JOB, DownloadHolding.choose(34, Asked.STARTING, onScreen, jobsAllowed = true))
            assertEquals(Way.WAIT_FOR_JOB, DownloadHolding.choose(34, Asked.WAITS_FOR_CONNECTION, onScreen, jobsAllowed = true))
            // Held back: the service holds them, and the job stays asked for (it may still take over).
            assertEquals(Way.SERVICE, DownloadHolding.choose(34, Asked.HELD_BACK, onScreen, jobsAllowed = true))
        }
    }

    @Test
    fun whereTheJobAskedForIs() {
        assertEquals(Asked.NO, DownloadHolding.asked(pending = false, executing = false, needsConnection = false))
        assertEquals(Asked.STARTING, DownloadHolding.asked(pending = true, executing = true, needsConnection = false))
        assertEquals(Asked.WAITS_FOR_CONNECTION, DownloadHolding.asked(pending = true, executing = false, needsConnection = true))
        assertEquals(Asked.HELD_BACK, DownloadHolding.asked(pending = true, executing = false, needsConnection = false))
    }

    @Test
    fun theJobTakesOverFromTheServiceOrEnds() {
        assertEquals(JobStart.HOLD, DownloadHolding.whenJobStarts(needed = true, serviceHolds = false))
        assertEquals(JobStart.TAKE_OVER, DownloadHolding.whenJobStarts(needed = true, serviceHolds = true))
        // Nothing downloads any more by the time it starts: it ends (the service, if any, ends by itself).
        assertEquals(JobStart.END, DownloadHolding.whenJobStarts(needed = false, serviceHolds = false))
        assertEquals(JobStart.END, DownloadHolding.whenJobStarts(needed = false, serviceHolds = true))
    }

    @Test
    fun whenAndroidStopsTheJob() {
        // The connection went: everything waits for it, and the job comes back with it.
        assertEquals(AfterStop.AGAIN_WITH_CONNECTION, DownloadHolding.afterStop(Stop.NETWORK))
        // The user stopped it: everything pauses until resumed.
        assertEquals(AfterStop.PAUSE, DownloadHolding.afterStop(Stop.USER))
        // Cancelled by Swift (never on purpose): what holds them is worked out again.
        assertEquals(AfterStop.HOLD_AGAIN, DownloadHolding.afterStop(Stop.SWIFT))
        // Anything else: paused as when Android stops the service, going on when Swift is opened.
        assertEquals(AfterStop.PAUSE_UNTIL_OPENED, DownloadHolding.afterStop(Stop.OTHER))
    }
}

package com.swiftbrowser.adblock

import org.junit.Assert.assertEquals
import org.junit.Test

class StartTimingsTest {
    @Test
    fun eachStepIsCountedFromTheProcessStart() {
        val line = StartTimings.line(
            processStart = 1000, engineUp = 1200, firstView = 1650, attached = 1500, uboStarted = 2900, ready = 5400, took = "2480 ms (selfie)",
        )
        assertEquals(
            "Start-up timings after Swift's process started: engine made 200 ms, first page view 650 ms, uBO attached 500 ms, " +
                "uBO's page started 1900 ms, uBO ready 4400 ms; uBO's own start took 2480 ms (selfie)",
            line,
        )
    }

    @Test
    fun unknownStepsAreLeftOut() {
        assertEquals(
            "Start-up timings after Swift's process started: engine made 150 ms, uBO ready 3000 ms",
            StartTimings.line(500, 650, 0, 0, 0, 3500, " "),
        )
        // A step from before this process (a stale value) isn't a time of this start.
        assertEquals(
            "Start-up timings after Swift's process started: uBO ready 10 ms",
            StartTimings.line(500, 400, 0, 0, 0, 510, ""),
        )
    }

    @Test
    fun ublocksClockBecomesUptime() {
        // uBO's page started 2.5 s before now, by the wall clock.
        assertEquals(7_500L, StartTimings.toUptime(t0 = 1_700_000_000_000, nowWall = 1_700_000_002_500, nowUptime = 10_000))
        assertEquals(0L, StartTimings.toUptime(0, 1_700_000_002_500, 10_000))
        // A time after now (clocks disagree) is no use.
        assertEquals(0L, StartTimings.toUptime(1_700_000_009_000, 1_700_000_002_500, 10_000))
    }
}

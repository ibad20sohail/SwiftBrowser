package com.swiftbrowser.adblock

/**
 * 3.2.5: when each step towards a ready ad blocker came at start-up, for one line in the log, so the
 * wait can be measured on a phone: the engine made, the first page view opened (the engine starts
 * extensions only after one, once it has a quiet moment), uBlock Origin installed and attached, its
 * page started in the extensions' process, and its filters ready. Times are uptime ms.
 */
object StartTimings {
    @Volatile var engineUp = 0L
    @Volatile var firstView = 0L
    @Volatile var attached = 0L

    /** A page view was opened (a tab's, or the one that wakes the ad blocker). */
    fun noteView() {
        if (firstView == 0L) firstView = android.os.SystemClock.uptimeMillis()
    }

    /** uBlock Origin's own clock ([t0], ms since 1970) as uptime, given both clocks now; 0 when unknown. */
    fun toUptime(t0: Long, nowWall: Long, nowUptime: Long): Long = if (t0 <= 0 || t0 > nowWall) 0L else nowUptime - (nowWall - t0)

    /**
     * The line: each step's time after Swift's process started ([processStart]); steps not known (0)
     * are left out. [took] is uBO's own account of its start ("1234 ms (selfie)": from its snapshot).
     */
    fun line(processStart: Long, engineUp: Long, firstView: Long, attached: Long, uboStarted: Long, ready: Long, took: String): String {
        fun at(name: String, t: Long) = if (t <= 0 || t < processStart) null else "$name ${t - processStart} ms"
        val steps = listOfNotNull(
            at("engine made", engineUp),
            at("first page view", firstView),
            at("uBO attached", attached),
            at("uBO's page started", uboStarted),
            at("uBO ready", ready),
        )
        val own = took.trim().takeIf { it.isNotEmpty() }?.let { "; uBO's own start took $it" } ?: ""
        return "Start-up timings after Swift's process started: ${steps.joinToString(", ")}$own"
    }
}

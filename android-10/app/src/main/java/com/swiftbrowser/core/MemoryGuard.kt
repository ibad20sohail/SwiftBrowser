package com.swiftbrowser.core

/**
 * 3.0.13: what Swift does when the phone's free memory drops while it is on screen (Health looks
 * every [CHECK_MS]). In a problem report the phone went from 419 to 91 MB free in about 30 seconds
 * during a video: Android's own drawing in Swift's main process then got no graphics memory, and
 * Android 7 ends an app on purpose when that happens. The once-a-minute memory note and Android's
 * own warnings came too late. Plain code, tested on the PC (MemoryGuardTest).
 */
object MemoryGuard {
    enum class Action {
        /** Enough memory. */
        NONE,

        /** Other tabs let go of their pages (the open, playing and kept ones stay). */
        UNLOAD,

        /** That, and the engine's own clean-up plus Swift's and Android's picture caches. */
        RELIEVE,
    }

    const val CHECK_MS = 2_000L

    /** The clean-up runs at most this often: it costs the engine some work each time. */
    const val RELIEVE_EVERY_MS = 15_000L

    /** Before any clean-up: [decide] lets the first one run at once. */
    const val NEVER = -RELIEVE_EVERY_MS

    /**
     * [free] and [line] (where Android starts closing apps) in bytes; [low]: Android says memory is
     * low now; [now] and [lastRelief] in the same clock (ms); [small]: a 2 GB phone. There, under twice
     * the line other tabs go, and under one and a half times it, or when Android says low, the clean-up
     * too, at most every [RELIEVE_EVERY_MS]. 3.4.0: on a bigger phone 1.5 and 1.2 times: its line is
     * higher (322 MB on a 4 GB Redmi), and four ordinary pages already came under twice that.
     */
    fun decide(free: Long, line: Long, low: Boolean, now: Long, lastRelief: Long, small: Boolean = true): Action {
        if (line <= 0L || free <= 0L) return Action.NONE
        val critical = low || free < if (small) line * 3 / 2 else line * 6 / 5
        if (critical) return if (now - lastRelief >= RELIEVE_EVERY_MS) Action.RELIEVE else Action.UNLOAD
        return if (isLow(free, line, low, small)) Action.UNLOAD else Action.NONE
    }

    /** 3.4.0: free memory is so low that other tabs let go of their pages (see [decide] for the numbers). */
    fun isLow(free: Long, line: Long, low: Boolean, small: Boolean): Boolean = low || free < if (small) line * 2 else line * 3 / 2
}

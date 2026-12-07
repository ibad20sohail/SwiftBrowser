package com.swiftbrowser.ui

/**
 * 3.2.1: what Downloads' list says besides the files themselves, as Chrome's does: which downloads
 * go under "Just now", the "Using … of …" line, and whether the filters have anything to tell
 * apart. Plain Kotlin, tested on the PC.
 */
object DownloadSections {
    /** A finished download stays under "Just now" this long after it was started. */
    const val JUST_NOW_MS = 30L * 60 * 1000

    const val JUST_NOW = "Just now"

    /**
     * Whether a download goes under "Just now": one on its way, waiting or paused ([active]), one
     * started in the last half hour, and one this screen has shown on its way since it opened
     * ([watched]): it stays where it is as it finishes or fails, instead of jumping down to its day.
     */
    fun justNow(active: Boolean, created: Long, now: Long, watched: Boolean): Boolean =
        active || watched || now - created in 0 until JUST_NOW_MS

    /**
     * "Using 208.6 MB of 115.18 GB": what the downloads in the list take ([used] bytes), of the
     * storage they are saved on ([total] bytes; 0 or less when that isn't known).
     */
    fun usage(used: Long, total: Long, format: (Long) -> String): String {
        val mine = format(used.coerceAtLeast(0))
        return if (total > 0) "Using $mine of ${format(total)}" else "Using $mine"
    }

    /**
     * The filters (Videos, Torrents, Files) show while they have something to tell apart: the list
     * holds more than one of those [kinds], or one of them is [chosen] (so there is a way back to All).
     */
    fun filtersShow(kinds: Int, chosen: Boolean): Boolean = chosen || kinds > 1
}

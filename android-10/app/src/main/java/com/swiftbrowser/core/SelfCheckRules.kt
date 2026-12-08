package com.swiftbrowser.core

/**
 * 3.2.5: the rules of Swift's weekly look at itself (SelfCheck): when it is due, which of its own
 * temporary files go, and when the room it takes has grown enough to say so.
 */
object SelfCheckRules {
    const val WEEK_MS = 7L * 24 * 3600 * 1000

    /** Temporary files unchanged for this long go. */
    const val TEMP_MS = 7L * 24 * 3600 * 1000

    /** Growth in a week worth a word. */
    const val GROWTH_BYTES = 200L * 1024 * 1024

    /** Due a week after the last one ([last] 0: never), or when the clock went back past it. */
    fun due(now: Long, last: Long): Boolean = last <= 0L || now - last >= WEEK_MS || now < last

    /**
     * How much Swift's data grew since the last check, when that is more than [GROWTH_BYTES]; else 0.
     * [before], [now]: what Swift keeps without the app itself and without the user's own downloads
     * in Swift's folders (they explain any growth themselves); [before] 0: nothing measured before.
     */
    fun growth(before: Long, now: Long): Long {
        if (before <= 0L) return 0L
        val grew = now - before
        return if (grew > GROWTH_BYTES) grew else 0L
    }

    /** The temporary files that go ([files]: path and last changed): unchanged for [TEMP_MS]. */
    fun oldTemp(files: List<Pair<String, Long>>, now: Long): List<String> =
        files.filter { (_, changed) -> changed in 1..(now - TEMP_MS) }.map { it.first }

    /**
     * Swift's own folders in its cache whose files are only ever temporary (copies for sharing, private
     * exports, torrent lists being fetched, the news' pictures, what Swift for Android 7 left there);
     * never the engine's own folders, which it keeps track of itself.
     */
    val TEMP_FOLDERS = listOf("share", "torrent-fetch", "gecko_temp_old", "docs", "doc_thumbs", "edit", "exports", "news-pictures", "updates")
}

package com.swiftbrowser.news

import java.security.MessageDigest

/**
 * 3.2.5: the news without a connection. The stories last loaded stay on the phone (News keeps them),
 * and now their pictures too, as they were shown (a small JPEG or PNG each, in Swift's cache): when
 * fresh news can't be fetched, those stories show, with "Offline" in the news heading.
 */
object NewsOffline {
    /** What the news shows once a refresh is over. */
    enum class After {
        /** The fresh stories. */
        STORIES,

        /** "No stories here yet": the refresh worked but had none. */
        NONE_THERE,

        /** The stories on show stay, with "Offline" in the heading. */
        KEPT_OFFLINE,

        /** Nothing to show: "Couldn't load the news" with "Check your connection, then tap refresh." */
        NOTHING_KEPT,
    }

    /** [fetched]: how many stories the refresh brought, null when it failed (no connection); [shown]: how many are on show. */
    fun after(fetched: Int?, shown: Int): After = when {
        fetched == null -> if (shown > 0) After.KEPT_OFFLINE else After.NOTHING_KEPT
        fetched > 0 -> After.STORIES
        else -> After.NONE_THERE
    }

    /**
     * Whether a story's card has a picture: it has one ([hasImage]) that didn't fail before in this run
     * ([failedBefore]), and with Data saver on (nothing from the network) only when a copy is kept ([kept],
     * asked only then).
     */
    fun showPicture(hasImage: Boolean, failedBefore: Boolean, dataSaver: Boolean, kept: () -> Boolean): Boolean =
        hasImage && !failedBefore && (!dataSaver || kept())

    /**
     * Whether a picture that didn't come counts as failed for the rest of the run (its story text only
     * from then on): only when it was really fetched, not when Data saver kept it off the network.
     */
    fun countsAsFailed(dataSaver: Boolean): Boolean = !dataSaver

    /** How long a kept picture stays unused, and how much they may take in all. */
    const val PICTURE_DAYS = 7
    const val PICTURES_BYTES = 8L * 1024 * 1024

    /** The file name a picture of [url], shown at [width] × [height] pixels, is kept under. */
    fun pictureName(url: String, width: Int, height: Int): String {
        val digest = MessageDigest.getInstance("SHA-1").digest("${width}x$height:$url".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) } + ".img"
    }

    /**
     * Which kept pictures go ([files]: name, size, last used): those unused for [PICTURE_DAYS] days,
     * then the least recently used while they take over [PICTURES_BYTES]; the last day's always stay.
     */
    fun picturesToDelete(files: List<Triple<String, Long, Long>>, now: Long): List<String> {
        val day = 24L * 3600 * 1000
        val old = files.filter { now - it.third > PICTURE_DAYS * day }
        val rest = files - old.toSet()
        return old.map { it.first } + com.swiftbrowser.core.CacheBudget.toDelete(rest, PICTURES_BYTES, now - day)
    }
}

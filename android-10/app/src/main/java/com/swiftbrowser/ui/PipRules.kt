package com.swiftbrowser.ui

import com.swiftbrowser.R

/**
 * 3.2.1: picture-in-picture's decisions, as plain code tested on the PC (PipRulesTest):
 * [PictureInPicture] does what they say.
 */
object PipRules {
    /** For this long after Swift opens another screen of its own, a "leaving Swift" isn't one. */
    const val OWN_LAUNCH_MS = 1000L

    /** After the small window went, a stop of Swift's screen within this time means it was closed. */
    const val CLOSED_WITHIN_MS = 10_000L

    /**
     * Whether leaving Swift now takes the video into the small window: the setting is on, the phone
     * has small windows, the page on screen plays a video right now ([playing]: something plays
     * there; [video]: a video with sound and a picture, or the page is in full screen), nothing of
     * Swift's is over the page ([pageOnScreen]: not the tab grid or the home page; [covered]: nor a
     * sheet or a question), and Swift isn't just opening another screen of its own ([ownLaunch]).
     */
    fun enters(
        setting: Boolean, supported: Boolean, playing: Boolean, video: Boolean,
        pageOnScreen: Boolean, covered: Boolean, ownLaunch: Boolean,
    ): Boolean = setting && supported && playing && video && pageOnScreen && !covered && !ownLaunch

    /**
     * Android says "the user is leaving" also when Swift itself opens Settings, Downloads or a share
     * sheet: true for the moment after such an opening ([launchedAt], 0 for none; both in the same clock).
     */
    fun ownLaunch(now: Long, launchedAt: Long): Boolean = launchedAt > 0L && now - launchedAt in 0L until OWN_LAUNCH_MS

    /**
     * The small window's shape, as width to height in the smallest whole numbers: the video's own
     * ([width] x [height] in its own pixels, so 1280 x 720 and 1920 x 1080 are both 16:9), kept
     * within what Android allows (2.39:1 at the widest, 1:2.39 at the tallest; outside that it
     * refuses the window), or 16:9 while the video's size isn't known.
     */
    fun aspect(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 16 to 9
        val w = width.toLong()
        val h = height.toLong()
        if (w * 100 > h * 239) return 239 to 100
        if (h * 100 > w * 239) return 100 to 239
        var a = width
        var b = height
        while (b != 0) {
            val rest = a % b
            a = b
            b = rest
        }
        return width / a to height / a
    }

    /** What a page's frame says of the video playing in it. */
    enum class Picture {
        /** A video with sound and a picture of the size it says plays there right now. */
        SIZE,

        /** None does (any more). */
        NONE,
    }

    /** No video is this many pixels wide or high. */
    private const val MAX_SIDE = 32_768

    /**
     * A frame's word on the video playing in it, checked: 0 x 0 means none plays; anything else
     * must be a size a video can have, or it isn't taken (null).
     */
    fun picture(width: Int, height: Int): Picture? = when {
        width == 0 && height == 0 -> Picture.NONE
        width in 1..MAX_SIDE && height in 1..MAX_SIDE -> Picture.SIZE
        else -> null
    }

    /** 3.2.2: a button on the small window, with the playback notification's picture and word for it. */
    enum class Button(val icon: Int, val title: String) {
        PREVIOUS(R.drawable.ic_fast_rewind, "Previous"),
        PLAY(R.drawable.ic_play, "Play"),
        PAUSE(R.drawable.ic_pause, "Pause"),
        NEXT(R.drawable.ic_fast_forward, "Next"),
    }

    /**
     * 3.2.2: the small window's buttons, in their order. Pause while the video plays ([playing]), Play
     * while it is paused or has ended: always there. Before it Previous and after it Next, each only
     * when the page offers one to go to ([previous], [next]). Android shows [max] buttons at most:
     * when not all of them fit, Play or Pause is the one kept.
     */
    fun buttons(playing: Boolean, previous: Boolean, next: Boolean, max: Int): List<Button> {
        val playPause = if (playing) Button.PAUSE else Button.PLAY
        val all = listOfNotNull(Button.PREVIOUS.takeIf { previous }, playPause, Button.NEXT.takeIf { next })
        return when {
            max <= 0 -> emptyList()
            all.size <= max -> all
            else -> listOf(playPause)
        }
    }

    /** What the small window's going was. */
    enum class Left {
        /** Closed with its X: the video pauses. */
        CLOSED,

        /** Opened up to the full screen again: the video plays on. */
        OPENED,

        /** Not known yet: what Swift's screen does next tells ([closedByStop]). */
        UNKNOWN,
    }

    /**
     * Android tells Swift that the small window went, but not how. A closed window's screen is
     * stopped, an opened one's is in front again; which of the two comes first differs between
     * Android versions, so this is asked as the window goes ([stopped], [resumed]: the screen's state
     * then) and, when neither is so yet, again when the screen next stops.
     */
    fun left(stopped: Boolean, resumed: Boolean): Left = when {
        stopped -> Left.CLOSED
        resumed -> Left.OPENED
        else -> Left.UNKNOWN
    }

    /**
     * Swift's screen stops at [now]: whether that is the small window having been closed. [leftAt]:
     * when the window went without saying how (0: it didn't, or the screen came to the front since).
     */
    fun closedByStop(now: Long, leftAt: Long): Boolean = leftAt > 0L && now - leftAt in 0L..CLOSED_WITHIN_MS
}

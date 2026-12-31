package com.swiftbrowser.tabs

/**
 * Small decisions about tabs (3.0), kept free of Android so that they can be tested on the computer
 * (app/src/test).
 */
object TabRules {
    /** How long a page the user just asked for waits for uBlock Origin's filters at app start. */
    const val USER_WAIT_MS = 3000L

    /**
     * How long a tab's page waits for uBlock Origin at app start (ms, see AdBlock.whenReady): what
     * the user just asked for briefly, a page restored by Swift until it is ready (0). Before 3.0 a
     * restored page gave up after 8 s, and the first page after a cold start loaded unfiltered.
     */
    fun adBlockWait(userNavAt: Long, now: Long): Long = if (now - userNavAt < 2000) USER_WAIT_MS else 0L

    /**
     * A page restore that waited (for the ad blocker, or for the tab's history to be read) still runs:
     * nothing newer was asked of its tab since. [token] is the restore's, [tabToken] the tab's now
     * (Tab.restoreToken: 0 once the user navigated, another number for a newer restore).
     */
    fun restoreStillWanted(token: Int, tabToken: Int): Boolean = token != 0 && token == tabToken

    /** What happens to the open tab when its page process ended (see [revive]). */
    enum class Revive {
        /** It ended again soon after Swift loaded it again: the crash page, with its Reload button. */
        CRASH_PAGE,

        /** Swift is out of sight: loaded again when it is back. */
        WHEN_BACK,

        /** Loaded again at once. */
        NOW,
    }

    /**
     * [autoRevivedAt]: when Swift last loaded the tab's page again by itself (elapsed ms, 0: never).
     * Once a minute at most, for crashes and (3.0) for pages Android ended too; and (3.0) not while
     * Swift is out of sight.
     */
    fun revive(now: Long, autoRevivedAt: Long, onScreen: Boolean): Revive = when {
        autoRevivedAt > 0 && now - autoRevivedAt < 60_000 -> Revive.CRASH_PAGE
        !onScreen -> Revive.WHEN_BACK
        else -> Revive.NOW
    }

    // ------------------------------------------------------------------ what is saved

    /**
     * The longest address saved for a tab. Android 7 can't read a database row over 2 MB: a tab
     * saved with a picture's data: address ("Open picture") stopped Swift at every start.
     */
    const val MAX_STORED_URL = 64 * 1024

    /** The longest saved history of a tab, in characters (under 2 MB however it is written). */
    const val MAX_STORED_STATE = 512 * 1024

    /** Titles are saved up to this many characters (a page can make its title as long as it likes). */
    const val MAX_STORED_TITLE = 1000

    /** [url] can be saved as a tab's address. */
    fun storable(url: String): Boolean = url.length <= MAX_STORED_URL

    /**
     * What is saved as a tab's address: a blank tab for one too long to keep. The page itself stays
     * open until Swift closes.
     */
    fun storedUrl(url: String): String = if (storable(url)) url else "about:blank"

    fun storedTitle(title: String): String = if (title.length <= MAX_STORED_TITLE) title else title.take(MAX_STORED_TITLE)

    /** A tab's history as saved; none when it is too long to read back. */
    fun storedState(state: String?): String? = state?.takeIf { it.length <= MAX_STORED_STATE }

    /**
     * 3.0.13: which loaded tab a frozen script belongs to, by the script's site. The engine says a
     * script is frozen to every tab whose page shares its process (here all of them). Null when no
     * tab's page is on the script's site or several are (a script from another server, two tabs of
     * one site): then the open tab's message decides.
     */
    fun frozenTab(scriptAddress: String?, pages: List<Pair<Long, String?>>): Long? {
        fun site(url: String?) = url?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?.let { com.swiftbrowser.core.UrlUtils.plainHost(it) }?.let { com.swiftbrowser.core.UrlUtils.siteOfHost(it) }
        val site = site(scriptAddress) ?: return null
        return pages.filter { site(it.second) == site }.singleOrNull()?.first
    }

    // ------------------------------------------------------------------ the log

    /**
     * What the log calls an address that isn't a web page: only its kind, never the address (a magnet
     * link carries the torrent's name and trackers, a file its name, a data: address its data). Null
     * for http and https addresses, which are logged by their site; "" for a blank page.
     */
    fun logKind(url: String?): String? {
        if (url.isNullOrBlank() || url == "about:blank") return ""
        val scheme = url.substringBefore(':', "").lowercase()
        return when (scheme) {
            "http", "https" -> null
            "about" -> "about:"
            "magnet" -> "a magnet link"
            "file", "content" -> "a file"
            "data" -> "a data address"
            "blob" -> "a blob address"
            "moz-extension" -> "an extension page"
            "view-source" -> "a page's source"
            "javascript" -> "a script"
            "resource" -> "a built-in page"
            else -> if (scheme.isNotEmpty() && scheme.length <= 20 && scheme.all { it in 'a'..'z' || it in '0'..'9' || it == '+' || it == '-' || it == '.' }) {
                (if (scheme.first() in "aeiou") "an " else "a ") + "$scheme: link"
            } else {
                "an address"
            }
        }
    }

    // ------------------------------------------------------------------ unloading (3.0.1)

    /**
     * A loaded background tab as [toUnload] sees it. [spared]: it must stay but counts (playing, or a
     * pop-up the engine is still to open, or its opener); [kept]: "Keep loaded", it stays and doesn't count.
     */
    class Loaded(val id: Long, val lastUsed: Long, val spared: Boolean = false, val kept: Boolean = false)

    /**
     * The background tabs to unload, by id: the longest unused first while more than [max] pages are
     * loaded ([openCounts]: the open tab's page is one of them), and any not opened since [idleSince]
     * whatever the number. Tabs the user keeps loaded are never chosen and leave room for others.
     */
    fun toUnload(others: List<Loaded>, openCounts: Boolean, max: Int, idleSince: Long): List<Long> {
        val counted = others.filter { !it.kept }.sortedBy { it.lastUsed }
        var live = counted.size + if (openCounts) 1 else 0
        val out = ArrayList<Long>()
        for (t in counted) {
            if (t.spared) continue
            val idle = t.lastUsed < idleSince
            if (live <= max && !idle) continue
            out += t.id
            live--
        }
        return out
    }

    /**
     * 3.4.0: how many pages may stay loaded now. [chosen]: the setting's number; [onlyOpen]: only the
     * open tab's (battery saver, or on a 2 GB phone low memory or a video); [oneLess]: memory is low on
     * a bigger phone: one page fewer than are loaded, so the tab unused longest goes and the rest stay.
     */
    fun mayStay(chosen: Int, onlyOpen: Boolean, oneLess: Boolean, others: List<Loaded>, openCounts: Boolean): Int {
        if (onlyOpen) return 1
        if (!oneLess) return chosen
        val live = others.count { !it.kept } + if (openCounts) 1 else 0
        return minOf(chosen, live - 1).coerceAtLeast(1)
    }

    /** 3.4.0: how many background pages Swift asks Android to keep, see [toHold]. */
    const val HOLD_MOST = 3

    /**
     * 3.4.0: the loaded background tabs, by id, whose page process Android is asked to treat as in use:
     * the last used ones, unless memory is low or battery is saved ([allowed]). The engine marks the
     * process of every page that isn't shown as one Android may close at any moment, and on a 4 GB phone
     * it closed one a second after leaving Swift, with 1.2 GB free.
     */
    fun toHold(others: List<Loaded>, allowed: Boolean): Set<Long> =
        if (!allowed) emptySet() else others.sortedByDescending { it.lastUsed }.take(HOLD_MOST).mapTo(HashSet()) { it.id }

    // ------------------------------------------------------------------ Android's memory warnings (3.0.2)

    /** What a memory warning does to tabs: nothing, the usual limits for low memory, or all background tabs go. */
    enum class Warning { NONE, TRIM, BACKGROUND_TABS }

    /**
     * What Android's memory warning [level] (ComponentCallbacks2) does to tabs. While Swift is on
     * screen, Android sends 5, 10 and 15 by how few other apps it keeps in the background, not by
     * free memory: on a phone where Swift is the main app they come with most of the memory free (5
     * with 1574 of 2002 MB free on the test phone), and every background tab used to reload. So they
     * count only when the memory really is low ([memoryLow]), and then through the usual limits
     * (TRIM: one tab, plus kept and playing ones). In the background (40 and up) background tabs go;
     * 3.4.0: with more than 2 GB (not [small]) only through those limits too, when memory really is low:
     * Android 14 sends 40 to every app that is in the background, however much memory is free.
     */
    fun onWarning(level: Int, memoryLow: Boolean, small: Boolean = true): Warning = when {
        level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ->
            if (small) Warning.BACKGROUND_TABS else if (memoryLow) Warning.TRIM else Warning.NONE
        level in android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE..android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ->
            if (memoryLow) Warning.TRIM else Warning.NONE
        else -> Warning.NONE
    }

    // ------------------------------------------------------------------ pinned tabs (3.0.4)

    /** Pinned tabs first, in their own order, then the others in theirs. */
    fun <T> pinnedFirst(tabs: List<T>, pinned: (T) -> Boolean): List<T> {
        val out = ArrayList<T>(tabs.size)
        tabs.filterTo(out, pinned)
        tabs.filterNotTo(out, pinned)
        return out
    }

    /**
     * [tab] was just pinned or unpinned ([pinned] already says which): it goes right after the other
     * pinned tabs. Pinned, it is the last of them (they keep the order they were pinned in); unpinned,
     * it is the first of the others. The rest keep their order.
     */
    fun <T> withPinChanged(tabs: List<T>, tab: T, pinned: (T) -> Boolean): List<T> {
        val out = ArrayList(pinnedFirst(tabs.filter { it != tab }, pinned))
        out.add(out.indexOfLast(pinned) + 1, tab)
        return out
    }

    // ------------------------------------------------------------------ a tab's sound (3.0.4)

    /** What a tab's speaker mark shows: nothing, its sound playing, or muted. */
    enum class Sound { NONE, PLAYING, MUTED }

    /** A muted tab says so until it is unmuted, playing or not; otherwise only while its sound plays. */
    fun sound(playing: Boolean, muted: Boolean): Sound = when {
        muted -> Sound.MUTED
        playing -> Sound.PLAYING
        else -> Sound.NONE
    }

    // ------------------------------------------------------------------ the group strip (3.0.4)

    /**
     * The group strip by the address bar: none; ROOM, its room is part of the bar for the engine but
     * it makes way for something (the home page over the tab's page, a crashed tab, typing an
     * address), so the page isn't laid out again for those; SHOWN.
     */
    enum class Strip { NONE, ROOM, SHOWN }

    /**
     * [grouped]: the open tab is in a group; [hasPage]: it isn't a new tab's home page; [pageShown]:
     * its page is on screen (not the home page over it, nor the crash view); [typing] in the address bar.
     */
    fun strip(enabled: Boolean, grouped: Boolean, hasPage: Boolean, fullScreen: Boolean, pageShown: Boolean, typing: Boolean): Strip = when {
        !enabled || !grouped || !hasPage || fullScreen -> Strip.NONE
        !pageShown || typing -> Strip.ROOM
        else -> Strip.SHOWN
    }

    // ------------------------------------------------------------------ addresses

    /**
     * 3.2.5: the address a tab the engine opens itself has before its first page is there. A page's
     * pop-up ([byPage]) starts blank: until the engine says another page took the window over
     * (onLocationChange), the page that opened it can stop the load and write its own content into it
     * (a fake sign-in under accounts.google.com, with the secure mark). An extension's page (uBlock
     * Origin's dashboard) is Swift's own and shows its address at once.
     */
    fun openingAddress(asked: String, byPage: Boolean): String = if (byPage) "about:blank" else asked

    /**
     * Whether the tab keeps [tabUrl] when the engine reports [reported] as its page's address: only
     * for the engine's own blank page while the tab starts loading an address Swift gave it (one the
     * user typed, a restore). 3.2.5: a page's pop-up has no such address (see [openingAddress]), so
     * it shows whatever the engine reports, and a load stopped before its page came keeps the last.
     */
    fun keepsAddress(tabUrl: String, reported: String, loading: Boolean): Boolean =
        reported == "about:blank" && !com.swiftbrowser.core.UrlUtils.isBlank(tabUrl) && loading

    // ------------------------------------------------------------------ links from other apps

    /** A tab showing [tabUrl] shows exactly [url] (a link another app sent): the same, or with the slash a site's address gets. */
    fun sameAddress(tabUrl: String, url: String): Boolean = tabUrl == url || tabUrl == "$url/" || "$tabUrl/" == url

    /**
     * 3.0.3: whether [pixels] (ARGB) are all about one colour: every channel within a small range.
     * A plain page with some text still differs where the text is; black video frames don't.
     */
    fun looksBlank(pixels: IntArray, spread: Int = 14): Boolean {
        if (pixels.isEmpty()) return true
        var minR = 255
        var maxR = 0
        var minG = 255
        var maxG = 0
        var minB = 255
        var maxB = 0
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            if (r < minR) minR = r
            if (r > maxR) maxR = r
            if (g < minG) minG = g
            if (g > maxG) maxG = g
            if (b < minB) minB = b
            if (b > maxB) maxB = b
        }
        return maxR - minR <= spread && maxG - minG <= spread && maxB - minB <= spread
    }

    /**
     * 3.2.2: tells a load that put another page in the tab from one that left its page there, from
     * what the engine reports of a tab in their order. A page that takes the tab over reports its
     * address after its load started: the first address after a start is that page's. A load that
     * never shows a page (a link that turns into a download, a load stopped early, an answer without
     * a page) starts and stops without an address, and the page that was there stays. An address
     * without a start before it is the same page moving within itself (a #place, a site that swaps
     * its content), as is every further address of a page while it still loads.
     */
    class PageChange {
        private var started = false

        /** The engine says a load started. */
        fun onPageStart() {
            started = true
        }

        /** The engine reports an address: true when it is another page taking the tab over. */
        fun onAddress(): Boolean {
            val taken = started
            started = false
            return taken
        }

        /** The engine says the load is over. */
        fun onPageStop() {
            started = false
        }
    }
}

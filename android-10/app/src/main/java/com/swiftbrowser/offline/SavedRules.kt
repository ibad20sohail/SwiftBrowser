package com.swiftbrowser.offline

import com.swiftbrowser.core.SearchEngine
import com.swiftbrowser.core.UrlUtils

/**
 * 3.4.0: a page saved to read offline. [url]: where it was when it was saved; [asked]: the address it was
 * asked for by, when the site led on from there (a home page shortcut's); [ahead]: saved by Swift
 * itself (Save pages ahead), not by the user.
 */
data class SavedPage(
    val id: Long,
    val profileId: Long,
    val url: String,
    val asked: String?,
    val title: String,
    val time: Long,
    val size: Long,
    val ahead: Boolean,
)

/**
 * 3.4.0: which saved page stands for an address, which ones go by themselves and when pages may be
 * saved ahead. Plain Kotlin, so the PC's tests check it.
 *
 * What the user saved never goes by itself; what Swift saved ahead goes after a week, past its room
 * (the oldest first), and all of it when the phone is nearly full.
 */
object SavedRules {
    private const val DAY = 24L * 3600 * 1000
    const val AHEAD_KEPT_MS = 7 * DAY
    const val AHEAD_BYTES = 300L * 1024 * 1024
    const val LOW_SPACE = 300L * 1024 * 1024

    /** A home page site's copy is made again once a day, and the news looked at four times a day. */
    const val SITE_AGAIN_MS = DAY
    const val NEWS_AGAIN_MS = 6L * 3600 * 1000
    const val NEWS_STORIES = 10

    /** A page with fewer letters than this isn't worth keeping ahead (a sign-in page, an app that needs its scripts). */
    const val AHEAD_LETTERS = 400

    /** One address for the same page: without "https://", "www.", the "#part" and the slash at its end. */
    fun key(url: String): String {
        val plain = UrlUtils.stripFragment(url.trim()).replaceFirst(Regex("^https?://", RegexOption.IGNORE_CASE), "")
        val host = plain.substringBefore('/').substringBefore('?').lowercase().removePrefix("www.")
        val rest = plain.substring(plain.substringBefore('/').substringBefore('?').length)
        return host + rest.trimEnd('/')
    }

    fun covers(page: SavedPage, url: String): Boolean {
        val k = key(url)
        return key(page.url) == k || (page.asked != null && key(page.asked) == k)
    }

    /** A search engine's front page: nothing to read, and it can't search without a connection. */
    fun isSearchHome(url: String): Boolean = !key(url).contains('/') && !key(url).contains('?') && SearchEngine.ofHost(key(url)) != null

    /** The newest copy of [url] in a profile. */
    fun find(pages: List<SavedPage>, profileId: Long, url: String?): SavedPage? {
        if (!UrlUtils.isHttp(url)) return null
        return pages.filter { it.profileId == profileId && covers(it, url!!) }.maxByOrNull { it.time }
    }

    /** The copies [new] takes the place of: older ones of the same page (one saved ahead never replaces the user's own). */
    fun replacedBy(pages: List<SavedPage>, new: SavedPage): Set<Long> =
        pages.filter { it.id != new.id && it.profileId == new.profileId && (it.ahead || !new.ahead) && (covers(it, new.url) || (new.asked != null && covers(it, new.asked))) }
            .map { it.id }.toSet()

    /** The copies saved ahead that go now; [free]: the phone's free space (-1: not known). */
    fun toDelete(pages: List<SavedPage>, now: Long, free: Long): Set<Long> {
        val ahead = pages.filter { it.ahead }
        if (free in 0 until LOW_SPACE) return ahead.map { it.id }.toSet()
        val gone = HashSet<Long>()
        // A time to come (the phone's clock was wrong) counts as old too.
        ahead.filter { now - it.time > AHEAD_KEPT_MS || it.time - now > DAY }.forEach { gone += it.id }
        var room = AHEAD_BYTES
        for (p in ahead.filter { it.id !in gone }.sortedByDescending { it.time }) {
            room -= p.size
            if (room < 0) gone += p.id
        }
        return gone
    }

    /** What the phone and Swift are doing, for whether a page may be saved ahead now. */
    data class Now(
        val on: Boolean,
        val online: Boolean,
        /** Mobile data, or a Wi-Fi that costs data. */
        val metered: Boolean,
        val dataSaver: Boolean,
        val batterySaver: Boolean,
        /** Pages wait for the VPN, or for the ad blocker. */
        val held: Boolean,
        /** The open page loads, or something plays. */
        val busy: Boolean,
        /** Since the last touch (ms). */
        val quietFor: Long,
        val free: Long,
    )

    /** How long nobody touches the screen before Swift saves a page. */
    const val QUIET_MS = 8_000L

    fun maySave(n: Now): Boolean = n.on && n.online && !n.metered && !n.dataSaver && !n.batterySaver && !n.held && !n.busy &&
        n.quietFor >= QUIET_MS && (n.free < 0 || n.free >= LOW_SPACE)

    /** The next address to save ahead of [sites] (the home page's) and [stories]; [skip]: those that didn't work lately. */
    fun next(pages: List<SavedPage>, profileId: Long, sites: List<String>, stories: List<String>, skip: Set<String>, now: Long): String? {
        val site = sites.firstOrNull { u ->
            val copy = find(pages, profileId, u)
            UrlUtils.isHttp(u) && !isSearchHome(u) && key(u) !in skip && (copy == null || (copy.ahead && now - copy.time > SITE_AGAIN_MS))
        }
        return site ?: stories.take(NEWS_STORIES).firstOrNull { UrlUtils.isHttp(it) && key(it) !in skip && find(pages, profileId, it) == null }
    }
}

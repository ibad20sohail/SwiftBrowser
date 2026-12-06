package com.swiftbrowser.engine

import com.swiftbrowser.core.SiteSettings.Notifications
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.tabs.TabRules
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission

/**
 * 3.2.0: the decisions about sites' notifications (SiteNotifications, and the question a site asks
 * in TabDelegates). Plain Kotlin, so the PC's tests check them.
 */
object NotificationRules {
    /** What a site asking to send notifications gets: a yes, a no, the question, or "not now" (nothing is kept). */
    enum class Answer { ALLOW, BLOCK, ASK, NOT_NOW }

    /**
     * The answer for a site with [choice] in Site settings (null: a page without a site, a file say,
     * which can't keep one). [mayAsk]: sites may ask at all (Settings); off, a site that isn't
     * allowed already hears "not now". Incognito tabs are always refused.
     */
    fun answer(mayAsk: Boolean, choice: Notifications?, incognito: Boolean): Answer = when {
        incognito || choice == null || choice == Notifications.BLOCK -> Answer.BLOCK
        choice == Notifications.ALLOW -> Answer.ALLOW
        mayAsk -> Answer.ASK
        else -> Answer.NOT_NOW
    }

    /**
     * What the engine is to keep for a site with [choice] (GeckoView's values): the Allow, the
     * Block, or nothing, so that the site's pages read that they may ask.
     */
    fun engineValue(choice: Notifications): Int = when (choice) {
        Notifications.ALLOW -> ContentPermission.VALUE_ALLOW
        Notifications.BLOCK -> ContentPermission.VALUE_DENY
        Notifications.ASK -> ContentPermission.VALUE_PROMPT
    }

    /** A notification shows only for a site the user allowed, and never from an incognito tab. */
    fun shows(choice: Notifications?, incognito: Boolean): Boolean = !incognito && choice == Notifications.ALLOW

    /**
     * Android's number for the notification the engine names [tag] (one name per site and tag the
     * site gave, or per notification without a tag): the same in every run of Swift, so a newer
     * notification of that name takes the older one's place.
     */
    fun androidId(tag: String): Int = tag.hashCode()

    /**
     * The site a notification or a question is from: of the page's address ([source]) or, without
     * one, of the origin the engine gives ("https://example.com", at times with "^…" after it).
     * Null when it isn't a website's (a file's, an extension's): those never ask and never show.
     */
    fun siteOf(source: String?, origin: String? = null): String? {
        val url = source?.takeIf { it.isNotBlank() } ?: origin?.substringBefore('^') ?: return null
        if (!UrlUtils.isHttp(url)) return null
        return UrlUtils.plainHost(url)?.let { UrlUtils.siteOfHost(it) }
    }

    /**
     * What a tap on a notification from [source] shows: the tab on that very page, else the tab
     * used last that has the site open ([tabs]: each open tab's address and when it was last used),
     * else [source] itself, which opens in a new tab. The site by its full name here: a notification
     * from mail.example.com doesn't bring up a tab on shop.example.com.
     */
    fun addressToShow(source: String, tabs: List<Pair<String, Long>>): String {
        val host = UrlUtils.plainHost(source) ?: return source
        val there = tabs.filter { UrlUtils.isHttp(it.first) && UrlUtils.plainHost(it.first) == host }
        return (there.firstOrNull { TabRules.sameAddress(it.first, source) } ?: there.maxByOrNull { it.second })?.first ?: source
    }
}

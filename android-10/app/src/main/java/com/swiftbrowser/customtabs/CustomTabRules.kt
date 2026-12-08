package com.swiftbrowser.customtabs

import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.ui.BarTones

/**
 * 3.2.1: the decisions of the small window Swift shows over another app that opens a link "in a
 * custom tab" (LinkActivity, CustomTabActivity). Kept free of Android, so they are tested on the PC
 * (CustomTabRulesTest).
 */
object CustomTabRules {
    /** Where a link another app hands Swift opens. */
    enum class Opens { SMALL_WINDOW, BROWSER }

    /**
     * [asked]: the app asked for a small window over it (its link came with a Custom Tabs session);
     * [setting]: "Open links from other apps in a small window" (Settings → Browsing & tabs);
     * [address]: what it wants opened. Only web pages get the small window: everything else goes to
     * the browser, which decides as it always did.
     */
    fun opens(asked: Boolean, setting: Boolean, address: String?): Opens =
        if (asked && setting && UrlUtils.isHttp(address)) Opens.SMALL_WINDOW else Opens.BROWSER

    /**
     * The app that opened a screen, from the referrer Android hands that screen
     * ("android-app://com.example.mail"), or null when it says something else. Only used to let that
     * app's own links lead back to it (see [mayAskForApp]): an app that names another here gains
     * nothing it couldn't do itself.
     */
    fun callerOf(referrer: String?): String? =
        referrer?.takeIf { it.startsWith(APP_SCHEME) }?.substring(APP_SCHEME.length)?.substringBefore('/')?.takeIf { it.isNotBlank() }

    private const val APP_SCHEME = "android-app://"

    /**
     * The bar's colour from the one the app asked for ([asked]; null: it asked for none), or null for
     * Swift's own. An app's colour is treated as a website's is in the address bar (BarTones.forBar):
     * always solid, and in the dark look ([dark]) only when it is dark enough for a dark bar (a light
     * one would glare at night).
     */
    fun barColour(asked: Int?, dark: Boolean): Int? {
        val solid = (asked ?: return null) or 0xFF000000.toInt()
        return BarTones.forBar(solid, solid, dark)
    }

    /** What stands before the site's name in the bar. */
    enum class Mark { SECURE, NOT_SECURE, PLAIN }

    /**
     * The open lock on a site opened over plain http, as in the address bar. A lock only on an https
     * page the engine says is [secure]: one that is still loading, or failed to load, has neither (it
     * isn't "not secure", but nothing vouches for it yet).
     */
    fun mark(secure: Boolean, address: String?): Mark = when (UrlUtils.scheme(address)) {
        "http" -> Mark.NOT_SECURE
        "https" -> if (secure) Mark.SECURE else Mark.PLAIN
        else -> Mark.PLAIN
    }

    /**
     * Whether a page's link to another app (intent:, market:, tel:, mailto: and the like) may ask to
     * open it. As in a tab (NavPolicy.mayAskForApp): 3.2.5: only after a tap ([tapped]) at every
     * ad-blocking level (a link followed without one is a page's trick), never while the window
     * already asks ([asking]). And when it leads back to the app the window is over ([backToCaller]):
     * a sign-in that hands back to its app does so by itself, without a tap.
     */
    fun mayAskForApp(tapped: Boolean, backToCaller: Boolean, asking: Boolean = false): Boolean =
        !asking && (tapped || backToCaller)
}

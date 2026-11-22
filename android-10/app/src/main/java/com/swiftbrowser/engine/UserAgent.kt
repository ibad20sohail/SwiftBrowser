package com.swiftbrowser.engine

import org.mozilla.geckoview.GeckoSession

/**
 * 3.0: what pages are told the browser is: the engine's own words, for the mobile and the desktop
 * version of sites alike. (Swift for Android 7, whose engine is the last Firefox made for it, tells
 * pages a newer Firefox, as some sites turn old versions away; this engine is a current Firefox.)
 */
object UserAgent {
    private val PHONE = Regex("Android \\d.+?; [a-zA-Z]+")
    private val GECKO = Regex("Gecko/[0-9.]+")

    /** The desktop version of a phone's user agent, made the way the engine makes it (GeckoViewSettings). */
    fun desktopOf(mobile: String): String = GECKO.replace(PHONE.replace(mobile, "X11; Linux x86_64"), "Gecko/20100101")

    /** What a tab sends instead of the engine's own. */
    fun overrideFor(desktop: Boolean): String = forTab(desktop)

    /** What a tab's pages are told (3.0.1): for the videos and downloads Swift fetches for it. */
    fun forTab(desktop: Boolean): String = if (desktop) desktopOf(mobile) else mobile

    /** The phone's user agent, for Swift's own downloads (news, pictures) and players. */
    val mobile: String
        get() = GeckoSession.getDefaultUserAgent()
}

package com.swiftbrowser.engine

import com.swiftbrowser.adblock.AdBlock
import com.swiftbrowser.adblock.AdLevel
import com.swiftbrowser.core.L

/**
 * 3.2.5: while a page waits for the ad blocker as Swift starts, the engine looks up its site's name
 * and opens a secure connection to it ahead (GeckoWebExecutor.speculativeConnect), so the page starts
 * sooner once the filters are ready. Nothing is asked of the site meanwhile: no request is sent, so
 * nothing of the page comes in unfiltered.
 */
object Preconnect {
    /**
     * Whether to connect ahead to [url]'s site: a web address, the ad blocker not ready yet (otherwise
     * the page loads now anyway), not from an incognito tab (its connections are kept apart from
     * normal tabs'), and not while the VPN holds pages back ([networkBlocked]).
     */
    fun wanted(url: String?, incognito: Boolean, adReady: Boolean, networkBlocked: Boolean): Boolean {
        if (url == null || adReady || incognito || networkBlocked) return false
        val scheme = url.substringBefore("://", "").lowercase()
        if (scheme != "https" && scheme != "http") return false
        val host = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
        return host.isNotBlank()
    }

    /** Main thread: connects ahead to [url]'s site when [wanted]. */
    fun warm(url: String?, incognito: Boolean) {
        val ready = AdBlock.ready || AdBlock.global == AdLevel.OFF
        if (url == null || !wanted(url, incognito, ready, Engine.networkBlocked)) return
        try {
            Engine.executor.speculativeConnect(url)
            L.d("Connecting ahead to a waiting page's site")
        } catch (e: Exception) {
            L.w("Couldn't connect ahead (${e.javaClass.simpleName})")
        }
    }
}

package com.swiftbrowser.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreconnectTest {
    @Test
    fun aWebPageWaitingForTheAdBlockerIsConnectedAhead() {
        assertTrue(Preconnect.wanted("https://example.com/news?id=1", incognito = false, adReady = false, networkBlocked = false))
        assertTrue(Preconnect.wanted("HTTP://Example.com", incognito = false, adReady = false, networkBlocked = false))
    }

    @Test
    fun notOnceTheAdBlockerIsReadyNorFromIncognitoNorWhileTheVpnHoldsPagesBack() {
        assertFalse(Preconnect.wanted("https://example.com/", incognito = false, adReady = true, networkBlocked = false))
        assertFalse(Preconnect.wanted("https://example.com/", incognito = true, adReady = false, networkBlocked = false))
        assertFalse(Preconnect.wanted("https://example.com/", incognito = false, adReady = false, networkBlocked = true))
    }

    @Test
    fun onlyWebAddressesWithASite() {
        for (url in listOf(null, "about:blank", "moz-extension://1234/document-blocked.html", "file:///sdcard/a.html", "https://", "https:///path", "data:text/html,hi")) {
            assertFalse(url ?: "null", Preconnect.wanted(url, incognito = false, adReady = false, networkBlocked = false))
        }
    }
}

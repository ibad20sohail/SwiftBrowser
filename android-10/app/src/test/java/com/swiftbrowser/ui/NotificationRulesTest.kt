package com.swiftbrowser.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.2: Swift asks about notifications once, at a download, from a screen in front (NotificationRules). */
class NotificationRulesTest {
    private fun asks(sdk: Int = 34, allowed: Boolean = false, askedBefore: Boolean = false, inFront: Boolean = true) =
        NotificationRules.asksNow(sdk, allowed, askedBefore, inFront)

    @Test
    fun theFirstDownloadAsks() {
        assertTrue(asks())
        // Android 13 is the first that asks.
        assertTrue(asks(sdk = 33))
    }

    @Test
    fun olderAndroidsShowNotificationsWithoutAsking() {
        for (sdk in 29..32) assertFalse("Android SDK $sdk", asks(sdk = sdk))
    }

    @Test
    fun nothingIsAskedOnceNotificationsAreAllowed() {
        assertFalse(asks(allowed = true))
        assertFalse(asks(allowed = true, askedBefore = true))
    }

    @Test
    fun askedOnlyOnce() {
        // Whatever the answer was: after a "no", Android's settings are the place to change it.
        assertFalse(asks(askedBefore = true))
    }

    @Test
    fun onlyFromAScreenInFront() {
        // A download that starts while Swift's screen is behind another one doesn't ask (the next one does).
        assertFalse(asks(inFront = false))
        assertFalse(asks(sdk = 33, inFront = false))
    }
}

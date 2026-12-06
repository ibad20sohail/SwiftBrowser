package com.swiftbrowser.customtabs

import com.swiftbrowser.adblock.AdLevel
import com.swiftbrowser.core.BackupSettings
import com.swiftbrowser.customtabs.CustomTabRules.Mark
import com.swiftbrowser.customtabs.CustomTabRules.Opens
import com.swiftbrowser.ui.BarColours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.0: the small window over another app (Custom Tabs): where a link opens, its bar, links to apps. */
class CustomTabRulesTest {
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val page = "https://example.com/article?id=1"

    @Test
    fun anAppThatAsksGetsTheSmallWindow() {
        assertEquals(Opens.SMALL_WINDOW, CustomTabRules.opens(asked = true, setting = true, address = page))
        assertEquals(Opens.SMALL_WINDOW, CustomTabRules.opens(asked = true, setting = true, address = "HTTP://example.com"))
    }

    @Test
    fun aPlainLinkGoesToTheBrowserAsBefore() {
        assertEquals(Opens.BROWSER, CustomTabRules.opens(asked = false, setting = true, address = page))
        assertEquals(Opens.BROWSER, CustomTabRules.opens(asked = false, setting = false, address = page))
    }

    @Test
    fun withTheSettingOffEveryLinkGoesToTheBrowser() {
        assertEquals(Opens.BROWSER, CustomTabRules.opens(asked = true, setting = false, address = page))
    }

    @Test
    fun onlyWebPagesGetTheSmallWindow() {
        for (address in listOf(null, "", "content://com.example/file", "file:///sdcard/a.html", "javascript:alert(1)", "intent://x#Intent;end", "about:blank")) {
            assertEquals(address, Opens.BROWSER, CustomTabRules.opens(asked = true, setting = true, address = address))
        }
    }

    @Test
    fun theAppThatOpenedTheWindow() {
        assertEquals("com.google.android.gm", CustomTabRules.callerOf("android-app://com.google.android.gm"))
        assertEquals("com.example", CustomTabRules.callerOf("android-app://com.example/https/example.com/page"))
        assertNull(CustomTabRules.callerOf(null))
        assertNull(CustomTabRules.callerOf(""))
        assertNull(CustomTabRules.callerOf("android-app://"))
        assertNull(CustomTabRules.callerOf("https://www.google.com/"))
    }

    @Test
    fun anAppsColourIsUsedInTheLightLook() {
        assertEquals(white, CustomTabRules.barColour(white, dark = false))
        assertEquals(black, CustomTabRules.barColour(black, dark = false))
        assertEquals(0xFFD32F2F.toInt(), CustomTabRules.barColour(0xFFD32F2F.toInt(), dark = false))
    }

    @Test
    fun theBarIsAlwaysSolid() {
        // As apps send it through Android's own builder; one that is see-through all the same counts as solid.
        assertEquals(0xFFD32F2F.toInt(), CustomTabRules.barColour(0x80D32F2F.toInt(), dark = false))
        assertEquals(black, CustomTabRules.barColour(0, dark = true))
    }

    @Test
    fun inTheDarkLookOnlyADarkColour() {
        assertEquals(black, CustomTabRules.barColour(black, dark = true))
        assertEquals(0xFF1F1F1F.toInt(), CustomTabRules.barColour(0xFF1F1F1F.toInt(), dark = true))
        // A light bar would glare at night: Swift keeps its own.
        assertNull(CustomTabRules.barColour(white, dark = true))
        assertNull(CustomTabRules.barColour(0xFFFFC107.toInt(), dark = true))
    }

    @Test
    fun noColourAskedForMeansSwiftsOwn() {
        assertNull(CustomTabRules.barColour(null, dark = false))
        assertNull(CustomTabRules.barColour(null, dark = true))
    }

    @Test
    fun textAndIconsReadOnTheAppsColour() {
        val accent = 0xFF1B66E4.toInt()
        val danger = 0xFFB3261E.toInt()
        // Dark text and icons on a light bar, light ones on a dark bar.
        assertFalse(BarColours.forSite(CustomTabRules.barColour(white, dark = false)!!, accent, danger).dark)
        assertTrue(BarColours.forSite(CustomTabRules.barColour(black, dark = false)!!, accent, danger).dark)
        assertTrue(BarColours.forSite(CustomTabRules.barColour(0xFF0B57D0.toInt(), dark = false)!!, accent, danger).dark)
        assertFalse(BarColours.forSite(CustomTabRules.barColour(0xFFFFEB3B.toInt(), dark = false)!!, accent, danger).dark)
    }

    @Test
    fun aLockOnlyOnASecurePage() {
        assertEquals(Mark.SECURE, CustomTabRules.mark(secure = true, address = page))
        // Still loading, or failed to load: not a lock, but not "not secure" either.
        assertEquals(Mark.PLAIN, CustomTabRules.mark(secure = false, address = page))
        assertEquals(Mark.PLAIN, CustomTabRules.mark(secure = false, address = "about:blank"))
        assertEquals(Mark.PLAIN, CustomTabRules.mark(secure = false, address = null))
        // Swift's own pages (a "page blocked" screen) aren't a site's secure connection.
        assertEquals(Mark.PLAIN, CustomTabRules.mark(secure = true, address = "moz-extension://abc/document-blocked.html"))
    }

    @Test
    fun plainHttpIsNotSecure() {
        assertEquals(Mark.NOT_SECURE, CustomTabRules.mark(secure = false, address = "http://example.com/"))
        assertEquals(Mark.NOT_SECURE, CustomTabRules.mark(secure = false, address = "HTTP://example.com/"))
        // The lock of the page before never stays on it.
        assertEquals(Mark.NOT_SECURE, CustomTabRules.mark(secure = true, address = "http://example.com/"))
    }

    @Test
    fun aTappedLinkMayAskForItsApp() {
        for (level in AdLevel.entries) assertTrue(level.name, CustomTabRules.mayAskForApp(tapped = true, level = level, backToCaller = false))
    }

    @Test
    fun withoutATapOnlyBelowHigh() {
        assertTrue(CustomTabRules.mayAskForApp(tapped = false, level = AdLevel.OFF, backToCaller = false))
        assertTrue(CustomTabRules.mayAskForApp(tapped = false, level = AdLevel.BALANCED, backToCaller = false))
        assertFalse(CustomTabRules.mayAskForApp(tapped = false, level = AdLevel.HIGH, backToCaller = false))
        assertFalse(CustomTabRules.mayAskForApp(tapped = false, level = AdLevel.EXTREME, backToCaller = false))
    }

    @Test
    fun aSignInMayAlwaysHandBackToItsApp() {
        for (level in AdLevel.entries) assertTrue(level.name, CustomTabRules.mayAskForApp(tapped = false, level = level, backToCaller = true))
    }

    @Test
    fun theSettingTravelsInABackup() {
        assertEquals(BackupSettings.BOOLEAN to false, BackupSettings.forBackup("custom_tabs", false))
        assertEquals(false, BackupSettings.fromBackup("custom_tabs", BackupSettings.BOOLEAN, false))
    }
}

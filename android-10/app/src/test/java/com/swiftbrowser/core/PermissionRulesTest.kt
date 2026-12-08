package com.swiftbrowser.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission

/** 3.2.5: answers about location, notifications and sound are kept per exact host, and the engine follows them. */
class PermissionRulesTest {
    @Test
    fun anAnswerIsKeptForTheExactHost() {
        assertEquals("maps.example.com", PermissionRules.hostOf("https://maps.example.com/here?x=1"))
        // Someone's own site on a shared platform is never another customer's.
        assertEquals("alice.github.io", PermissionRules.hostOf("https://alice.github.io/"))
        assertEquals("bob.example.co.uk", PermissionRules.hostOf("https://BOB.example.co.uk:8443/a"))
        assertEquals("www.example.com", PermissionRules.hostOf(null, "https://www.example.com^userContextId=2"))
        assertNull(PermissionRules.hostOf("moz-extension://1234/reader/view.html"))
        assertNull(PermissionRules.hostOf("file:///sdcard/page.html"))
        assertNull(PermissionRules.hostOf(null))
    }

    @Test
    fun oldAnswersHoldForTheSitesOwnNameAndItsWwwOnly() {
        assertEquals(
            setOf("example.com", "www.example.com", "example.co.uk", "www.example.co.uk", "alice.github.io", "www.alice.github.io"),
            PermissionRules.hostsOfOldSites(setOf("example.com", "example.co.uk", "alice.github.io")),
        )
        // Addresses by number, a name without a dot and one with "www." already stay as they are.
        assertEquals(
            setOf("192.168.1.1", "[::1]", "localhost", "www.example.org"),
            PermissionRules.hostsOfOldSites(setOf("192.168.1.1", "[::1]", "localhost", "www.example.org")),
        )
        assertEquals(emptySet<String>(), PermissionRules.hostsOfOldSites(emptySet()))
    }

    @Test
    fun hostsTheEngineHoldsKeepTheirSitesOldAnswer() {
        // Notifications allowed on web.whatsapp.com were kept as whatsapp.com; the engine still holds
        // its Allow, and maps.google.com is open in a tab: both keep their site's answer.
        assertEquals(
            setOf("web.whatsapp.com", "maps.google.com"),
            PermissionRules.adoptedHosts(
                setOf("whatsapp.com", "google.com"),
                listOf("web.whatsapp.com", "maps.google.com", "news.example.org", "whatsapp.com.evil.example", ""),
            ),
        )
        // Someone else's site on a shared platform isn't the platform's.
        assertEquals(emptySet<String>(), PermissionRules.adoptedHosts(setOf("github.io"), listOf("alice.github.io")))
        assertEquals(emptySet<String>(), PermissionRules.adoptedHosts(emptySet(), listOf("web.whatsapp.com")))
    }

    @Test
    fun aRowNamesItsHostsOnlyWhenTheyArentTheSiteItself() {
        assertEquals("", PermissionRules.hostsLabel("example.com", listOf("example.com", "www.example.com")))
        assertEquals(" on maps.example.com", PermissionRules.hostsLabel("example.com", listOf("maps.example.com")))
        assertEquals(" on example.com, mail.example.com", PermissionRules.hostsLabel("example.com", listOf("example.com", "mail.example.com")))
        // Two rows (www. blocked, the site allowed): both named.
        assertEquals(" on www.example.com", PermissionRules.hostsLabel("example.com", listOf("www.example.com"), onlyGroup = false))
        assertEquals(" on example.com", PermissionRules.hostsLabel("example.com", listOf("example.com"), onlyGroup = false))
    }

    @Test
    fun theEngineKeepsOnlyWhatSiteSettingsKeeps() {
        assertEquals(ContentPermission.VALUE_ALLOW, PermissionRules.locationValue(SiteSettings.Location.ALLOW))
        assertEquals(ContentPermission.VALUE_DENY, PermissionRules.locationValue(SiteSettings.Location.BLOCK))
        // Allowed once (not remembered) or never answered: nothing, so the site has to ask again.
        assertEquals(ContentPermission.VALUE_PROMPT, PermissionRules.locationValue(SiteSettings.Location.ASK))
        assertEquals(ContentPermission.VALUE_ALLOW, PermissionRules.autoplayValue(true))
        assertEquals(ContentPermission.VALUE_DENY, PermissionRules.autoplayValue(false))
    }
}

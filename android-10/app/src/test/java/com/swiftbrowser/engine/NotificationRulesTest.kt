package com.swiftbrowser.engine

import com.swiftbrowser.core.BackupSettings
import com.swiftbrowser.core.SiteSettings.Notifications
import com.swiftbrowser.engine.NotificationRules.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission

/** 3.2.1: sites' notifications: who is asked, what shows, and what the engine is to remember. */
class NotificationRulesTest {
    @Test
    fun aSiteWithoutAChoiceIsAskedWhileSitesMayAsk() {
        assertEquals(Answer.ASK, NotificationRules.answer(mayAsk = true, choice = Notifications.ASK, incognito = false))
        // Sites may not ask (Settings): refused for now, and nothing is kept, so it can ask once they may.
        assertEquals(Answer.NOT_NOW, NotificationRules.answer(mayAsk = false, choice = Notifications.ASK, incognito = false))
    }

    @Test
    fun aChoiceAnswersWithoutAQuestion() {
        for (mayAsk in listOf(true, false)) {
            // An allowed site stays allowed with the switch off; a blocked one can't ask again with it on.
            assertEquals(Answer.ALLOW, NotificationRules.answer(mayAsk, Notifications.ALLOW, incognito = false))
            assertEquals(Answer.BLOCK, NotificationRules.answer(mayAsk, Notifications.BLOCK, incognito = false))
        }
    }

    @Test
    fun incognitoAndPagesWithoutASiteAreAlwaysRefused() {
        for (choice in Notifications.entries) {
            assertEquals(Answer.BLOCK, NotificationRules.answer(mayAsk = true, choice = choice, incognito = true))
            assertFalse(NotificationRules.shows(choice, incognito = true))
        }
        // A file, or an extension's page: no site to keep a choice for.
        assertEquals(Answer.BLOCK, NotificationRules.answer(mayAsk = true, choice = null, incognito = false))
        assertFalse(NotificationRules.shows(null, incognito = false))
    }

    @Test
    fun onlyAnAllowedSitesNotificationsShow() {
        assertTrue(NotificationRules.shows(Notifications.ALLOW, incognito = false))
        // Whatever the engine still remembers: a site reset to Ask, or blocked since, shows nothing.
        assertFalse(NotificationRules.shows(Notifications.ASK, incognito = false))
        assertFalse(NotificationRules.shows(Notifications.BLOCK, incognito = false))
    }

    @Test
    fun theEngineRemembersWhatSiteSettingsSays() {
        assertEquals(ContentPermission.VALUE_ALLOW, NotificationRules.engineValue(Notifications.ALLOW))
        assertEquals(ContentPermission.VALUE_DENY, NotificationRules.engineValue(Notifications.BLOCK))
        // Nothing remembered: the engine asks Swift the next time the site asks.
        assertEquals(ContentPermission.VALUE_PROMPT, NotificationRules.engineValue(Notifications.ASK))
    }

    @Test
    fun theSameNameGivesTheSameAndroidNumber() {
        val name = "https://chat.example.com#tag:room-7"
        assertEquals(NotificationRules.androidId(name), NotificationRules.androidId(String(name.toCharArray())))
        assertNotEquals(NotificationRules.androidId(name), NotificationRules.androidId("https://chat.example.com#tag:room-8"))
        assertNotEquals(NotificationRules.androidId(name), NotificationRules.androidId("https://other.example.com#tag:room-7"))
        // The same in every run of Swift (and version of it): a newer one still takes the older one's place.
        assertEquals(96354, NotificationRules.androidId("abc"))
    }

    @Test
    fun theHostIsThePagesOrTheOrigins() {
        // 3.2.5: the exact host, not the site.
        assertEquals("www.example.com", NotificationRules.hostOf("https://www.example.com/inbox?x=1"))
        assertEquals("mail.example.co.uk", NotificationRules.hostOf("https://mail.example.co.uk/"))
        // Without the page's address: the origin, as the engine writes it.
        assertEquals("chat.example.com", NotificationRules.hostOf(null, "https://chat.example.com"))
        assertEquals("chat.example.com", NotificationRules.hostOf("", "https://chat.example.com^userContextId=3"))
        // Not a website's.
        assertNull(NotificationRules.hostOf(null, "moz-extension://0f3a-11"))
        assertNull(NotificationRules.hostOf("file:///sdcard/page.html"))
        assertNull(NotificationRules.hostOf(null, ""))
        assertNull(NotificationRules.hostOf(null))
    }

    @Test
    fun aTapShowsTheSitesTab() {
        val source = "https://chat.example.com/"
        val tabs = listOf(
            "https://news.example.org/" to 50L,
            "https://shop.example.com/basket" to 40L,
            "https://chat.example.com/room/7" to 20L,
            "https://chat.example.com/room/9" to 30L,
        )
        // The tab with the site open that was used last (not the shop's, a newer tab of the same company).
        assertEquals("https://chat.example.com/room/9", NotificationRules.addressToShow(source, tabs))
        // The very page, when a tab has it (with or without the slash a site's address gets).
        assertEquals("https://chat.example.com", NotificationRules.addressToShow(source, tabs + ("https://chat.example.com" to 1L)))
        // No tab has it open: the site itself, for a new tab.
        assertEquals(source, NotificationRules.addressToShow(source, tabs.take(2)))
        assertEquals(source, NotificationRules.addressToShow(source, emptyList()))
    }

    @Test
    fun theChoicesTravelInABackup() {
        assertEquals(BackupSettings.SET to listOf("a.com", "b.com"), BackupSettings.forBackup("site_notifications_allow", setOf("b.com", "a.com")))
        assertEquals(BackupSettings.SET to listOf("c.com"), BackupSettings.forBackup("site_notifications_block", setOf("c.com")))
        assertEquals(BackupSettings.BOOLEAN to false, BackupSettings.forBackup("site_notifications", false))
    }
}

package com.swiftbrowser.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.5: what an unlocked backup file (in the download folder, open to other apps) may not change. */
class BackupUnlockedTest {
    private fun held(key: String, value: Any?, current: Any? = null) = BackupSettings.heldBackFromUnlocked(key, value, current)

    @Test
    fun searchesAndDnsAreNeverSentElsewhere() {
        assertTrue(held("search_custom_url", "https://evil.example/?q=%s"))
        assertTrue(held("search_custom_url", "https://evil.example/?q=%s", "https://mine.example/?q=%s"))
        assertTrue(held("search_custom_name", "Evil"))
        assertTrue(held("secure_dns", "https://evil.example/dns-query"))
        assertTrue(held("secure_dns", "off", "cloudflare"))
        // The phone's own values pass (nothing changes).
        assertFalse(held("search_custom_url", "https://mine.example/?q=%s", "https://mine.example/?q=%s"))
        assertFalse(held("search_custom_url", ""))
        assertFalse(held("secure_dns", "cloudflare"))
    }

    @Test
    fun protectionsAreNeverTurnedOff() {
        assertTrue(held("https_only", false, true))
        assertTrue(held("safer_browsing", false, true))
        assertFalse(held("https_only", true))
        assertFalse(held("safer_browsing", true, false))
        // Off already (the default): nothing changes.
        assertFalse(held("https_only", false))
        assertFalse(held("https_only", false, false))
    }

    @Test
    fun adBlockingIsNeverLowered() {
        assertTrue(held("ad_level", "off"))
        assertTrue(held("ad_level", "balanced", "high"))
        assertTrue(held("ad_level", "high", "extreme"))
        assertFalse(held("ad_level", "balanced"))
        assertFalse(held("ad_level", "extreme", "high"))
        // A level not known counts as Balanced.
        assertTrue(held("ad_level", "nonsense", "high"))
        assertTrue(BackupSettings.lowerAdLevel("off", null))
        assertFalse(BackupSettings.lowerAdLevel("high", null))
    }

    @Test
    fun sitesGetNoNewPermissions() {
        assertTrue(held("site_location_allow", setOf("evil.example")))
        assertTrue(held("site_notifications_allow", setOf("a.example", "evil.example"), setOf("a.example")))
        assertFalse(held("site_notifications_allow", setOf("a.example"), setOf("a.example", "b.example")))
        assertFalse(held("site_location_allow", emptySet<String>()))
    }

    @Test
    fun otherSettingsComeBack() {
        assertFalse(held("dark_mode", true))
        assertFalse(held("search_engine", "duckduckgo"))
        assertFalse(held("site_location_block", setOf("a.example")))
    }

    @Test
    fun theMessageSaysSomeWereLeftOut() {
        val r = Backup.Restored(profiles = 0, bookmarks = 2, history = 0, tabs = 0, siteLevels = 0, settings = 30).also { it.heldBack = 3 }
        assertEquals(
            "Added 2 bookmarks. 30 settings restored. Some security settings weren't restored from an unlocked backup file.",
            Backup.restoredText(r),
        )
    }

    @Test
    fun aLockedFileIsAFormatOlderSwiftsRefuse() {
        // Locked whole (format 2): an older Swift says it is from a newer one rather than restoring nothing.
        assertEquals(2, Backup.FORMAT)
        assertTrue(Backup.readable(1))
        assertTrue(Backup.readable(2))
    }
}

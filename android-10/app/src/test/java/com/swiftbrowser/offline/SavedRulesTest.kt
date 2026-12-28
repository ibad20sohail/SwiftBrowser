package com.swiftbrowser.offline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.4.0: pages saved for offline: which copy stands for an address, what goes by itself, and when pages are saved ahead. */
class SavedRulesTest {
    private val day = 24L * 3600 * 1000
    private val mb = 1024L * 1024
    private val now = 1_000 * day

    private fun page(id: Long, url: String, age: Long = 0, size: Long = mb, ahead: Boolean = false, asked: String? = null, profile: Long = 1) =
        SavedPage(id, profile, url, asked, "t$id", now - age, size, ahead)

    @Test
    fun anAddressIsTheSamePageHoweverItIsWritten() {
        for (same in listOf("https://www.bbc.com/news", "http://bbc.com/news/", "https://BBC.com/news#top")) {
            assertEquals("bbc.com/news", SavedRules.key(same))
        }
        assertEquals("bbc.com", SavedRules.key("https://www.bbc.com/"))
        assertEquals("a.com?q=1", SavedRules.key("https://a.com?q=1"))
        assertEquals("a.com/X", SavedRules.key("https://a.com/X"))
    }

    @Test
    fun theNewestCopyOfTheProfileIsFoundAlsoByTheAddressAskedFor() {
        val pages = listOf(
            page(1, "https://a.com/x", age = day), page(2, "https://a.com/x"), page(3, "https://a.com/x", profile = 2),
            page(4, "https://www.b.com/en/home", asked = "https://b.com/"),
        )
        assertEquals(2L, SavedRules.find(pages, 1, "http://www.a.com/x#y")?.id)
        assertEquals(4L, SavedRules.find(pages, 1, "https://b.com/")?.id)
        assertNull(SavedRules.find(pages, 1, "https://a.com/y"))
        assertNull(SavedRules.find(pages, 1, "about:blank"))
        assertNull(SavedRules.find(pages, 1, null))
    }

    @Test
    fun aNewCopyReplacesTheOldButNeverTheUsersOwnWithOneSavedAhead() {
        val pages = listOf(page(1, "https://a.com/"), page(2, "https://a.com/", ahead = true), page(3, "https://b.com/"))
        assertEquals(setOf(1L, 2L), SavedRules.replacedBy(pages, page(9, "https://a.com/")))
        assertEquals(setOf(2L), SavedRules.replacedBy(pages, page(9, "https://a.com/", ahead = true)))
        assertEquals(setOf(2L), SavedRules.replacedBy(pages, page(9, "https://a.com/en", ahead = true, asked = "https://a.com/")))
    }

    @Test
    fun theUsersOwnPagesNeverGoByThemselves() {
        val own = listOf(page(1, "https://a.com/", age = 900 * day, size = 900 * mb))
        assertEquals(emptySet<Long>(), SavedRules.toDelete(own, now, free = 0))
    }

    @Test
    fun whatWasSavedAheadGoesAfterAWeekPastItsRoomOrOnAFullPhone() {
        val pages = listOf(
            page(1, "https://a.com/", age = 8 * day, ahead = true), page(2, "https://b.com/", age = 6 * day, ahead = true),
            page(3, "https://c.com/", age = 99 * day),
        )
        assertEquals(setOf(1L), SavedRules.toDelete(pages, now, free = 5_000 * mb))
        assertEquals(setOf(1L), SavedRules.toDelete(pages, now, free = -1))
        assertEquals(setOf(1L, 2L), SavedRules.toDelete(pages, now, free = 299 * mb))
        val big = (1L..4L).map { page(it, "https://s$it.com/", age = it * 3600_000, size = 100 * mb, ahead = true) }
        assertEquals(setOf(4L), SavedRules.toDelete(big, now, free = 5_000 * mb))
    }

    @Test
    fun pagesAreSavedAheadOnlyOnAQuietPhoneOnWifi() {
        val good = SavedRules.Now(true, true, false, false, false, false, false, SavedRules.QUIET_MS, 5_000 * mb)
        assertTrue(SavedRules.maySave(good))
        assertTrue(SavedRules.maySave(good.copy(free = -1)))
        for (bad in listOf(
            good.copy(on = false), good.copy(online = false), good.copy(metered = true), good.copy(dataSaver = true),
            good.copy(batterySaver = true), good.copy(held = true), good.copy(busy = true), good.copy(quietFor = 1_000), good.copy(free = 100 * mb),
        )) assertFalse(bad.toString(), SavedRules.maySave(bad))
    }

    @Test
    fun sitesComeFirstThenTheTopStoriesEachOnce() {
        val sites = listOf("https://a.com/", "https://b.com/")
        val stories = (1..12).map { "https://news.com/$it" }
        fun next(pages: List<SavedPage>, skip: Set<String> = emptySet()) = SavedRules.next(pages, 1, sites, stories, skip, now)
        assertEquals("https://a.com/", next(emptyList()))
        val both = listOf(page(1, "https://a.com/", ahead = true), page(2, "https://b.com/", age = 2 * day))
        // The user's own copy is theirs, however old.
        assertEquals("https://news.com/1", next(both))
        assertEquals("https://news.com/2", next(both, setOf("news.com/1")))
        assertEquals("https://a.com/", next(listOf(page(1, "https://a.com/", age = 2 * day, ahead = true))))
        val all = both + (1L..10L).map { page(10 + it, "https://news.com/$it", ahead = true) }
        assertNull(next(all))
    }

    @Test
    fun aSearchEnginesFrontPageIsNotSavedAhead() {
        for (u in listOf("https://www.google.com/", "https://google.com.pk", "https://duckduckgo.com/", "https://www.bing.com")) assertTrue(u, SavedRules.isSearchHome(u))
        for (u in listOf("https://www.google.com/chrome/", "https://news.google.com/", "https://example.com/", "https://google.example.com/")) assertFalse(u, SavedRules.isSearchHome(u))
        assertEquals("https://a.com/", SavedRules.next(emptyList(), 1, listOf("https://www.google.com/", "https://a.com/"), emptyList(), emptySet(), now))
    }
}

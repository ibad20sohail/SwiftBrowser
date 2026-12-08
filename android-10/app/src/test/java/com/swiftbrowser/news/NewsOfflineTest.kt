package com.swiftbrowser.news

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsOfflineTest {
    @Test
    fun withoutAConnectionTheKeptStoriesStayWithOfflineSaid() {
        assertEquals(NewsOffline.After.KEPT_OFFLINE, NewsOffline.after(fetched = null, shown = 12))
    }

    @Test
    fun withNothingKeptTheConnectionMessageShows() {
        assertEquals(NewsOffline.After.NOTHING_KEPT, NewsOffline.after(fetched = null, shown = 0))
    }

    @Test
    fun aRefreshThatWorkedShowsItsStoriesOrSaysThereAreNone() {
        assertEquals(NewsOffline.After.STORIES, NewsOffline.after(fetched = 30, shown = 12))
        assertEquals(NewsOffline.After.STORIES, NewsOffline.after(fetched = 30, shown = 0))
        assertEquals(NewsOffline.After.NONE_THERE, NewsOffline.after(fetched = 0, shown = 12))
    }

    @Test
    fun withDataSaverOnlyKeptPicturesShow() {
        assertTrue(NewsOffline.showPicture(hasImage = true, failedBefore = false, dataSaver = true) { true })
        assertFalse(NewsOffline.showPicture(hasImage = true, failedBefore = false, dataSaver = true) { false })
        // Without Data saver the kept copy isn't even looked for.
        assertTrue(NewsOffline.showPicture(hasImage = true, failedBefore = false, dataSaver = false) { error("not asked") })
        assertFalse(NewsOffline.showPicture(hasImage = true, failedBefore = true, dataSaver = false) { true })
        assertFalse(NewsOffline.showPicture(hasImage = false, failedBefore = false, dataSaver = true) { true })
    }

    @Test
    fun aPictureKeptOffTheNetworkByDataSaverHasNotFailed() {
        assertFalse(NewsOffline.countsAsFailed(dataSaver = true))
        assertTrue(NewsOffline.countsAsFailed(dataSaver = false))
    }

    @Test
    fun aPictureIsKeptPerAddressAndSize() {
        val a = NewsOffline.pictureName("https://news.example/p.jpg", 640, 360)
        assertEquals(a, NewsOffline.pictureName("https://news.example/p.jpg", 640, 360))
        assertNotEquals(a, NewsOffline.pictureName("https://news.example/p.jpg", 189, 189))
        assertNotEquals(a, NewsOffline.pictureName("https://news.example/q.jpg", 640, 360))
        // A plain file name, whatever the address holds.
        assertTrue(a.matches(Regex("[0-9a-f]{40}\\.img")))
    }

    @Test
    fun picturesUnusedForAWeekGoThenTheLeastUsedPastTheirRoom() {
        val day = 24L * 3600 * 1000
        val now = 100 * day
        val mb = 1024L * 1024
        val files = listOf(
            Triple("old", 10_000L, now - 8 * day),
            Triple("a", 3 * mb, now - 5 * day),
            Triple("b", 3 * mb, now - 4 * day),
            Triple("c", 3 * mb, now - 2 * day),
            Triple("today", 3 * mb, now - 1000),
        )
        // 12 MB left after the old one: a then b go (8 MB of room); today's stays whatever happens.
        assertEquals(listOf("old", "a", "b"), NewsOffline.picturesToDelete(files, now))
        assertEquals(emptyList<String>(), NewsOffline.picturesToDelete(listOf(Triple("c", mb, now - day * 2)), now))
    }
}

package com.swiftbrowser.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.8: downloads that go on: tries, waiting, open answers, and web pages sent in a file's place. */
class DownloadGoingOnTest {
    private val mb = 1024L * 1024

    @Test
    fun realProgressForgetsLostConnections() {
        assertFalse(DownloadRules.cameOn(mb - 1, 0))
        assertTrue(DownloadRules.cameOn(mb, 0))
        // A site that starts the file over each time never gets past where it was.
        assertFalse(DownloadRules.cameOn(40 * mb, 40 * mb))
    }

    @Test
    fun whatItWaitsFor() {
        assertEquals(Downloads.WAITING_FOR_CONNECTION, DownloadRules.holdsBack(online = false, blocked = false, wifi = true, kept = false))
        assertEquals(Downloads.WAITING_FOR_WIFI, DownloadRules.holdsBack(online = true, blocked = false, wifi = true, kept = false))
        assertNull(DownloadRules.holdsBack(online = true, blocked = false, wifi = false, kept = false))
        assertNull(DownloadRules.holdsBack(online = false, blocked = false, wifi = false, kept = true))
        assertEquals(Downloads.WAITING_FOR_VPN, DownloadRules.holdsBack(online = true, blocked = true, wifi = true, kept = false))
    }

    @Test
    fun openAnswersDontWaitForTheirTurn() {
        assertEquals(listOf(0, 1), DownloadRules.startNow(listOf(false, false, false), running = 0, most = 2))
        assertEquals(listOf(0, 1, 2), DownloadRules.startNow(listOf(true, true, true), running = 0, most = 2))
        assertEquals(listOf(1), DownloadRules.startNow(listOf(false, true), running = 2, most = 2))
        assertEquals(6, DownloadRules.startNow(List(20) { true }, running = 0, most = 2).size)
        assertEquals(emptyList<Int>(), DownloadRules.startNow(List(3) { true }, running = 6, most = 2))
    }

    @Test
    fun aSignInPageIsNotTheFile() {
        assertTrue(DownloadRules.maybePage("text/html; charset=utf-8", null, "application/pdf"))
        assertFalse(DownloadRules.maybePage("text/html", "attachment; filename=a.pdf", "application/pdf"))
        assertFalse(DownloadRules.maybePage("application/pdf", null, "application/pdf"))
        assertFalse(DownloadRules.maybePage("text/html", null, "text/html"))
        assertFalse(DownloadRules.maybePage("text/html", null, null))
        assertTrue(DownloadRules.looksLikePage("\n <!DOCTYPE html><html>".toByteArray()))
        assertTrue(DownloadRules.looksLikePage(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "<html>".toByteArray()))
        assertFalse(DownloadRules.looksLikePage("%PDF-1.7".toByteArray()))
        assertFalse(DownloadRules.looksLikePage(ByteArray(0)))
    }

    @Test
    fun theNotificationShowsWhatDownloads() {
        val order = listOf(
            DownloadRules.shownOrder(Downloads.QUEUED, waiting = true),
            DownloadRules.shownOrder(Downloads.QUEUED, waiting = false),
            DownloadRules.shownOrder(Downloads.RUNNING, waiting = false),
            DownloadRules.shownOrder(Downloads.CONVERTING, waiting = false),
        )
        assertEquals(listOf(3, 2, 0, 1), order)
        assertEquals("Downloading 1 file · 2 waiting", DownloadRules.notificationTitle(1, 3))
        assertEquals("Downloading 2 files", DownloadRules.notificationTitle(2, 2))
        assertEquals("3 downloads waiting", DownloadRules.notificationTitle(0, 3))
    }
}

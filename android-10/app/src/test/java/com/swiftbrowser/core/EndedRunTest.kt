package com.swiftbrowser.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.8: how the last run ended, the sites "you don't visit", and a file's Referer. */
class EndedRunTest {
    @Test
    fun onlyMemoryIsCalledMemory() {
        assertNull(Diagnostics.problemFor(10, 0))
        assertEquals(Diagnostics.Problem.NOT_RESPONDING, Diagnostics.problemFor(6, 0))
        assertEquals(Diagnostics.Problem.CLOSED_BY_ANDROID, Diagnostics.problemFor(3, 0))
        assertEquals(Diagnostics.Problem.CLOSED_BY_ANDROID, Diagnostics.problemFor(2, 9))
        assertEquals(Diagnostics.Problem.CLOSED, Diagnostics.problemFor(2, 15))
        assertEquals(Diagnostics.Problem.CLOSED, Diagnostics.problemFor(13, 0))
        assertNull(Diagnostics.problemFor(16, 0))
    }

    @Test
    fun aSiteTheHistoryForgotIsJudgedByItsFiles() {
        assertFalse(Storage.unused(lastVisit = 10, stored = 900, limit = 100))
        assertFalse(Storage.unused(lastVisit = 200, stored = 10, limit = 100))
        assertFalse(Storage.unused(lastVisit = 0, stored = 900, limit = 100))
        assertTrue(Storage.unused(lastVisit = 0, stored = 10, limit = 100))
        assertFalse(Storage.unused(lastVisit = 0, stored = 0, limit = 100))
    }

    @Test
    fun theRefererSaysAsMuchAsBrowsersDo() {
        assertEquals("https://a.com/x?y=1", UrlUtils.refererFor("https://a.com/x?y=1#z", "https://a.com/f.pdf"))
        assertEquals("https://a.com/", UrlUtils.refererFor("https://me:pw@a.com/x?y=1", "https://b.com/f.pdf"))
        assertEquals("https://a.com", UrlUtils.refererFor("https://a.com#z", "https://a.com/f.pdf"))
        assertNull(UrlUtils.refererFor("https://a.com/x", "http://a.com/f.pdf"))
        assertNull(UrlUtils.refererFor("about:blank", "https://a.com/f.pdf"))
    }
}

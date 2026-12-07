package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.1: the rest of an address after its site, as the address pill shows it (AddressText). */
class AddressTextTest {
    @Test
    fun theRestIsWhatFollowsTheSite() {
        assertEquals("/wiki/Tea", AddressText.rest("https://en.wikipedia.org/wiki/Tea"))
        assertEquals("/wiki/Tea?x=1#top", AddressText.rest("https://en.wikipedia.org/wiki/Tea?x=1#top"))
        assertEquals("/a/b/", AddressText.rest("http://example.com:8080/a/b/"))
        assertEquals("?q=1", AddressText.rest("https://example.com?q=1"))
        assertEquals("#part", AddressText.rest("https://example.com#part"))
        // A name and password before the site are no part of the rest.
        assertEquals("/in", AddressText.rest("https://someone:secret@example.com/in"))
    }

    @Test
    fun aSitesFrontPageHasNoRest() {
        assertEquals("", AddressText.rest("https://example.com"))
        assertEquals("", AddressText.rest("https://example.com/"))
        assertEquals("", AddressText.rest(null))
        assertEquals("", AddressText.rest(""))
        assertEquals("", AddressText.rest("about:blank"))
    }

    @Test
    fun escapesAreRead() {
        assertEquals("/café/α", AddressText.rest("https://example.com/caf%C3%A9/%CE%B1"))
        // A plus stays a plus, and a percent sign that was escaped shows as one.
        assertEquals("/a+b?c=100%", AddressText.rest("https://example.com/a+b?c=100%25"))
    }

    @Test
    fun escapesThatWouldMisleadStayAsTheyAre() {
        // A space, a line break and a tab would break the address apart.
        assertEquals("/a%20b", AddressText.rest("https://example.com/a%20b"))
        assertEquals("/a%0Ab", AddressText.rest("https://example.com/a%0Ab"))
        assertEquals("/a%09b", AddressText.rest("https://example.com/a%09b"))
        // The mark that turns text around ("moc.elgoog" would read "google.com"), and ones that take no room.
        assertEquals("/%E2%80%AEmoc.elgoog", AddressText.rest("https://example.com/%E2%80%AEmoc.elgoog"))
        assertEquals("/a%E2%80%8Bb", AddressText.rest("https://example.com/a%E2%80%8Bb"))
        assertEquals("/a%EF%BB%BFb", AddressText.rest("https://example.com/a%EF%BB%BFb"))
        // A wide space from another alphabet.
        assertEquals("/a%E3%80%80b", AddressText.rest("https://example.com/a%E3%80%80b"))
    }

    @Test
    fun brokenEscapesStayAsTheyAre() {
        assertEquals("/100%", AddressText.rest("https://example.com/100%"))
        assertEquals("/a%zzb", AddressText.rest("https://example.com/a%zzb"))
        // Bytes that are no text (an old page's own alphabet).
        assertEquals("/caf%E9", AddressText.rest("https://example.com/caf%E9"))
    }

    @Test
    fun aVeryLongRestIsCutShort() {
        val long = AddressText.rest("https://example.com/" + "a".repeat(5000))
        assertEquals(AddressText.MAX_REST, long.length)
        assertTrue(long.startsWith("/aaa"))
        // Cut where no escape is cut in two: what is left still reads.
        val escaped = AddressText.rest("https://example.com/" + "%C3%A9".repeat(200))
        assertTrue(escaped.startsWith("/éé"))
        assertFalse('%' in escaped)
        assertTrue(escaped.length <= AddressText.MAX_REST)
    }
}

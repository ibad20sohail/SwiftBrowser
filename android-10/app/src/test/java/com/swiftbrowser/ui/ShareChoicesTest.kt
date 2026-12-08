package com.swiftbrowser.ui

import com.swiftbrowser.ui.ShareChoices.Choice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareChoicesTest {
    private val all = listOf(Choice.COPY, Choice.QR, Choice.INCOGNITO)

    @Test
    fun aWebAddressGetsSwiftsButtonsOnAndroid14AndLater() {
        assertEquals(all, ShareChoices.forText("https://example.com/page?q=1", 34))
        assertEquals(all, ShareChoices.forText("http://example.com", 36))
        assertEquals(all, ShareChoices.forText("HTTPS://Example.com", 34))
        // Spaces around it don't count.
        assertEquals(all, ShareChoices.forText("  https://example.com \n", 34))
    }

    @Test
    fun olderAndroidsGetNone() {
        assertTrue(ShareChoices.forText("https://example.com", 33).isEmpty())
        assertTrue(ShareChoices.forText("https://example.com", 29).isEmpty())
    }

    @Test
    fun anythingButAWebAddressGetsNone() {
        // Words chosen on a page, other kinds of address, an address inside a sentence.
        assertTrue(ShareChoices.forText("some chosen words", 34).isEmpty())
        assertTrue(ShareChoices.forText("file:///sdcard/a.pdf", 34).isEmpty())
        assertTrue(ShareChoices.forText("data:text/html,hi", 34).isEmpty())
        assertTrue(ShareChoices.forText("about:blank", 34).isEmpty())
        assertTrue(ShareChoices.forText("javascript:alert(1)", 34).isEmpty())
        assertTrue(ShareChoices.forText("look at https://example.com", 34).isEmpty())
        assertTrue(ShareChoices.forText("https://", 34).isEmpty())
        assertTrue(ShareChoices.forText("", 34).isEmpty())
        assertTrue(ShareChoices.forText(null, 34).isEmpty())
    }

    @Test
    fun theTappedButtonIsReadBack() {
        for (c in Choice.entries) assertEquals(c, ShareChoices.parse(c.name))
        assertNull(ShareChoices.parse("DELETE"))
        assertNull(ShareChoices.parse(null))
    }
}

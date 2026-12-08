package com.swiftbrowser.media

import com.swiftbrowser.media.HelperRules.Sender
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HelperRulesTest {
    private val base = "moz-extension://5c2f1d6e-0000-4000-8000-123456789abc/"

    @Test
    fun sendersAreToldApartByTheEnginesReport() {
        assertEquals(Sender.CONTENT_SCRIPT, HelperRules.sender(contentScript = true, extensionPage = false, url = "https://example.com/", base = base))
        assertEquals(Sender.READER, HelperRules.sender(false, true, base + "reader/view.html#lw3k2", base))
        assertEquals(Sender.READER, HelperRules.sender(false, true, base + "reader/view.html?x#lw3k2", base))
        // The background page, another extension, nothing reported, a page that isn't the helper's.
        assertEquals(Sender.OTHER, HelperRules.sender(false, true, base + "_generated_background_page.html", base))
        assertEquals(Sender.OTHER, HelperRules.sender(false, true, "moz-extension://another-uuid/reader/view.html", base))
        assertEquals(Sender.OTHER, HelperRules.sender(false, true, null, base))
        assertEquals(Sender.OTHER, HelperRules.sender(false, false, base + "reader/view.html", base))
        assertEquals(Sender.OTHER, HelperRules.sender(false, true, base + "reader/view.html.evil", base))
        // The document viewer is gone: its old page is nobody.
        assertEquals(Sender.OTHER, HelperRules.sender(false, true, base + "docs/view.html#0123456789abcdef0123", base))
        // A base address without its last slash still matches.
        assertEquals(Sender.READER, HelperRules.sender(false, true, base + "reader/view.html", base.trimEnd('/')))
    }

    @Test
    fun eachMessageOnlyFromItsSender() {
        for (type in listOf("hello", "click", "icon", "playing", "video-pos", "video-start", "media-ended", "media-error", "media-waiting", "google-account", "theme-color", "address-form", "video-size")) {
            assertTrue(type, HelperRules.allowed(type, Sender.CONTENT_SCRIPT))
            assertFalse(type, HelperRules.allowed(type, Sender.READER))
            assertFalse(type, HelperRules.allowed(type, Sender.OTHER))
        }
        assertTrue(HelperRules.allowed("tts-start", Sender.READER))
        assertFalse(HelperRules.allowed("tts-start", Sender.CONTENT_SCRIPT))
        assertTrue(HelperRules.allowed("reader-place", Sender.READER))
        assertFalse(HelperRules.allowed("reader-place", Sender.CONTENT_SCRIPT))
        // 3.0.4: reader view's Aa button opens Swift's panel for its look; a website's page can't.
        assertTrue(HelperRules.allowed("reader-style", Sender.READER))
        assertFalse(HelperRules.allowed("reader-style", Sender.CONTENT_SCRIPT))
        // 3.2.1: only reader view says its article is on show (Swift may then read it aloud); a website's page can't.
        assertTrue(HelperRules.allowed("reader-shown", Sender.READER))
        assertFalse(HelperRules.allowed("reader-shown", Sender.CONTENT_SCRIPT))
        assertFalse(HelperRules.allowed("reader-shown", Sender.OTHER))
        // The document viewer's messages are taken from no one.
        for (type in listOf("doc-hello", "doc-read", "doc-range", "doc-save")) {
            assertFalse(type, HelperRules.allowed(type, Sender.CONTENT_SCRIPT))
            assertFalse(type, HelperRules.allowed(type, Sender.READER))
        }
        assertFalse(HelperRules.allowed("something-new", Sender.READER))
    }

    @Test
    fun readerViewKnowsTheArticlesAddressFromItsOwn() {
        assertEquals(
            "https://news.example.com/a?b=1",
            HelperRules.readerArticle(base + "reader/view.html?from=https%3A%2F%2Fnews.example.com%2Fa%3Fb%3D1#lq2x9"),
        )
        // An older reader page without it, or something other than a web address: none.
        assertEquals(null, HelperRules.readerArticle(base + "reader/view.html#lq2x9"))
        assertEquals(null, HelperRules.readerArticle(base + "reader/view.html?from=javascript%3Aalert(1)#x"))
        assertEquals(null, HelperRules.readerArticle(null))
    }
}

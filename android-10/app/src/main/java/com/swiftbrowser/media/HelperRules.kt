package com.swiftbrowser.media

/**
 * The rules the helper extension's channel to Swift keeps (3.0), as plain logic tested on the PC.
 *
 * Pages can't reach Swift, but the extension's content scripts run inside every website's process,
 * and a site that takes over its process could send what a content script can. So each message is taken only from the kind of sender that really sends it,
 * which the engine itself reports (it checks that an extension page is one of the helper's own,
 * running in the extensions' process): read aloud and reader view's own from reader view, a page's
 * video reports from content scripts.
 */
object HelperRules {
    /** Who sent a message from the helper extension. */
    enum class Sender { CONTENT_SCRIPT, READER, OTHER }

    /**
     * What the content scripts in websites' frames send (content.js). "google-account" (3.0) is
     * checked again in Kotlin: only from Google's own https pages, never from incognito. 3.0.4:
     * "theme-color", the colour a page asks for its bar (only ever a colour for the address bar).
     * 3.0.11: "address-form", an address a page's form sent (only ever offered to the user to save).
     * 3.2.1: "video-size", that a video plays in the frame and its size (only ever whether leaving Swift
     * takes it into picture-in-picture's small window, and the window's shape within what Android allows).
     * 3.4.0: "save-part", "save-end" and "save-failed", the copy "Save offline" asked the page for (PageSaver
     * takes them only while it waits for that page's).
     */
    private val FROM_PAGES = setOf(
        "hello", "click", "icon", "playing", "video-pos", "video-start", "media-ended", "media-error", "media-waiting",
        "google-account", "theme-color", "address-form", "video-size", "save-part", "save-end", "save-failed",
    )

    /**
     * 3.0.4: reader view's own: where it was read to, and its Aa button (Swift's panel for its look).
     * 3.2.1: "reader-shown", its article is on show (the menu's "Listen to this page" then has it read aloud).
     */
    private val FROM_READER = setOf("reader-place", "reader-style", "reader-shown")

    /** Read aloud, from reader view. */
    private val READ_ALOUD = setOf("tts-start", "tts-pause", "tts-resume", "tts-stop", "tts-skip", "tts-rate")

    /**
     * The sender as the engine reports it: [contentScript] or [extensionPage] (its environment type)
     * and [url], the address of the sender's page. [base] is the helper's moz-extension://…/ address.
     */
    fun sender(contentScript: Boolean, extensionPage: Boolean, url: String?, base: String?): Sender {
        if (contentScript) return Sender.CONTENT_SCRIPT
        if (!extensionPage || url.isNullOrEmpty() || base.isNullOrEmpty()) return Sender.OTHER
        val root = if (base.endsWith("/")) base else "$base/"
        if (!url.startsWith(root)) return Sender.OTHER
        return when (url.substring(root.length).substringBefore('#').substringBefore('?')) {
            "reader/view.html" -> Sender.READER
            else -> Sender.OTHER
        }
    }

    /** Whether [sender] may send a message of [type]. Anything not listed is refused. */
    fun allowed(type: String, sender: Sender): Boolean = when (sender) {
        Sender.CONTENT_SCRIPT -> type in FROM_PAGES
        Sender.READER -> type in READ_ALOUD || type in FROM_READER
        Sender.OTHER -> false
    }

    /**
     * 3.2.5: the web address of the article reader view at [readerUrl] shows, or null (an older reader
     * page, or none). The helper writes it into the reader page's address ("?from=", background.js)
     * from the address the engine gave the page it read, so the address bar can name the site rather
     * than the title the page chose for itself.
     */
    fun readerArticle(readerUrl: String?): String? {
        val from = readerUrl?.substringBefore('#')?.substringAfter("?from=", "")?.substringBefore('&')
        if (from.isNullOrEmpty()) return null
        val url = try {
            java.net.URLDecoder.decode(from, "UTF-8")
        } catch (_: Exception) {
            return null
        }
        return url.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
    }
}

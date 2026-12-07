package com.swiftbrowser.ui

import java.net.URLDecoder

/**
 * 3.2.1: what the address pill shows after a page's site, as Chrome writes an address: the site's
 * name first, in the text's own colour, then the rest of the address (its path and what follows) in
 * the softer one, running out of the pill's end. Plain text work, tested on the PC (AddressTextTest).
 */
internal object AddressText {
    /** No more of the rest than this is ever shown: it runs off the pill's end long before. */
    const val MAX_REST = 240

    /** The start of an escape left at the very end of an address that was cut short. */
    private val CUT_ESCAPE = Regex("%[0-9A-Fa-f]?$")

    /** What bytes that are no text are read as. */
    private const val NOT_TEXT = '�'

    /**
     * The rest of the web address [url] after its site: "/wiki/Tea?x=1#top" of
     * "https://en.wikipedia.org/wiki/Tea?x=1#top", and nothing for a site's front page. Its escapes
     * are read ("%C3%A9" as "é") unless that would put a space, a line break or one of the hidden
     * characters that turn text around into the bar: then it stays as the address has it.
     */
    fun rest(url: String?): String {
        val after = url?.substringAfter("://", "")?.takeIf { it.isNotEmpty() } ?: return ""
        val at = after.indexOfFirst { it == '/' || it == '?' || it == '#' }
        if (at < 0) return ""
        val whole = after.substring(at)
        if (whole == "/") return ""
        if (whole.length <= MAX_REST) return readable(whole, cut = false)
        return readable(whole.take(MAX_REST).replace(CUT_ESCAPE, ""), cut = true)
    }

    /**
     * [raw] with its escapes read, or as it is when that isn't safe to show (see [rest]). [cut]: it
     * was cut short, perhaps in the middle of a letter written as several escapes: that letter goes too.
     */
    private fun readable(raw: String, cut: Boolean): String {
        if ('%' !in raw) return raw
        val decoded = try {
            // A "+" stays a "+": only in forms does it stand for a space.
            URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
        } catch (_: Exception) {
            return raw
        }
        val read = if (cut) decoded.trimEnd(NOT_TEXT) else decoded
        return if (read.any { unsafe(it) }) raw else read
    }

    /**
     * Characters an address may hide in escapes that must not show as themselves: spaces of every
     * kind and control characters (they would break the address apart), the marks that reorder text
     * ("moc.elgoog" read backwards) or take no room, and the sign for bytes that are no text at all.
     */
    private fun unsafe(c: Char): Boolean =
        c.isWhitespace() || Character.isSpaceChar(c) || Character.isISOControl(c) || c == NOT_TEXT ||
            Character.getType(c) == Character.FORMAT.toInt()
}

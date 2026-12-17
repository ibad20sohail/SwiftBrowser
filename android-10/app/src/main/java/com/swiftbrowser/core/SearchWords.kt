package com.swiftbrowser.core

import java.util.Locale
import kotlin.math.ln

/**
 * 3.2.8: searching one's own pages (history, bookmarks, tabs, downloads) by words: every word typed has
 * to be there, in any order ("lahore weather" finds "Weather in Lahore"). It was the whole text, as
 * typed. Apart from Android, so it is tested on the PC.
 */
object SearchWords {
    private val SPACES = Regex("\\s+")

    /** The words of [text], each once. */
    fun of(text: String): List<String> = text.trim().split(SPACES).filter { it.isNotEmpty() }.distinctBy { it.lowercase(Locale.ROOT) }.take(8)

    /** Whether every word of [query] is in one of [texts]; nothing typed: yes. */
    fun found(query: String, vararg texts: String?): Boolean =
        of(query).all { w -> texts.any { it != null && it.contains(w, ignoreCase = true) } }

    /** The database's test for [words] in its [columns] ([args] holds what it compares with); "1" without words. */
    fun where(words: List<String>, vararg columns: String): String =
        if (words.isEmpty()) "1" else words.joinToString(" AND ") { columns.joinToString(" OR ", "(", ")") { c -> "$c LIKE ? ESCAPE '\\'" } }

    /** What [where]'s question marks stand for. A typed % or _ is only itself. */
    fun args(words: List<String>, columns: Int): List<String> = words.flatMap { w -> List(columns) { "%" + escaped(w) + "%" } }

    private fun escaped(w: String) = w.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    /** Where [query]'s words are in [text], to mark them: the whole of it when it is there as typed, else each word. */
    fun marks(text: String, query: String): List<IntRange> {
        val whole = query.trim()
        if (whole.isEmpty()) return emptyList()
        val at = text.indexOf(whole, ignoreCase = true)
        if (at >= 0) return listOf(at until at + whole.length)
        return of(whole).mapNotNull { w -> text.indexOf(w, ignoreCase = true).takeIf { it >= 0 }?.let { it until it + w.length } }
    }

    // ------------------------------------------------------------------ the address bar's suggestions

    /** An address as it is told apart: its site's name without "www.", "m." and its ending ([name]), and all of it without "https://" ([whole]). */
    private class Address(url: String) {
        val whole: String
        val name: String
        val path: String

        init {
            val bare = url.substringAfter("://").lowercase(Locale.ROOT)
            val host = TopSites.key(bare.substringBefore('/').substringBefore('?').substringBefore('#'))
            path = bare.substring(bare.substringBefore('/').substringBefore('?').substringBefore('#').length)
            whole = host + path
            val ending = UrlUtils.siteOfHost(host).substringAfter('.', "")
            name = if (ending.isEmpty()) host else host.removeSuffix(".$ending")
        }
    }

    /**
     * How well a page ([title], [url], seen [visits] times) fits what is typed in the address bar;
     * null: not at all. Every word has to be in its title or address, where "https", "www" and a
     * site's ending (".com") don't count unless typed as part of it: "co" found every .com page.
     * Often visited pages come first; one whose site or title starts with what is typed counts more.
     */
    fun fit(query: String, title: String, url: String, visits: Int): Double? {
        val words = of(query.lowercase(Locale.ROOT))
        if (words.isEmpty()) return null
        val address = Address(url)
        val name = title.lowercase(Locale.ROOT)
        for (w in words) {
            val typed = w.substringAfter("://").removePrefix("www.")
            val inAddress = typed.isNotEmpty() && (typed in address.name || typed in address.path || address.whole.startsWith(typed) || ('.' in typed && typed in address.whole))
            if (!inAddress && w !in name) return null
        }
        val first = words.first().substringAfter("://").removePrefix("www.")
        val start = when {
            first.isNotEmpty() && address.whole.startsWith(first) -> 3.0
            name.startsWith(query.trim().lowercase(Locale.ROOT)) -> 3.0
            name.split(' ').any { it.startsWith(first) } -> 1.5
            else -> 0.0
        }
        return ln(1.0 + visits.coerceAtLeast(0)) + start
    }

    /** How often a site has to have been opened before its address completes what is typed (a bookmarked one always does). */
    const val VISITS_TO_COMPLETE = 3

    /**
     * The sites whose address completes what is typed, the most visited first: [visited] pages (address,
     * visits) and [bookmarked] addresses. "m." and "www." don't count, so "you" finds youtube.com on a
     * phone that only ever sees m.youtube.com; a site seen once doesn't turn a search into an address.
     */
    fun completions(visited: List<Pair<String, Int>>, bookmarked: List<String>): List<String> {
        val count = LinkedHashMap<String, Int>()
        for ((url, n) in visited) hostOf(url)?.let { count[it] = (count[it] ?: 0) + n }
        val often = count.entries.filter { it.value >= VISITS_TO_COMPLETE }.sortedByDescending { it.value }.map { it.key }
        return (often + bookmarked.mapNotNull { hostOf(it) }).distinct()
    }

    private fun hostOf(url: String): String? {
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) return null
        val server = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
        return TopSites.key(server.substringBefore(':')).takeIf { it.isNotEmpty() }
    }
}

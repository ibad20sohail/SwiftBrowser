package com.swiftbrowser.ui

import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.engine.Engine
import org.json.JSONArray
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import java.net.URLEncoder

data class Suggestion(val kind: Kind, val title: String, val url: String, val tabId: Long = 0) {
    enum class Kind { GO, SEARCH, BOOKMARK, HISTORY, CLIPBOARD, TAB }
}

/** Address bar suggestions: the search engine's suggest service plus the profile's bookmarks and history. */
object Suggestions {
    /** 3.2.4: what tells one engine's answer for [query] from another's (its request's address), for SearchSuggest's keeping. */
    fun engineKey(query: String): String? = com.swiftbrowser.core.SearchEngine.current.suggestUrl(query)

    /** 3.4.0: when an engine last answered (elapsedRealtime), and which: its connection is still open a while after. */
    @Volatile private var answeredAt = 0L
    @Volatile private var answeredBy: String? = null

    /** The connection counts as open this long after an answer. */
    private const val STAYS_OPEN_MS = 60_000L

    /**
     * 3.4.0: opens the connection to the search engine's suggestions as the address bar is tapped, so the
     * first letter's answer doesn't wait for it (about half a second): asks for the suggestions of
     * nothing. GeckoWebExecutor.speculativeConnect does nothing once the engine runs. Blocking; call from
     * a background thread.
     */
    fun connect() {
        val engine = com.swiftbrowser.core.SearchEngine.current
        if (answeredBy == engine.key && android.os.SystemClock.elapsedRealtime() - answeredAt < STAYS_OPEN_MS) return
        try {
            ask(engine.suggestUrl("") ?: return)
        } catch (_: Throwable) {
        }
    }

    /** The engine's answer from [url], null without one. */
    private fun ask(url: String): String? {
        val engine = com.swiftbrowser.core.SearchEngine.current.key
        val request = WebRequest.Builder(url).method("GET").build()
        val response = Engine.executor.fetch(request, GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS).poll(5000) ?: return null
        answeredAt = android.os.SystemClock.elapsedRealtime()
        answeredBy = engine
        return response.body?.use { String(it.readBytes(), Charsets.UTF_8) }
    }

    /** Blocking; call from a background thread. */
    fun fromEngine(query: String): List<String> {
        if (query.isBlank()) return emptyList()
        val url = com.swiftbrowser.core.SearchEngine.current.suggestUrl(query) ?: return emptyList()
        return try {
            val arr = JSONArray(ask(url) ?: return emptyList()).getJSONArray(1)
            (0 until arr.length()).map { arr.getString(it) }.take(6)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** Blocking; call from a background thread. */
    fun local(profileId: Long, text: String): List<Suggestion> {
        val db = SwiftApp.db
        val out = ArrayList<Suggestion>()
        if (text.isBlank()) {
            db.recentBookmarks(profileId, 12).forEach { out.add(Suggestion(Suggestion.Kind.BOOKMARK, it.title.ifBlank { it.url }, it.url)) }
            db.history(profileId, null, 30).distinctBy { UrlUtils.host(it.url) }.take(8).forEach {
                if (out.none { s -> s.url == it.url }) out.add(Suggestion(Suggestion.Kind.HISTORY, it.title.ifBlank { it.url }, it.url))
            }
            return out
        }
        db.bookmarkMatches(profileId, text, 3).forEach { out.add(Suggestion(Suggestion.Kind.BOOKMARK, it.title.ifBlank { it.url }, it.url)) }
        db.historyMatches(profileId, text, 5).forEach {
            if (out.none { s -> s.url == it.url }) out.add(Suggestion(Suggestion.Kind.HISTORY, it.title.ifBlank { it.url }, it.url))
        }
        return out
    }
}

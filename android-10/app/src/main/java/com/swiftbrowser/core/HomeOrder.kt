package com.swiftbrowser.core

/**
 * 3.0.2: the order of the home page's parts under the search box (Settings → Home & news → Order of
 * the home page). Nothing is left out, only placed. 3.0.3: the shortcuts come first again, right
 * under the search box (as asked), then Continue and the news. 3.2.1: on Chrome's new tab page the
 * logo, the search box and the two round buttons always come first; these parts follow them.
 */
object HomeOrder {
    const val CONTINUE = "continue"
    const val SHORTCUTS = "shortcuts"
    const val NEWS = "news"

    val DEFAULT = listOf(SHORTCUTS, CONTINUE, NEWS)

    /** 3.0.2's own first order: a saved copy of it is cleared once (SwiftApp), so the new one applies. */
    const val OLD_DEFAULT = "continue,shortcuts,news"

    fun label(part: String): String = when (part) {
        CONTINUE -> "Continue watching and reading"
        SHORTCUTS -> "Shortcuts"
        NEWS -> "News"
        else -> part
    }

    /** The saved order: parts Swift knows, each once, and any missing ones where the default has them. */
    fun parse(saved: String?): List<String> {
        val known = saved.orEmpty().split(',').map { it.trim() }.filter { it in DEFAULT }.distinct()
        return known + DEFAULT.filter { it !in known }
    }

    fun encode(order: List<String>): String = order.joinToString(",")

    /** [order] with [part] moved [by] places (-1 up, 1 down), kept within the list. */
    fun move(order: List<String>, part: String, by: Int): List<String> {
        val from = order.indexOf(part)
        if (from < 0) return order
        val to = (from + by).coerceIn(0, order.size - 1)
        if (to == from) return order
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }
}

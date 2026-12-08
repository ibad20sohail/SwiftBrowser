package com.swiftbrowser.ui

/**
 * 3.2.4: the search engine's suggestions while typing, without the flicker: each letter used to clear
 * them, wait, and fetch them again, so they vanished and came back. Now the ones shown stay while the
 * next ones are on their way, as long as they still fit what is typed ([carried]), and answers already
 * fetched come back at once ([cached], as when a letter is deleted).
 */
object SearchSuggest {
    /** How many answers are kept (a few minutes of typing). */
    private const val KEPT = 40

    /** At most this many of the engine's suggestions are shown. */
    const val SHOWN = 5

    private val answers = object : LinkedHashMap<String, List<String>>(KEPT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?) = size > KEPT
    }

    /**
     * Of the suggestions on show ([shown]), those that still fit [typed]: they start with it (letters'
     * case aside) and aren't just it. A letter typed narrows them; one deleted or changed leaves only
     * those that still fit, until the engine answers.
     */
    fun carried(shown: List<String>, typed: String): List<String> {
        val t = typed.trim()
        if (t.isEmpty()) return emptyList()
        return shown.filter { it.startsWith(t, ignoreCase = true) && !it.equals(t, ignoreCase = true) }.take(SHOWN)
    }

    /** What to show from an engine's answer to [typed]: not the typed words themselves, at most [SHOWN]. */
    fun shownOf(answer: List<String>, typed: String): List<String> =
        answer.filter { !it.equals(typed.trim(), ignoreCase = true) }.take(SHOWN)

    /** The engine's answer for this request ([key]: its address, so another engine's answers don't mix in), if fetched before. */
    @Synchronized
    fun cached(key: String?): List<String>? = key?.let { answers[it] }

    /** Keeps an answer; an empty one (offline, or nothing found) isn't kept, so it is asked again. */
    @Synchronized
    fun remember(key: String?, answer: List<String>) {
        if (key != null && answer.isNotEmpty()) answers[key] = answer
    }

    @Synchronized
    fun forget() = answers.clear()
}

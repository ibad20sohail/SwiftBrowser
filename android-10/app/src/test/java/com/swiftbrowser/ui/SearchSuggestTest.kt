package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 3.2.4: the search engine's suggestions stay while typing (SearchSuggest). */
class SearchSuggestTest {
    /** 3.4.0: what shows while typing, from the answers that have come so far. */
    @Test
    fun anAnswerToFewerLettersShowsUntilTheNextOneComes() {
        val answers = hashMapOf("we" to listOf("weather", "wedding", "wetransfer"), "wea" to listOf("weather today", "wealth"))
        fun now(typed: String, pending: Boolean = true, shown: List<String> = emptyList(), shownFor: String = "") =
            SearchSuggest.now(typed, pending, shown, shownFor) { answers[it] }
        // Its own answer first, then the one to the most letters that still has something that fits.
        assertEquals(listOf("weather today", "wealth"), now("wea"))
        assertEquals(listOf("weather today"), now("weat"))
        assertEquals(listOf("wedding"), now("wed"))
        // Nothing fits: what is on show stays while the answer is on its way, and goes when none comes.
        assertEquals(listOf("weather today"), now("weax", shown = listOf("weather today"), shownFor = "wea"))
        assertEquals(emptyList<String>(), now("weax", pending = false, shown = listOf("weather today"), shownFor = "wea"))
        // Something else typed over it: nothing of the old words.
        assertEquals(emptyList<String>(), now("tesla", shown = listOf("weather today"), shownFor = "wea"))
        assertEquals(emptyList<String>(), now("t", shown = emptyList(), shownFor = ""))
    }

    @Test
    fun aLateAnswerToFewerLettersNeverReplacesANewerOne() {
        val answers = hashMapOf("wea" to listOf("weather", "wealth"), "w" to listOf("whatsapp web", "weather"))
        assertEquals(listOf("weather", "wealth"), SearchSuggest.now("wea", false, listOf("weather", "wealth"), "wea") { answers[it] })
    }

    private val shown = listOf("byd atto 3", "byd atto 2 price", "byd seal", "bydgoszcz")

    @Test
    fun aLetterTypedKeepsTheOnesThatStillFit() {
        assertEquals(listOf("byd atto 3", "byd atto 2 price"), SearchSuggest.carried(shown, "byd a"))
        assertEquals(listOf("byd atto 3", "byd atto 2 price"), SearchSuggest.carried(shown, "BYD A"))
    }

    @Test
    fun nothingFitsNothingStays() {
        assertEquals(emptyList<String>(), SearchSuggest.carried(shown, "tesla"))
        assertEquals(emptyList<String>(), SearchSuggest.carried(shown, ""))
        // The typed words themselves aren't a suggestion.
        assertEquals(listOf("byd atto 3 price"), SearchSuggest.carried(listOf("byd atto 3", "byd atto 3 price"), "byd atto 3"))
    }

    @Test
    fun atMostFiveAreShown() {
        val many = (1..9).map { "swift $it" }
        assertEquals(5, SearchSuggest.carried(many, "swift").size)
        assertEquals(5, SearchSuggest.shownOf(many, "swift").size)
        assertEquals(listOf("swift 1"), SearchSuggest.shownOf(listOf("Swift", "swift 1"), "swift"))
    }

    @Test
    fun answersAreKeptButNotEmptyOnes() {
        SearchSuggest.forget()
        SearchSuggest.remember("https://engine/?q=by", listOf("byd"))
        SearchSuggest.remember("https://engine/?q=zz", emptyList())
        assertEquals(listOf("byd"), SearchSuggest.cached("https://engine/?q=by"))
        assertNull(SearchSuggest.cached("https://engine/?q=zz"))
        assertNull(SearchSuggest.cached(null))
        SearchSuggest.forget()
        assertNull(SearchSuggest.cached("https://engine/?q=by"))
    }
}

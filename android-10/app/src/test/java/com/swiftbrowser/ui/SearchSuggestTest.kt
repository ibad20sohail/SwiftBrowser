package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 3.2.4: the search engine's suggestions stay while typing (SearchSuggest). */
class SearchSuggestTest {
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

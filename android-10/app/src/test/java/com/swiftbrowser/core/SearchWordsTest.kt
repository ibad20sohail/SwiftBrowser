package com.swiftbrowser.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchWordsTest {
    private fun fit(q: String, title: String, url: String, visits: Int = 1) = SearchWords.fit(q, title, url, visits)

    @Test
    fun everyWordInAnyOrder() {
        assertTrue(SearchWords.found("lahore weather", "Weather in Lahore", "https://a.pk/1"))
        assertTrue(SearchWords.found("youtube songs", "Songs", "https://m.youtube.com/watch"))
        assertFalse(SearchWords.found("lahore snow", "Weather in Lahore", "https://a.pk/1"))
        assertTrue(SearchWords.found("  ", "Anything"))
        assertTrue(SearchWords.found("x", null, "X"))
    }

    @Test
    fun theDatabaseIsAskedForEachWordAndSignsAreOnlyThemselves() {
        val w = SearchWords.of("a_b 100%")
        assertEquals("(url LIKE ? ESCAPE '\\' OR title LIKE ? ESCAPE '\\') AND (url LIKE ? ESCAPE '\\' OR title LIKE ? ESCAPE '\\')", SearchWords.where(w, "url", "title"))
        assertEquals(listOf("%a\\_b%", "%a\\_b%", "%100\\%%", "%100\\%%"), SearchWords.args(w, 2))
        assertEquals("1", SearchWords.where(emptyList(), "url"))
    }

    @Test
    fun whatIsMarked() {
        assertEquals(listOf(0..6), SearchWords.marks("Weather in Lahore", "weather"))
        assertEquals(listOf(11..16, 0..6), SearchWords.marks("Weather in Lahore", "lahore weather"))
        assertEquals(emptyList<IntRange>(), SearchWords.marks("Weather", ""))
    }

    @Test
    fun partsEveryAddressHasDontCount() {
        for (q in listOf("ht", "https", "ww", "co", "com")) assertNull(q, fit(q, "Weather", "https://www.example.com/"))
        assertNotNull(fit("example.com", "Weather", "https://www.example.com/"))
        assertNotNull(fit("www.exam", "Weather", "https://www.example.com/"))
        assertNotNull(fit("https://www.example.com/", "Weather", "https://www.example.com/"))
        assertNotNull(fit("co", "Cooking", "https://www.example.com/"))
        assertNotNull(fit("youtube", "", "https://m.youtube.com/"))
        assertNotNull(fit("recipes", "", "https://example.com/recipes/1"))
    }

    @Test
    fun startsCountButSoDoVisits() {
        val often = fit("tube", "YouTube", "https://m.youtube.com/", 500)!!
        val once = fit("tube", "TubeBuddy", "https://tubebuddy.com/", 1)!!
        assertTrue(often > once)
        assertTrue(fit("wea", "", "https://weather.com/", 1)!! > fit("wea", "Footwear", "https://shop.pk/footwear", 5)!!)
    }

    @Test
    fun addressesAreCompletedForSitesSeenAFewTimes() {
        val seen = listOf("https://m.youtube.com/" to 2, "https://m.youtube.com/watch?v=1" to 2, "https://weather.com/" to 1, "about:blank" to 9, "https://www.dawn.com/" to 9)
        assertEquals(listOf("dawn.com", "youtube.com", "books.pk"), SearchWords.completions(seen, listOf("https://www.books.pk/a", "https://dawn.com/x")))
    }
}

package com.swiftbrowser.ui

import com.swiftbrowser.core.TopSites
import org.junit.Assert.assertEquals
import org.junit.Test

/** 3.2.3: shortcuts with the same name show their sites, so they can be told apart (TileNames). */
class TileNamesTest {
    private fun tile(key: String, label: String, url: String = "https://$key/") = TopSites.Tile(key, url, label)

    @Test
    fun differentNamesStayAsTheyAre() {
        val tiles = listOf(tile("google.com", "Google"), tile("youtube.com", "YouTube"))
        assertEquals(listOf("Google", "YouTube"), TileNames.shown(tiles))
    }

    @Test
    fun thePlainestAddressKeepsTheNameAndTheOthersShowTheirSite() {
        val tiles = listOf(tile("gds.google.com", "Google"), tile("youtube.com", "YouTube"), tile("google.com", "Google"))
        assertEquals(listOf("gds.google.com", "YouTube", "Google"), TileNames.shown(tiles))
    }

    @Test
    fun theSameNameInAnotherCaseCountsAsTheSame() {
        val tiles = listOf(tile("bbc.com", "BBC"), tile("bbc.co.uk", "Bbc"))
        assertEquals(listOf("BBC", "bbc.co.uk"), TileNames.shown(tiles))
    }

    @Test
    fun withNoPlainestAddressAllShowTheirSites() {
        val tiles = listOf(tile("mail.google.com", "Google"), tile("gds.google.com", "Google"))
        assertEquals(listOf("mail.google.com", "gds.google.com"), TileNames.shown(tiles))
    }

    @Test
    fun twoOfTheSameSiteShowTheirPages() {
        val tiles = listOf(
            tile("google.com", "Google", "https://www.google.com/maps/"),
            tile("google.com", "Google", "https://www.google.com/drive"),
            tile("gds.google.com", "Google"),
        )
        assertEquals(listOf("google.com/maps", "google.com/drive", "gds.google.com"), TileNames.shown(tiles))
    }
}

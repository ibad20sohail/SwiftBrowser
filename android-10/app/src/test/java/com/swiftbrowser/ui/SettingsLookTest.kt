package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.0: Settings in Chrome's sizes and order (SettingsLook), against what was measured on Chrome 158. */
class SettingsLookTest {
    /** Every topic Settings has, by its name in the code, in the order they are written there. */
    private val topics = listOf("LOOK", "NEWS", "BROWSING", "ADBLOCK", "SPEED", "VIDEO", "DOWNLOADS", "PRIVACY", "VPN", "STORAGE", "ABOUT")

    @Test
    fun theMainPageHasBasicsThenAdvanced() {
        val groups = SettingsLook.mainGroups(topics)
        assertEquals(listOf("Basics", "Advanced"), groups.map { it.first })
        assertEquals(listOf("LOOK", "NEWS", "BROWSING", "ADBLOCK", "PRIVACY", "VPN"), groups[0].second)
        assertEquals(listOf("SPEED", "VIDEO", "DOWNLOADS", "STORAGE", "ABOUT"), groups[1].second)
    }

    @Test
    fun everyTopicIsOnTheMainPageOnce() {
        val shown = SettingsLook.mainGroups(topics).flatMap { it.second }
        assertEquals(topics.sorted(), shown.sorted())
    }

    @Test
    fun aNewTopicIsNotLeftOut() {
        // A topic neither group names goes to Advanced, and About still closes the page.
        val groups = SettingsLook.mainGroups(topics + "LANGUAGES")
        assertEquals(listOf("SPEED", "VIDEO", "DOWNLOADS", "STORAGE", "LANGUAGES", "ABOUT"), groups[1].second)
        assertEquals(topics.size + 1, groups.sumOf { it.second.size })
    }

    @Test
    fun aGroupWithNoTopicsIsNotShown() {
        assertEquals(listOf("Advanced"), SettingsLook.mainGroups(listOf("ABOUT", "SPEED")).map { it.first })
        assertEquals(listOf("SPEED", "ABOUT"), SettingsLook.mainGroups(listOf("ABOUT", "SPEED"))[0].second)
        assertTrue(SettingsLook.mainGroups(emptyList()).isEmpty())
    }

    @Test
    fun theTitleBarAsMeasured() {
        // The arrow in a cell as wide as the bar is tall, the title 60 dp from the screen's left.
        assertEquals(Ui.BAR_HEIGHT, SettingsLook.BACK_CELL)
        assertEquals(60, SettingsLook.TITLE_X)
        assertTrue(SettingsLook.TITLE_X > SettingsLook.BACK_CELL)
    }

    @Test
    fun theSearchBoxAsMeasured() {
        // 16 dp from the screen's sides: its words start 72 dp from the screen's left, after the icon.
        assertEquals(72, Ui.MARGIN + SettingsLook.SEARCH_TEXT_X)
        assertTrue(SettingsLook.SEARCH_TEXT_X >= SettingsLook.SEARCH_ICON_X + Ui.ICON_IN_BOX)
        // From the bar's foot to the list: 4 + 48 + 12 dp.
        assertEquals(64, SettingsLook.SEARCH_ABOVE + Ui.SEARCH_HEIGHT + SettingsLook.SEARCH_BELOW)
    }

    @Test
    fun theSearchBoxStaysPutOnlyOnATallScreen() {
        // The owner's phone upright (825 dp) and a small one; turned, the keyboard leaves no room under it.
        assertTrue(SettingsLook.searchPinned(825))
        assertTrue(SettingsLook.searchPinned(640))
        assertFalse(SettingsLook.searchPinned(360))
        assertFalse(SettingsLook.searchPinned(411))
    }

    @Test
    fun headingsSitAsInChrome() {
        // A heading's text is 14 sp: its line is 16 dp tall on the phone measured (font scale 0.92).
        val line = 16
        // Between two groups: 64 dp from the rows above to the rows below.
        assertEquals(64, SettingsLook.headingAbove(first = false) + line + SettingsLook.HEADING_BELOW)
        // A page's first heading: 55 dp from the bar to its rows.
        assertEquals(55, SettingsLook.headingAbove(first = true) + line + SettingsLook.HEADING_BELOW)
        // The main page's: 67 dp from the search box to the first rows.
        assertEquals(67, SettingsLook.SEARCH_BELOW + SettingsLook.headingAbove(first = true) + line + SettingsLook.HEADING_BELOW)
        // Headings start where the rows' text does: 32 dp from the screen's left.
        assertEquals(32, Ui.MARGIN + Ui.ROW_INSET)
    }

    /** A row's height (dp) with [titles] lines of title and [summaries] lines under it, on the phone measured. */
    private fun rowHeight(titles: Int, summaries: Int): Int {
        // 16 sp and 14 sp text at font scale 0.92: lines of 18 and 16 dp.
        val text = titles * 18 + (if (summaries > 0) SettingsLook.TEXT_GAP + summaries * 16 else 0)
        return maxOf(RowRhythm.minHeight(summaries > 0), SettingsLook.TEXT_ABOVE + text + SettingsLook.TEXT_BELOW)
    }

    @Test
    fun rowsComeOutAsTallAsChromes() {
        // A title and a line under it: 72 dp, with no room to spare.
        assertEquals(72, rowHeight(1, 1))
        assertEquals(Ui.ROW_TWO_LINES, SettingsLook.TEXT_ABOVE + 18 + SettingsLook.TEXT_GAP + 16 + SettingsLook.TEXT_BELOW)
        // Longer text makes a row grow, as measured on Chrome's Privacy and security page:
        // "Access payment methods" (1 + 2 lines), "Lock Incognito tabs…" (2 + 2), the password warning (2 + 6).
        assertEquals(88, rowHeight(1, 2))
        assertEquals(106, rowHeight(2, 2))
        assertEquals(170, rowHeight(2, 6))
        // A title alone: the kit's one-line row.
        assertEquals(Ui.ROW_ONE_LINE, rowHeight(1, 0))
    }

    @Test
    fun theProfilesRowAsMeasured() {
        assertEquals(82, SettingsLook.PROFILE_ROW)
        assertEquals(40, SettingsLook.PROFILE_PICTURE)
        // Its text starts 72 dp inside the card: the picture between two 16 dp gaps.
        assertEquals(72, Ui.ROW_INSET + SettingsLook.PROFILE_PICTURE + Ui.ROW_INSET)
        // The picture and the text both fit in the row's height.
        assertTrue(SettingsLook.PROFILE_PICTURE < SettingsLook.PROFILE_ROW)
        val text = SettingsLook.TEXT_ABOVE + 18 + SettingsLook.PROFILE_TEXT_GAP + 16 + SettingsLook.PROFILE_TEXT_BELOW
        assertTrue(text <= SettingsLook.PROFILE_ROW)
        // In the middle of the row's height, the name's line starts 20.5 dp under the row's top, as measured.
        assertEquals(20.5f, (SettingsLook.PROFILE_ROW - text) / 2f + SettingsLook.TEXT_ABOVE, 0f)
    }

    @Test
    fun underTheProfilesNameIsItsGoogleAccountOrWhatItIs() {
        assertEquals("someone@example.com", SettingsLook.profileLine("someone@example.com"))
        assertEquals("someone@example.com", SettingsLook.profileLine("  someone@example.com "))
        assertEquals("Profile", SettingsLook.profileLine(null))
        assertEquals("Profile", SettingsLook.profileLine(""))
        assertEquals("Profile", SettingsLook.profileLine("   "))
    }
}

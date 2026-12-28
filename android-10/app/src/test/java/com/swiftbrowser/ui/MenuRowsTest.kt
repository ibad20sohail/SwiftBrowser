package com.swiftbrowser.ui

import com.swiftbrowser.R
import com.swiftbrowser.ui.MenuRows.Action
import com.swiftbrowser.ui.MenuRows.Address
import com.swiftbrowser.ui.MenuRows.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.2.1: the main menu's buttons and rows (MenuRows): Chrome's order and hairlines, and what each page
 * allows. 3.2.2: Swift's own things behind "More tools". 3.2.3: a shorter menu, and on the new tab page
 * only what can be used there.
 */
class MenuRowsTest {
    /** A website's page, loaded, with nothing special about it. */
    private val page = State(address = Address.WEB, live = true, site = true)

    /** A new tab: the new tab page with no page behind it. */
    private val newTab = State(home = true)

    /** The home page shown over that website's page (the Home button). */
    private val homeOverPage = page.copy(home = true, canGoBack = true, canGoForward = true, loading = true, bookmarked = true, videos = true)

    private fun actions(s: State) = MenuRows.rows(s).map { it?.action }

    private fun moreActions(s: State) = MenuRows.more(s).map { it?.action }

    /** Every row there is: the menu's, then those behind "More tools". */
    private fun all(s: State) = (MenuRows.rows(s) + MenuRows.more(s)).filterNotNull()

    private fun row(s: State, a: Action) = all(s).first { it.action == a }

    private fun button(s: State, a: Action) = MenuRows.buttons(s).first { it.action == a }

    /** The rows that can't be used. */
    private fun dimmed(s: State) = all(s).filter { !it.enabled }.map { it.action }

    @Test
    fun theButtonsAreChromesInChromesOrder() {
        assertEquals(
            listOf(Action.BACK, Action.FORWARD, Action.BOOKMARK, Action.DOWNLOAD, Action.REFRESH),
            MenuRows.buttons(page).map { it.action },
        )
        assertEquals(listOf("Back", "Forward", "Bookmark", "Download", "Refresh"), MenuRows.buttons(page).map { it.label })
    }

    @Test
    fun onAPageTheMenuIsChromesRowsThenMoreToolsAndSettings() {
        assertEquals(
            listOf(
                Action.NEW_TAB, Action.INCOGNITO_TAB, Action.GROUP, null,
                Action.HISTORY, Action.SITE, null,
                Action.DOWNLOADS, Action.BOOKMARKS, Action.RECENT_TABS, null,
                Action.ZOOM, null,
                Action.SHARE, Action.FIND, Action.TRANSLATE, Action.READER, Action.DESKTOP, null,
                Action.VPN, Action.MORE, null,
                Action.SETTINGS,
            ),
            actions(page),
        )
        // 3.2.3: 15 rows and More tools; 3.3.0: and the VPN.
        assertEquals(17, MenuRows.rows(page).filterNotNull().size)
    }

    @Test
    fun moreToolsHoldsTheRestOfSwiftsOwn() {
        assertEquals(
            listOf(
                Action.DARK, Action.FULL_SCREEN, null,
                Action.SAVE, Action.SAVE_PDF, Action.HIDE_AD, Action.COPY, Action.PAGE_QR, Action.SCAN, null,
                Action.SPEED, Action.SLEEP, null,
                Action.CLOSE_ALL, Action.QUIT,
            ),
            moreActions(page),
        )
        for (s in listOf(page, newTab, homeOverPage)) {
            assertEquals("More tools", row(s, Action.MORE).label)
            assertTrue(row(s, Action.MORE).enabled)
            assertNull(row(s, Action.MORE).checked)
        }
    }

    @Test
    fun theNewTabPageShowsOnlyWhatCanBeUsedThere() {
        assertEquals(
            listOf(
                Action.NEW_TAB, Action.INCOGNITO_TAB, Action.GROUP, null,
                Action.HISTORY, null,
                Action.DOWNLOADS, Action.BOOKMARKS, Action.RECENT_TABS, null,
                Action.VPN, Action.MORE, null,
                Action.SETTINGS,
            ),
            actions(newTab),
        )
        assertEquals(
            listOf(Action.DARK, Action.FULL_SCREEN, null, Action.SCAN, null, Action.SPEED, Action.SLEEP, null, Action.CLOSE_ALL, Action.QUIT),
            moreActions(newTab),
        )
        // Nothing dimmed is left, and none of the buttons has anything to do there.
        assertEquals(emptyList<Action>(), dimmed(newTab))
        assertTrue(MenuRows.buttons(newTab).none { it.enabled })
    }

    @Test
    fun theHomePageOverAPageCountsAsTheNewTabPage() {
        assertEquals(actions(newTab), actions(homeOverPage))
        assertEquals(moreActions(newTab), moreActions(homeOverPage))
        assertFalse(button(homeOverPage, Action.FORWARD).enabled)
        assertFalse(button(homeOverPage, Action.DOWNLOAD).enabled)
        val refresh = button(homeOverPage, Action.REFRESH)
        assertFalse(refresh.enabled)
        assertEquals("Refresh", refresh.label)
        val star = button(homeOverPage, Action.BOOKMARK)
        assertFalse(star.enabled)
        assertFalse(star.active)
        assertEquals(R.drawable.ic_star_border, star.icon)
        // But Back leaves the home page for the page.
        assertTrue(button(homeOverPage, Action.BACK).enabled)
    }

    @Test
    fun chromesRowsSayWhatChromeSays() {
        val labels = all(page).associate { it.action to it.label }
        assertEquals("New tab", labels[Action.NEW_TAB])
        assertEquals("New Incognito tab", labels[Action.INCOGNITO_TAB])
        assertEquals("Add tab to new group", labels[Action.GROUP])
        assertEquals("History", labels[Action.HISTORY])
        assertEquals("Site controls", labels[Action.SITE])
        assertEquals("Downloads", labels[Action.DOWNLOADS])
        assertEquals("Bookmarks", labels[Action.BOOKMARKS])
        assertEquals("Recent tabs", labels[Action.RECENT_TABS])
        assertEquals("Zoom", labels[Action.ZOOM])
        assertEquals("Share…", labels[Action.SHARE])
        assertEquals("Find in page", labels[Action.FIND])
        assertEquals("Translate…", labels[Action.TRANSLATE])
        assertEquals("Show Reading mode", labels[Action.READER])
        assertEquals("Desktop site", labels[Action.DESKTOP])
        assertEquals("Settings", labels[Action.SETTINGS])
    }

    @Test
    fun theIconsAreTheOnesChromesMenuHas() {
        val icons = all(page).associate { it.action to it.icon }
        assertEquals(R.drawable.ic_new_tab_box, icons[Action.NEW_TAB])
        assertEquals(R.drawable.ic_tab_group, icons[Action.GROUP])
        assertEquals(R.drawable.ic_tune, icons[Action.SITE])
        assertEquals(R.drawable.ic_download_done, icons[Action.DOWNLOADS])
        assertEquals(R.drawable.ic_star, icons[Action.BOOKMARKS])
        assertEquals(R.drawable.ic_devices, icons[Action.RECENT_TABS])
        assertEquals(R.drawable.ic_zoom, icons[Action.ZOOM])
        assertEquals(R.drawable.ic_article, icons[Action.READER])
        assertEquals(R.drawable.ic_more_tools, icons[Action.MORE])
    }

    @Test
    fun hairlinesStandOnlyBetweenGroups() {
        val states = listOf(
            page, newTab, homeOverPage, page.copy(sound = true),
            State(address = Address.READER, live = true), State(address = Address.OTHER, live = true), page.copy(incognito = true),
        )
        for (s in states) {
            for (rows in listOf(MenuRows.rows(s), MenuRows.more(s))) {
                assertNotNull(rows.first())
                assertNotNull(rows.last())
                for (i in 1 until rows.size) assertFalse("two hairlines in a row at $i", rows[i] == null && rows[i - 1] == null)
            }
        }
    }

    @Test
    fun everyRowIsThereOnceWithAnIconAndAName() {
        for (s in listOf(page, newTab, page.copy(sound = true))) {
            val rows = all(s)
            assertEquals(rows.size, rows.map { it.action }.toSet().size)
            for (r in rows) {
                assertTrue(r.action.name, r.icon != 0)
                assertTrue(r.action.name, r.label.isNotBlank())
            }
            val buttons = MenuRows.buttons(s).map { it.action }
            assertTrue(rows.none { it.action in buttons })
        }
    }

    @Test
    fun onAWebsiteEveryRowCanBeUsed() {
        assertEquals(emptyList<Action>(), dimmed(page))
        assertEquals(listOf(Action.BACK, Action.FORWARD), MenuRows.buttons(page).filter { !it.enabled }.map { it.action })
    }

    @Test
    fun backAndForwardFollowTheTabsHistory() {
        assertFalse(button(page, Action.BACK).enabled)
        assertFalse(button(page, Action.FORWARD).enabled)
        assertTrue(button(page.copy(canGoBack = true), Action.BACK).enabled)
        assertTrue(button(page.copy(canGoForward = true), Action.FORWARD).enabled)
    }

    @Test
    fun theStarIsFilledOnABookmarkedPage() {
        val plain = button(page, Action.BOOKMARK)
        assertEquals(R.drawable.ic_star_border, plain.icon)
        assertFalse(plain.active)
        val starred = button(page.copy(bookmarked = true), Action.BOOKMARK)
        assertEquals(R.drawable.ic_star, starred.icon)
        assertTrue(starred.active)
        assertEquals("Remove bookmark", starred.label)
        assertFalse(button(State(address = Address.OTHER, live = true), Action.BOOKMARK).enabled)
        assertFalse(button(State(address = Address.READER, live = true), Action.BOOKMARK).enabled)
    }

    @Test
    fun refreshTurnsIntoStopWhileThePageLoads() {
        val refresh = MenuRows.buttons(page).last()
        assertEquals(Action.REFRESH, refresh.action)
        assertTrue(refresh.enabled)
        val stop = MenuRows.buttons(page.copy(loading = true)).last()
        assertEquals(Action.STOP, stop.action)
        assertEquals(R.drawable.ic_close, stop.icon)
        assertEquals("Stop", stop.label)
        assertTrue(button(page.copy(live = false), Action.REFRESH).enabled)
    }

    @Test
    fun downloadNeedsVideosOrAWebsitesPage() {
        assertTrue(button(page, Action.DOWNLOAD).enabled)
        val file = State(address = Address.OTHER, live = true)
        assertFalse(button(file, Action.DOWNLOAD).enabled)
        assertTrue(button(file.copy(videos = true), Action.DOWNLOAD).enabled)
        assertFalse(row(file, Action.SAVE).enabled)
        assertFalse(row(file, Action.SAVE_PDF).enabled)
    }

    /** 3.4.0: the list of saved pages would remember an incognito tab's page: only a PDF there. */
    @Test
    fun incognitoSavesOnlyAPdf() {
        val more = moreActions(page.copy(incognito = true))
        assertFalse(Action.SAVE in more)
        assertTrue(Action.SAVE_PDF in more)
    }

    @Test
    fun readerViewOffersToLeaveIt() {
        val reader = State(address = Address.READER, live = true, canGoBack = true)
        assertEquals("Hide Reading mode", row(reader, Action.READER).label)
        assertTrue(row(reader, Action.READER).enabled)
        assertTrue(row(reader, Action.FIND).enabled)
        assertEquals(
            listOf(Action.SITE, Action.ZOOM, Action.SHARE, Action.TRANSLATE, Action.SAVE, Action.SAVE_PDF, Action.HIDE_AD, Action.COPY, Action.PAGE_QR),
            dimmed(reader),
        )
    }

    @Test
    fun aPageTheEngineHasLetGoOfCanBeSharedButNotSearched() {
        val asleep = page.copy(live = false)
        assertEquals(listOf(Action.FIND, Action.TRANSLATE, Action.READER, Action.SAVE, Action.SAVE_PDF, Action.HIDE_AD), dimmed(asleep))
        assertTrue(row(asleep, Action.SHARE).enabled)
    }

    @Test
    fun whatIsOnHasItsBoxTicked() {
        val boxes = all(page).filter { it.checked != null }.map { it.action }
        assertEquals(listOf(Action.DESKTOP, Action.VPN, Action.DARK, Action.FULL_SCREEN, Action.SLEEP), boxes)
        for (a in boxes) assertEquals(a.name, false, row(page, a).checked)
        val on = page.copy(desktop = true, vpn = true, dark = true, fullScreen = true, sleepTimer = true)
        for (a in boxes) assertEquals(a.name, true, row(on, a).checked)
        assertNull(row(on, Action.SETTINGS).checked)
        assertEquals(all(page).map { it.label }, all(on).map { it.label })
    }

    @Test
    fun muteShowsOnlyWhileTheTabHasSound() {
        assertFalse(Action.MUTE in moreActions(page))
        val playing = page.copy(sound = true)
        assertEquals(moreActions(playing).indexOf(Action.SPEED) - 1, moreActions(playing).indexOf(Action.MUTE))
        assertEquals(true, row(playing.copy(muted = true), Action.MUTE).checked)
    }

    @Test
    fun aPlaybackSpeedOtherThanNormalIsSaid() {
        assertEquals("Playback speed", row(page, Action.SPEED).label)
        assertEquals("Playback speed (1.5×)", row(page.copy(speed = "1.5×"), Action.SPEED).label)
    }

    @Test
    fun theGroupRowSaysWhetherThereIsAGroupToChoose() {
        assertEquals("Add tab to new group", row(page, Action.GROUP).label)
        assertEquals("Add tab to group", row(page.copy(groups = true), Action.GROUP).label)
    }

    @Test
    fun closeAllSaysWhichTabs() {
        assertEquals("Close all tabs", row(page, Action.CLOSE_ALL).label)
        assertEquals("Close Incognito tabs", row(page.copy(incognito = true), Action.CLOSE_ALL).label)
    }

    @Test
    fun hidingAnAdNeedsTheAdBlocker() {
        assertTrue(row(page, Action.HIDE_AD).enabled)
        assertFalse(row(page.copy(adBlocker = false), Action.HIDE_AD).enabled)
    }
}

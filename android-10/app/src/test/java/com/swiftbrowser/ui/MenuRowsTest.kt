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

/** 3.2.1: the main menu's buttons and rows (MenuRows): Chrome's order and hairlines, and what each page allows. */
class MenuRowsTest {
    /** A website's page, loaded, with nothing special about it. */
    private val page = State(address = Address.WEB, live = true, site = true)

    /** A new tab: the new tab page with no page behind it. */
    private val newTab = State(home = true)

    /** The home page shown over that website's page (the Home button). */
    private val homeOverPage = page.copy(home = true, canGoBack = true, canGoForward = true, loading = true, bookmarked = true, videos = true, unfiltered = true)

    private fun actions(s: State) = MenuRows.rows(s).map { it?.action }

    /** 3.2.2: the rows behind "More tools". */
    private fun moreActions(s: State) = MenuRows.more(s).map { it?.action }

    /** Every row there is: the menu's, then those behind "More tools". */
    private fun all(s: State) = (MenuRows.rows(s) + MenuRows.more(s)).filterNotNull()

    private fun row(s: State, a: Action) = all(s).first { it.action == a }

    private fun button(s: State, a: Action) = MenuRows.buttons(s).first { it.action == a }

    /** The rows that can't be used. */
    private fun dimmed(s: State) = all(s).filter { !it.enabled }.map { it.action }

    /** What needs a website's page: dimmed on the new tab page. */
    private val needAPage = listOf(
        Action.SITE, Action.ZOOM, Action.SHARE, Action.FIND, Action.TRANSLATE, Action.LISTEN, Action.READER, Action.HOME_SCREEN,
        Action.DESKTOP, Action.SAVE, Action.HIDE_AD, Action.COPY, Action.PAGE_QR,
    )

    @Test
    fun theButtonsAreChromesInChromesOrder() {
        assertEquals(
            listOf(Action.BACK, Action.FORWARD, Action.BOOKMARK, Action.DOWNLOAD, Action.REFRESH),
            MenuRows.buttons(page).map { it.action },
        )
        assertEquals(listOf("Back", "Forward", "Bookmark", "Download", "Refresh"), MenuRows.buttons(page).map { it.label })
    }

    @Test
    fun theRowsAreChromesThenSwiftsThreeAndMoreToolsThenSettings() {
        assertEquals(
            listOf(
                // Chrome's groups, a hairline (null) between them.
                Action.NEW_TAB, Action.INCOGNITO_TAB, Action.GROUP, null,
                Action.HISTORY, Action.CLEAR_DATA, Action.SITE, null,
                Action.DOWNLOADS, Action.BOOKMARKS, Action.RECENT_TABS, null,
                Action.ZOOM, null,
                Action.SHARE, Action.FIND, Action.TRANSLATE, Action.LISTEN, Action.READER, Action.HOME_SCREEN, Action.DESKTOP, null,
                // Swift's own three, the most used first, and the way to the rest.
                Action.AD_BLOCKING, Action.LITE, Action.VPN, Action.MORE, null,
                // And Chrome's last two.
                Action.SETTINGS, Action.HELP,
            ),
            actions(page),
        )
    }

    @Test
    fun moreToolsHoldsTheRestOfSwiftsOwn() {
        assertEquals(
            listOf(
                Action.DARK, Action.FULL_SCREEN, null,
                Action.SAVE, Action.HIDE_AD, Action.COPY, Action.PAGE_QR, Action.SCAN, null,
                Action.SPEED, Action.SLEEP, null,
                Action.CLOSE_ALL, Action.QUIT,
            ),
            moreActions(page),
        )
        // The row that opens it is never dimmed and has no box.
        for (s in listOf(page, newTab, homeOverPage)) {
            assertEquals("More tools", row(s, Action.MORE).label)
            assertTrue(row(s, Action.MORE).enabled)
            assertNull(row(s, Action.MORE).checked)
        }
        // 3.2.2: the menu itself is no longer than Chrome's by more than Swift's four rows.
        assertEquals(23, MenuRows.rows(page).filterNotNull().size)
        assertEquals(11, MenuRows.more(page).filterNotNull().size)
    }

    @Test
    fun chromesRowsSayWhatChromeSays() {
        val labels = MenuRows.rows(page).filterNotNull().associate { it.action to it.label }
        assertEquals("New tab", labels[Action.NEW_TAB])
        assertEquals("New Incognito tab", labels[Action.INCOGNITO_TAB])
        assertEquals("Add tab to new group", labels[Action.GROUP])
        assertEquals("History", labels[Action.HISTORY])
        assertEquals("Delete browsing data", labels[Action.CLEAR_DATA])
        assertEquals("Site controls", labels[Action.SITE])
        assertEquals("Downloads", labels[Action.DOWNLOADS])
        assertEquals("Bookmarks", labels[Action.BOOKMARKS])
        assertEquals("Recent tabs", labels[Action.RECENT_TABS])
        assertEquals("Zoom", labels[Action.ZOOM])
        assertEquals("Share…", labels[Action.SHARE])
        assertEquals("Find in page", labels[Action.FIND])
        assertEquals("Translate…", labels[Action.TRANSLATE])
        assertEquals("Listen to this page", labels[Action.LISTEN])
        assertEquals("Show Reading mode", labels[Action.READER])
        assertEquals("Desktop site", labels[Action.DESKTOP])
        assertEquals("Settings", labels[Action.SETTINGS])
        assertEquals("Help and feedback", labels[Action.HELP])
    }

    @Test
    fun theIconsAreTheOnesChromesMenuHas() {
        val icons = MenuRows.rows(page).filterNotNull().associate { it.action to it.icon }
        assertEquals(R.drawable.ic_new_tab_box, icons[Action.NEW_TAB])
        assertEquals(R.drawable.ic_tab_group, icons[Action.GROUP])
        assertEquals(R.drawable.ic_tune, icons[Action.SITE])
        assertEquals(R.drawable.ic_download_done, icons[Action.DOWNLOADS])
        assertEquals(R.drawable.ic_star, icons[Action.BOOKMARKS])
        assertEquals(R.drawable.ic_devices, icons[Action.RECENT_TABS])
        assertEquals(R.drawable.ic_zoom, icons[Action.ZOOM])
        assertEquals(R.drawable.ic_play_circle, icons[Action.LISTEN])
        assertEquals(R.drawable.ic_article, icons[Action.READER])
        assertEquals(R.drawable.ic_home_add, icons[Action.HOME_SCREEN])
        assertEquals(R.drawable.ic_help, icons[Action.HELP])
    }

    @Test
    fun hairlinesStandOnlyBetweenGroups() {
        val states = listOf(
            page, newTab, homeOverPage, page.copy(sound = true), page.copy(unfiltered = true),
            State(address = Address.READER, live = true), State(address = Address.OTHER, live = true), page.copy(incognito = true),
        )
        for (s in states) {
            for (rows in listOf(MenuRows.rows(s), MenuRows.more(s))) {
                assertNotNull(rows.first())
                assertNotNull(rows.last())
                for (i in 1 until rows.size) assertFalse("two hairlines in a row at $i", rows[i] == null && rows[i - 1] == null)
            }
            // Chrome's menu has six groups; Swift's own three and "More tools" are one more, before its last one.
            assertEquals(6, MenuRows.rows(s).count { it == null })
            // 3.2.2: "More tools" has four groups.
            assertEquals(3, MenuRows.more(s).count { it == null })
        }
    }

    @Test
    fun everyRowIsThereOnceWithAnIconAndAName() {
        for (s in listOf(page, newTab, page.copy(sound = true, unfiltered = true))) {
            val rows = all(s)
            assertEquals(rows.size, rows.map { it.action }.toSet().size)
            for (r in rows) {
                assertTrue(r.action.name, r.icon != 0)
                assertTrue(r.action.name, r.label.isNotBlank())
            }
            // No row is one of the buttons' actions, and no button a row's.
            val buttons = MenuRows.buttons(s).map { it.action }
            assertTrue(rows.none { it.action in buttons })
        }
    }

    @Test
    fun onAWebsiteEveryRowCanBeUsed() {
        assertEquals(emptyList<Action>(), dimmed(page))
        // The buttons too, but Back and Forward with nowhere to go.
        assertEquals(listOf(Action.BACK, Action.FORWARD), MenuRows.buttons(page).filter { !it.enabled }.map { it.action })
    }

    @Test
    fun theNewTabPageDimsWhatNeedsAPage() {
        assertEquals(needAPage, dimmed(newTab))
        // None of the buttons has anything to do there.
        assertTrue(MenuRows.buttons(newTab).none { it.enabled })
        // What isn't about a page stays.
        for (a in listOf(
            Action.NEW_TAB, Action.INCOGNITO_TAB, Action.GROUP, Action.HISTORY, Action.CLEAR_DATA, Action.DOWNLOADS, Action.BOOKMARKS,
            Action.RECENT_TABS, Action.AD_BLOCKING, Action.LITE, Action.VPN, Action.MORE, Action.DARK, Action.FULL_SCREEN, Action.SCAN, Action.SPEED,
            Action.SLEEP, Action.CLOSE_ALL, Action.QUIT, Action.SETTINGS, Action.HELP,
        )) {
            assertTrue(a.name, row(newTab, a).enabled)
        }
    }

    @Test
    fun theHomePageOverAPageCountsAsTheNewTabPage() {
        // Nothing of the page underneath is offered, as in the address bar.
        assertEquals(needAPage, dimmed(homeOverPage))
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
        assertTrue(plain.enabled)
        val starred = button(page.copy(bookmarked = true), Action.BOOKMARK)
        assertEquals(R.drawable.ic_star, starred.icon)
        assertTrue(starred.active)
        assertEquals("Remove bookmark", starred.label)
        // Only a website's page can be bookmarked.
        assertFalse(button(State(address = Address.OTHER, live = true), Action.BOOKMARK).enabled)
        assertFalse(button(State(address = Address.READER, live = true), Action.BOOKMARK).enabled)
    }

    @Test
    fun refreshTurnsIntoStopWhileThePageLoads() {
        val refresh = MenuRows.buttons(page).last()
        assertEquals(Action.REFRESH, refresh.action)
        assertEquals(R.drawable.ic_refresh, refresh.icon)
        assertTrue(refresh.enabled)
        // The same button, with the cross: it stops the page, whatever the page has done by the time it is tapped.
        val stop = MenuRows.buttons(page.copy(loading = true)).last()
        assertEquals(Action.STOP, stop.action)
        assertEquals(R.drawable.ic_close, stop.icon)
        assertEquals("Stop", stop.label)
        assertTrue(stop.enabled)
        // A page the engine let go of (a tab asleep, a crashed one) can be loaded again.
        assertTrue(button(page.copy(live = false), Action.REFRESH).enabled)
    }

    @Test
    fun downloadNeedsVideosOrAWebsitesPage() {
        assertTrue(button(page, Action.DOWNLOAD).enabled)
        // A file or one of the engine's own pages can't be saved, unless Swift found a video on it.
        val file = State(address = Address.OTHER, live = true)
        assertFalse(button(file, Action.DOWNLOAD).enabled)
        assertTrue(button(file.copy(videos = true), Action.DOWNLOAD).enabled)
        assertFalse(row(file, Action.SAVE).enabled)
    }

    @Test
    fun readerViewOffersToLeaveItAndCanBeListenedTo() {
        val reader = State(address = Address.READER, live = true, canGoBack = true)
        assertEquals("Hide Reading mode", row(reader, Action.READER).label)
        assertTrue(row(reader, Action.READER).enabled)
        assertTrue(row(reader, Action.LISTEN).enabled)
        assertTrue(row(reader, Action.FIND).enabled)
        assertTrue(row(reader, Action.DESKTOP).enabled)
        // It is Swift's own page: nothing of a website's to share, translate, save or set.
        assertEquals(
            listOf(Action.SITE, Action.ZOOM, Action.SHARE, Action.TRANSLATE, Action.HOME_SCREEN, Action.SAVE, Action.HIDE_AD, Action.COPY, Action.PAGE_QR),
            dimmed(reader),
        )
    }

    @Test
    fun aPageTheEngineHasLetGoOfCanBeSharedButNotSearched() {
        // A tab asleep or crashed: its address is known, its page isn't there.
        val asleep = page.copy(live = false)
        assertEquals(listOf(Action.FIND, Action.TRANSLATE, Action.LISTEN, Action.READER, Action.SAVE, Action.HIDE_AD), dimmed(asleep))
        assertTrue(row(asleep, Action.SHARE).enabled)
        assertTrue(row(asleep, Action.COPY).enabled)
    }

    @Test
    fun siteControlsAndZoomNeedASiteOfTheirOwn() {
        val noSite = page.copy(site = false)
        assertEquals(listOf(Action.SITE, Action.ZOOM), dimmed(noSite))
    }

    @Test
    fun whatIsOnHasItsBoxTicked() {
        val boxes = all(page).filter { it.checked != null }.map { it.action }
        assertEquals(listOf(Action.DESKTOP, Action.AD_BLOCKING, Action.LITE, Action.VPN, Action.DARK, Action.FULL_SCREEN, Action.SLEEP), boxes)
        // Ad blocking is on unless it was turned off; the rest is off until turned on.
        assertEquals(true, row(page, Action.AD_BLOCKING).checked)
        for (a in boxes - Action.AD_BLOCKING) assertEquals(a.name, false, row(page, a).checked)
        val on = page.copy(desktop = true, adBlocking = false, lite = true, vpn = true, dark = true, fullScreen = true, sleepTimer = true)
        assertEquals(false, row(on, Action.AD_BLOCKING).checked)
        for (a in boxes - Action.AD_BLOCKING) assertEquals(a.name, true, row(on, a).checked)
        // A row without a switch has no box, and no row changes its name with its switch.
        assertNull(row(on, Action.SETTINGS).checked)
        assertEquals(all(page).map { it.label }, all(on).map { it.label })
    }

    @Test
    fun aPageThatLoadedUnfilteredOffersToReload() {
        val unfiltered = page.copy(unfiltered = true)
        assertFalse(Action.AD_BLOCKING in actions(unfiltered))
        // In Ad blocking's place, at the head of Swift's own rows.
        assertEquals(actions(page).indexOf(Action.AD_BLOCKING), actions(unfiltered).indexOf(Action.RELOAD_TO_BLOCK))
        val reload = row(unfiltered, Action.RELOAD_TO_BLOCK)
        assertEquals("Reload to block ads", reload.label)
        assertNull(reload.checked)
        assertTrue(reload.enabled)
        // Not on the new tab page, whatever its tab loaded before.
        assertTrue(Action.AD_BLOCKING in actions(newTab.copy(unfiltered = true)))
    }

    @Test
    fun muteShowsOnlyWhileTheTabHasSound() {
        assertFalse(Action.MUTE in moreActions(page))
        val playing = page.copy(sound = true)
        // First of the rows about what plays, behind "More tools".
        assertEquals(moreActions(playing).indexOf(Action.SPEED) - 1, moreActions(playing).indexOf(Action.MUTE))
        assertFalse(Action.MUTE in actions(playing))
        assertEquals(false, row(playing, Action.MUTE).checked)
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

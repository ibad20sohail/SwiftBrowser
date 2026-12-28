package com.swiftbrowser.ui

import android.view.View
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.adblock.AdBlock
import com.swiftbrowser.adblock.AdLevel
import com.swiftbrowser.core.L
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.media.Helper
import com.swiftbrowser.media.SleepTimer
import com.swiftbrowser.tabs.Tab
import com.swiftbrowser.tabs.TabHistory
import com.swiftbrowser.tabs.TabManager
import com.swiftbrowser.tabs.TabRules
import com.swiftbrowser.vpn.Vpn
import java.lang.ref.WeakReference

/**
 * 3.2.1: what the main menu holds, as Chrome's does: five round buttons across its top (back, forward,
 * bookmark, download, refresh), Chrome's rows in Chrome's order with its hairlines between the groups,
 * then Swift's own three (ad blocking, Lite mode, the VPN) and "More tools", then Settings and help.
 * A row with nothing to work on is dimmed; what is on has its box ticked.
 *
 * 3.2.2: the rest of Swift's own things (what the old menu's tiles did) is a second, short menu behind
 * "More tools" ([more]): all in one list, the menu had 34 rows, twice Chrome's, and read as clutter.
 *
 * Decided from a few plain facts about the tab on screen ([State]), with no Android in it, so the PC's
 * tests can check the order, the hairlines and what the new tab page dims.
 */
object MenuRows {
    /** Everything the menu does: its five buttons (the last one is Refresh, or Stop while the page loads), then its rows. */
    enum class Action {
        BACK, FORWARD, BOOKMARK, DOWNLOAD, REFRESH, STOP,
        NEW_TAB, INCOGNITO_TAB, GROUP,
        HISTORY, SITE,
        DOWNLOADS, BOOKMARKS, RECENT_TABS,
        ZOOM,
        SHARE, FIND, TRANSLATE, READER, DESKTOP,
        VPN,
        MORE,
        DARK, FULL_SCREEN,
        SAVE, SAVE_PDF, HIDE_AD, COPY, PAGE_QR, SCAN,
        MUTE, SPEED, SLEEP,
        CLOSE_ALL, QUIT,
        SETTINGS,
    }

    /** What the tab's address is: none (a new tab), a website's, reader view's, or anything else (a file, a page of the engine's own). */
    enum class Address { NONE, WEB, READER, OTHER }

    /** The tab on screen and Swift's switches, as far as the menu shows them. */
    data class State(
        /**
         * The new tab page is on screen: a new tab, or the home page shown over a page. Nothing of a
         * page is offered then, as in the address bar (the old menu went on working on the page underneath).
         */
        val home: Boolean = false,
        val address: Address = Address.NONE,
        /** The engine holds the tab's page. */
        val live: Boolean = false,
        /** The page's site can have settings of its own (Site controls, Zoom). */
        val site: Boolean = false,
        /** Back has a step to take in this tab, and Forward a page to go to. */
        val canGoBack: Boolean = false,
        val canGoForward: Boolean = false,
        val loading: Boolean = false,
        val bookmarked: Boolean = false,
        val desktop: Boolean = false,
        val incognito: Boolean = false,
        /** Swift found videos on the page: the download button lists them. */
        val videos: Boolean = false,
        /** The tab plays sound or is muted: it can be muted or unmuted. */
        val sound: Boolean = false,
        val muted: Boolean = false,
        /** There is a group to choose (another one, or the tab's own to leave): the group picker opens. */
        val groups: Boolean = false,
        /** Ad blocking is on for all sites (only then can a part of a page be hidden). */
        val adBlocker: Boolean = true,
        val dark: Boolean = false,
        val fullScreen: Boolean = false,
        val sleepTimer: Boolean = false,
        /** The tab's playback speed in words ("1.5×") when it isn't the normal one. */
        val speed: String? = null,
        /** 3.3.0: Swift's VPN is on (or connecting), as the new tab page's VPN button shows it. */
        val vpn: Boolean = false,
        /** 3.3.0: the VPN row's words: "VPN", or where it is ("VPN · Japan") or what it is doing. */
        val vpnLabel: String = "VPN",
    ) {
        /** A website's page is on screen. */
        val web: Boolean get() = !home && address == Address.WEB

        /** A page the engine shows is on screen: a website's, reader view, a file. */
        val page: Boolean get() = !home && live

        val reader: Boolean get() = !home && address == Address.READER

        /** The page can be shown in reader view and read aloud, or is in reader view. */
        val article: Boolean get() = (web && page) || reader
    }

    /**
     * 3.3.0: the VPN row's words from the new tab page button's [look]: "VPN · Japan" while connected
     * there, "VPN · connecting…" and the like on the way, plain "VPN" while off (its box says off).
     */
    internal fun vpnLabel(look: HomeSwitchRules.Look, state: Vpn.State): String = when {
        look.on -> look.label
        look.label == "VPN off" -> "VPN"
        state == Vpn.State.OFF && !look.label.endsWith("…") -> "VPN"
        else -> "VPN · " + look.label.replaceFirstChar { it.lowercase() }
    }

    /** One of the round buttons across the top; [active]: in the accent (the star of a bookmarked page). */
    data class Button(val action: Action, val icon: Int, val label: String, val enabled: Boolean = true, val active: Boolean = false)

    /** A row: its icon and words, whether it can be used on this page, and its tick box ([checked] null: none). */
    data class Row(val action: Action, val icon: Int, val label: String, val enabled: Boolean = true, val checked: Boolean? = null)

    /** In [rows]: a hairline between two groups. */
    val DIVIDER: Row? = null

    /** The buttons across the top, in Chrome's order. */
    fun buttons(s: State): List<Button> {
        val starred = s.web && s.bookmarked
        val loading = !s.home && s.loading
        return listOf(
            Button(Action.BACK, R.drawable.ic_back, "Back", enabled = s.canGoBack),
            Button(Action.FORWARD, R.drawable.ic_forward, "Forward", enabled = !s.home && s.canGoForward),
            Button(Action.BOOKMARK, if (starred) R.drawable.ic_star else R.drawable.ic_star_border, if (starred) "Remove bookmark" else "Bookmark", enabled = s.web, active = starred),
            // The videos Swift found on the page, or else the page itself, saved to read offline.
            Button(Action.DOWNLOAD, R.drawable.ic_download, "Download", enabled = (!s.home && s.videos) || (s.web && s.page)),
            // Stop while the page loads: the button does what it showed, also if the page has loaded since.
            Button(
                if (loading) Action.STOP else Action.REFRESH, if (loading) R.drawable.ic_close else R.drawable.ic_refresh,
                if (loading) "Stop" else "Refresh", enabled = !s.home && s.address != Address.NONE,
            ),
        )
    }

    /**
     * The rows from top to bottom, [DIVIDER] between their groups. 3.2.3: on the new tab page the rows
     * that need a page aren't there at all (they were dimmed: eight grey rows); Ad blocking and the VPN
     * moved to the new tab page's buttons, Lite mode to Settings, and Delete browsing data, Listen to
     * this page, Add to Home screen and Help went (History, reader view, Settings → About have them).
     */
    fun rows(s: State): List<Row?> = tidy(s, buildList {
        // Chrome's rows, in Chrome's order and groups, in Chrome's words where Swift does the same thing.
        add(Row(Action.NEW_TAB, R.drawable.ic_new_tab_box, "New tab"))
        add(Row(Action.INCOGNITO_TAB, R.drawable.ic_incognito, "New Incognito tab"))
        add(Row(Action.GROUP, R.drawable.ic_tab_group, if (s.groups) "Add tab to group" else "Add tab to new group"))
        add(DIVIDER)
        add(Row(Action.HISTORY, R.drawable.ic_history, "History"))
        add(Row(Action.SITE, R.drawable.ic_tune, "Site controls", enabled = s.web && s.site))
        add(DIVIDER)
        add(Row(Action.DOWNLOADS, R.drawable.ic_download_done, "Downloads"))
        add(Row(Action.BOOKMARKS, R.drawable.ic_star, "Bookmarks"))
        add(Row(Action.RECENT_TABS, R.drawable.ic_devices, "Recent tabs"))
        add(DIVIDER)
        add(Row(Action.ZOOM, R.drawable.ic_zoom, "Zoom", enabled = s.web && s.site))
        add(DIVIDER)
        add(Row(Action.SHARE, R.drawable.ic_share, "Share…", enabled = s.web))
        add(Row(Action.FIND, R.drawable.ic_find, "Find in page", enabled = s.page))
        add(Row(Action.TRANSLATE, R.drawable.ic_translate, "Translate…", enabled = s.web && s.page))
        add(Row(Action.READER, R.drawable.ic_article, if (s.reader) "Hide Reading mode" else "Show Reading mode", enabled = s.article))
        add(Row(Action.DESKTOP, R.drawable.ic_desktop, "Desktop site", enabled = !s.home, checked = s.desktop))
        add(DIVIDER)
        // 3.3.0: the VPN on or off, as the new tab page's button turns it (the user's wish): both show it alike.
        add(Row(Action.VPN, R.drawable.ic_vpn, s.vpnLabel, checked = s.vpn))
        // 3.2.2: everything else of Swift's own, in a menu of its own ([more]).
        add(Row(Action.MORE, R.drawable.ic_more_tools, "More tools"))
        add(DIVIDER)
        add(Row(Action.SETTINGS, R.drawable.ic_settings, "Settings"))
    })

    /**
     * 3.2.3: on the new tab page, the rows that can't be used there go (elsewhere they stay, dimmed, as
     * in Chrome); then no hairline is left at either end or next to another one.
     */
    private fun tidy(s: State, rows: List<Row?>): List<Row?> {
        val kept = if (s.home) rows.filter { it == null || it.enabled } else rows
        val out = ArrayList<Row?>()
        for (r in kept) {
            if (r == null && (out.isEmpty() || out.last() == null)) continue
            out += r
        }
        if (out.isNotEmpty() && out.last() == null) out.removeAt(out.size - 1)
        return out
    }

    /**
     * 3.2.2: the rows of the menu "More tools" opens, [DIVIDER] between their groups: the look, what
     * can be done with the page, what plays, and leaving.
     */
    fun more(s: State): List<Row?> = tidy(s, buildList {
        add(Row(Action.DARK, R.drawable.ic_dark, "Dark mode", checked = s.dark))
        add(Row(Action.FULL_SCREEN, R.drawable.ic_fullscreen, "Full screen", checked = s.fullScreen))
        add(DIVIDER)
        // 3.4.0: the page itself, for Saved pages, or a PDF in Downloads; from incognito only the PDF.
        if (!s.incognito) add(Row(Action.SAVE, R.drawable.ic_offline, "Save offline", enabled = s.web && s.page))
        add(Row(Action.SAVE_PDF, R.drawable.ic_documents, "Save as PDF", enabled = s.web && s.page))
        add(Row(Action.HIDE_AD, R.drawable.ic_block, "Hide an ad", enabled = s.web && s.page && s.adBlocker))
        add(Row(Action.COPY, R.drawable.ic_copy, "Copy address", enabled = s.web))
        add(Row(Action.PAGE_QR, R.drawable.ic_qr_code, "QR code for this page", enabled = s.web))
        add(Row(Action.SCAN, R.drawable.ic_qr, "Scan a QR code"))
        add(DIVIDER)
        // Only while the tab plays sound or is muted, as its speaker in the tab grid.
        if (s.sound) add(Row(Action.MUTE, R.drawable.ic_volume_off, "Mute this tab", checked = s.muted))
        // Not a switch: a speed other than the normal one is said in its name, as in the Videos sheet.
        add(Row(Action.SPEED, R.drawable.ic_speed, if (s.speed == null) "Playback speed" else "Playback speed (${s.speed})"))
        add(Row(Action.SLEEP, R.drawable.ic_timer, "Sleep timer", checked = s.sleepTimer))
        add(DIVIDER)
        add(Row(Action.CLOSE_ALL, R.drawable.ic_close, if (s.incognito) "Close Incognito tabs" else "Close all tabs"))
        add(Row(Action.QUIT, R.drawable.ic_quit, "Quit"))
    })
}

/**
 * 3.2.1: the main menu, from the menu button in the address bar: Chrome's popup ([ChromeMenu]) with
 * the buttons and rows [MenuRows] gives for the tab on screen. It took the place of the sheet of
 * tiles that slid up from the bottom (QuickMenu, with its pages and its arranging): the rows have one
 * order, Chrome's. Whatever is chosen closes the menu first, as in Chrome; a switch (dark mode, full
 * screen) shows its new state the next time the menu opens. 3.2.3: but Desktop site, which flips in place.
 */
object AppMenu {
    /** The tab the menu last opened on. */
    private var openedOn: WeakReference<Tab>? = null

    /** The button the menu last opened from: "More tools" opens its menu from there too. */
    private var openedFrom: WeakReference<View>? = null

    /** Shows the menu for the tab on screen, growing out of [anchor] (the menu button). */
    fun show(a: MainActivity, anchor: View) {
        val tab = TabManager.current ?: return
        openedOn = WeakReference(tab)
        openedFrom = WeakReference(anchor)
        val state = state(a, tab)
        val top = MenuRows.buttons(state).map { b ->
            // 3.2.4: Back and Forward held list the tab's pages that way, as Chrome's do (when there are any).
            val pages = when (b.action) {
                MenuRows.Action.BACK -> historySteps(tab, forward = false)
                MenuRows.Action.FORWARD -> historySteps(tab, forward = true)
                else -> emptyList()
            }
            val held = if (pages.isEmpty()) null else ({ showHistory(a, tab, pages) })
            ChromeMenu.TopButton(b.icon, b.label, b.enabled, b.active, held) { run(a, tab, b.action) }
        }
        ChromeMenu.show(a, anchor, entries(a, tab, MenuRows.rows(state)), top, look(a, tab))
    }

    /**
     * 3.2.4: the pages Back ([forward] false) or Forward held lists: the engine's history of the tab,
     * and before its first page the new tab page it was opened from (where Back goes from there). None
     * while the new tab page covers the page or the page is still to be restored (Back can't go there).
     */
    private fun historySteps(tab: Tab, forward: Boolean): List<TabHistory.Step> {
        if (tab.homeShown || TabManager.isRestoring(tab)) return emptyList()
        val live = tab.history.takeIf { tab.session != null }
        return if (forward) {
            if (tab.canGoForward) TabHistory.forward(live) else emptyList()
        } else {
            TabHistory.back(live.takeIf { tab.canGoBack }, home = tab.leftHome && !tab.isHome)
        }
    }

    /**
     * 3.2.4: the list of [steps] in the main menu's place (as "More tools" opens), nearest first,
     * then "Show full history". A page chosen is gone to in the tab, so many steps away.
     */
    private fun showHistory(a: MainActivity, tab: Tab, steps: List<TabHistory.Step>) {
        if (TabManager.current !== tab || a.isFinishing || a.isDestroyed) return
        val anchor = openedFrom?.get()?.takeIf { it.isAttachedToWindow } ?: return
        val rows = ArrayList<ChromeMenu.Entry>()
        for (s in steps) {
            rows += if (s.index == TabHistory.HOME) {
                ChromeMenu.Item(R.drawable.ic_new_tab_box, if (tab.incognito) "Incognito tab" else "New tab") { goTo(a, tab, s) }
            } else {
                ChromeMenu.Item(R.drawable.ic_globe, s.title.ifBlank { UrlUtils.display(s.url) }, page = s.url) { goTo(a, tab, s) }
            }
        }
        rows += ChromeMenu.Item(R.drawable.ic_history, "Show full history") {
            if (!a.isFinishing && !a.isDestroyed) a.openList(HistoryActivity::class.java)
        }
        ChromeMenu.show(a, anchor, rows, look = look(a, tab))
    }

    /** 3.2.4: to the page [step] chose, if the tab is still on screen and its history still has it there. */
    private fun goTo(a: MainActivity, tab: Tab, step: TabHistory.Step) {
        if (TabManager.current !== tab || a.isFinishing || a.isDestroyed) return
        if (step.index == TabHistory.HOME) {
            if (tab.leftHome && !tab.isHome && !tab.homeShown) TabManager.returnHome(tab)
            return
        }
        if (TabHistory.stillThere(tab.history.takeIf { tab.session != null }, step)) TabManager.goToHistory(tab, step.index)
    }

    /** 3.2.2: the menu behind "More tools", in the main menu's place, read from the tab as it opens. */
    private fun showMore(a: MainActivity, tab: Tab) {
        val anchor = openedFrom?.get()?.takeIf { it.isAttachedToWindow } ?: return
        ChromeMenu.show(a, anchor, entries(a, tab, MenuRows.more(state(a, tab))), look = look(a, tab))
    }

    private fun entries(a: MainActivity, tab: Tab, rows: List<MenuRows.Row?>): List<ChromeMenu.Entry> = rows.map { row ->
        if (row == null) ChromeMenu.Divider
        // 3.2.3: Desktop site flips in place, the menu staying open over the page as it switches.
        else ChromeMenu.Item(row.icon, row.label, row.enabled, row.checked, toggles = row.action == MenuRows.Action.DESKTOP,
            opensSheet = row.action == MenuRows.Action.SLEEP,
        ) { run(a, tab, row.action) }
    }

    /** An incognito tab's menu is dark grey in the light look too, as its address bar is. */
    private fun look(a: MainActivity, tab: Tab) = if (tab.incognito) ChromeMenu.incognito(a) else ChromeMenu.look(a)

    /**
     * [tab] is on show: a menu opened on another tab closes, as it was about that one (a link another
     * app sent opened a tab under it, say). The same tab shown again (its new window opened) keeps it.
     */
    fun onTabShown(tab: Tab) {
        if (openedOn?.get() !== tab) ChromeMenu.dismiss()
    }

    /** What the menu shows of [tab] and of Swift's switches, read as it opens. */
    private fun state(a: MainActivity, tab: Tab): MenuRows.State {
        val prefs = SwiftApp.prefs
        val site = UrlUtils.site(tab.url)
        val web = UrlUtils.isHttp(tab.url)
        return MenuRows.State(
            home = tab.showsHome,
            address = when {
                tab.isBlank -> MenuRows.Address.NONE
                web -> MenuRows.Address.WEB
                Helper.isReaderUrl(tab.url) -> MenuRows.Address.READER
                else -> MenuRows.Address.OTHER
            },
            live = !tab.isHome && tab.session != null,
            site = site != null,
            canGoBack = a.canStepBack(tab),
            canGoForward = tab.canGoForward && tab.session != null,
            loading = tab.loading,
            bookmarked = web && !tab.showsHome && bookmarked(tab),
            desktop = tab.desktop,
            incognito = tab.incognito,
            videos = tab.media.isNotEmpty(),
            sound = TabRules.sound(tab.playing, tab.muted) != TabRules.Sound.NONE,
            muted = tab.muted,
            // As Sheets.chooseGroup decides: with no group to choose, it makes a new one straight away.
            groups = tab.groupId != null || TabManager.groupsFor(tab.incognito, tab.profileId).isNotEmpty(),
            adBlocker = AdBlock.global != AdLevel.OFF,
            dark = prefs.darkMode,
            fullScreen = prefs.fullScreen,
            sleepTimer = SleepTimer.label() != null,
            speed = if (tab.speed != 1.0) a.formatSpeed(tab.speed) else null,
            vpn = Vpn.state == Vpn.State.ON || Vpn.state == Vpn.State.CONNECTING,
            vpnLabel = MenuRows.vpnLabel(HomeSwitchRules.vpnLook(Vpn.state, Vpn.wanted, Vpn.testing, Vpn.current()?.country, Vpn.current()?.countryName), Vpn.state),
        )
    }

    /**
     * Whether [tab]'s page is bookmarked. Read here, as the menu opens (one look-up by the page's
     * address, as the address bar's star does): Chrome's menu is built once, so its star can't fill
     * in a moment later, as the old menu's did when the answer came from another thread.
     */
    private fun bookmarked(tab: Tab): Boolean = try {
        SwiftApp.db.isBookmarked(tab.profileId, tab.url)
    } catch (e: Exception) {
        L.w("Couldn't ask whether the page is bookmarked", e)
        false
    }

    /** What each button and row does, once the menu has closed. */
    private fun run(a: MainActivity, tab: Tab, action: MenuRows.Action) {
        // The menu was about the tab it opened on: nothing is done to another one, or to a screen that has gone.
        if (TabManager.current !== tab || a.isFinishing || a.isDestroyed) return
        val prefs = SwiftApp.prefs
        when (action) {
            MenuRows.Action.BACK -> a.stepBack(tab)
            MenuRows.Action.FORWARD -> TabManager.goForward(tab)
            MenuRows.Action.BOOKMARK -> a.toggleBookmark(tab)
            // The videos Swift found on the page (what the address bar's download button lists), or the page itself.
            MenuRows.Action.DOWNLOAD -> if (tab.media.isNotEmpty()) Sheets.videos(a, tab) else PageActions.savePage(a, tab)
            MenuRows.Action.REFRESH -> TabManager.reload(tab)
            MenuRows.Action.STOP -> tab.session?.stop()

            MenuRows.Action.NEW_TAB -> TabManager.newTab(incognito = false)
            MenuRows.Action.INCOGNITO_TAB -> TabManager.newTab(incognito = true)
            MenuRows.Action.GROUP -> Sheets.chooseGroup(a, tab)
            MenuRows.Action.HISTORY -> a.openList(HistoryActivity::class.java)
            // The site's own settings, as the icon in front of the address opens them.
            MenuRows.Action.SITE -> UrlUtils.site(tab.url)?.let { Sheets.siteSettings(a, it, tab) }
            MenuRows.Action.DOWNLOADS -> a.openDownloads()
            MenuRows.Action.BOOKMARKS -> a.openList(BookmarksActivity::class.java)
            MenuRows.Action.RECENT_TABS -> a.openList(RecentTabsActivity::class.java)
            MenuRows.Action.ZOOM -> Sheets.textSize(a, tab)
            MenuRows.Action.SHARE -> a.share(tab.url)
            MenuRows.Action.FIND -> a.openFind()
            MenuRows.Action.TRANSLATE -> Translate.sheet(a, tab)
            MenuRows.Action.READER -> PageActions.reader(a, tab)
            MenuRows.Action.DESKTOP -> TabManager.setDesktop(tab, !tab.desktop)
            // 3.3.0: what the new tab page's VPN button does (turn it on at the fastest place, off, or its sheet).
            MenuRows.Action.VPN -> afterMenuGone(a) { HomeActions.vpn(a) }

            MenuRows.Action.MORE -> showMore(a, tab)
            // The screen is made again in the other look, under a picture of this one that fades away
            // (ThemeFade): taken once the menu has gone, or the menu would stay on show in that picture.
            MenuRows.Action.DARK -> afterMenuGone(a) { Sheets.setDarkMode(!prefs.darkMode) }
            MenuRows.Action.FULL_SCREEN -> {
                prefs.fullScreen = !prefs.fullScreen
                a.applySystemBars()
            }
            MenuRows.Action.SAVE -> PageActions.savePage(a, tab)
            MenuRows.Action.SAVE_PDF -> PageActions.savePdf(a, tab)
            MenuRows.Action.HIDE_AD -> if (AdBlock.pickElement(tab)) {
                a.snack("Tap the ad or banner you want gone, then Create. It stays hidden on this site.", long = true)
            } else {
                a.snack("The ad blocker is still starting on this page. Try again in a moment.")
            }
            MenuRows.Action.COPY -> a.copy(tab.url)
            MenuRows.Action.PAGE_QR -> PageActions.showQr(a, tab)
            MenuRows.Action.SCAN -> a.scanQr()
            MenuRows.Action.MUTE -> {
                Helper.setMuted(tab, !tab.muted)
                a.snack(if (tab.muted) "Tab muted" else "Tab unmuted")
            }
            MenuRows.Action.SPEED -> Sheets.speed(a, tab)
            MenuRows.Action.SLEEP -> Sheets.sleepTimer(a)
            MenuRows.Action.CLOSE_ALL -> closeAll(a, tab)
            MenuRows.Action.QUIT -> ClearData.quit(a)

            MenuRows.Action.SETTINGS -> a.openList(SettingsActivity::class.java)
        }
    }

    /**
     * [action] once the closing menu is out of sight: its fade takes 150 ms (ChromeMenu), so a little
     * longer than that. At once with Android's animations off: the menu is gone already.
     */
    private fun afterMenuGone(a: MainActivity, action: () -> Unit) {
        if (!Motion.enabled(a)) {
            action()
            return
        }
        a.window.decorView.postDelayed({ if (!a.isFinishing && !a.isDestroyed) action() }, Motion.NORMAL)
    }

    /** Normal tabs close at once, with Undo (2.3); incognito ones ask first, as their data goes for good. */
    private fun closeAll(a: MainActivity, tab: Tab) {
        if (!tab.incognito) {
            TabManager.closeAll(false)
            return
        }
        Dialogs.confirm(a, "Close all incognito tabs?", "Their cookies and site data are deleted.", "Close all", danger = true) {
            TabManager.closeAll(true)
        }
    }
}

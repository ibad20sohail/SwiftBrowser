package com.swiftbrowser.ui

import android.content.Context
import android.content.ContextWrapper
import android.view.View
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.news.News
import com.swiftbrowser.news.Story
import com.swiftbrowser.tabs.TabManager
import com.swiftbrowser.vpn.Vpn

/**
 * 3.2.1: what the new tab page's own buttons do in the browser's screen: the round buttons under
 * the search box, the search box's QR button, and a story's share button and ⋮ menu. They go
 * straight to what the browser's screen has already (as the menu's buttons do), so nothing had to be
 * added there.
 */
internal object HomeActions {
    /** The browser's screen the page is in. */
    private fun browser(ctx: Context): MainActivity? {
        var c: Context? = ctx
        while (c != null) {
            if (c is MainActivity) return c
            c = (c as? ContextWrapper)?.baseContext
        }
        return null
    }

    /**
     * 3.2.2: Google's AI Mode, the page Chrome's "AI Mode" button opens (its search page with "udm=50").
     * It is a page of Google's like any other: Swift itself has no AI in it.
     */
    const val AI_MODE = "https://www.google.com/search?udm=50"

    fun incognitoTab() {
        TabManager.newTab(incognito = true)
    }

    /**
     * 3.2.3: the VPN switch (HomeSwitchRules.vpnTap): on at the fastest location, off, or the VPN
     * sheet. The fastest is the first of the last speed test, as the sheet ranks them (Vpn.ranked);
     * before any test in this run, the location chosen last. 3.2.4: says what the tap turned it to
     * (null: the sheet opened instead), for the switch's tick.
     */
    fun vpn(ctx: Context): Boolean? {
        val a = browser(ctx) ?: return null
        return when (HomeSwitchRules.vpnTap(Vpn.state, Vpn.wanted, Vpn.testing, Vpn.locations().isNotEmpty())) {
            HomeSwitchRules.VpnTap.OPEN_SHEET -> {
                a.showVpnSheet()
                null
            }
            HomeSwitchRules.VpnTap.TURN_OFF -> {
                VpnUi.turnOff(a)
                false
            }
            HomeSwitchRules.VpnTap.TURN_ON -> {
                val fastest = if (Vpn.testResults.isEmpty()) Vpn.current() else Vpn.ranked(Vpn.locations()).firstOrNull()
                a.turnOnVpn(fastest)
                true
            }
        }
    }

    /** 3.2.3: the ad blocker switch opens the Ad blocking sheet, as the menu's row did. */
    fun adBlocking(ctx: Context) {
        browser(ctx)?.let { Sheets.shield(it) }
    }

    fun scanQr(ctx: Context) {
        browser(ctx)?.scanQr()
    }

    fun share(ctx: Context, story: Story) {
        browser(ctx)?.share(story.url)
    }

    /** A short message at the bottom of the browser's screen (above the address bar when that is there). */
    fun say(ctx: Context, text: String) {
        browser(ctx)?.snack(text)
    }

    /**
     * A story's ⋮ menu: what holding the story offers, as Chrome's popup menu out of the button.
     * [changed] runs after its site was hidden, and after that was undone: the news shows again without (or with) it.
     */
    fun storyMenu(anchor: View, story: Story, changed: () -> Unit) {
        val a = browser(anchor.context) ?: return
        ChromeMenu.show(
            a, anchor,
            listOf(
                ChromeMenu.Item(R.drawable.ic_new_tab_box, "Open in new tab") { TabManager.newTab(story.url, incognito = false) },
                ChromeMenu.Item(R.drawable.ic_incognito, "Open in incognito tab") { TabManager.newTab(story.url, incognito = true) },
                ChromeMenu.Item(R.drawable.ic_share, "Share") { a.share(story.url) },
                ChromeMenu.Item(R.drawable.ic_copy, "Copy link") { a.copy(story.url) },
                ChromeMenu.Divider,
                ChromeMenu.Item(R.drawable.ic_block, "Hide this site") {
                    News.hideSource(story.source)
                    changed()
                    a.snack("Stories from ${story.source} are hidden", "Undo") {
                        SwiftApp.prefs.newsHidden = SwiftApp.prefs.newsHidden - story.source
                        changed()
                    }
                },
            ),
        )
    }
}

package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0: the tabs button stays in the address bar, as the menu button does (ToolbarButtons.fromSaved). */
class ToolbarButtonsTest {
    @Test
    fun aBarArrangedWithoutTabsGetsItBackBeforeTheMenu() {
        val l = ToolbarButtons.fromSaved("profile,home|menu") { false }
        assertEquals(listOf("profile", "home"), l.left)
        assertEquals(listOf("tabs", "menu"), l.right)
    }

    @Test
    fun aFullBarMakesRoomForTabsFromTheLeft() {
        val l = ToolbarButtons.fromSaved("profile,home|share,menu") { false }
        assertEquals(listOf("home"), l.left)
        assertEquals(listOf("share", "tabs", "menu"), l.right)
    }

    @Test
    fun movedTabsAndMenuStayWhereTheyAre() {
        val l = ToolbarButtons.fromSaved("tabs,profile|menu") { false }
        assertEquals(listOf("tabs", "profile"), l.left)
        assertEquals(listOf("menu"), l.right)
    }

    @Test
    fun aMenuOnTheLeftHasTabsAddedOnTheRight() {
        val l = ToolbarButtons.fromSaved("menu|share") { false }
        assertEquals(listOf("menu"), l.left)
        assertEquals(listOf("share", "tabs"), l.right)
    }

    /** 3.2.1: until the bar is arranged it has Chrome's buttons; a home button turned off before 2.2 stays off. */
    @Test
    fun beforeArrangingTheBarHasChromesButtons() {
        val l = ToolbarButtons.fromSaved(null) { true }
        assertEquals(listOf("home"), l.left)
        assertEquals(listOf("new_tab", "tabs", "menu"), l.right)
        assertEquals(ToolbarButtons.defaultLayout().encode(), l.encode())
        val without = ToolbarButtons.fromSaved(null) { false }
        assertEquals(emptyList<String>(), without.left)
        assertEquals(listOf("new_tab", "tabs", "menu"), without.right)
    }

    /** 3.2.1: a bar arranged before stays as arranged, the profile's button in it included. */
    @Test
    fun anArrangedBarStaysAsItWas() {
        val l = ToolbarButtons.fromSaved("profile,home|tabs,menu") { true }
        assertEquals(listOf("profile", "home"), l.left)
        assertEquals(listOf("tabs", "menu"), l.right)
        assertEquals("home|new_tab,tabs,menu", ToolbarButtons.fromSaved("home|new_tab,tabs,menu") { false }.encode())
    }

    @Test
    fun neverMoreThanFourAndNeverWithoutMenuOrTabs() {
        val l = ToolbarButtons.fromSaved("profile,home,share,bookmark|reload,new_tab,unknown") { false }
        assertEquals(ToolbarButtons.MAX, l.size)
        assertTrue(l.has("menu"))
        assertTrue(l.has("tabs"))
        assertEquals(ToolbarButtons.MAX, ToolbarButtons.defaultLayout().size)
    }

    // ------------------------------------------------------------------ 3.2.1: what the bar shows where

    private fun shown(l: ToolbarButtons.Layout, home: Boolean = false, incognito: Boolean = false, video: Boolean = false): Pair<List<String>, List<String>> {
        val s = ToolbarButtons.State(home, incognito, video)
        val p = ToolbarButtons.places(l)
        return p.left.filter { ToolbarButtons.shows(it, l, s) } to p.right.filter { ToolbarButtons.shows(it, l, s) }
    }

    @Test
    fun onAPageChromesButtons() {
        assertEquals(listOf("home") to listOf("new_tab", "tabs", "menu"), shown(ToolbarButtons.defaultLayout()))
    }

    @Test
    fun onTheNewTabPageTheProfileIsWhereChromeHasTheAccountsPicture() {
        // No New tab button there, and the profile's before the tabs button.
        assertEquals(listOf("home") to listOf("profile", "tabs", "menu"), shown(ToolbarButtons.defaultLayout(), home = true))
        // Incognito's own mark has the same place on its new tab page.
        assertEquals(listOf("home") to listOf("profile", "tabs", "menu"), shown(ToolbarButtons.defaultLayout(), home = true, incognito = true))
    }

    @Test
    fun inIncognitoThereIsNoNewTabButton() {
        assertEquals(listOf("home") to listOf("tabs", "menu"), shown(ToolbarButtons.defaultLayout(), incognito = true))
    }

    @Test
    fun aPagesVideosTakeTheNewTabButtonsPlace() {
        val l = ToolbarButtons.defaultLayout()
        assertEquals(listOf("home") to listOf(ToolbarButtons.VIDEO, "tabs", "menu"), shown(l, video = true))
        // In incognito too, where the place was empty; never over the new tab page.
        assertEquals(listOf("home") to listOf(ToolbarButtons.VIDEO, "tabs", "menu"), shown(l, incognito = true, video = true))
        assertFalse(ToolbarButtons.shows(ToolbarButtons.VIDEO, l, ToolbarButtons.State(home = true, incognito = false, video = true)))
        // The two stand side by side in the bar: whichever shows is in the same place.
        val right = ToolbarButtons.places(l).right
        assertEquals(right.indexOf("new_tab") - 1, right.indexOf(ToolbarButtons.VIDEO))
    }

    @Test
    fun withoutANewTabButtonTheVideosComeFirstAfterTheAddress() {
        val l = ToolbarButtons.fromSaved("profile,home|tabs,menu") { true }
        assertEquals(listOf("profile", "home") to listOf(ToolbarButtons.VIDEO, "tabs", "menu"), shown(l, video = true))
        // A New tab button moved before the address takes the videos with it.
        val moved = ToolbarButtons.fromSaved("new_tab,home|tabs,menu") { true }
        assertEquals(listOf(ToolbarButtons.VIDEO, "home") to listOf("tabs", "menu"), shown(moved, video = true))
    }

    @Test
    fun aProfileButtonArrangedIntoTheBarStaysOnPages() {
        val l = ToolbarButtons.fromSaved("profile,home|tabs,menu") { true }
        assertEquals(listOf("profile", "home") to listOf("tabs", "menu"), shown(l))
        assertEquals(listOf("profile", "home") to listOf("tabs", "menu"), shown(l, incognito = true))
        // And it is there once, where it was put, over the new tab page too.
        assertEquals(listOf("profile", "home") to listOf("tabs", "menu"), shown(l, home = true))
        assertEquals(1, ToolbarButtons.places(l).all.count { it == "profile" })
    }

    @Test
    fun theProfilesPlaceWhenTheTabsButtonWasMovedAway() {
        // Before the menu then, or at the end when that was moved too.
        assertEquals(listOf("tabs", "home") to listOf("profile", "menu"), shown(ToolbarButtons.fromSaved("tabs,home|menu") { true }, home = true))
        assertEquals(listOf("tabs", "menu") to listOf("share", "profile"), shown(ToolbarButtons.fromSaved("tabs,menu|share") { true }, home = true))
    }

    @Test
    fun everyButtonHasItsPlaceOnce() {
        for (saved in listOf(null, "profile,home|tabs,menu", "new_tab|reload,tabs,menu", "menu,tabs|", "home|share,bookmark,tabs,menu")) {
            val l = ToolbarButtons.fromSaved(saved) { true }
            val all = ToolbarButtons.places(l).all
            assertEquals(all.size, all.toSet().size)
            assertTrue(all.containsAll(l.left + l.right))
            assertTrue(ToolbarButtons.VIDEO in all)
            assertTrue("profile" in all)
        }
    }

    @Test
    fun theChangingButtonAndTheProfilesAreWider() {
        assertEquals(52, ToolbarButtons.widthDp("new_tab"))
        assertEquals(52, ToolbarButtons.widthDp(ToolbarButtons.VIDEO))
        assertEquals(52, ToolbarButtons.widthDp("profile"))
        for (key in listOf("home", "tabs", "menu", "reload", "share", "bookmark", "vpn", "scan")) assertEquals(48, ToolbarButtons.widthDp(key))
    }
}

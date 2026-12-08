package com.swiftbrowser.ui

/**
 * 3.2.1: the panes of the tab grid, as Chrome has them, and what the grid shows in each: the
 * incognito tabs (a pane only while there are any), the tabs, and the tab groups. Plain rules, so
 * they are tested on the PC (SwitcherPanesTest); TabSwitcherView does what they say.
 */
object SwitcherPanes {
    /** In the order of the switch's buttons. */
    enum class Pane { INCOGNITO, TABS, GROUPS }

    /** What shows under the bar: a pane itself, one group's tabs, the inactive tabs, or what a search found. */
    enum class Mode { PANE, GROUP, INACTIVE, SEARCH }

    /** The pane the grid opens on: the one the open tab is in. */
    fun opening(incognitoTab: Boolean): Pane = if (incognitoTab) Pane.INCOGNITO else Pane.TABS

    /** The switch's buttons, in Chrome's order: incognito's first, and only while incognito tabs are open. */
    fun buttons(incognitoTabs: Int): List<Pane> =
        if (incognitoTabs > 0) listOf(Pane.INCOGNITO, Pane.TABS, Pane.GROUPS) else listOf(Pane.TABS, Pane.GROUPS)

    /** The pane that shows when [wanted] is asked for: the incognito pane goes with its last tab. */
    fun shown(wanted: Pane, incognitoTabs: Int): Pane = if (wanted in buttons(incognitoTabs)) wanted else Pane.TABS

    /** The side a pane comes in from when it takes [from]'s place: Motion.FORWARD for one further along the switch, Motion.BACK otherwise. */
    fun direction(from: Pane, to: Pane): Int = if (to.ordinal > from.ordinal) Motion.FORWARD else Motion.BACK

    /**
     * Which bars the grid shows: [top], its own (New tab, the switch, the menu); [sub], a group's or
     * the inactive tabs' (Back, a title); [search], the search box, with a [back] arrow before it
     * while it is used (the bar makes way then, as in Chrome).
     */
    data class Bars(val top: Boolean, val sub: Boolean, val search: Boolean, val back: Boolean)

    fun bars(mode: Mode): Bars = when (mode) {
        Mode.PANE -> Bars(top = true, sub = false, search = true, back = false)
        Mode.SEARCH -> Bars(top = false, sub = false, search = true, back = true)
        Mode.GROUP, Mode.INACTIVE -> Bars(top = false, sub = true, search = false, back = false)
    }

    /**
     * Whether what shows is a list of rows rather than picture cards: when the user asked for the
     * list ([asList]), and always for the Tab groups pane's own list of groups.
     */
    fun rows(pane: Pane, mode: Mode, asList: Boolean): Boolean = asList || (pane == Pane.GROUPS && mode == Mode.PANE)

    /**
     * 3.2.3: how many across in a grid [gridWidthDp] wide (between its side paddings): cards as many
     * as fit at their narrowest ([TabCards.across]: two on a phone, five on a turned one), rows one
     * for every [MIN_ROW] dp (two on a turned phone).
     */
    fun columns(rows: Boolean, gridWidthDp: Float): Int =
        if (rows) (gridWidthDp / MIN_ROW).toInt().coerceAtLeast(1) else TabCards.across(gridWidthDp)

    /** 3.2.3: the narrowest a row of the list gets before one fewer goes across. */
    const val MIN_ROW = 360

    /**
     * 3.2.3: a short screen (a turned phone, [screenHeightDp] under 480): the grid's bars take no more
     * height than they need, so more of the cards shows ([BAR_COMPACT], and less room round the search box).
     */
    fun compactBars(screenHeightDp: Int): Boolean = screenHeightDp in 1 until 480

    /** The bar's height (dp): the address bar's 56, or 48 on a short screen (its buttons are 48 at most). */
    const val BAR = 56
    const val BAR_COMPACT = 48

    /** The search box's room from the bar and from the cards (dp): 8, or 4 on a short screen. */
    fun searchGap(compact: Boolean): Int = if (compact) 4 else 8

    /**
     * Whether cards can be dragged to another place, or onto each other to group them: among a
     * pane's tabs and inside a group, not in a search, among the inactive tabs or in the list of groups.
     */
    fun canArrange(pane: Pane, mode: Mode): Boolean = (mode == Mode.PANE && pane != Pane.GROUPS) || mode == Mode.GROUP

    /**
     * 3.2.4: whether pinned tabs are a strip of their own under the search box (PinnedStrip), as in
     * Chrome 144, rather than the first cards: in a pane of tabs, in the grid and in the list alike.
     * Not in the Tab groups pane (pinned tabs are in no group), a group, the inactive tabs (pinned
     * ones never become inactive) or a search, which lists every tab it finds as a card.
     */
    fun pinnedStrip(pane: Pane, mode: Mode): Boolean = mode == Mode.PANE && pane != Pane.GROUPS

    /** What the search box says while it is empty. */
    fun searchHint(pane: Pane): String = if (pane == Pane.INCOGNITO) "Search your incognito tabs" else "Search your tabs"
}

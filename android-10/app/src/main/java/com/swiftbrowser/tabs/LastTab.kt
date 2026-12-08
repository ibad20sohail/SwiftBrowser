package com.swiftbrowser.tabs

/**
 * 3.2.3: what follows when the open tab closes, as in Chrome: the tab that opened it, else the one
 * used last of those listed with it, else (the last incognito tab closed) the normal tab used last.
 * With none left no new tab opens by itself any more: the tab grid shows, empty, with its New tab
 * button. Plain rules, so the PC's tests check them (LastTabTest).
 */
object LastTab {
    /**
     * The tab to show after the open one closed, or null for none (the empty tab grid). [parentId]:
     * the closed tab's opener; [siblings]: the tabs listed with it that are left; [others]: the
     * normal tabs, for when the last incognito tab closed.
     */
    fun <T> next(parentId: Long?, siblings: List<T>, others: List<T>, id: (T) -> Long, lastUsed: (T) -> Long): T? =
        siblings.firstOrNull { parentId != null && id(it) == parentId }
            ?: siblings.maxByOrNull(lastUsed)
            ?: others.maxByOrNull(lastUsed)

    /** What Back does on the open tab grid. */
    enum class Back {
        /** Out of a group, the inactive tabs or a search, to the pane. */
        STEP,

        /** The grid goes and the open tab shows. */
        CLOSE_GRID,

        /** No tab is open: Swift goes to the background, as Back does when nothing is left. */
        LEAVE,
    }

    /** [inPane]: the grid shows one of its panes (not a group, the inactive tabs or a search); [hasTab]: a tab is open. */
    fun back(inPane: Boolean, hasTab: Boolean): Back = when {
        !inPane -> Back.STEP
        hasTab -> Back.CLOSE_GRID
        else -> Back.LEAVE
    }

    /**
     * A tab was just selected or opened: whether the grid goes to show it. Only the grid shown for no
     * tab ([forNoTab]) that is still [open] on one of its panes ([inPane]): a tab opened from outside
     * it (a QR code, a page from Settings or Recent tabs) would otherwise stay hidden under it. The
     * grid's own New tab and cards close it themselves; a new group shows its tabs instead.
     */
    fun closesGrid(forNoTab: Boolean, open: Boolean, inPane: Boolean): Boolean = forNoTab && open && inPane

    /**
     * At a start or a rebuild of the screen: whether a tab is shown first, before what Swift was
     * opened for. Yes when there is one to show ([hasTab]). Otherwise a blank one would be made: not
     * when the screen is rebuilt while no tab was open ([rebuiltWithNoTab]: the empty grid shows
     * again), nor when what Swift was opened for opens a tab itself ([intentOpensTab]: a link, the New
     * tab shortcut), which would leave an extra blank tab.
     */
    fun tabFirst(hasTab: Boolean, rebuiltWithNoTab: Boolean, intentOpensTab: Boolean): Boolean =
        hasTab || (!rebuiltWithNoTab && !intentOpensTab)

    /** The last tab closed as Swift is left (Back to the app that sent it, Quit): the empty grid comes without its motion. */
    fun gridMoves(leaving: Boolean): Boolean = !leaving
}

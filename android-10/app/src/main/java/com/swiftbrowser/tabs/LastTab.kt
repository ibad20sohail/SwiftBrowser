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
}

package com.swiftbrowser.tabs

/**
 * 3.2.4: a tab's own back and forward pages, as the engine last told them (Tab.history), and the
 * lists that holding the menu's Back or Forward shows, as Chrome's do: the nearest page first, at most
 * [MAX] of them. No Android in it, so the PC's tests check the order and the steps.
 */
object TabHistory {
    /** One page of the tab's history: its address and title (blank when the page gave none). */
    data class Page(val url: String, val title: String)

    /** The tab's pages, oldest first, and which of them is on screen. */
    class Snapshot(val pages: List<Page>, val index: Int)

    /**
     * A page to go to: [index] in the snapshot's pages ([HOME]: the new tab page the tab was opened
     * from), [steps] how far that is from the page on screen (negative: back).
     */
    data class Step(val index: Int, val steps: Int, val url: String, val title: String)

    /** Chrome lists about this many. */
    const val MAX = 15

    /** [Step.index] of the new tab page before the tab's first page. */
    const val HOME = -1

    /**
     * The pages behind the one on screen, the nearest first. [home]: the tab was opened from the
     * new tab page and Back from its first page returns there (Tab.leftHome), so that is the last.
     */
    fun back(s: Snapshot?, home: Boolean, max: Int = MAX): List<Step> {
        val out = ArrayList<Step>()
        if (s != null && s.index in s.pages.indices) {
            for (i in s.index - 1 downTo 0) {
                if (out.size >= max) return out
                val p = s.pages[i]
                out += Step(i, i - s.index, p.url, p.title)
            }
        }
        if (home && out.size < max) {
            val steps = if (s != null && s.index in s.pages.indices) -(s.index + 1) else -1
            out += Step(HOME, steps, "", "")
        }
        return out
    }

    /** The pages ahead of the one on screen, the nearest first. */
    fun forward(s: Snapshot?, max: Int = MAX): List<Step> {
        if (s == null || s.index !in s.pages.indices) return emptyList()
        val out = ArrayList<Step>()
        for (i in s.index + 1 until s.pages.size) {
            if (out.size >= max) break
            val p = s.pages[i]
            out += Step(i, i - s.index, p.url, p.title)
        }
        return out
    }

    /** Whether [step] can still be taken in [now] (the history may have changed since the list was made). */
    fun stillThere(now: Snapshot?, step: Step): Boolean =
        now != null && step.index in now.pages.indices && step.index != now.index && now.pages[step.index].url == step.url
}

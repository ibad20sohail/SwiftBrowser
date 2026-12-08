package com.swiftbrowser.ui

/**
 * 3.2.5: a menu's rows come in one after another as it opens (ChromeMenu), as Chrome's newest menus
 * do: the round buttons across its top first, together, then each row a moment after the one above,
 * all of it within [TOTAL_MS]. Only the rows in sight are counted: those further down are simply
 * there. Plain maths, tested on the PC (MenuStaggerTest).
 */
internal object MenuStagger {
    /** How long one row takes to fade in and rise. */
    const val ROW_MS = 100L

    /** The usual time between two rows. */
    const val STEP_MS = 18L

    /** Everything in by then, however many rows are in sight. */
    const val TOTAL_MS = 250L

    /** How far a row rises as it comes in (dp). */
    const val RISE_DP = 6

    /** The time between two rows when [rows] are in sight: [STEP_MS], less when that would run past [TOTAL_MS]. */
    fun step(rows: Int): Long {
        if (rows <= 1) return 0L
        return minOf(STEP_MS, (TOTAL_MS - ROW_MS) / (rows - 1))
    }

    /**
     * When the [index]th row in sight starts (0 the first; the top buttons are row 0 when there are
     * some, so they start straight away together and the first row after them).
     */
    fun delay(index: Int, rows: Int): Long = index.coerceAtLeast(0) * step(rows)
}

package com.swiftbrowser.ui

import android.content.Intent

/**
 * 3.2.5: Swift's own intents that bring a tab to the front (the playing video's and Read aloud's
 * notifications). Any app may open the browser's screen, and tab ids are easy to guess: without this
 * run's key, another app could bring an incognito tab or another profile's tab to the front. The key
 * is new at each start of Swift; the notifications that carry it go when Swift's process does.
 */
object TabIntents {
    private const val EXTRA_KEY = "tab_key"

    private val key = java.util.UUID.randomUUID().toString()

    /** [i], asking for the tab [id], with this run's key. */
    fun put(i: Intent, id: Long): Intent = i.putExtra(MainActivity.EXTRA_TAB_ID, id).putExtra(EXTRA_KEY, key)

    /** The tab [i] asks for, or Long.MIN_VALUE: none, or not asked by this run of Swift. */
    fun tabOf(i: Intent?): Long {
        i ?: return Long.MIN_VALUE
        return TabIntentRules.tab(i.getLongExtra(MainActivity.EXTRA_TAB_ID, Long.MIN_VALUE), i.getStringExtra(EXTRA_KEY), key)
    }

    /** Takes the tab and its key off [i] (it isn't followed twice). */
    fun clear(i: Intent) {
        i.removeExtra(MainActivity.EXTRA_TAB_ID)
        i.removeExtra(EXTRA_KEY)
    }
}

/** 3.2.5: plain, for tests: the tab [id] an intent asks for counts only with this run's key. */
object TabIntentRules {
    fun tab(id: Long, given: String?, mine: String): Long = if (id != Long.MIN_VALUE && given != null && given == mine) id else Long.MIN_VALUE
}

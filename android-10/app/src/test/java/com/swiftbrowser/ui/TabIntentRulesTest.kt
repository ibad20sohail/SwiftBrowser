package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** 3.2.5: another app can't bring a tab (an incognito one, another profile's) to the front. */
class TabIntentRulesTest {
    private val none = Long.MIN_VALUE

    @Test
    fun onlyThisRunsKeyPicksATab() {
        assertEquals(7L, TabIntentRules.tab(7L, "k", "k"))
        assertEquals(none, TabIntentRules.tab(7L, null, "k"))
        assertEquals(none, TabIntentRules.tab(7L, "guess", "k"))
        assertEquals(none, TabIntentRules.tab(7L, "", "k"))
        assertEquals(none, TabIntentRules.tab(none, "k", "k"))
    }
}

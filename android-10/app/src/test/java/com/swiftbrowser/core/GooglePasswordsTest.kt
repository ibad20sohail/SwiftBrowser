package com.swiftbrowser.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GooglePasswordsTest {
    @Test
    fun googleFillsOnlyOutsideIncognito() {
        assertTrue(GooglePasswords.autofill(google = true, incognito = false))
        assertFalse(GooglePasswords.autofill(google = true, incognito = true))
        // With Swift keeping the passwords, Android's autofill stays out of every tab.
        assertFalse(GooglePasswords.autofill(google = false, incognito = false))
        assertFalse(GooglePasswords.autofill(google = false, incognito = true))
    }

    @Test
    fun swiftAsksOnlyWhenItKeepsThePasswords() {
        assertTrue(GooglePasswords.swiftAsks(google = false))
        assertFalse(GooglePasswords.swiftAsks(google = true))
    }
}

package com.swiftbrowser.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GooglePasswordsTest {
    @Test
    fun googleFillsOnlyOutsideIncognito() {
        assertTrue(GooglePasswords.autofill(incognito = false))
        assertFalse(GooglePasswords.autofill(incognito = true))
    }

    @Test
    fun moveRowStaysWhilePasswordsAreLeft() {
        assertTrue(GooglePasswords.showMove(stored = 1))
        assertTrue(GooglePasswords.showMove(stored = 250))
        // Nothing left in Swift: the row is gone.
        assertFalse(GooglePasswords.showMove(stored = 0))
    }

    @Test
    fun deleteOfferedOnlyAfterAMoveAndWhileAnyAreLeft() {
        assertFalse(GooglePasswords.offerDelete(stored = 3, moved = false))
        assertTrue(GooglePasswords.offerDelete(stored = 3, moved = true))
        assertFalse(GooglePasswords.offerDelete(stored = 0, moved = true))
        assertFalse(GooglePasswords.offerDelete(stored = 0, moved = false))
    }
}

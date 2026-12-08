package com.swiftbrowser.ui

import android.view.HapticFeedbackConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.4: the feel of a switch turned on or off, and the incognito screenshot note said once. */
class ToggleFeelTest {
    @Test
    fun android14UsesItsOwnToggleFeels() {
        assertEquals(HapticFeedbackConstants.TOGGLE_ON, Haptics.toggleKind(on = true, sdk = 34))
        assertEquals(HapticFeedbackConstants.TOGGLE_OFF, Haptics.toggleKind(on = false, sdk = 36))
    }

    @Test
    fun olderPhonesFeelOnAndOffDifferently() {
        assertEquals(HapticFeedbackConstants.KEYBOARD_TAP, Haptics.toggleKind(on = true, sdk = 29))
        assertEquals(HapticFeedbackConstants.CLOCK_TICK, Haptics.toggleKind(on = false, sdk = 33))
        assertNotEquals(Haptics.toggleKind(true, 33), Haptics.toggleKind(false, 33))
    }

    @Test
    fun theScreenshotNoteShowsOncePerIncognitoSession() {
        val once = ScreenshotNotice.Once()
        // Not for a screenshot of a normal tab, and that doesn't use it up.
        assertFalse(once.tell(incognitoOnScreen = false))
        assertTrue(once.tell(incognitoOnScreen = true))
        assertFalse(once.tell(incognitoOnScreen = true))
        // The last incognito tab closed: the next session is told again.
        once.reset()
        assertTrue(once.tell(incognitoOnScreen = true))
    }
}

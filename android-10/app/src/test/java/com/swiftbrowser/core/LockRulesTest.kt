package com.swiftbrowser.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockRulesTest {
    private val minute = LockRules.AWAY_MS

    @Test
    fun aSwiftJustStartedIsLocked() {
        assertTrue(LockRules.locksApp(on = true, screenLock = true, leftAt = LockRules.JUST_STARTED, now = 5_000L))
        // Whatever the clock says so soon after the phone started.
        assertTrue(LockRules.locksApp(on = true, screenLock = true, leftAt = LockRules.JUST_STARTED, now = 0L))
    }

    @Test
    fun overAMinuteAwayLocksSwiftAndLessDoesNot() {
        val left = 1_000_000L
        assertFalse(LockRules.locksApp(on = true, screenLock = true, leftAt = left, now = left))
        assertFalse(LockRules.locksApp(on = true, screenLock = true, leftAt = left, now = left + 5_000L))
        // A minute exactly is still in time.
        assertFalse(LockRules.locksApp(on = true, screenLock = true, leftAt = left, now = left + minute))
        assertTrue(LockRules.locksApp(on = true, screenLock = true, leftAt = left, now = left + minute + 1))
        assertTrue(LockRules.locksApp(on = true, screenLock = true, leftAt = left, now = left + 3_600_000L))
    }

    @Test
    fun theTimeAllowedAwayIsWhatCounts() {
        val left = 1_000_000L
        assertFalse(LockRules.locksApp(on = true, screenLock = true, leftAt = left, now = left + 5_000L, awayMs = 5_000L))
        assertTrue(LockRules.locksApp(on = true, screenLock = true, leftAt = left, now = left + 5_001L, awayMs = 5_000L))
        // Five minutes allowed: three away is in time, where the minute Swift allows would have locked.
        assertFalse(LockRules.locksApp(on = true, screenLock = true, leftAt = left, now = left + 3 * minute, awayMs = 5 * minute))
        assertTrue(LockRules.locksApp(on = true, screenLock = true, leftAt = left, now = left + 3 * minute))
        // None allowed: locked whenever Swift comes back.
        assertTrue(LockRules.locksApp(on = true, screenLock = true, leftAt = left, now = left + 1, awayMs = 0L))
    }

    @Test
    fun aClockThatWentBackLocksRatherThanNot() {
        assertTrue(LockRules.locksApp(on = true, screenLock = true, leftAt = 1_000_000L, now = 999_000L))
    }

    @Test
    fun swiftStaysOpenWithTheSettingOff() {
        assertFalse(LockRules.locksApp(on = false, screenLock = true, leftAt = LockRules.JUST_STARTED, now = 5_000L))
        assertFalse(LockRules.locksApp(on = false, screenLock = true, leftAt = 1_000L, now = 1_000L + 10 * minute))
    }

    @Test
    fun nothingLocksOnAPhoneWithoutAScreenLock() {
        // Nothing could unlock it again.
        assertFalse(LockRules.locksApp(on = true, screenLock = false, leftAt = LockRules.JUST_STARTED, now = 5_000L))
        assertFalse(LockRules.locksApp(on = true, screenLock = false, leftAt = 1_000L, now = 1_000L + 10 * minute))
        assertFalse(LockRules.locksIncognito(on = true, screenLock = false, incognitoTabs = true))
        assertFalse(LockRules.keepsOutOfRecents(lockApp = true, lockIncognito = true, incognitoShown = true, screenLock = false))
    }

    @Test
    fun incognitoLocksOnlyWithIncognitoTabsOpen() {
        assertTrue(LockRules.locksIncognito(on = true, screenLock = true, incognitoTabs = true))
        assertFalse(LockRules.locksIncognito(on = true, screenLock = true, incognitoTabs = false))
        assertFalse(LockRules.locksIncognito(on = false, screenLock = true, incognitoTabs = true))
    }

    @Test
    fun aLockedSwiftCoversEveryScreen() {
        assertEquals(LockRules.Cover.APP, LockRules.cover(appLocked = true, incognitoLocked = false, incognitoShown = false))
        // The whole app's cover comes first: unlocking it opens the incognito tabs too.
        assertEquals(LockRules.Cover.APP, LockRules.cover(appLocked = true, incognitoLocked = true, incognitoShown = true))
    }

    @Test
    fun lockedIncognitoCoversOnlyWhereItShows() {
        assertEquals(LockRules.Cover.INCOGNITO, LockRules.cover(appLocked = false, incognitoLocked = true, incognitoShown = true))
        // A normal tab, the grid's normal side, Settings: the other tabs stay in reach.
        assertEquals(LockRules.Cover.NONE, LockRules.cover(appLocked = false, incognitoLocked = true, incognitoShown = false))
        // Unlocked, incognito shows as ever.
        assertEquals(LockRules.Cover.NONE, LockRules.cover(appLocked = false, incognitoLocked = false, incognitoShown = true))
        assertEquals(LockRules.Cover.NONE, LockRules.cover(appLocked = false, incognitoLocked = false, incognitoShown = false))
    }

    @Test
    fun theRecentAppsScreenShowsNothingOfWhatWillBeLocked() {
        // "Lock Swift": every screen, whatever is on it.
        assertTrue(LockRules.keepsOutOfRecents(lockApp = true, lockIncognito = false, incognitoShown = false, screenLock = true))
        // "Lock incognito tabs": only incognito on screen.
        assertTrue(LockRules.keepsOutOfRecents(lockApp = false, lockIncognito = true, incognitoShown = true, screenLock = true))
        assertFalse(LockRules.keepsOutOfRecents(lockApp = false, lockIncognito = true, incognitoShown = false, screenLock = true))
        // Without a lock, incognito pages show there as they always did.
        assertFalse(LockRules.keepsOutOfRecents(lockApp = false, lockIncognito = false, incognitoShown = true, screenLock = true))
    }

    @Test
    fun theQuestionsOwnScreenIsNotLeavingSwift() {
        val ended = 500_000L
        // Android 10's PIN screen closes and Swift's screen is back a moment later.
        assertFalse(LockRules.leftWhileAsked(askedUntil = ended, now = ended))
        assertFalse(LockRules.leftWhileAsked(askedUntil = ended, now = ended + 400L))
        assertFalse(LockRules.leftWhileAsked(askedUntil = ended, now = ended + LockRules.QUESTION_MS))
        // Home pressed while it showed, Swift opened again later: it was left.
        assertTrue(LockRules.leftWhileAsked(askedUntil = ended, now = ended + LockRules.QUESTION_MS + 1))
        assertTrue(LockRules.leftWhileAsked(askedUntil = ended, now = ended + 10 * minute))
        assertTrue(LockRules.leftWhileAsked(askedUntil = ended, now = ended - 1))
    }

    @Test
    fun aQuestionExcusesSwiftsScreensOnlyForAWhile() {
        val since = 200_000L
        assertTrue(LockRules.stillAsking(since, since))
        assertTrue(LockRules.stillAsking(since, since + 90_000L))
        assertTrue(LockRules.stillAsking(since, since + LockRules.QUESTION_MAX_MS))
        // One Android never answered doesn't keep Swift unlocked for ever.
        assertFalse(LockRules.stillAsking(since, since + LockRules.QUESTION_MAX_MS + 1))
        assertFalse(LockRules.stillAsking(since, since - 1))
    }

    @Test
    fun theQuestionComesByItselfWhenACoveredScreenComesUp() {
        // The first time, and when Swift is opened again later.
        assertTrue(LockRules.asksByItself(asking = false, askedUntil = 0L, now = 50_000L))
        assertTrue(LockRules.asksByItself(asking = false, askedUntil = 50_000L, now = 50_000L + LockRules.QUESTION_MS + 1))
        assertTrue(LockRules.asksByItself(asking = false, askedUntil = 50_000L, now = 49_000L))
    }

    @Test
    fun aQuestionJustClosedIsNotAskedAgainByItself() {
        // The screen comes up again because the question (or the PIN's own screen) went: asking again
        // would bring it straight back, for ever. The Unlock button is for that.
        assertFalse(LockRules.asksByItself(asking = false, askedUntil = 50_000L, now = 50_000L))
        assertFalse(LockRules.asksByItself(asking = false, askedUntil = 50_000L, now = 50_300L))
        assertFalse(LockRules.asksByItself(asking = false, askedUntil = 50_000L, now = 50_000L + LockRules.QUESTION_MS))
        // Nor a second one over the one that shows.
        assertFalse(LockRules.asksByItself(asking = true, askedUntil = 0L, now = 50_000L))
        assertFalse(LockRules.asksByItself(asking = true, askedUntil = 10_000L, now = 50_000L))
    }

    @Test
    fun aClosedQuestionSaysNothingAndOtherFailuresDo() {
        // BiometricPrompt's numbers: 5 cancelled by Android, 10 by the user, 13 its own button.
        assertEquals(LockRules.Failure.CANCELLED, LockRules.failure(5))
        assertEquals(LockRules.Failure.CANCELLED, LockRules.failure(10))
        assertEquals(LockRules.Failure.CANCELLED, LockRules.failure(13))
        // 14: no PIN, pattern or password on the phone.
        assertEquals(LockRules.Failure.NO_SCREEN_LOCK, LockRules.failure(14))
        // 7 and 9: too many tries; 1: the sensor can't be used now; one Android adds later.
        assertEquals(LockRules.Failure.OTHER, LockRules.failure(7))
        assertEquals(LockRules.Failure.OTHER, LockRules.failure(9))
        assertEquals(LockRules.Failure.OTHER, LockRules.failure(1))
        assertEquals(LockRules.Failure.OTHER, LockRules.failure(99))
    }
}

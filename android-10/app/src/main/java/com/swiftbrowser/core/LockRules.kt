package com.swiftbrowser.core

/**
 * 3.2.1: when Swift asks for the phone's fingerprint, face or screen lock (Settings → Privacy &
 * security → Lock; ui.AppLock does the asking and the covering). Two locks, each a setting of its
 * own: the whole of Swift after more than a minute away or at a fresh start, and the incognito tabs
 * after any time away (3.2.5: the saved passwords' lock went with them). Neither locks on a phone without a screen lock:
 * nothing could unlock it again.
 *
 * Plain code, tested on the PC (LockRulesTest). Times are milliseconds on a clock that only goes
 * forward (SystemClock.elapsedRealtime).
 */
object LockRules {
    /** "Lock Swift" lets Swift be away this long without asking on the way back. */
    const val AWAY_MS = 60_000L

    /**
     * How soon after the unlock question went a screen of Swift's counts as coming back from the
     * question itself, not from somewhere else (Android 10 shows the phone's PIN as a screen of its own).
     */
    const val QUESTION_MS = 2_000L

    /** A question open for longer than this no longer excuses Swift's screens going out of sight. */
    const val QUESTION_MAX_MS = 5 * 60_000L

    /** "Left at" for a Swift that was never left: it has just started. */
    const val JUST_STARTED = -1L

    /** What covers a screen of Swift's. */
    enum class Cover { NONE, APP, INCOGNITO }

    /** What Android's answer to a question that wasn't unlocked means. */
    enum class Failure {
        /** Closed, by the user or by Android: nothing to say. */
        CANCELLED,

        /** The phone has no screen lock (any more). */
        NO_SCREEN_LOCK,

        /** Anything else (too many tries, the sensor): Android's own words say what. */
        OTHER,
    }

    /**
     * "Lock Swift" ([on]): Swift locks as it comes back when it was left at [leftAt] more than
     * [awayMs] before [now], and when it has only just started ([JUST_STARTED]).
     */
    fun locksApp(on: Boolean, screenLock: Boolean, leftAt: Long, now: Long, awayMs: Long = AWAY_MS): Boolean =
        on && screenLock && (leftAt == JUST_STARTED || now < leftAt || now - leftAt > awayMs)

    /** "Lock incognito tabs" ([on]): they lock whenever Swift comes back (or starts) with some open. */
    fun locksIncognito(on: Boolean, screenLock: Boolean, incognitoTabs: Boolean): Boolean =
        on && screenLock && incognitoTabs

    /**
     * What covers a screen: all of Swift's while Swift is locked; while only the incognito tabs are,
     * the browser alone, and only with an incognito tab or the tab grid's incognito side on it
     * ([incognitoShown]), so the other tabs stay in reach.
     */
    fun cover(appLocked: Boolean, incognitoLocked: Boolean, incognitoShown: Boolean): Cover = when {
        appLocked -> Cover.APP
        incognitoLocked && incognitoShown -> Cover.INCOGNITO
        else -> Cover.NONE
    }

    /**
     * A screen going out of sight is kept out of Android's picture for the recent apps screen when
     * Swift may ask on the way back: all of them with "Lock Swift" on, the browser showing incognito
     * with "Lock incognito tabs" on.
     */
    fun keepsOutOfRecents(lockApp: Boolean, lockIncognito: Boolean, incognitoShown: Boolean, screenLock: Boolean): Boolean =
        screenLock && (lockApp || (lockIncognito && incognitoShown))

    /** A question asked at [since] still excuses Swift's screens going out of sight at [now]. */
    fun stillAsking(since: Long, now: Long): Boolean = now >= since && now - since <= QUESTION_MAX_MS

    /**
     * Swift's last screen went out of sight while the unlock question showed, the question ended at
     * [askedUntil], and a screen is back at [now]: back at once, it had only gone for the question's
     * own screen; later, Swift had been left.
     */
    fun leftWhileAsked(askedUntil: Long, now: Long): Boolean = now < askedUntil || now - askedUntil > QUESTION_MS

    /**
     * A covered screen comes up at [now]: the question shows by itself, unless one is open ([asking])
     * or has only just gone (at [askedUntil]; 0: none yet): then the screen came up because of the
     * question, and asking again would never let it be closed.
     */
    fun asksByItself(asking: Boolean, askedUntil: Long, now: Long): Boolean =
        !asking && (askedUntil == 0L || now < askedUntil || now - askedUntil > QUESTION_MS)

    /** [code]: Android's number for why a question ended without unlocking (BiometricPrompt's errors). */
    fun failure(code: Int): Failure = when (code) {
        ERROR_CANCELED, ERROR_USER_CANCELED, ERROR_NEGATIVE_BUTTON -> Failure.CANCELLED
        ERROR_NO_DEVICE_CREDENTIAL -> Failure.NO_SCREEN_LOCK
        else -> Failure.OTHER
    }

    // Android's numbers (android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_...), as plain
    // numbers so this stays free of Android.
    private const val ERROR_CANCELED = 5
    private const val ERROR_USER_CANCELED = 10
    private const val ERROR_NEGATIVE_BUTTON = 13
    private const val ERROR_NO_DEVICE_CREDENTIAL = 14
}

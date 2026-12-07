package com.swiftbrowser.ui

/**
 * 3.2.2: when Swift asks Android to let it show notifications, as plain code tested on the PC
 * (NotificationRulesTest): [NotificationAccess] does what it says.
 */
object NotificationRules {
    /** Android 13: from here on an app's notifications show only once it has asked and been allowed. */
    const val ASKS_FROM_SDK = 33

    /**
     * Whether to ask now, a download having just started (opening a screen is never a reason):
     * only on a phone that asks at all ([sdk]), while notifications aren't [allowed] yet, when Swift
     * hasn't asked before ([askedBefore]: after an answer, Android's settings are the place to
     * change it), and from a screen that is in front ([inFront]), so the question shows over what
     * started the download. Not in front: nothing is asked and nothing counted, so the next
     * download asks.
     */
    fun asksNow(sdk: Int, allowed: Boolean, askedBefore: Boolean, inFront: Boolean): Boolean =
        sdk >= ASKS_FROM_SDK && !allowed && !askedBefore && inFront
}

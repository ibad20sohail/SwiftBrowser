package com.swiftbrowser.ui

import android.app.Activity
import android.os.Build
import com.swiftbrowser.core.L
import java.util.WeakHashMap

/**
 * 3.2.4: on Android 14 and later, a screenshot taken while an incognito tab (or the incognito tab grid)
 * is on screen brings a short message, once while incognito lasts: the picture stays in the phone's
 * Gallery after the tabs close. Incognito isn't kept out of screenshots (3.0.11, the owner's choice),
 * so this says what that means. Android only says a screenshot was taken; Swift never sees it.
 */
object ScreenshotNotice {
    const val TEXT = "Screenshots of incognito tabs stay in your Gallery after you close them"

    private val once = Once()

    /** The callback each screen registered (Activity.ScreenCaptureCallback, kept as Any for Android before 14). */
    private val callbacks = WeakHashMap<Activity, Any>()

    /** From onStart: [incognitoOnScreen] is asked when a screenshot is taken. */
    fun start(a: Activity, incognitoOnScreen: () -> Boolean) {
        if (Build.VERSION.SDK_INT < 34 || callbacks.containsKey(a)) return
        val callback = Activity.ScreenCaptureCallback {
            if (once.tell(incognitoOnScreen())) {
                (a as? MainActivity)?.snack(TEXT, long = true) ?: Messages.show(a, TEXT, long = true)
            }
        }
        try {
            a.registerScreenCaptureCallback(a.mainExecutor, callback)
            callbacks[a] = callback
        } catch (e: Exception) {
            L.w("Screenshots: Android wouldn't say when one is taken", e)
        }
    }

    /** From onStop. */
    fun stop(a: Activity) {
        if (Build.VERSION.SDK_INT < 34) return
        val callback = callbacks.remove(a) as? Activity.ScreenCaptureCallback ?: return
        try {
            a.unregisterScreenCaptureCallback(callback)
        } catch (e: Exception) {
            L.w("Screenshots: couldn't stop listening", e)
        }
    }

    /** The last incognito tab closed: the next incognito session is told again. */
    fun incognitoEnded() = once.reset()

    /** Said at most once until [reset]. */
    internal class Once {
        private var told = false

        /** True when the message is to show now: incognito is on screen and it hasn't been said. */
        fun tell(incognitoOnScreen: Boolean): Boolean {
            if (!incognitoOnScreen || told) return false
            told = true
            return true
        }

        fun reset() {
            told = false
        }
    }
}

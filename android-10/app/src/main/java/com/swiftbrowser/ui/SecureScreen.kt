package com.swiftbrowser.ui

import android.app.Activity
import android.view.WindowManager
import com.swiftbrowser.core.L

/**
 * Keeps a screen out of screenshots and Android's recent-apps picture while it shows something
 * private (3.0): the Private folder and saved sign-ins (3.0.11: no longer incognito pages, which was a
 * setting). Android 7 also saves the recent-apps picture to disk, so this keeps it off the phone's
 * storage too.
 *
 * 3.2.0: and while Swift is locked there ([lock], for AppLock). Each of the two has its own say, so a
 * password dialog closing doesn't uncover a locked screen, nor an unlocking a password still on show;
 * and a window that was secure before either asked stays so once both have gone.
 */
object SecureScreen {
    /** Why a screen is kept out: for what it shows, or for the lock. */
    private const val SHOWN = 1
    private const val LOCK = 2

    /** It was secure already when the first of those asked (something else's doing): left as it was. */
    private const val ITS_OWN = 4

    private val reasons = java.util.WeakHashMap<Activity, Int>()

    fun set(activity: Activity, on: Boolean) {
        keep(activity, SHOWN, on)
    }

    /**
     * 3.2.0: the lock's say. From Android 13 Android is also told to take no picture of the screen
     * for the recent apps at all meanwhile: that counts at once, where the secure flag only does from
     * the window's next layout, which can come after Android took its picture of a screen being left.
     */
    fun lock(activity: Activity, on: Boolean) {
        if (!keep(activity, LOCK, on)) return
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            try {
                activity.setRecentsScreenshotEnabled(!on)
            } catch (e: Exception) {
                L.w("Android wasn't told about the recent apps picture", e)
            }
        }
    }

    /** True when [reason]'s say changed. */
    private fun keep(activity: Activity, reason: Int, on: Boolean): Boolean {
        val before = reasons[activity] ?: 0
        val after = if (on) before or reason else before and reason.inv()
        if (after == before) return false
        val window = activity.window
        when {
            before == 0 -> {
                val wasSecure = window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
                reasons[activity] = if (wasSecure) after or ITS_OWN else after
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            // The last one went: as it was before the first.
            after and ITS_OWN.inv() == 0 -> {
                reasons.remove(activity)
                if (after and ITS_OWN == 0) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            else -> reasons[activity] = after
        }
        return true
    }
}

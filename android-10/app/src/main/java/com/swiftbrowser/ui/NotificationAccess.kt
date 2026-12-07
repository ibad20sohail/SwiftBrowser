package com.swiftbrowser.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.swiftbrowser.core.L

/**
 * 3.0.6: Android 13 and later show an app's notifications only once the app has asked and been
 * allowed; Swift never asked, so on newer phones downloads gave no progress and no "Downloaded", and
 * nothing said why. Swift asks once, when it first has something to say: a download starting.
 * 3.2.2: no longer when the Downloads screen opens (it asked there with no download at all).
 * After an answer, Android's settings are the place to change it.
 * Android 7 to 12 show notifications without asking: nothing happens there.
 */
object NotificationAccess {
    private const val ASKED = "notifications_asked"
    private const val REQUEST = 4713

    /**
     * Call when a download has just started (a file, a video, a torrent), with the screen it was
     * started from. Whether it asks: [NotificationRules.asksNow].
     */
    fun askOnce(a: Activity) {
        val sp = a.getSharedPreferences("engine", Context.MODE_PRIVATE)
        // 3.2.2: in front means showing and taking touches (a sheet or a question of Swift's over
        // it is still that screen); a screen behind another, or closing, doesn't ask.
        val inFront = !a.isFinishing && ((a as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true)
        val allowed = Build.VERSION.SDK_INT < NotificationRules.ASKS_FROM_SDK || NotificationManagerCompat.from(a).areNotificationsEnabled()
        if (!NotificationRules.asksNow(Build.VERSION.SDK_INT, allowed, sp.getBoolean(ASKED, false), inFront)) return
        sp.edit { putBoolean(ASKED, true) }
        L.d("Asking for notifications (Android 13+)")
        ActivityCompat.requestPermissions(a, arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST)
    }
}

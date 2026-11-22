package com.swiftbrowser.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.autofill.AutofillManager

/**
 * Swift for Android 10: passwords saved and filled by Google Password Manager, through Android's
 * autofill, or by Swift itself ([Passwords]). Settings → Privacy & security → Passwords.
 *
 * With Google (the default), the engine hands a page's sign-in fields to Android's autofill, which
 * shows Google's saved passwords, and the sign-in sent, so Google offers to save it. Swift's own
 * "Sign in as", "Save your password?" and strong-password questions stay quiet then, and it hands the
 * engine none of its own saved passwords: one place keeps them. Never in incognito tabs, link
 * previews or extension pop-ups: their page views don't take part in autofill at all.
 */
object GooglePasswords {
    /** Google Play services, whose "Autofill with Google" is Google Password Manager on Android. */
    const val GOOGLE = "com.google.android.gms"

    /** Google Password Manager's settings page, where it brings in a file of passwords. */
    const val IMPORT_PAGE = "https://passwords.google.com/options?ep=1"

    /** Whether a page view showing a tab ([incognito] or not) hands its forms to Android's autofill. */
    fun autofill(google: Boolean, incognito: Boolean): Boolean = google && !incognito

    /** Whether Swift asks itself to fill in, save or make up passwords. */
    fun swiftAsks(google: Boolean): Boolean = !google

    /** The app of the phone's autofill service, or null when there is none (or Android won't say). */
    fun service(ctx: Context): String? = try {
        ctx.getSystemService(AutofillManager::class.java)?.autofillServiceComponentName?.packageName
    } catch (e: Exception) {
        L.w("Couldn't read the phone's autofill service (${e.javaClass.simpleName})")
        null
    }

    /** Whether Google is the phone's autofill service. */
    fun googleFills(ctx: Context): Boolean = service(ctx) == GOOGLE

    /**
     * Android's page for choosing the autofill service. Android 14 and later have one for it
     * (Passwords, passkeys and accounts); before that it is deep in Settings, which opens instead.
     * True when it is a page for the autofill service, false when it is the main Settings.
     */
    fun openPhoneSettings(a: Activity): Boolean {
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                a.startActivity(Intent(Settings.ACTION_CREDENTIAL_PROVIDER))
                return true
            } catch (_: Exception) {
            }
        }
        try {
            a.startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (_: Exception) {
        }
        return false
    }
}

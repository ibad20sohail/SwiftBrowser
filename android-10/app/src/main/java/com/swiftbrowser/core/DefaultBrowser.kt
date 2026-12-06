package com.swiftbrowser.core

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.ui.MainActivity

/**
 * 3.2.0: Swift as the phone's default browser, the app Android opens the links tapped in other apps
 * with. Settings → Browsing & tabs → Default browser says whether it is, and asks; the browser
 * offers it once ([offerOnce]).
 */
object DefaultBrowser {
    /** How long into a start the offer comes: once the start's own windows are up and the screen has settled. */
    private const val OFFER_AFTER_MS = 1500L

    /** Android's question back sooner than anyone could answer it was never on screen (see [ask]). */
    private const val UNASKED_MS = 1000L

    /** Whether Swift is the phone's default browser. */
    fun isDefault(ctx: Context): Boolean = try {
        ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_BROWSER) == true
    } catch (e: Exception) {
        L.w("Couldn't ask whether Swift is the default browser (${e.javaClass.simpleName})")
        false
    }

    /**
     * Android's own question, from [a], to make Swift the default browser. When Swift is that
     * already (to choose another one), or the phone has no such question, Android's screen of
     * default apps instead. And when the question is back at once without Swift chosen: refused
     * before with "Don't ask again", Android answers no by itself and shows nothing, and the button
     * tapped would seem dead.
     */
    fun ask(a: ComponentActivity) {
        try {
            val roles = a.getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER) && !roles.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                val asked = SystemClock.elapsedRealtime()
                // Started for its answer: Android puts the question only to the app it can answer.
                lateinit var question: ActivityResultLauncher<Intent>
                question = a.activityResultRegistry.register("default_browser_$asked", ActivityResultContracts.StartActivityForResult()) {
                    question.unregister()
                    if (!isDefault(a) && SystemClock.elapsedRealtime() - asked < UNASKED_MS) openDefaultApps(a)
                }
                question.launch(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
                return
            }
        } catch (e: Exception) {
            L.w("Couldn't ask Android to make Swift the default browser", e)
        }
        openDefaultApps(a)
    }

    /** Android's screen of default apps, where the browser is chosen; the phone's settings when it has none. */
    private fun openDefaultApps(a: Activity) {
        for (action in listOf(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS)) {
            try {
                a.startActivity(Intent(action))
                return
            } catch (e: Exception) {
                L.w("The phone has no screen for $action (${e.javaClass.simpleName})")
            }
        }
    }

    /**
     * Once ever: a moment into a start of the browser, Swift's message offers to make it the default
     * browser. Called at a start that showed none of its own windows (a new install's welcome,
     * what's new, a backup to bring back), and not shown under a window that has come up since (a
     * newer Swift, last run's problem): a later start offers it then.
     */
    fun offerOnce(a: MainActivity) {
        val prefs = SwiftApp.prefs
        if (prefs.defaultBrowserAsked || isDefault(a)) return
        a.window.decorView.postDelayed({
            if (prefs.defaultBrowserAsked || a.isFinishing || a.isDestroyed || !a.hasWindowFocus() || isDefault(a)) return@postDelayed
            prefs.defaultBrowserAsked = true
            a.snack("Make Swift your default browser?", "Set as default", long = true) { ask(a) }
        }, OFFER_AFTER_MS)
    }
}

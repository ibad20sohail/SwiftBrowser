package com.swiftbrowser.ui

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.browser.customtabs.CustomTabsIntent
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.L
import com.swiftbrowser.customtabs.CustomTabRules

/**
 * 3.2.1: where web links from other apps come in (the browser's own screen took them before). It
 * shows nothing and passes each link on at once: a link its app wants in a small window over
 * itself (a "custom tab", as Gmail, X and many others ask for) to CustomTabActivity, every other
 * link to the browser, as it came. With "Open links from other apps in a small window" off
 * (Settings → Browsing & tabs) they all go to the browser.
 *
 * A screen of its own, because the browser's can't open inside another app's task (there is only
 * ever one of it, in Swift's own task), and that is where a small window belongs: this screen
 * starts there, and the window it opens stays there.
 */
class LinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            intent?.let { pass(it) }
        } catch (e: Exception) {
            L.w("Couldn't open a link from another app", e)
        }
        // Nothing of this screen is ever drawn (its theme has no window), so it ends here.
        finish()
    }

    private fun pass(from: Intent) {
        // What the app sent along. It can hold things only that app knows how to read, and Android
        // then refuses the lot: the link opens without them, in the browser, instead of not at all.
        var extras: Bundle? = null
        var caller: String? = null
        try {
            extras = from.extras?.also { it.size() }
            caller = callingApp()
        } catch (e: RuntimeException) {
            extras = null
            L.w("A link from another app came with something Swift can't read (${e.javaClass.simpleName}): opened without it")
        }
        val asked = extras?.containsKey(CustomTabsIntent.EXTRA_SESSION) == true
        if (CustomTabRules.opens(asked, SwiftApp.prefs.customTabs, from.dataString) == CustomTabRules.Opens.SMALL_WINDOW) {
            try {
                startActivity(smallWindow(from, extras, caller))
                return
            } catch (e: Exception) {
                // The link still opens: in the browser.
                L.w("Couldn't open the small window", e)
            }
        }
        startActivity(browser(from))
    }

    /**
     * The app that sent the link, for the window to know which app it is over: as Android itself says
     * it where the app lets it (Android 14 and later; apps that use the current Custom Tabs library
     * do), else by the referrer, which is the sending app unless it wrote something else there.
     */
    private fun callingApp(): String? =
        (if (Build.VERSION.SDK_INT >= 34) launchedFromPackage else null) ?: CustomTabRules.callerOf(referrer?.toString())

    /**
     * The same link for the small window. No new task: it opens where this screen is, in the app's
     * own task. An app that waits to hear that the window has closed hears it from the window, not
     * from this screen.
     */
    private fun smallWindow(from: Intent, extras: Bundle?, caller: String?): Intent =
        Intent(Intent.ACTION_VIEW, from.data, this, CustomTabActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
            if (extras != null) putExtras(extras)
            // Said by Swift alone, whatever the app sent under this name.
            putExtra(CustomTabActivity.EXTRA_CALLER, caller)
        }

    /**
     * The link for the browser, as the app sent it (the browser reads what kind it is and its address).
     * The browser is in Swift's own task; and it never opens again a link that Android hands back from
     * the recent apps, so that mark stays on it. 3.2.5: without what came with it: the browser reads
     * nothing else of a link, and the app could otherwise pass on Swift's own extras (a tab to bring
     * to the front, a file to open) as if Swift had sent them.
     */
    private fun browser(from: Intent): Intent =
        Intent(from.action).apply {
            setDataAndType(from.data, from.type)
            setClass(this@LinkActivity, MainActivity::class.java)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or (from.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        }
}

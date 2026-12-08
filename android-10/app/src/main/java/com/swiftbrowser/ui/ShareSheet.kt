package com.swiftbrowser.ui

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.os.Build
import android.service.chooser.ChooserAction
import androidx.annotation.RequiresApi
import androidx.appcompat.content.res.AppCompatResources
import com.swiftbrowser.R
import com.swiftbrowser.core.L
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.tabs.TabManager
import com.swiftbrowser.ui.ShareChoices.Choice

/**
 * 3.2.4: Android's share sheet for what Swift shares, with Swift's own buttons on Android 14 and later
 * when it is a web address: Copy link, QR code and Open in incognito. A button brings the browser back
 * with this file's action, which MainActivity.handleIntent hands to [handle].
 */
object ShareSheet {
    private const val ACTION = "com.swiftbrowser.action.SHARE_CHOICE"
    private const val EXTRA_URL = "share_url"
    private const val EXTRA_CHOICE = "share_choice"
    private const val EXTRA_KEY = "share_key"

    /** Request codes of the buttons' intents, one per button. */
    private const val REQUEST = 0x5240

    /**
     * Any app may open the browser screen: only buttons of a share sheet this run of Swift made are
     * followed (another app can't make Swift copy, or open a page in incognito, through them).
     */
    private val key = java.util.UUID.randomUUID().toString()

    /**
     * The buttons' icons are drawn here: Android's share sheet would read Swift's icons with its own
     * theme, whose colours they don't know. A grey that shows on its light and its dark look alike.
     */
    private const val ICON_GREY = 0xFF757575.toInt()

    /** The share sheet for [send], whose text is [text]. */
    fun chooser(ctx: Context, send: Intent, text: String): Intent {
        val chooser = Intent.createChooser(send, "Share")
        val choices = ShareChoices.forText(text, Build.VERSION.SDK_INT)
        if (choices.isEmpty() || Build.VERSION.SDK_INT < ShareChoices.FIRST_SDK) return chooser
        try {
            val url = text.trim()
            chooser.putExtra(Intent.EXTRA_CHOOSER_CUSTOM_ACTIONS, choices.map { button(ctx, it, url) }.toTypedArray())
        } catch (e: Exception) {
            // Without them the share sheet is as before.
            L.w("Couldn't add Swift's buttons to the share sheet", e)
        }
        return chooser
    }

    @RequiresApi(34)
    private fun button(ctx: Context, choice: Choice, url: String): ChooserAction {
        val (icon, label) = when (choice) {
            Choice.COPY -> R.drawable.ic_copy to "Copy link"
            Choice.QR -> R.drawable.ic_qr_code to "QR code"
            Choice.INCOGNITO -> R.drawable.ic_incognito to "Open in incognito"
        }
        val open = Intent(ctx, MainActivity::class.java)
            .setAction(ACTION)
            .putExtra(EXTRA_URL, url)
            .putExtra(EXTRA_CHOICE, choice.name)
            .putExtra(EXTRA_KEY, key)
        // Swift may bring its screen back from the share sheet (Android asks the app that made the intent).
        @Suppress("DEPRECATION")
        val options = ActivityOptions.makeBasic()
            .setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            .toBundle()
        val pi = PendingIntent.getActivity(
            ctx, REQUEST + choice.ordinal, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT, options,
        )
        return ChooserAction.Builder(iconOf(ctx, icon), label, pi).build()
    }

    private fun iconOf(ctx: Context, res: Int): Icon {
        val size = Ui.dp(ctx, 24)
        val d = AppCompatResources.getDrawable(ctx, res)?.mutate() ?: return Icon.createWithResource(ctx, res)
        d.setTint(ICON_GREY)
        d.setBounds(0, 0, size, size)
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.draw(Canvas(b))
        return Icon.createWithBitmap(b)
    }

    /** A button of Swift's share sheet was tapped: done here (true), or it isn't one (false). */
    fun handle(a: MainActivity, intent: Intent): Boolean {
        if (intent.action != ACTION) return false
        // Not again when Swift is opened from the recent apps (Android hands it the same intent).
        val again = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        intent.action = Intent.ACTION_MAIN
        if (again || intent.getStringExtra(EXTRA_KEY) != key) return true
        val url = intent.getStringExtra(EXTRA_URL)?.takeIf { UrlUtils.isHttp(it) } ?: return true
        when (ShareChoices.parse(intent.getStringExtra(EXTRA_CHOICE))) {
            // As the menu's Copy link: Android 13 and later say "Copied" themselves.
            Choice.COPY -> a.copy(url)
            Choice.QR -> a.window.decorView.post {
                if (!a.isFinishing) PageActions.showQr(a, url, TabManager.tabs.firstOrNull { it.url == url }?.title.orEmpty())
            }
            Choice.INCOGNITO -> {
                a.stopEditing()
                ChromeMenu.dismiss()
                TabManager.newTab(url, incognito = true)
            }
            null -> Unit
        }
        return true
    }
}

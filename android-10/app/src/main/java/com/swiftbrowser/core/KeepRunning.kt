package com.swiftbrowser.core

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.download.Downloads
import com.swiftbrowser.ui.MainActivity
import java.util.Locale

/**
 * 3.2.0: Android puts apps that are out of sight to sleep to save battery, and Xiaomi's phones
 * close them outright: a download, a torrent or music in Swift then stops soon after Swift is left.
 * Android leaves an app running once the user allows it (the app is "not optimised" for battery);
 * Xiaomi has two switches of its own on top, Autostart and the app's battery saver. Settings →
 * Speed, data & battery → Battery opens them, and a download says so once ([hintOnDownload]).
 */
object KeepRunning {
    /** A moment into the download: after its own message, and once Android's questions about it are up. */
    private const val HINT_AFTER_MS = 1500L

    /** Xiaomi's names, as phones give them for their maker and brand. */
    private val XIAOMI = setOf("xiaomi", "redmi", "poco")

    /** Whether Android leaves Swift running in the background (it is left out of battery optimisation). */
    fun isExempt(ctx: Context): Boolean = try {
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true
    } catch (e: Exception) {
        L.w("Couldn't ask whether Android leaves Swift running (${e.javaClass.simpleName})")
        false
    }

    /** Whether a phone with this maker and brand is one of Xiaomi's (Xiaomi, Redmi, POCO), however the names are written. */
    fun isXiaomi(manufacturer: String?, brand: String?): Boolean =
        listOf(manufacturer, brand).any { it?.trim()?.lowercase(Locale.ROOT) in XIAOMI }

    /** Whether this phone is one of Xiaomi's. */
    fun isXiaomi(): Boolean = isXiaomi(Build.MANUFACTURER, Build.BRAND)

    /**
     * Asks Android to leave Swift running in the background: its own question, Allow or Deny. Allowed
     * already: Android's list of the apps it leaves running, where that can be taken back.
     */
    @SuppressLint("BatteryLife")
    fun ask(a: Activity) {
        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        if (isExempt(a)) {
            open(a, list, details(a))
        } else {
            val question = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + a.packageName))
            // Android's own Settings first: on Xiaomi's phones two of Xiaomi's battery screens answer the
            // question as well, and the phone asked which of them to open, never showing Android's Allow
            // or Deny at all (seen on a Redmi 12C, HyperOS 1).
            open(a, Intent(question).setPackage("com.android.settings"), question, list, details(a))
        }
    }

    /** Xiaomi's Autostart list (in its Security app), where Swift is turned on. */
    fun openAutostart(a: Activity) = open(
        a,
        Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
        details(a),
    )

    /** Xiaomi's battery saver for Swift alone, where "No restrictions" is chosen. */
    fun openXiaomiBattery(a: Activity) = open(
        a,
        Intent().setComponent(ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"))
            .putExtra("package_name", a.packageName)
            .putExtra("package_label", a.applicationInfo.loadLabel(a.packageManager).toString()),
        details(a),
    )

    /** Swift's own page in the phone's settings: where each of the screens above ends up on a phone without it. */
    private fun details(a: Activity) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.packageName, null))

    /** Opens the first of [screens] this phone has (a phone maker may have left one out, or closed it to other apps). */
    private fun open(a: Activity, vararg screens: Intent) {
        for (screen in screens) {
            try {
                a.startActivity(screen)
                return
            } catch (e: Exception) {
                L.d("This phone has no ${screen.action ?: screen.component?.className}: the next screen (${e.javaClass.simpleName})")
            }
        }
        L.w("None of the phone's screens for running in the background opened")
    }

    /**
     * Once ever, at a download while Android may stop Swift in the background: Swift's message says
     * so, with a button that asks Android to leave Swift running. It comes a moment after the
     * download's own message, on a screen that is in front (not under Android's questions about
     * storage or notifications, which the first download brings), and for a download it suits
     * ([hintSuits]); otherwise a later download says it.
     */
    fun hintOnDownload(a: MainActivity) {
        val prefs = SwiftApp.prefs
        if (prefs.keepRunningAsked || isExempt(a)) return
        a.window.decorView.postDelayed({
            if (prefs.keepRunningAsked || a.isFinishing || a.isDestroyed || !a.hasWindowFocus() || isExempt(a)) return@postDelayed
            val newest = Downloads.all().firstOrNull() ?: return@postDelayed
            if (!hintSuits(newest.status, newest.id == Updates.downloadId, newest.extra.optBoolean("local"))) return@postDelayed
            prefs.keepRunningAsked = true
            a.snack("Android may stop this download when you leave Swift", "Keep it going", long = true) { ask(a) }
        }, HINT_AFTER_MS)
    }

    /**
     * Whether the hint suits the newest download, a moment after it started: only one still going
     * ([status]), so not a small file that is there already. Not Swift's own update ([ownUpdate]),
     * whose progress keeps the bottom of the screen and would take the hint's place at once, and not
     * a page being saved for offline reading ([savedPage]), done in a moment and not a download.
     */
    fun hintSuits(status: Int, ownUpdate: Boolean, savedPage: Boolean): Boolean =
        (status == Downloads.QUEUED || status == Downloads.RUNNING) && !ownUpdate && !savedPage
}

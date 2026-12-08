package com.swiftbrowser.engine

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import com.swiftbrowser.R
import com.swiftbrowser.core.Background
import com.swiftbrowser.core.L
import com.swiftbrowser.core.PermissionRules
import com.swiftbrowser.core.SiteSettings
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.tabs.TabManager
import com.swiftbrowser.ui.MainActivity
import com.swiftbrowser.ui.Messages
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.WebNotification
import org.mozilla.geckoview.WebNotificationDelegate

/**
 * 3.2.1: notifications of websites. A site the user allowed (it asks once, see TabDelegates; the
 * choice is in its Site settings) shows its notifications as Android's, in "Site notifications".
 *
 * They come from the site's page while it is loaded in a tab and Swift is running: on screen, or in
 * the background for as long as Android lets Swift run. Nothing stands behind them when Swift is
 * closed (there is no push service, and sites' background workers are off, see Engine), so a
 * closed Swift gets nothing.
 *
 * A tap tells the page and brings up the site's tab; swiping one away tells the page too. Nothing
 * shows from incognito tabs.
 *
 * The engine keeps its own note of what each site was told: pages read their permission from it,
 * and it hands over no notification of a site it has down as blocked. Site settings is what
 * counts, so the engine's notes are made to follow it: all of them at every change ([syncEngine]),
 * and a page's as it opens ([keepInStep]).
 */
object SiteNotifications : WebNotificationDelegate {
    /** MainActivity's intent for a tapped notification; it carries the notification ([EXTRA]). */
    const val ACTION_TAP = "com.swiftbrowser.action.SITE_NOTIFICATION"
    private const val ACTION_SWIPED = "com.swiftbrowser.SITE_NOTIFICATION_SWIPED"
    private const val EXTRA = "site_notification"
    private const val EXTRA_KEY = "site_notification_key"
    private const val CHANNEL = "site_notifications"

    /** Their own tag, with a number made from the engine's name for each (no clash with Swift's other notifications). */
    private const val TAG = "site"

    /** A notification waits this long for its picture, then shows without it. */
    private const val PICTURE_WAIT_MS = 2_500L
    private const val PICTURE_MAX_BYTES = 1_000_000

    private const val OFF_IN_ANDROID = "Notifications are off for Swift in Android's settings"

    private lateinit var app: Application
    private val main = Handler(Looper.getMainLooper())
    private val pictures = Background.pool("site-notifications", 2)

    /** Notifications waiting for their picture, by the engine's name for them (on the main thread). */
    private val waiting = HashMap<String, Any>()
    private var syncQueued = false

    /**
     * Known to this Swift only, and carried by its notifications' taps: any app can send the browser's
     * screen an intent, and one made up to look like a tap (to open an address, or to press a
     * site's notification for the user) is passed by without it.
     */
    private val key: String by lazy {
        val sp = app.getSharedPreferences("engine", Context.MODE_PRIVATE)
        sp.getString(EXTRA_KEY, null) ?: java.util.UUID.randomUUID().toString().also { made -> sp.edit { putString(EXTRA_KEY, made) } }
    }

    /**
     * One was swiped away. Heard only while Swift runs (not a receiver in the manifest): a
     * notification left over from a Swift that has closed since must not start Swift again, engine
     * and all, only to be told it has gone.
     */
    private val swiped = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            notificationOf(intent)?.let { gone(it) }
        }
    }

    fun attach(app: Application, runtime: GeckoRuntime) {
        this.app = app
        runtime.webNotificationDelegate = this
        try {
            ContextCompat.registerReceiver(app, swiped, IntentFilter(ACTION_SWIPED), ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (e: Exception) {
            L.w("Couldn't listen for notifications swiped away", e)
        }
    }

    // ------------------------------------------------------------------ showing

    override fun onShowNotification(notification: WebNotification) {
        val site = NotificationRules.hostOf(notification.source, notification.origin)
        if (site == null || !NotificationRules.shows(SiteSettings.notifications(site), notification.privateBrowsing) || !allowedByAndroid()) {
            // Not shown: the page hears that (as when the engine has nobody to show it).
            gone(notification)
            return
        }
        val name = notification.tag
        val turn = Any()
        waiting[name] = turn
        val show = { picture: Bitmap? ->
            // Not if the page closed it meanwhile, or sent a newer one of the same name.
            if (waiting[name] === turn) {
                waiting.remove(name)
                post(notification, site, picture)
            }
        }
        // Not on mobile data with Data saver on: pages get no pictures then either.
        val address = notification.imageUrl?.takeIf { UrlUtils.isHttp(it) && !DataSaver.active }
        if (address == null) {
            show(null)
            return
        }
        main.postDelayed({ show(null) }, PICTURE_WAIT_MS)
        pictures.execute {
            val found = fetchPicture(address)
            main.post { show(found) }
        }
    }

    /**
     * The page closed its notification (or the page went). The engine isn't told in turn: it would
     * take that for the name, and a newer notification of the same name could be the one it closes.
     */
    override fun onCloseNotification(notification: WebNotification) {
        waiting.remove(notification.tag)
        try {
            NotificationManagerCompat.from(app).cancel(TAG, NotificationRules.androidId(notification.tag))
        } catch (e: Exception) {
            L.w("Couldn't take a site's notification away", e)
        }
    }

    /** Android shows Swift's notifications (the user can turn them, or just these, off in its settings). */
    private fun allowedByAndroid(): Boolean = try {
        val nm = NotificationManagerCompat.from(app)
        nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL)?.importance != NotificationManagerCompat.IMPORTANCE_NONE
    } catch (e: Exception) {
        false
    }

    /** Blocking: the picture at [address], about as big as a notification shows it, or null. Through the engine, without cookies (Net). */
    private fun fetchPicture(address: String): Bitmap? = try {
        Net.get(address, PICTURE_MAX_BYTES, "image/*", PICTURE_WAIT_MS)?.bytes?.let { bytes ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val size = app.resources.getDimensionPixelSize(android.R.dimen.notification_large_icon_width)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= size && bounds.outHeight / (sample * 2) >= size) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    } catch (e: Throwable) {
        // Without its picture then (too little memory for it, say).
        null
    }

    private fun post(n: WebNotification, site: String, picture: Bitmap?) {
        try {
            val nm = NotificationManagerCompat.from(app)
            nm.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName("Site notifications").build(),
            )
            val id = NotificationRules.androidId(n.tag)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            // Straight to the browser's screen: Android 12 and later let no receiver open a screen for a tap.
            val tap = PendingIntent.getActivity(
                app, id,
                Intent(app, MainActivity::class.java).setAction(ACTION_TAP).putExtra(EXTRA, n).putExtra(EXTRA_KEY, key)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                flags,
            )
            val swipe = PendingIntent.getBroadcast(app, id, Intent(ACTION_SWIPED).setPackage(app.packageName).putExtra(EXTRA, n), flags)
            val host = n.source?.let { UrlUtils.siteName(it) }?.ifBlank { null } ?: site
            val text = n.text.orEmpty()
            val b = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify_logo)
                .setContentTitle(n.title?.ifBlank { null } ?: host)
                .setContentText(text)
                .setSubText(host)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .setAutoCancel(true)
                // A newer one of the same name takes the older one's place without a second sound.
                .setOnlyAlertOnce(true)
                .setSilent(n.silent)
                .setContentIntent(tap)
                .setDeleteIntent(swipe)
            // A long text opens out.
            if (text.isNotBlank()) b.setStyle(NotificationCompat.BigTextStyle().bigText(text))
            picture?.let { b.setLargeIcon(it) }
            nm.notify(TAG, id, b.build())
            n.show()
            L.d("Notification from $site shown")
        } catch (e: Exception) {
            L.w("Couldn't show a notification from $site", e)
            gone(n)
        }
    }

    // ------------------------------------------------------------------ taps and swipes

    private fun notificationOf(intent: Intent): WebNotification? = try {
        IntentCompat.getParcelableExtra(intent, EXTRA, WebNotification::class.java)
    } catch (e: Exception) {
        // One Android kept from another version of Swift, whose engine wrote it differently.
        L.w("Couldn't read a site's notification", e)
        null
    }

    /** [n] isn't on show (any more): its page hears it closed. */
    private fun gone(n: WebNotification) {
        try {
            n.dismiss()
        } catch (e: Exception) {
            L.w("Couldn't tell a page its notification has gone", e)
        }
    }

    /**
     * A notification was tapped ([intent], as MainActivity got it): its page hears of the tap, and
     * that it has gone. Gives the address to show: that of the tab with the site open, or the
     * site's own, which opens in a new tab; null when there is none to show, or when Android only
     * hands an old tap over again.
     */
    fun tapped(intent: Intent): String? {
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        // Only Swift's own notifications (see key).
        if (intent.getStringExtra(EXTRA_KEY) != key) return null
        val n = notificationOf(intent) ?: return null
        // Once: not again when the screen is made anew with the same intent.
        intent.removeExtra(EXTRA)
        try {
            n.click()
        } catch (e: Exception) {
            L.w("Couldn't tell a page its notification was tapped", e)
        }
        gone(n)
        val source = (n.source ?: n.origin.substringBefore('^')).takeIf { UrlUtils.isHttp(it) } ?: return null
        return NotificationRules.addressToShow(source, TabManager.profileTabs().map { it.url to it.lastUsed })
    }

    // ------------------------------------------------------------------ Android's own permission

    /**
     * The user allowed a site on screen [a]: Android's own permission for Swift's notifications is
     * asked for when it is missing (Android 13 and later ask; before, they are on until turned off).
     * Refused, or off in Android's settings: said, with the way there. The site stays allowed.
     */
    fun askAndroid(a: Activity) {
        val ui = TabManager.ui?.takeIf { it.activity === a }
        val off = {
            val open = { openAndroidSettings(a) }
            if (ui != null) {
                ui.showMessage(OFF_IN_ANDROID, "Settings", long = true, onAction = open)
            } else {
                Messages.show(a, OFF_IN_ANDROID, "Settings", long = true, onAction = open)
            }
        }
        when {
            // The browser's screen can ask; from Settings Swift can only say.
            ui != null -> ui.requestAndroidPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) { granted -> if (!granted) off() }
            !NotificationManagerCompat.from(a).areNotificationsEnabled() -> off()
        }
    }

    private fun openAndroidSettings(a: Activity) {
        try {
            a.startActivity(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, a.packageName),
            )
        } catch (e: Exception) {
            L.w("Couldn't open Android's notification settings", e)
        }
    }

    // ------------------------------------------------------------------ what the engine remembers

    /**
     * A site's choice changed, or went: every answer the engine remembers is read, and those about
     * notifications are made to say what Site settings says ([keepInStep]). Several changes in a
     * row (Clear browsing data) are done in one go.
     */
    fun syncEngine() {
        if (syncQueued) return
        syncQueued = true
        main.post {
            syncQueued = false
            try {
                Engine.storage.allPermissions.accept(
                    { perms ->
                        adopt(perms.orEmpty())
                        if (SiteSettings.hostsAdopted) keepInStep(perms)
                    },
                    // 3.2.5: without the engine's list nothing is adopted (nor changed): the next sync tries again.
                    { e -> L.w("Couldn't read what the engine remembers of sites", e) },
                )
            } catch (e: Exception) {
                L.w("Couldn't read what the engine remembers of sites", e)
            }
        }
    }

    /**
     * 3.2.5: before anything the engine keeps is changed, the hosts it holds an answer for (and the
     * open tabs' hosts) keep the answer their site had before answers were kept per host
     * (SiteSettings.adoptHosts). Only with the engine's list: done for good once it ran.
     */
    private fun adopt(perms: List<ContentPermission>) {
        if (SiteSettings.hostsAdopted) return
        try {
            val held = perms.filter { !it.privateMode }.mapNotNull { p ->
                NotificationRules.hostOf(p.uri)?.let { Triple(p.permission, p.value, it) }
            }
            val seen = TabManager.tabs.filter { !it.incognito }.mapNotNull { NotificationRules.hostOf(it.url) }
            SiteSettings.adoptHosts(held, seen)
        } catch (e: Exception) {
            L.w("Couldn't keep the sites' answers for their hosts", e)
        }
    }

    /**
     * [perms]: answers the engine remembers: all of them ([syncEngine]), or those of the page that
     * just opened, which it hands over with every page (TabDelegates). The ones about notifications
     * are made to say what Site settings says for their site: its Allow, its Block, or nothing, so
     * that the site can ask. That also puts right what older versions and a restored backup leave
     * behind: before 3.2.1 every site that asked was refused, and the engine still remembers each
     * of them as blocked.
     *
     * 3.2.5: the location and sound that starts by itself too (the engine keeps every answer for
     * ever and stops asking): an Allow given once, without "Remember", or a Block chosen in Site
     * settings since, would otherwise hold for good. [answeredOnce]: the host whose location the
     * calling tab's page was given just for itself (TabDelegates), left until that page goes.
     */
    fun keepInStep(perms: List<ContentPermission>?, answeredOnce: String? = null) {
        // 3.2.5: not before the hosts have their site's old answers (adopt): an Allow the engine
        // holds for a host would otherwise be reset before it is kept here.
        // The engine's list is asked for again meanwhile (once the last read failed, say).
        if (!SiteSettings.hostsAdopted) {
            syncEngine()
            return
        }
        for (p in perms ?: return) {
            val host = NotificationRules.hostOf(p.uri) ?: continue
            val wanted = when (p.permission) {
                // Incognito tabs are always refused, and the engine forgets theirs when incognito ends.
                GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION ->
                    if (p.privateMode) continue else NotificationRules.engineValue(SiteSettings.notifications(host))
                GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION ->
                    if (host == answeredOnce) continue else PermissionRules.locationValue(SiteSettings.location(host, p.privateMode))
                GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ->
                    PermissionRules.autoplayValue(SiteSettings.autoplay(host, p.privateMode))
                else -> continue
            }
            if (p.value == wanted) continue
            set(p, wanted, host)
        }
    }

    /**
     * 3.2.5: [perm] (as a page asked for it) was answered for that page only: the engine forgets the
     * answer once the page goes, so the site asks again next time, unless Site settings keeps an
     * answer for it by now.
     */
    fun forgetOnce(perm: ContentPermission) {
        val host = NotificationRules.hostOf(perm.uri) ?: return
        if (perm.permission != GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION) return
        set(perm, PermissionRules.locationValue(SiteSettings.location(host, perm.privateMode)), host)
    }

    private fun set(p: ContentPermission, value: Int, host: String) {
        val what = when (p.permission) {
            GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> "notifications"
            GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> "location"
            else -> "sound"
        }
        // Nothing of incognito tabs in the log.
        val who = if (p.privateMode) "an incognito site" else host
        try {
            Engine.storage.setPermission(p, value)
            L.d("What the engine remembers of $who's $what follows Site settings again")
        } catch (e: Exception) {
            L.w("Couldn't tell the engine about $who's $what", e)
        }
    }
}

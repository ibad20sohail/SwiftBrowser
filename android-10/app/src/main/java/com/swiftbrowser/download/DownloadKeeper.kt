package com.swiftbrowser.download

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.swiftbrowser.R
import com.swiftbrowser.core.L
import com.swiftbrowser.core.UrlUtils

/**
 * What holds Swift's downloads while they run does with them: the progress notification, kept up to
 * date, and the phone kept awake. 3.2.4: moved out of DownloadService unchanged, so that the job that
 * holds them on Android 14 and later (DownloadJob) does exactly the same.
 *
 * [show] puts the progress notification up or changes it; [end] lets go once nothing downloads (the
 * holder's notification goes with it).
 */
internal class DownloadKeeper(
    private val ctx: Context,
    private val show: (Notification) -> Unit,
    private val end: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val updateLater = Runnable { update() }

    /** What the notification shows now, and when it was last posted (uptime). */
    private var shown: Progress? = null
    private var shownAt = 0L

    /** Opens the Downloads screen; made once rather than with every update (2.6). */
    private val openIntent by lazy { DownloadService.openDownloads(ctx) }

    /** The notification's Pause all (2.9.2). */
    private val pauseAllIntent by lazy {
        PendingIntent.getService(
            ctx, 1, Intent(ctx, DownloadService::class.java).setAction(DownloadService.ACTION_PAUSE_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * 2.9.2: while something downloads, the phone stays awake and on Wi-Fi with the screen off, so a
     * long download (a torrent overnight) doesn't stall when it sleeps. Let go the moment nothing does.
     * 3.0: the wake lock has a time limit, renewed while downloads run, so it can't outlive them.
     */
    private var wakeLock: android.os.PowerManager.WakeLock? = null
    private var wifiLock: android.net.wifi.WifiManager.WifiLock? = null
    private var renewedAt = 0L

    /** What the notification shows. */
    private data class Progress(val title: String, val text: String, val percent: Int, val indeterminate: Boolean)

    /** The notification as the downloads are now, to put up at once (Android wants it within seconds). */
    fun first(): Notification {
        val now = progress()
        shown = now
        shownAt = SystemClock.uptimeMillis()
        return buildOngoing(now)
    }

    /** The holder stops: nothing more is shown, and the phone may sleep. */
    fun release() {
        handler.removeCallbacks(updateLater)
        keepAwake(false)
    }

    private fun keepAwake(on: Boolean) {
        if (!on) {
            // Each let go of on its own: one failing never keeps the other.
            try {
                wakeLock?.let { if (it.isHeld) it.release() }
            } catch (e: Exception) {
                L.w("Letting go of the wake lock", e)
            } finally {
                wakeLock = null
            }
            try {
                wifiLock?.let { if (it.isHeld) it.release() }
            } catch (e: Exception) {
                L.w("Letting go of the Wi-Fi lock", e)
            } finally {
                wifiLock = null
            }
            return
        }
        try {
            val now = SystemClock.uptimeMillis()
            val lock = wakeLock ?: (ctx.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager)
                .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "swift:downloads").apply { setReferenceCounted(false) }
                .also {
                    wakeLock = it
                    renewedAt = 0L
                }
            // Taken again before it runs out (with a limit, it goes by itself if Swift is stopped).
            if (!lock.isHeld || now - renewedAt > RENEW_MS) {
                lock.acquire(WAKE_MS)
                renewedAt = now
            }
            // Swift for Android 10: Wi-Fi at full power only while something really downloads (not while
            // a video is put together, or a download waits to try again).
            if (!Downloads.transferring()) {
                try {
                    wifiLock?.let { if (it.isHeld) it.release() }
                } finally {
                    wifiLock = null
                }
            } else if (wifiLock == null) {
                val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
                @Suppress("DEPRECATION")
                wifiLock = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "swift:downloads").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (e: Exception) {
            L.w("Couldn't keep the phone awake for downloads", e)
        }
    }

    /**
     * Downloads report progress a few times a second. The notification follows at most once a second
     * and only when what it shows changed (2.6): the system redraws it in the shade every time.
     */
    fun update() {
        handler.removeCallbacks(updateLater)
        if (!Downloads.needsService()) {
            // 3.0: nothing to do now; what only waits gets a quiet notification instead.
            keepAwake(false)
            end()
            DownloadService.showWaiting(ctx)
            return
        }
        DownloadService.cancelWaiting(ctx)
        keepAwake(Downloads.busy())
        val now = progress()
        if (now == shown) return
        val wait = shownAt + MIN_UPDATE_MS - SystemClock.uptimeMillis()
        if (wait > 0) {
            // The latest progress shows once the second is up, even if no other report comes.
            handler.postDelayed(updateLater, wait)
            return
        }
        shown = now
        shownAt = SystemClock.uptimeMillis()
        show(buildOngoing(now))
    }

    private fun progress(): Progress {
        // Those waiting for Wi-Fi or the night come last: what the notification is about is what runs.
        // 3.3.1: what really downloads first, then what converts, then what waits its turn (the newest
        // came first: a download waiting behind another showed its "Waiting…" and nothing moving).
        val active = Downloads.all().filter {
            it.status == Downloads.RUNNING || it.status == Downloads.QUEUED || it.status == Downloads.CONVERTING
        }.sortedWith(compareBy<Downloads.Item> { DownloadRules.shownOrder(it.status, Downloads.waiting(it)) }.thenByDescending { it.bytesPerSecond })
        val first = active.firstOrNull()
        val title = when {
            first == null -> "Downloads"
            // 3.0: an incognito download's name never shows (the notification is on the lock screen too).
            active.size == 1 -> if (first.incognito) "Downloading a file" else first.fileName
            // 3.3.1: how many really download (or are made into an MP4), and how many wait (all of them
            // counted as downloading before).
            else -> DownloadRules.notificationTitle(active.count { it.status != Downloads.QUEUED }, active.size)
        }
        val text = when {
            first == null -> ""
            first.status == Downloads.CONVERTING -> "Converting to MP4…"
            // 2.9.2: why it waits (the VPN, Wi-Fi, the battery…), when it says.
            first.status == Downloads.QUEUED -> first.error ?: "Waiting…"
            first.kind == Downloads.KIND_TORRENT && first.error != null -> first.error ?: ""
            else -> buildString {
                // 3.3.1: with several, which one this is (never an incognito one's name).
                if (active.size > 1 && !first.incognito) append(first.fileName).append(" · ")
                append(UrlUtils.formatBytes(first.done))
                if (first.total > 0) append(" / ").append(UrlUtils.formatBytes(first.total))
                if (first.bytesPerSecond > 0) append(" · ").append(UrlUtils.formatBytes(first.bytesPerSecond)).append("/s")
                if (first.kind == Downloads.KIND_TORRENT && first.peers > 0) append(" · ").append(first.peers).append(if (first.peers == 1) " peer" else " peers")
            }
        }
        val percent = first?.percent ?: -1
        return Progress(title, text, percent.coerceAtLeast(0), percent < 0 || first?.status == Downloads.CONVERTING)
    }

    private fun buildOngoing(p: Progress): Notification =
        NotificationCompat.Builder(ctx, DownloadService.CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(p.title)
            .setContentText(p.text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, p.percent, p.indeterminate)
            .setContentIntent(openIntent)
            .addAction(R.drawable.ic_pause, "Pause all", pauseAllIntent)
            .build()

    private companion object {
        const val MIN_UPDATE_MS = 1000L

        /** 3.0: the wake lock's limit, and how often it is taken again while downloads run. */
        const val WAKE_MS = 10 * 60_000L
        const val RENEW_MS = 60_000L
    }
}

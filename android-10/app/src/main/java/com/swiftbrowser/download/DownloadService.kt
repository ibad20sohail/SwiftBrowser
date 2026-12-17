package com.swiftbrowser.download

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.swiftbrowser.R
import com.swiftbrowser.core.L
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.ui.DownloadsActivity

/**
 * Keeps the app alive while downloads run and shows their progress in the notification shade.
 *
 * 3.0: only while something really downloads, converts or is about to. Downloads that just wait
 * (for Wi-Fi, the night, the charger, the VPN to go off, someone to share a torrent) neither keep the
 * phone awake nor hold a notification in front all day: a quiet one says what waits, and an alarm
 * wakes Swift for the waits that end at a time (the night, the next try of a torrent).
 *
 * 3.2.4: on Android 14 and later a user-initiated job (DownloadJob) takes the downloads over from this
 * service once it runs; the service still starts while Swift is on screen, and holds them whenever the
 * job doesn't (see [sync]); both do the same through DownloadKeeper.
 */
class DownloadService : Service() {
    private val listener: () -> Unit = { keeper.update() }

    private val keeper by lazy {
        DownloadKeeper(
            this,
            show = { n ->
                try {
                    NotificationManagerCompat.from(this).notify(ONGOING_ID, n)
                } catch (_: SecurityException) {
                }
            },
            end = {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            },
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 3.2.4: the job holds the downloads: the notification's Pause all and the alarm are done here,
        // but the service doesn't hold them a second time.
        if (running !== this && DownloadJob.holding) {
            // Started to be in the foreground (the alarm, or a start the job overtook), Android wants it
            // within seconds even now: for a moment, under a notification id of its own (never the job's).
            try {
                startForeground(BRIEF_ID, keeper.first())
            } catch (e: Exception) {
                L.w("Couldn't put the download service in front for a moment", e)
            }
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            when (intent?.action) {
                ACTION_PAUSE_ALL -> Downloads.pauseAll()
                ACTION_WAKE -> {
                    awakeBriefly(this)
                    Downloads.wake()
                }
            }
            stopSelf(startId)
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_PAUSE_ALL -> Downloads.pauseAll()
            // 3.0: the alarm for downloads waiting for a time: a minute awake to start them.
            ACTION_WAKE -> {
                awakeBriefly(this)
                Downloads.wake()
            }
        }
        // 3.2.4: the service holds the downloads from here (it was from onCreate).
        if (running !== this) {
            running = this
            Downloads.addListener(listener)
        }
        // Started to be in the foreground (Android wants it within seconds).
        startForeground(ONGOING_ID, keeper.first())
        keeper.update()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (running === this) running = null
        Downloads.removeListener(listener)
        keeper.release()
        super.onDestroy()
    }

    /**
     * 3.0.6: Android 15 and later let an app download in the background for 6 hours a day. When they
     * are up, Android calls this and the service must stop within seconds, or Android closes Swift.
     * The downloads pause and a notification says why; they go on by themselves the next time Swift is
     * opened (Downloads.resumeAfterAndroidLimit), when Android starts counting again.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        val paused = Downloads.pauseForAndroidLimit()
        L.w("Android's 6 hours a day of background downloading are used up: $paused paused until Swift is opened")
        keeper.release()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        if (paused > 0) notifyPausedByAndroid(this, paused)
    }

    companion object {
        internal const val CHANNEL_PROGRESS = "downloads"
        private const val CHANNEL_DONE = "downloads_done"

        /** The progress notification's id while the service holds the downloads. */
        private const val ONGOING_ID = 1

        /**
         * 3.2.4: the job's progress notification has an id of its own, so the service handing over to
         * it (or starting for a moment while it holds them) never removes or replaces the job's.
         */
        internal const val JOB_ONGOING_ID = 5

        /** 3.2.4: the service in front for a moment only, while the job holds the downloads. */
        private const val BRIEF_ID = 4

        /** 3.0: the quiet notification of downloads that only wait. */
        private const val WAITING_ID = 2

        /** 3.0.6: the notification of downloads Android's background limit paused. */
        private const val PAUSED_ID = 3

        /** 3.2.8: the progress notification while DownloadWaitJob holds the downloads. */
        private const val WAIT_JOB_ID = 6

        /** 3.2.8: Android refused the service while Swift was out of sight: not asked again until Swift shows. */
        private var refused = false

        /** 3.0: finished downloads' notifications have this tag, their download's number as id (no clash with others). */
        private const val TAG_DONE = "download"
        internal const val ACTION_PAUSE_ALL = "com.swiftbrowser.PAUSE_ALL_DOWNLOADS"
        private const val ACTION_WAKE = "com.swiftbrowser.WAKE_DOWNLOADS"

        /** The service while it holds the downloads (on the main thread). */
        private var running: DownloadService? = null
        private val mainThread = Handler(Looper.getMainLooper())

        /** 3.2.4: the service holds the downloads now (the job then doesn't, DownloadJob). */
        val holding: Boolean get() = running != null

        /**
         * 3.2.4: the job runs and holds the downloads (its notification is up): the service started with
         * it while Swift was on screen stops, its own notification with it.
         */
        internal fun handOverToJob() {
            val s = running ?: return
            running = null
            Downloads.removeListener(s.listener)
            s.keeper.release()
            try {
                ServiceCompat.stopForeground(s, ServiceCompat.STOP_FOREGROUND_REMOVE)
                s.stopSelf()
            } catch (e: Exception) {
                L.w("Couldn't stop the download service for the job", e)
            }
        }

        fun ensureChannels(ctx: Context) {
            val nm = NotificationManagerCompat.from(ctx)
            nm.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_PROGRESS, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName("Download progress").build(),
            )
            nm.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_DONE, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName("Finished downloads").build(),
            )
        }

        /**
         * 3.0: the service as the downloads are now: started while something downloads (or is about
         * to); otherwise the quiet notification of those that wait, or none.
         * 3.2.4: on Android 14 and later the job is asked for too and takes over once it runs
         * (DownloadJob.hold); the service holds them until then, and whenever the job doesn't.
         */
        fun sync(ctx: Context) {
            // Torrents report from their own thread: the service is only ever touched on the main one.
            if (Looper.myLooper() != Looper.getMainLooper()) {
                mainThread.post { sync(ctx) }
                return
            }
            val s = running
            val j = DownloadJob.running
            // 3.2.8: what waits for a connection or Wi-Fi is woken when it is there (DownloadWaitJob).
            DownloadWaitJob.sync(ctx)
            if (Downloads.needsService()) {
                if (s != null) {
                    s.keeper.update()
                    return
                }
                if (j != null) {
                    j.update()
                    return
                }
                if (DownloadJob.hold(ctx)) return
                if (refused && !com.swiftbrowser.SwiftApp.onScreen) {
                    DownloadWaitJob.holdRunning(ctx)
                    return
                }
                try {
                    ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
                    refused = false
                } catch (e: Exception) {
                    refused = true
                    DownloadWaitJob.holdRunning(ctx)
                    L.w("Could not start download service", e)
                }
            } else if (s != null) {
                s.keeper.update()
            } else if (j != null) {
                j.update()
            } else {
                showWaiting(ctx)
            }
        }

        /** 3.2.8: DownloadWaitJob's progress ([n]; null: it ended). */
        internal fun showWaitJob(ctx: Context, n: Notification?) {
            if (n != null) post(ctx, null, WAIT_JOB_ID, n) else runCatching { NotificationManagerCompat.from(ctx).cancel(WAIT_JOB_ID) }
        }

        /** 3.0: "2 downloads are waiting", quietly (not in front, and it can be swiped away). */
        internal fun showWaiting(ctx: Context) {
            val waiting = Downloads.all().filter { Downloads.waiting(it) }
            if (waiting.isEmpty()) {
                cancelWaiting(ctx)
                return
            }
            ensureChannels(ctx)
            val first = waiting.first()
            val title = if (waiting.size == 1) {
                if (first.incognito) "A download is waiting" else first.fileName
            } else {
                "${waiting.size} downloads are waiting"
            }
            val text = waiting.mapNotNull { it.error }.distinct().let { reasons ->
                if (reasons.size == 1) reasons[0] else "Each one says in Downloads what it waits for"
            }
            val n = NotificationCompat.Builder(ctx, CHANNEL_PROGRESS)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(title)
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setContentIntent(openDownloads(ctx))
                .build()
            post(ctx, null, WAITING_ID, n)
        }

        internal fun cancelWaiting(ctx: Context) {
            runCatching { NotificationManagerCompat.from(ctx).cancel(WAITING_ID) }
        }

        /**
         * 3.0.6: Android's 6 hours a day of background downloading are up (DownloadService.onTimeout).
         * 3.2.4: or Android stopped the job that held them ([why] says so then).
         */
        internal fun notifyPausedByAndroid(
            ctx: Context,
            count: Int,
            why: String = "Android lets apps download in the background for 6 hours a day. Open Swift and they go on by themselves.",
        ) {
            ensureChannels(ctx)
            val n = NotificationCompat.Builder(ctx, CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(if (count == 1) "A download is paused" else "$count downloads are paused")
                .setContentText("Open Swift to go on")
                .setStyle(NotificationCompat.BigTextStyle().bigText(why))
                .setAutoCancel(true)
                .setContentIntent(openDownloads(ctx))
                .build()
            post(ctx, null, PAUSED_ID, n)
        }

        /** 3.0.6: Swift is open again and those downloads go on: the notification about them goes. */
        fun cancelPausedByAndroid(ctx: Context) {
            runCatching { NotificationManagerCompat.from(ctx).cancel(PAUSED_ID) }
        }

        /**
         * 3.0: Swift is woken at [at] (wall-clock ms) for downloads waiting for a time; null: not.
         * One alarm at a time, the earliest wanted.
         */
        fun wakeAt(ctx: Context, at: Long?) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val i = Intent(ctx, DownloadService::class.java).setAction(ACTION_WAKE)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pi = PendingIntent.getForegroundService(ctx, 2, i, flags)
            try {
                if (at == null) am.cancel(pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } catch (e: Exception) {
                L.w("Couldn't set the downloads' alarm", e)
            }
        }

        /** The alarm's wake lock: a minute for waiting downloads to start (then the service's own takes over). */
        private fun awakeBriefly(ctx: Context) {
            try {
                (ctx.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager)
                    .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "swift:downloads-alarm")
                    .acquire(60_000L)
            } catch (e: Exception) {
                L.w("Couldn't wake for downloads", e)
            }
        }

        internal fun openDownloads(ctx: Context): PendingIntent = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, DownloadsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun post(ctx: Context, tag: String?, id: Int, n: Notification) {
            val nm = NotificationManagerCompat.from(ctx)
            // 3.0: Android 13 and later ask before showing notifications.
            if (!nm.areNotificationsEnabled()) return
            try {
                nm.notify(tag, id, n)
            } catch (_: SecurityException) {
            }
        }

        /** 3.2.8: [item] couldn't be downloaded, and why; opens Downloads, where it can be tried again. */
        fun notifyFailed(ctx: Context, item: Downloads.Item) {
            ensureChannels(ctx)
            val why = (item.error ?: "Something went wrong.")
            val n = NotificationCompat.Builder(ctx, CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(if (item.incognito) "A download didn't finish" else "Didn't finish: ${item.fileName}")
                .setContentText(why)
                .setStyle(NotificationCompat.BigTextStyle().bigText(why))
                .setVisibility(if (item.incognito) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(openDownloads(ctx))
                .build()
            post(ctx, TAG_DONE, item.id.toInt(), n)
        }

        /** 3.2.8: [item] is tried again, or left the list: what its notification said is over. */
        fun cancelDone(ctx: Context, item: Downloads.Item) {
            runCatching { NotificationManagerCompat.from(ctx).cancel(TAG_DONE, item.id.toInt()) }
        }

        fun notifyFinished(ctx: Context, item: Downloads.Item) {
            ensureChannels(ctx)
            // The file (a torrent's film or main file) opens in the app it is for; else Downloads.
            // Its own request code, so one download's notification never opens another's file.
            val open = DownloadsActivity.openIntent(ctx, item)
            val pi = if (open != null) {
                PendingIntent.getActivity(ctx, (item.id * 2 + 1).toInt(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            } else {
                openDownloads(ctx)
            }
            val size = UrlUtils.formatBytes(item.done)
            val n = NotificationCompat.Builder(ctx, CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_notify)
                // 3.0: an incognito download's name never shows.
                .setContentTitle(if (item.incognito) "Download finished" else item.fileName)
                .setContentText(if (item.incognito) "From an incognito tab · $size" else "Downloaded · $size")
                .setVisibility(if (item.incognito) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            post(ctx, TAG_DONE, item.id.toInt(), n)
        }
    }
}

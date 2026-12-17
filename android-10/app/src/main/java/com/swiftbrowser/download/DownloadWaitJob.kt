package com.swiftbrowser.download

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.swiftbrowser.core.L

/**
 * 3.2.8: wakes the downloads that wait for a connection, or for Wi-Fi, when it is there and Swift is
 * out of sight (nothing did: they went on only when Swift was opened again). An ordinary job, so it can be
 * asked for at any time; Android lets it run for some minutes, then again later, and what was
 * downloaded is kept in between. When the download service or DownloadJob holds the downloads, it
 * has nothing to do and ends.
 */
class DownloadWaitJob : JobService() {
    private val listener: () -> Unit = { update() }
    private var params: JobParameters? = null
    private val keeper by lazy { DownloadKeeper(this, show = { n -> DownloadService.showWaitJob(this, n) }, end = { finish() }) }

    /** A moment after its start: Swift may just have been started for it, and reads its list first. */
    private var settled = false
    private val settle = Runnable {
        settled = true
        update()
    }

    override fun onStartJob(p: JobParameters): Boolean {
        params = p
        running = this
        DownloadService.ensureChannels(this)
        Downloads.addListener(listener)
        mainThread.postDelayed(settle, SETTLE_MS)
        L.d("Downloads that waited for a connection are woken")
        Downloads.connectionBack()
        update()
        return true
    }

    override fun onStopJob(p: JobParameters): Boolean {
        val more = Downloads.needsService() || waitsFor() != null
        letGo()
        // Android starts it again by itself, with the same connection.
        if (!more) asked = NOTHING
        return more
    }

    private fun update() {
        if (params == null) return
        when {
            DownloadService.holding || DownloadJob.holding -> finish()
            Downloads.needsService() -> keeper.update()
            settled -> finish()
        }
    }

    private fun finish() {
        val p = params ?: return
        letGo()
        endedFor = asked
        asked = NOTHING
        endedAt = SystemClock.elapsedRealtime()
        jobFinished(p, false)
        // What still waits (for Wi-Fi, after the connection) is asked for anew.
        mainThread.post { sync(applicationContext) }
    }

    private fun letGo() {
        params = null
        if (running === this) running = null
        mainThread.removeCallbacks(settle)
        Downloads.removeListener(listener)
        keeper.release()
        DownloadService.showWaitJob(this, null)
    }

    companion object {
        private const val JOB_ID = 3280
        private const val SETTLE_MS = 8_000L

        /** Woken for nothing (Android and Swift disagree on the connection): not again at once. */
        private const val SOON_MS = 60_000L
        private const val LATER_MS = 15 * 60_000L

        private const val UNKNOWN = -2
        private const val NOTHING = -1
        private val mainThread = Handler(Looper.getMainLooper())
        private var running: DownloadWaitJob? = null

        /** The kind of connection Android was asked to wake Swift for. */
        private var asked = UNKNOWN

        /** When the last one ended, and what it was asked for. */
        private var endedAt = 0L
        private var endedFor = UNKNOWN

        /** It holds the downloads now. */
        val holding: Boolean get() = running != null

        /** Downloads run out of sight and nothing holds them: Android didn't let the service or DownloadJob. */
        private fun unheld(): Boolean =
            Downloads.needsService() && !DownloadService.holding && !DownloadJob.holding && !com.swiftbrowser.SwiftApp.onScreen

        private fun waitsFor(): Int? = when {
            Downloads.anyWaitingFor(Downloads.WAITING_FOR_CONNECTION) -> JobInfo.NETWORK_TYPE_ANY
            Downloads.anyWaitingFor(Downloads.WAITING_FOR_WIFI) -> JobInfo.NETWORK_TYPE_UNMETERED
            else -> null
        }

        /** Asks Android to wake Swift for what waits now, or no longer (on the main thread). */
        fun sync(ctx: Context) {
            if (running != null) return
            val type = waitsFor() ?: NOTHING
            // The connection is back and the downloads it was asked for run already: it is still to hold them.
            if (type == NOTHING && unheld()) return
            ask(ctx, type)
        }

        /** Downloads run and nothing else may hold them (Swift is out of sight): this job does, as long as Android lets it. */
        fun holdRunning(ctx: Context) {
            if (running != null || !unheld() || asked > NOTHING) return
            ask(ctx, JobInfo.NETWORK_TYPE_ANY)
        }

        private fun ask(ctx: Context, type: Int) {
            if (type == asked) return
            try {
                val js = ctx.getSystemService(JobScheduler::class.java) ?: return
                if (type == NOTHING) {
                    js.cancel(JOB_ID)
                    // Its progress, left behind when Android closed Swift during it.
                    if (asked == UNKNOWN) DownloadService.showWaitJob(ctx, null)
                } else {
                    val b = JobInfo.Builder(JOB_ID, ComponentName(ctx, DownloadWaitJob::class.java)).setRequiredNetworkType(type)
                    if (!Downloads.needsService() && type == endedFor && SystemClock.elapsedRealtime() - endedAt < SOON_MS) b.setMinimumLatency(LATER_MS)
                    if (js.schedule(b.build()) != JobScheduler.RESULT_SUCCESS) L.w("Android refused the job that wakes waiting downloads")
                }
                asked = type
            } catch (e: Exception) {
                L.w("Couldn't ask Android to wake waiting downloads", e)
            }
        }
    }
}

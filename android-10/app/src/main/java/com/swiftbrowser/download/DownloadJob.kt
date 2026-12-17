package com.swiftbrowser.download

import android.app.ActivityManager
import android.app.Notification
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import com.swiftbrowser.core.L
import com.swiftbrowser.download.DownloadHolding.AfterStop
import com.swiftbrowser.download.DownloadHolding.Asked
import com.swiftbrowser.download.DownloadHolding.Stop
import com.swiftbrowser.download.DownloadHolding.Way

/**
 * 3.2.4: on Android 14 and later, the user-initiated job that holds Swift's downloads while they run
 * (in place of DownloadService, see DownloadHolding). It is asked for while Swift is on screen, as
 * Android requires, when downloads start; it runs until nothing downloads, with the same progress
 * notification as the service (DownloadKeeper). The downloads themselves run as before (Downloads,
 * Torrents): only what keeps Swift running for them changed.
 */
class DownloadJob : JobService() {
    private val listener: () -> Unit = { update() }
    private var params: JobParameters? = null

    private val keeper by lazy { DownloadKeeper(this, show = { n -> show(n) }, end = { finish() }) }

    override fun onStartJob(p: JobParameters): Boolean {
        if (Build.VERSION.SDK_INT < DownloadHolding.FIRST_SDK) return false
        // 3.2.8: Android starts it again once there is a connection: what waited for one goes on first.
        if (!Downloads.needsService()) Downloads.connectionBack()
        val start = DownloadHolding.whenJobStarts(Downloads.needsService(), DownloadService.holding)
        if (start == DownloadHolding.JobStart.END) {
            L.d("The downloads' job started with nothing to hold")
            return false
        }
        params = p
        running = this
        DownloadService.ensureChannels(this)
        Downloads.addListener(listener)
        // Android wants the notification at once (its own id: the service's goes as it stops).
        show(keeper.first())
        // 3.2.4: the service started with it while Swift was on screen lets go now.
        if (start == DownloadHolding.JobStart.TAKE_OVER) DownloadService.handOverToJob()
        keeper.update()
        return true
    }

    override fun onStopJob(p: JobParameters): Boolean {
        letGo()
        val reason = if (Build.VERSION.SDK_INT >= 31) p.stopReason else -1
        val why = when (reason) {
            JobParameters.STOP_REASON_CONSTRAINT_CONNECTIVITY -> Stop.NETWORK
            JobParameters.STOP_REASON_USER -> Stop.USER
            JobParameters.STOP_REASON_CANCELLED_BY_APP -> Stop.SWIFT
            else -> Stop.OTHER
        }
        L.w("Android stopped the downloads' job (reason $reason, ${why.name.lowercase()})")
        return when (DownloadHolding.afterStop(why)) {
            AfterStop.AGAIN_WITH_CONNECTION -> true
            AfterStop.PAUSE -> {
                Downloads.pauseAll()
                false
            }
            AfterStop.PAUSE_UNTIL_OPENED -> {
                // As when Android stops the service (DownloadService.onTimeout).
                val paused = Downloads.pauseForAndroidLimit()
                if (paused > 0) {
                    DownloadService.notifyPausedByAndroid(
                        this, paused, "Android stopped Swift's downloads in the background. Open Swift and they go on by themselves.",
                    )
                }
                false
            }
            AfterStop.HOLD_AGAIN -> {
                val app = applicationContext
                mainThread.post { DownloadService.sync(app) }
                false
            }
        }
    }

    fun update() = keeper.update()

    private fun show(n: Notification) {
        val p = params ?: return
        if (Build.VERSION.SDK_INT < DownloadHolding.FIRST_SDK) return
        try {
            setNotification(p, DownloadService.JOB_ONGOING_ID, n, JOB_END_NOTIFICATION_POLICY_REMOVE)
        } catch (e: Exception) {
            L.w("Couldn't show the downloads' notification", e)
        }
    }

    /**
     * Nothing downloads: the job ends (its notification goes with it). 3.2.8: with downloads waiting
     * for a connection, Android starts it again when there is one.
     */
    private fun finish() {
        val p = params ?: return
        letGo()
        try {
            jobFinished(p, Downloads.anyWaitingFor(Downloads.WAITING_FOR_CONNECTION))
        } catch (e: Exception) {
            L.w("Couldn't end the downloads' job", e)
        }
    }

    private fun letGo() {
        params = null
        if (running === this) running = null
        Downloads.removeListener(listener)
        keeper.release()
    }

    companion object {
        private const val JOB_ID = 3240
        private val mainThread = Handler(Looper.getMainLooper())

        /** The job while it holds the downloads (on the main thread). */
        var running: DownloadJob? = null
            private set

        val holding: Boolean get() = running != null

        /**
         * Downloads need holding and nothing holds them: true when the job does (or will in a
         * moment); false when the service must start (below Android 14, while the job is held back or
         * can't be asked for, and 3.2.4: with the job just asked for, until it runs and takes over).
         * The job is never cancelled: a service refused out of sight must not leave nothing holding them.
         */
        fun hold(ctx: Context): Boolean {
            if (Build.VERSION.SDK_INT < DownloadHolding.FIRST_SDK) return false
            return try {
                holdWithJob(ctx)
            } catch (e: Exception) {
                L.w("Couldn't ask Android for the downloads' job", e)
                false
            }
        }

        @RequiresApi(34)
        private fun holdWithJob(ctx: Context): Boolean {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return false
            val pending = js.getPendingJob(JOB_ID) != null
            val reason = if (pending) js.getPendingJobReason(JOB_ID) else JobScheduler.PENDING_JOB_REASON_UNDEFINED
            val asked = DownloadHolding.asked(
                pending,
                executing = reason == JobScheduler.PENDING_JOB_REASON_EXECUTING,
                needsConnection = reason == JobScheduler.PENDING_JOB_REASON_CONSTRAINT_CONNECTIVITY,
            )
            return when (DownloadHolding.choose(Build.VERSION.SDK_INT, asked, onScreen(), js.canRunUserInitiatedJobs())) {
                Way.WAIT_FOR_JOB -> true
                Way.SERVICE -> {
                    if (asked == DownloadHolding.Asked.HELD_BACK) L.d("The downloads' job is held back (Android's reason $reason): the service holds them")
                    false
                }
                Way.JOB_AND_SERVICE -> {
                    val job = JobInfo.Builder(JOB_ID, ComponentName(ctx, DownloadJob::class.java))
                        .setUserInitiated(true)
                        // Android requires one of a user-initiated job; Swift's downloads need one anyway.
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .build()
                    if (js.schedule(job) != JobScheduler.RESULT_SUCCESS) L.w("Android refused the downloads' job: the download service holds them")
                    // The service starts too while Swift is on screen (as before 3.2.4); the job takes over once it runs.
                    false
                }
            }
        }

        /** One of Swift's screens shows (a job can only be asked for then). */
        private fun onScreen(): Boolean {
            val info = ActivityManager.RunningAppProcessInfo()
            ActivityManager.getMyMemoryState(info)
            return info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND ||
                info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        }
    }
}

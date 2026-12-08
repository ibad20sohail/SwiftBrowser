package com.swiftbrowser.download

/**
 * 3.2.4: what keeps Swift running while downloads go on. Android 14 and later have user-initiated
 * jobs for long downloads the user started (DownloadJob): Android keeps them going and doesn't count
 * them in the 6 hours a day that Android 15 and later give a download service. Such a job can only be
 * asked for while Swift is on screen, and Android may hold it back (a phone's battery rules), so the
 * service (DownloadService) is always started too while Swift is on screen, as before 3.2.4: the job
 * takes over from it once it runs. The job is never dropped: nothing is left holding the downloads.
 */
object DownloadHolding {
    /** The first Android (14) with user-initiated jobs. */
    const val FIRST_SDK = 34

    /** Where the job asked for earlier is. */
    enum class Asked {
        /** None asked for (or it ended). */
        NO,

        /** Android is starting it now. */
        STARTING,

        /** It waits for a connection (it needs one): the downloads can't go on without one anyway. */
        WAITS_FOR_CONNECTION,

        /** Android holds it back for now (the phone's battery rules...): it may still start later. */
        HELD_BACK,
    }

    /** [pending]: Android has the job; [executing]: Android is starting it; [needsConnection]: it waits for one. */
    fun asked(pending: Boolean, executing: Boolean, needsConnection: Boolean): Asked = when {
        !pending -> Asked.NO
        executing -> Asked.STARTING
        needsConnection -> Asked.WAITS_FOR_CONNECTION
        else -> Asked.HELD_BACK
    }

    enum class Way {
        /** The job holds them in a moment (or once there is a connection): nothing more. */
        WAIT_FOR_JOB,

        /** Ask Android for the job, and start the service too until the job runs. */
        JOB_AND_SERVICE,

        /** The download service, as before 3.2.4 (a job held back stays asked for and may take over). */
        SERVICE,
    }

    /**
     * Downloads need holding and neither the service nor a running job holds them: how.
     * [onScreen]: one of Swift's screens shows; [jobsAllowed]: Android lets Swift run such jobs.
     */
    fun choose(sdk: Int, asked: Asked, onScreen: Boolean, jobsAllowed: Boolean): Way = when {
        sdk < FIRST_SDK -> Way.SERVICE
        asked == Asked.STARTING || asked == Asked.WAITS_FOR_CONNECTION -> Way.WAIT_FOR_JOB
        asked == Asked.HELD_BACK -> Way.SERVICE
        onScreen && jobsAllowed -> Way.JOB_AND_SERVICE
        else -> Way.SERVICE
    }

    enum class JobStart {
        /** Nothing downloads any more: the job ends at once. */
        END,

        /** The job holds the downloads. */
        HOLD,

        /** The job holds them, and the service that held them until now stops. */
        TAKE_OVER,
    }

    fun whenJobStarts(needed: Boolean, serviceHolds: Boolean): JobStart = when {
        !needed -> JobStart.END
        serviceHolds -> JobStart.TAKE_OVER
        else -> JobStart.HOLD
    }

    /** Why Android stopped the job. */
    enum class Stop {
        /** The connection went (the job needs one). */
        NETWORK,

        /** The user stopped it (Android's list of apps running in the background). */
        USER,

        /** Swift itself (it never cancels its job: only by mistake). */
        SWIFT,

        /** Anything else: the phone needed memory, Android's limits... */
        OTHER,
    }

    enum class AfterStop {
        /** Everything stays as it is; Android starts the job again once there is a connection. */
        AGAIN_WITH_CONNECTION,

        /** Everything pauses, as with Pause all, until the user resumes it. */
        PAUSE,

        /**
         * Everything pauses, marked, and goes on by itself when Swift is opened again: as when Android
         * stopped the service after its 6 hours a day (DownloadService.onTimeout).
         */
        PAUSE_UNTIL_OPENED,

        /** Nothing pauses; what holds the downloads is worked out again (DownloadService.sync). */
        HOLD_AGAIN,
    }

    fun afterStop(why: Stop): AfterStop = when (why) {
        // The downloads can't go on without one anyway; a lost connection is tried again as before.
        Stop.NETWORK -> AfterStop.AGAIN_WITH_CONNECTION
        Stop.USER -> AfterStop.PAUSE
        Stop.SWIFT -> AfterStop.HOLD_AGAIN
        Stop.OTHER -> AfterStop.PAUSE_UNTIL_OPENED
    }
}

package com.swiftbrowser.download

/**
 * 3.2.4: what keeps Swift running while downloads go on. Android 14 and later have user-initiated
 * jobs for long downloads the user started (DownloadJob): Android keeps them going and doesn't count
 * them in the 6 hours a day that Android 15 and later give a download service. Such a job can only be
 * asked for while Swift is on screen, so the service (DownloadService) holds them when it can't.
 */
object DownloadHolding {
    /** The first Android (14) with user-initiated jobs. */
    const val FIRST_SDK = 34

    /** How long a job just asked for may take to start before it counts as stuck. */
    const val STARTING_MS = 10_000L

    /** Where the job asked for earlier is. */
    enum class Asked {
        /** None asked for (or it ended). */
        NO,

        /** Asked for a moment ago, or Android is starting it now. */
        STARTING,

        /** It waits for a connection (it needs one): the downloads can't go on without one anyway. */
        WAITS_FOR_CONNECTION,

        /** It should have started and hasn't (Android holds it back: the phone's battery rules...). */
        STUCK,
    }

    /**
     * [pending]: Android has the job; [executing]: Android is starting it; [needsConnection]: it waits
     * for one; [msSinceAsked]: since this run of Swift asked for it (null: it didn't).
     */
    fun asked(pending: Boolean, executing: Boolean, needsConnection: Boolean, msSinceAsked: Long?): Asked = when {
        !pending -> Asked.NO
        executing -> Asked.STARTING
        needsConnection -> Asked.WAITS_FOR_CONNECTION
        msSinceAsked != null && msSinceAsked in 0 until STARTING_MS -> Asked.STARTING
        else -> Asked.STUCK
    }

    enum class Way {
        /** The job holds them in a moment (or once there is a connection): nothing more. */
        WAIT_FOR_JOB,

        /** Ask Android for the job. */
        ASK_FOR_JOB,

        /** The stuck job is dropped and the service holds them. */
        DROP_JOB_FOR_SERVICE,

        /** The download service, as before 3.2.4. */
        SERVICE,
    }

    /**
     * Downloads need holding and neither the service nor a running job holds them: how.
     * [onScreen]: one of Swift's screens shows; [jobsAllowed]: Android lets Swift run such jobs.
     */
    fun choose(sdk: Int, asked: Asked, onScreen: Boolean, jobsAllowed: Boolean): Way = when {
        sdk < FIRST_SDK -> Way.SERVICE
        asked == Asked.STARTING || asked == Asked.WAITS_FOR_CONNECTION -> Way.WAIT_FOR_JOB
        asked == Asked.STUCK -> Way.DROP_JOB_FOR_SERVICE
        onScreen && jobsAllowed -> Way.ASK_FOR_JOB
        else -> Way.SERVICE
    }

    /**
     * The job started: it holds the downloads only when they need holding and the service doesn't
     * already (it was started while the job waited); otherwise it ends at once.
     */
    fun jobHolds(serviceHolds: Boolean, needed: Boolean): Boolean = needed && !serviceHolds

    /** Why Android stopped the job. */
    enum class Stop {
        /** The connection went (the job needs one). */
        NETWORK,

        /** The user stopped it (Android's list of apps running in the background). */
        USER,

        /** Swift itself (it dropped a stuck job). */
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

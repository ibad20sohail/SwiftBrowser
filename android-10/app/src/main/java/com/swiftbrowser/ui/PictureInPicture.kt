package com.swiftbrowser.ui

import android.app.Activity
import android.app.ActivityManager
import android.app.Dialog
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Rational
import android.view.View
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.L
import com.swiftbrowser.media.Helper
import com.swiftbrowser.media.Playback
import com.swiftbrowser.tabs.Tab
import com.swiftbrowser.tabs.TabManager

/**
 * 3.2.1: picture-in-picture. A video playing on the page on screen carries on in Android's small
 * window when Swift is left (Home, another app), with one button there to pause it and play on
 * (Settings → Videos & music; [PipRules] says when). 3.2.2: and Previous and Next beside it when
 * the page has a playlist to go through, as the playback notification's do.
 *
 *  - Android 12 and later take Swift into the window by themselves as it is left, gliding with the
 *    Home gesture: Android is told whenever that is wanted or no longer wanted ([update]). Android 10
 *    and 11 say that Swift is being left, and Swift asks for the window then ([onUserLeaving]; so it
 *    does on a newer Android that says so because it didn't take Swift in itself).
 *  - In the window only the page shows, as for a full-screen video (MainActivity.showPageOnly), and
 *    its video fills it. The page isn't asked for full screen (sites change their player for that,
 *    and some turn the phone): the helper extension pins the playing video over the page instead,
 *    through every frame it is in (Helper.setPip, content.js). A page that is in full screen already
 *    fills the window as it is.
 *  - Opened up again, Swift's bars are back and the video plays on; closed with its X, the video pauses.
 *
 * The browser's screen is hooked up once, as it is built ([attach]); MainActivity itself only says
 * when what is on screen changed ([update]) and when it opens another screen ([onOwnLaunch]).
 * Everything here runs on the main thread.
 */
object PictureInPicture {
    private const val ACTION_TOGGLE = "com.swiftbrowser.action.PIP_PLAY_PAUSE"

    /** 3.2.2: the window's Previous and Next. */
    private const val ACTION_PREVIOUS = "com.swiftbrowser.action.PIP_PREVIOUS"
    private const val ACTION_NEXT = "com.swiftbrowser.action.PIP_NEXT"

    /** A window that Swift asked for (or Android announced) and that hasn't come after this long isn't coming. */
    private const val ENTER_LIMIT_MS = 3000L

    /** 3.3.0: how soon after the window came a video stopped by the shrinking is played on. */
    private const val RESUME_CHECK_MS = 1200L

    /** 3.3.0: a video stopped this soon before the window came was playing as Swift was left. */
    private const val JUST_STOPPED_MS = 2000L

    /** 3.3.0: how long Play through the page's media session has before the video is played itself. */
    private const val PLAY_CHECK_MS = 700L

    /** The side of the picture drawn for the window's button (dp). */
    private const val ICON_DP = 48

    /** What a page's frames say of their videos is taken up this long after the first of them said something. */
    private const val VIDEO_SETTLE_MS = 150L

    private val main = Handler(Looper.getMainLooper())

    /** The phone has small windows (asked once). */
    private var feature: Boolean? = null

    /** Swift's screen is in the small window, as Android last said. */
    private var inPip = false

    /** The tab showing as its page alone: in the window, and from the moment Swift knows the window is coming. */
    private var shown: Tab? = null

    /** Its frames were told to pin the playing video (not while the page is in full screen itself). */
    private var pinned = false

    /** When Swift last opened another screen itself (uptime; 0: never). */
    private var launchedAt = 0L

    /** Sheets and questions of Swift's open over the browser. */
    private var dialogs = 0

    /** The window went without Android saying how (uptime; 0: it didn't), and the tab it showed: see [PipRules.left]. */
    private var leftAt = 0L
    private var leftTab: Tab? = null

    /** What Android was last told of the window, and for which screen: told again only when something changed. */
    private data class Told(val screen: Int, val auto: Boolean, val width: Int, val height: Int, val buttons: List<PipRules.Button>)

    private var told: Told? = null

    /** At work in [once]. */
    private var busy = false

    /**
     * Hiding Swift's bars comes back here through the screen's own updates ([update]): what is
     * being done isn't started again from inside itself.
     */
    private inline fun once(work: () -> Unit) {
        if (busy) return
        busy = true
        try {
            work()
        } finally {
            busy = false
        }
    }

    /** The phone has small windows at all (phones with very little memory don't). */
    fun supported(ctx: Context): Boolean {
        feature?.let { return it }
        val has = try {
            ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        } catch (e: Exception) {
            false
        }
        feature = has
        return has
    }

    /** [activity] shows only its page, for the small window: nothing of Swift's goes over it meanwhile. */
    fun showsPageOnly(activity: Activity): Boolean = shown != null && activity is MainActivity

    private fun screen(): MainActivity? = (TabManager.ui?.activity as? MainActivity)?.takeIf { !it.isDestroyed }

    // ------------------------------------------------------------------ what the browser's screen says

    /**
     * Hooks the browser's screen up, as it is built: Android's word that the window came or went
     * and (Android 15) that it is coming, that Swift is being left, and the screen coming to the
     * front or stopping (which tells a window opened up from one closed).
     */
    fun attach(a: MainActivity) {
        if (!supported(a)) return
        // A screen made anew that isn't in the window: what was thought of the one before is over
        // (Android's word that the window went never reaches a screen that was closed first).
        if ((inPip || shown != null) && !inWindow(a)) forget(a)
        a.addOnPictureInPictureModeChangedListener { info -> onModeChanged(a, info.isInPictureInPictureMode) }
        a.addOnPictureInPictureUiStateChangedListener { state -> if (state.isTransitioningToPip) entering(a) }
        a.addOnUserLeaveHintListener { onUserLeaving(a) }
        a.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) = resumed(a)

            override fun onStop(owner: LifecycleOwner) = stopped()

            // Closed for good (not made again for a new look, which stays in the window): the window
            // goes with it, and Android's word that it went won't come.
            override fun onDestroy(owner: LifecycleOwner) {
                if (a.isChangingConfigurations || (!inPip && shown == null)) return
                val tab = shown
                val wasIn = inPip
                forget(a)
                if (wasIn) closed(tab)
            }
        })
    }

    /** Android has [a] in the small window, asked of Android itself. */
    private fun inWindow(a: Activity): Boolean = try {
        a.isInPictureInPictureMode
    } catch (e: Exception) {
        false
    }

    /**
     * The window is over without a screen to put right (it was closed, or is a new one): nothing
     * shows as its page alone any more, and the page that was pinned is told so.
     */
    private fun forget(ctx: Context) {
        main.removeCallbacks(notComing)
        inPip = false
        leftAt = 0L
        leftTab = null
        listen(ctx, false)
        unshow(null)
    }

    /**
     * What decides the window changed: the open tab started or stopped playing, another tab, the
     * home page or the tab grid came on screen or went, a sheet opened or closed, the setting.
     * Android 12 and later are told whether leaving Swift now takes it into the window; while the
     * window shows, its button and shape follow, and so does the tab in it. Cheap when nothing changed.
     */
    fun update(a: MainActivity) {
        if (feature == false || a.isDestroyed) return
        // 3.3.0: when the open tab last stopped playing (Android 12-14 take Swift into the window
        // without saying it is being left: what played a moment before the window came is known so).
        val now = TabManager.current
        if (now?.playing == true) {
            lastPlaying = now
        } else if (lastPlaying != null && lastPlaying === now && stoppedAt == 0L) {
            stoppedAt = SystemClock.uptimeMillis()
        }
        if (now?.playing == true) stoppedAt = 0L
        once {
            if (shown != null || inPip) present(a)
            tell(a)
        }
    }

    /** MainActivity opens another screen (Settings, Downloads, a share sheet): that isn't leaving Swift. */
    fun onOwnLaunch(a: MainActivity) {
        if (feature == false) return
        launchedAt = SystemClock.uptimeMillis()
        // Android 12 and later would take Swift into the window by themselves: told before the screen opens.
        tell(a)
        // And told again after, if Swift is still in front (the screen didn't open after all).
        main.removeCallbacks(afterLaunch)
        main.postDelayed(afterLaunch, PipRules.OWN_LAUNCH_MS + 100)
    }

    private val afterLaunch = Runnable { screen()?.let { update(it) } }

    /**
     * A sheet or a question of Swift's is opening over the browser (Immersive.show): no small
     * window while it is there (it would be squeezed into the window, over the video).
     */
    fun watch(d: Dialog, activity: Activity?) {
        if (activity !is MainActivity || feature == false) return
        val decor = d.window?.decorView ?: return
        decor.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                dialogs++
                screen()?.let { update(it) }
            }

            override fun onViewDetachedFromWindow(v: View) {
                // Shown again, it is watched again.
                v.removeOnAttachStateChangeListener(this)
                dialogs = (dialogs - 1).coerceAtLeast(0)
                screen()?.let { update(it) }
            }
        })
    }

    /**
     * A frame of [tab]'s page said that a video with sound and a picture plays in it now, or no
     * longer does, or changed its size ([Tab.videoFrames], from the helper extension). Android is
     * told a moment later, and once however many frames say so together or however often a page
     * makes them say it.
     */
    fun onVideoChanged(tab: Tab) {
        if (tab !== TabManager.current || feature == false || videoPending) return
        videoPending = true
        main.postDelayed(afterVideoChanged, VIDEO_SETTLE_MS)
    }

    private var videoPending = false
    private val afterVideoChanged = Runnable {
        videoPending = false
        screen()?.let { update(it) }
    }

    /**
     * 3.2.2: [tab]'s page has a previous or a next track to go to now, or no longer has (Playback):
     * the window's buttons follow.
     */
    fun onTracksChanged(tab: Tab) {
        if (tab !== (shown ?: TabManager.current) || feature == false) return
        screen()?.let { update(it) }
    }

    /**
     * [tab]'s page went into full screen or left it by itself. True while the tab shows in the small
     * window: Swift's bars stay away whatever the page does, and a video that left the page's own
     * full screen is pinned instead.
     */
    fun onPageFullScreen(a: MainActivity, tab: Tab, fullScreen: Boolean): Boolean {
        if (shown !== tab) return false
        if (!fullScreen) once { present(a) }
        return true
    }

    // ------------------------------------------------------------------ whether, and what Android is told

    private fun enters(a: MainActivity): Boolean {
        val tab = TabManager.current
        return PipRules.enters(
            setting = SwiftApp.prefs.pictureInPicture,
            supported = supported(a),
            playing = tab?.playing == true,
            // A frame says a video with sound and a picture plays in it right now; or the page is in
            // full screen, where what plays is on show whatever it is. Not Tab.videoPlaying: that stays
            // set once any video played on the page, a silent clip beside a song too.
            video = tab != null && (tab.fullscreen || tab.videoFrames.isNotEmpty()),
            pageOnScreen = a.pageOnScreen,
            covered = dialogs > 0,
            ownLaunch = PipRules.ownLaunch(SystemClock.uptimeMillis(), launchedAt),
        )
    }

    /** The size of the video last seen playing, and the page it was on: a paused video keeps its window's shape. */
    private var lastSize: Pair<Int, Int>? = null
    private var lastSizeOn: Pair<Tab, String>? = null

    /** The window's shape for [tab]: its playing video's, or the one that last played on this page, else 16:9. */
    private fun shape(tab: Tab?): Pair<Int, Int> {
        val page = tab?.let { it to it.url.substringBefore('#') }
        val playing = tab?.videoSize
        if (playing != null) {
            lastSize = playing
            lastSizeOn = page
        }
        val size = playing ?: lastSize?.takeIf { page != null && lastSizeOn?.first === page.first && lastSizeOn?.second == page.second }
        return PipRules.aspect(size?.first ?: 0, size?.second ?: 0)
    }

    private fun tell(a: MainActivity) {
        if (!supported(a) || a.isFinishing || a.isDestroyed) return
        // Before Android 12 the window comes only when Swift asks (onUserLeaving): Android needs to
        // hear of it only while it shows.
        if (Build.VERSION.SDK_INT < 31 && !inPip) return
        val tab = shown ?: TabManager.current
        val shape = shape(tab)
        val now = Told(System.identityHashCode(a), enters(a), shape.first, shape.second, buttons(a, tab))
        if (now == told) return
        // 3.2.2: for the log, as the window's buttons can't be read off Android.
        if (now.buttons != told?.buttons) L.d("Picture-in-picture: buttons ${now.buttons.joinToString { it.title }}")
        told = now
        try {
            a.setPictureInPictureParams(params(a, now))
        } catch (e: IllegalArgumentException) {
            // A shape this phone refuses after all: the usual one.
            try {
                a.setPictureInPictureParams(params(a, now.copy(width = 16, height = 9)))
            } catch (e2: Exception) {
                L.w("Picture-in-picture: Android didn't take the window's settings", e2)
            }
        } catch (e: Exception) {
            L.w("Picture-in-picture: Android didn't take the window's settings", e)
        }
    }

    private fun params(ctx: Context, t: Told): PictureInPictureParams {
        val b = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(t.width, t.height))
            .setActions(t.buttons.map { button(ctx, it) })
        if (Build.VERSION.SDK_INT >= 31) {
            b.setAutoEnterEnabled(t.auto)
            // A video isn't stretched to each size on the way as the window changes size.
            b.setSeamlessResizeEnabled(false)
        }
        return b.build()
    }

    // ------------------------------------------------------------------ into the window

    /**
     * Android says Swift is being left (Home, another app coming up). On Android 10 and 11 that is
     * all it does, and Swift asks for the window here. Android 12 and later take Swift into the
     * window themselves ([tell]) and then don't say this: when one says it after all, it hasn't (a
     * phone maker's own home screen may not have it do so), and Swift asks there too.
     */
    private fun onUserLeaving(a: MainActivity) {
        if (inPip || !enters(a)) return
        // Android says this as well when a screen opens over Swift in Swift's own task (a question
        // about a permission, a chooser): that isn't leaving it.
        if (otherScreenOnTop(a)) return
        val shape = shape(TabManager.current)
        val asked = Told(System.identityHashCode(a), true, shape.first, shape.second, buttons(a, TabManager.current))
        val coming = try {
            a.enterPictureInPictureMode(params(a, asked))
        } catch (e: Exception) {
            L.w("Picture-in-picture: the small window didn't come", e)
            false
        }
        if (!coming) return
        // Android has these settings now.
        L.d("Picture-in-picture: buttons ${asked.buttons.joinToString { it.title }}")
        told = asked
        entering(a)
    }

    /** The screen at the top of Swift's own task isn't the browser. */
    private fun otherScreenOnTop(a: Activity): Boolean = try {
        val tasks = a.getSystemService(ActivityManager::class.java)?.appTasks.orEmpty()
        val top = tasks.mapNotNull { it.taskInfo }.firstOrNull { it.taskId == a.taskId }?.topActivity
        top != null && top.className != a.javaClass.name
    } catch (e: Exception) {
        false
    }

    /**
     * The window is coming: the page alone, its video filling it, before the screen shrinks into
     * the window (not the whole browser shrinking and the video jumping in after).
     */
    private fun entering(a: MainActivity) {
        if (inPip || a.isDestroyed) return
        // 3.3.0: what played as Swift was left plays on in the window (see [keepPlaying]).
        playedWhenLeft = TabManager.current?.takeIf { it.playing }
        once { present(a) }
        main.removeCallbacks(notComing)
        main.postDelayed(notComing, ENTER_LIMIT_MS)
    }

    private val notComing = Runnable {
        if (inPip || shown == null) return@Runnable
        val a = screen()
        val there = try {
            a?.isInPictureInPictureMode == true
        } catch (e: Exception) {
            false
        }
        if (there) return@Runnable
        L.w("Picture-in-picture: the small window never came")
        once {
            unshow(a)
            a?.let { tell(it) }
        }
    }

    /** The open tab shows as its page alone, with its playing video pinned over the page. */
    private fun present(a: MainActivity) {
        val tab = TabManager.current
        val before = shown
        if (before != null && before !== tab) {
            // Another tab came into the window (a link another app opened): the one before is as it was.
            if (pinned) Helper.setPip(before, false)
            pinned = false
        }
        shown = tab
        if (tab == null) return
        // Before the window has come, the screen is about to shrink into it with the video showing.
        a.showPageOnly(tab, true, shrinking = !inPip)
        a.keepPageWide(true)
        // A page in full screen itself fills the window as it is.
        if (!pinned && !tab.fullscreen) {
            pinned = true
            Helper.setPip(tab, true)
        }
    }

    private fun unshow(a: MainActivity?) {
        val tab = shown ?: return
        shown = null
        if (pinned) Helper.setPip(tab, false)
        pinned = false
        a?.keepPageWide(false)
        a?.showPageOnly(tab, false)
    }

    // ------------------------------------------------------------------ the window came or went

    private fun onModeChanged(a: MainActivity, small: Boolean) {
        main.removeCallbacks(notComing)
        if (small) {
            inPip = true
            leftAt = 0L
            leftTab = null
            L.d("Picture-in-picture: in the small window")
            listen(a, true)
            once {
                present(a)
                tell(a)
            }
            // 3.3.0: the page is drawn in the window whatever Android does with the screen (some phones stop it).
            a.keepPageActive()
            if (playedWhenLeft == null) {
                val tab = lastPlaying?.takeIf { it === TabManager.current }
                if (tab != null && (tab.playing || SystemClock.uptimeMillis() - stoppedAt < JUST_STOPPED_MS)) playedWhenLeft = tab
            }
            main.removeCallbacks(keepPlaying)
            main.postDelayed(keepPlaying, RESUME_CHECK_MS)
            return
        }
        main.removeCallbacks(keepPlaying)
        main.removeCallbacks(playCheck)
        playedWhenLeft = null
        if (!inPip && shown == null) return
        inPip = false
        listen(a, false)
        val tab = shown
        once { unshow(a) }
        val state = a.lifecycle.currentState
        when (PipRules.left(stopped = !state.isAtLeast(Lifecycle.State.STARTED), resumed = state.isAtLeast(Lifecycle.State.RESUMED))) {
            PipRules.Left.CLOSED -> {
                closed(tab)
                // 3.3.0: the screen was stopped in the window (kept as on screen then): out of sight now.
                a.leftAfterWindow()
            }
            PipRules.Left.OPENED -> L.d("Picture-in-picture: opened up again")
            PipRules.Left.UNKNOWN -> {
                leftAt = SystemClock.uptimeMillis()
                leftTab = tab
            }
        }
        tell(a)
    }

    /** 3.3.0: the tab that played as Swift was left for the window. */
    private var playedWhenLeft: Tab? = null

    /** 3.3.0: the open tab that last played, and when it stopped (uptime; 0: it plays, or never did). */
    private var lastPlaying: Tab? = null
    private var stoppedAt = 0L

    /** 3.3.0: the user paused or played (a button of the window, the notification, a headset): Swift doesn't undo it. */
    fun userActed() {
        playedWhenLeft = null
        main.removeCallbacks(keepPlaying)
        main.removeCallbacks(playCheck)
    }

    /** 3.3.0: the tab whose Play is checked a moment after it was asked for. */
    private var playChecking: Tab? = null
    private val playCheck = Runnable {
        val tab = playChecking ?: return@Runnable
        playChecking = null
        if (shown === tab && !tab.playing) Helper.playAgain(tab)
    }

    /**
     * 3.3.0: a site that paused its video as the screen shrank into the window (a page told it is
     * hidden, or its player squeezed): it plays on, as it did before. Once, a moment after the window came.
     */
    private val keepPlaying = Runnable {
        val tab = playedWhenLeft ?: return@Runnable
        playedWhenLeft = null
        if (!inPip || shown !== tab || tab.playing) return@Runnable
        L.d("Picture-in-picture: its video stopped as the window came, so it plays on")
        play(tab)
    }

    /**
     * 3.3.0: plays [tab]'s video: through its page's media session, and if that doesn't start it (a
     * page whose own Play does nothing out of sight), the video itself, through the helper.
     */
    private fun play(tab: Tab) {
        val media = tab.mediaSession
        if (media == null) {
            Helper.playAgain(tab)
            return
        }
        media.play()
        playChecking = tab
        main.removeCallbacks(playCheck)
        main.postDelayed(playCheck, PLAY_CHECK_MS)
    }

    private fun resumed(a: MainActivity) {
        // In front again: a window that went a moment ago was opened up, not closed.
        if (leftAt != 0L) L.d("Picture-in-picture: opened up again")
        leftAt = 0L
        leftTab = null
        // In front again and not in the window (it never came after Swift made ready for it, or
        // Android's word that it went was lost): Swift's bars are back.
        if ((inPip || shown != null) && !inWindow(a)) {
            main.removeCallbacks(notComing)
            inPip = false
            listen(a, false)
            once { unshow(a) }
        }
        // And leaving Swift counts again (back from Settings, say, where the setting may have changed).
        update(a)
    }

    private fun stopped() {
        if (!PipRules.closedByStop(SystemClock.uptimeMillis(), leftAt)) return
        val tab = leftTab
        leftAt = 0L
        leftTab = null
        closed(tab)
    }

    /** The window was closed with its X: its video pauses (as Chrome's does), the way the notification's button pauses it. */
    private fun closed(tab: Tab?) {
        L.d("Picture-in-picture: closed, so its video pauses")
        tab?.mediaSession?.pause()
    }

    // ------------------------------------------------------------------ the window's buttons

    /**
     * 3.2.2: the window's buttons for [tab] ([PipRules.buttons]): Pause or Play, with Previous and
     * Next when its page offers them (what the playback notification's buttons go by, Playback),
     * and no more of them than this phone shows.
     */
    private fun buttons(a: Activity, tab: Tab?): List<PipRules.Button> = PipRules.buttons(
        playing = tab?.playing == true,
        previous = tab != null && Playback.offersPrevious(tab),
        next = tab != null && Playback.offersNext(tab),
        max = try {
            a.maxNumPictureInPictureActions
        } catch (e: Exception) {
            3
        },
    )

    /** What each button sends when it is pressed, made once. */
    private val presses = HashMap<String, PendingIntent>()

    /** A button of the window: the playback notification's icons and words. */
    private fun button(ctx: Context, b: PipRules.Button): RemoteAction {
        val action = when (b) {
            PipRules.Button.PREVIOUS -> ACTION_PREVIOUS
            PipRules.Button.NEXT -> ACTION_NEXT
            PipRules.Button.PLAY, PipRules.Button.PAUSE -> ACTION_TOGGLE
        }
        val intent = presses.getOrPut(action) {
            PendingIntent.getBroadcast(
                ctx.applicationContext, 0, Intent(action).setPackage(ctx.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        return RemoteAction(icon(ctx, b.icon), b.title, b.title, intent)
    }

    private val icons = HashMap<Int, Icon>()

    /**
     * One of Swift's icons as a picture drawn here, in white. Android's own screen draws the
     * window's button, and it can't read the colour these drawables take from Swift's look (the
     * notification's buttons are drawn with Swift's look at hand).
     */
    private fun icon(ctx: Context, res: Int): Icon = icons.getOrPut(res) {
        try {
            val drawable = ContextCompat.getDrawable(ctx, res)?.mutate() ?: return@getOrPut Icon.createWithResource(ctx, res)
            val side = (ICON_DP * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(ICON_DP)
            val picture = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            drawable.setTint(Color.WHITE)
            drawable.setBounds(0, 0, side, side)
            drawable.draw(Canvas(picture))
            Icon.createWithBitmap(picture)
        } catch (e: Exception) {
            Icon.createWithResource(ctx, res)
        }
    }

    private val pressed = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val tab = shown ?: return
            L.d("Picture-in-picture: button ${intent.action?.substringAfter("PIP_")}")
            userActed()
            // As the playback notification's buttons do.
            when (intent.action) {
                ACTION_TOGGLE -> {
                    val media = tab.mediaSession
                    // 3.2.8: after the sleep timer too.
                    if (media == null || !tab.playing) com.swiftbrowser.media.SleepTimer.userPlays()
                    // 3.2.2: a video that has ended has no media session left to tell: its frame plays it
                    // again. 3.3.0: so does one whose page doesn't start it when asked ([play]).
                    if (media != null && tab.playing) media.pause() else play(tab)
                }
                // 3.2.2: only while the page still offers them (the notification's skip ten
                // seconds otherwise, which these buttons aren't for).
                ACTION_PREVIOUS -> if (Playback.offersPrevious(tab)) Playback.previous()
                ACTION_NEXT -> if (Playback.offersNext(tab)) Playback.next()
            }
        }
    }

    private var listening = false

    /** The buttons are listened for only while the window shows; on the app, so a screen made again doesn't lose them. */
    private fun listen(ctx: Context, on: Boolean) {
        if (listening == on) return
        listening = on
        val app = ctx.applicationContext
        try {
            if (on) {
                val filter = IntentFilter(ACTION_TOGGLE)
                filter.addAction(ACTION_PREVIOUS)
                filter.addAction(ACTION_NEXT)
                ContextCompat.registerReceiver(app, pressed, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            } else {
                app.unregisterReceiver(pressed)
            }
        } catch (e: Exception) {
            L.w("Picture-in-picture: the window's buttons", e)
        }
    }
}

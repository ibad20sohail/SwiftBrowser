package com.swiftbrowser.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.L
import com.swiftbrowser.core.LockRules
import com.swiftbrowser.tabs.Tab
import com.swiftbrowser.tabs.TabManager
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * 3.2.1: Swift behind the phone's own lock (Settings → Privacy & security → Lock). Android's own
 * question asks: a fingerprint or a face, or the phone's PIN, pattern or password. Swift only hears
 * "yes" or "no". Three settings, all off at first; LockRules says when each one locks:
 *  - "Lock Swift": every screen of Swift's is covered when Swift starts, or comes back after more
 *    than a minute away, until it is unlocked.
 *  - "Lock incognito tabs when you leave Swift": after any time away the browser is covered while an
 *    incognito tab, or the tab grid's incognito side, is on it. "See other tabs" leaves them locked.
 *    A locked tab's page is also kept out of the page view ([hides]), so none of it can show.
 *  - "Lock saved passwords": asked before they show ([forPasswords]).
 * Changing any of the three asks first ([change]).
 *
 * "Leaving Swift" is none of its screens being started any more. What is locked is kept here, for
 * the whole app, so a screen made again (the phone turned, new colours) is as locked as the one
 * before it. The cover hides the screen only: a video or music playing goes on.
 */
object AppLock {
    private const val NO_SCREEN_LOCK = "Set a screen lock on your phone first (Android's Settings → Security)"

    private var app: Application? = null

    /** All of Swift waits for the unlock; so do the incognito tabs. */
    private var appLocked = false
    private var incognitoLocked = false

    /** Swift's screens between onStart and onStop: with none, Swift has been left. */
    private var started = 0

    /** Nobody has seen Swift since it was left, or since it started: the next screen to show decides what locks. */
    private var away = true
    private var leftAt = LockRules.JUST_STARTED

    /** When Swift's last screen went out of sight with the question open (0: it didn't), see [cameBack]. */
    private var hiddenWhileAsked = 0L

    /** The screen in front. */
    private var resumed: WeakReference<Activity>? = null

    /** The covers up, by screen. Each holds its screen, so it is taken out as that closes. */
    private val covers = WeakHashMap<Activity, Cover>()

    /** How a screen wants its status bar's icons (dark, on a light bar), for when a cover over it has gone. */
    private val wantedStatus = WeakHashMap<Activity, Boolean>()

    /** Swift's own dialogs and sheets on show (they all come through Immersive.show). */
    private val dialogs = ArrayList<WeakReference<Dialog>>()

    /** Android's question on show (one at a time): for a cover, a switch in Settings or the saved passwords. */
    private class Question(val activity: Activity, val cover: Cover?, val since: Long, val done: (Boolean, CharSequence?) -> Unit) {
        val signal = CancellationSignal()
    }

    private var asking: Question? = null

    /** When the last question went, however it ended (0: none yet). */
    private var askedUntil = 0L

    /** From SwiftApp, in the main process only: follows Swift's screens as they come and go. */
    fun start(app: Application) {
        this.app = app
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (started++ == 0) cameBack()
                show(activity)
            }

            override fun onActivityResumed(activity: Activity) {
                resumed = WeakReference(activity)
                show(activity, cameUp = true)
            }

            override fun onActivityPaused(activity: Activity) {
                if (resumed?.get() === activity) resumed = null
                keepOutOfRecents(activity)
            }

            override fun onActivityStopped(activity: Activity) {
                started = (started - 1).coerceAtLeast(0)
                // Made again where it is (the phone turned, new colours): Swift wasn't left.
                if (started > 0 || activity.isChangingConfigurations) return
                val now = SystemClock.elapsedRealtime()
                val q = asking
                // The question can put Swift's screen out of sight itself (Android 10 shows the phone's
                // PIN as a screen of its own), and that isn't leaving Swift: told apart when a screen is back.
                if (q != null && LockRules.stillAsking(q.since, now)) {
                    hiddenWhileAsked = now
                } else {
                    if (q != null) stopAsking()
                    hiddenWhileAsked = 0L
                    left(now)
                }
            }

            override fun onActivityDestroyed(activity: Activity) {
                // Made again for the phone's turn: its question comes back by itself with the new screen.
                if (asking?.activity === activity) stopAsking(quiet = activity.isChangingConfigurations)
                covers.remove(activity)?.closed()
                wantedStatus.remove(activity)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        })
    }

    // ------------------------------------------------------------------ leaving and coming back

    private fun left(at: Long) {
        away = true
        leftAt = at
    }

    /** The first of Swift's screens shows again (or for the first time): what locks, by the settings. */
    private fun cameBack() {
        val now = SystemClock.elapsedRealtime()
        val hidden = hiddenWhileAsked
        if (hidden != 0L) {
            val q = asking
            if (q == null) {
                // The question is over. Back at once, Swift's screen had only gone for the question's
                // own; later, Swift was left while it showed.
                hiddenWhileAsked = 0L
                if (LockRules.leftWhileAsked(askedUntil, now)) left(hidden)
            } else if (!LockRules.stillAsking(q.since, now)) {
                // Android never answered, and no question lasts this long: Swift was left.
                stopAsking()
                hiddenWhileAsked = 0L
                left(hidden)
            }
            // Otherwise its answer is on the way, or it still shows: [asked] settles it.
        }
        if (!away) return
        away = false
        val prefs = SwiftApp.prefs
        if (!prefs.lockApp && !prefs.lockIncognito) return
        val screenLock = hasScreenLock()
        if (!appLocked && LockRules.locksApp(prefs.lockApp, screenLock, leftAt, now)) {
            appLocked = true
            L.d("Lock: Swift is locked (" + (if (leftAt == LockRules.JUST_STARTED) "just started" else "${(now - leftAt) / 1000} s away") + ")")
        }
        if (!incognitoLocked && LockRules.locksIncognito(prefs.lockIncognito, screenLock, TabManager.incognitoTabs().isNotEmpty())) {
            incognitoLocked = true
            L.d("Lock: the incognito tabs are locked")
            followInBrowser()
        }
    }

    /**
     * [a] is going out of sight, perhaps with Swift: Android takes its picture for the recent apps
     * screen about now, before Swift can know whether it was left. Kept out of it when Swift may ask
     * on the way back; undone when the screen is in front again uncovered ([place]).
     */
    private fun keepOutOfRecents(a: Activity) {
        if (a.isFinishing || covers.containsKey(a)) return
        val prefs = SwiftApp.prefs
        val app = prefs.lockApp
        val incognito = prefs.lockIncognito
        if (!app && !incognito) return
        try {
            if (LockRules.keepsOutOfRecents(app, incognito, incognito && incognitoShown(a), hasScreenLock())) SecureScreen.lock(a, true)
        } catch (e: Exception) {
            L.w("Lock: the screen couldn't be kept out of the recent apps", e)
        }
    }

    private fun hasScreenLock(): Boolean = try {
        app?.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
    } catch (e: Exception) {
        L.w("Lock: Android didn't say whether the phone has a screen lock", e)
        false
    }

    // ------------------------------------------------------------------ the browser

    /** An incognito tab, or the tab grid's incognito side, is what [a] has on screen (only the browser can). */
    private fun incognitoShown(a: Activity): Boolean {
        if (TabManager.ui?.activity !== a) return false
        val grid = a.findViewById<TabSwitcherView?>(R.id.tab_switcher)
        return if (grid != null && grid.isOpen) grid.showingIncognito else TabManager.current?.incognito == true
    }

    /**
     * [tab]'s page stays out of the browser's page view (MainActivity.syncSession asks): a locked
     * incognito tab's. The cover alone would be drawn a frame after the page could be, and the page
     * would still be in the view for a moment after "See other tabs".
     */
    fun hides(tab: Tab): Boolean = incognitoLocked && tab.incognito

    /** [a] is under a cover: its own handling of touches rests (MainActivity's swipes on the bar). */
    fun covers(a: Activity): Boolean = covers.containsKey(a)

    /**
     * Another tab is the open one, tabs opened or closed, or the tab grid opened, closed or changed
     * sides: the cover comes or goes with what is on screen now. From MainActivity and TabSwitcherView.
     */
    fun browserChanged(context: Context) {
        // Nothing locked and nothing covered (as good as always): this comes with every change of tabs.
        if (!incognitoLocked && covers.isEmpty()) return
        if (incognitoLocked && TabManager.incognitoTabs().isEmpty()) {
            // The last incognito tab closed: nothing of theirs is left to lock.
            incognitoLocked = false
            L.d("Lock: no incognito tabs left to keep locked")
        }
        activityOf(context)?.let { show(it) }
    }

    /**
     * The browser takes the open tab's page out of its view, or puts it back, as [hides] says now. Back
     * in sight it is drawn again, as any page that comes on screen (out of it, it rests as it did
     * while Swift was away: the browser counts a hidden page as not on screen).
     */
    private fun followInBrowser() {
        val tab = TabManager.current?.takeIf { it.incognito } ?: return
        try {
            TabManager.ui?.onTabUpdated(tab)
            tab.session?.let { if (it.isOpen && TabManager.pageOnScreen(tab)) it.setActive(true) }
        } catch (e: Exception) {
            L.w("Lock: the browser didn't follow", e)
        }
    }

    /** "See other tabs": the tab grid's normal side, or the normal tab used last. Incognito stays locked. */
    private fun seeOtherTabs(a: Activity) {
        try {
            val grid = a.findViewById<TabSwitcherView?>(R.id.tab_switcher)
            if (grid != null && grid.isOpen && grid.showingIncognito) {
                grid.showNormalTabs()
                return
            }
            val normal = TabManager.profileTabs().maxByOrNull { it.lastUsed }
            if (normal != null) TabManager.select(normal) else TabManager.newTab(incognito = false)
        } catch (e: Exception) {
            L.w("Lock: the other tabs couldn't be shown", e)
        }
    }

    /**
     * The browser says how its status bar's icons should be (dark, on a light bar). A cover has its
     * own while it is up; these are kept for when it goes.
     */
    fun statusIcons(a: Activity, dark: Boolean) {
        wantedStatus[a] = dark
        if (!covers.containsKey(a)) WindowCompat.getInsetsController(a.window, a.window.decorView).isAppearanceLightStatusBars = dark
    }

    // ------------------------------------------------------------------ the covers

    private fun show(a: Activity, cameUp: Boolean = false) {
        try {
            place(a, cameUp)
        } catch (e: Exception) {
            L.w("Lock: the cover couldn't be put up or taken down", e)
        }
    }

    /** Puts [a]'s cover up, changes it or takes it down, as what is locked says. [cameUp]: [a] has just come to the front. */
    private fun place(a: Activity, cameUp: Boolean) {
        if (a.isFinishing || a.isDestroyed) return
        val kind = LockRules.cover(appLocked, incognitoLocked, incognitoLocked && incognitoShown(a))
        val up = covers[a]
        if (kind == LockRules.Cover.NONE) {
            if (up != null) {
                covers.remove(a)
                if (asking?.cover === up) stopAsking()
                // Unlocked, the windows that waited under it show again. Left for the other tabs, they
                // close: they belong to what is still locked.
                up.takeDown(unlocked = up.kind == LockRules.Cover.APP || !incognitoLocked)
            }
            // In front and uncovered: back in screenshots and the recent apps (see keepOutOfRecents).
            if (resumed?.get() === a) SecureScreen.lock(a, false)
            return
        }
        val cover = up ?: Cover(a, kind).also {
            it.putUp()
            covers[a] = it
        }
        cover.show(kind)
        // The question comes by itself as the cover does, and when its screen comes to the front again.
        if ((up == null || cameUp) && resumed?.get() === a && LockRules.asksByItself(asking != null, askedUntil, SystemClock.elapsedRealtime())) {
            cover.askWhenInFront()
        }
    }

    /** What was locked has changed: every cover up follows. */
    private fun showAll() {
        for (a in covers.keys.toList()) show(a)
    }

    private fun unlockAll() {
        appLocked = false
        incognitoLocked = false
        followInBrowser()
        showAll()
    }

    /** The question for [a]'s cover: by itself as the cover comes up, and from its Unlock button. */
    private fun unlock(a: Activity) {
        val cover = covers[a] ?: return
        // Tapped while its question is on its way.
        asking?.let { if (it.cover === cover && SystemClock.elapsedRealtime() - it.since < LockRules.QUESTION_MS) return }
        if (!hasScreenLock()) {
            // The phone's screen lock was taken off since: nothing could unlock, so nothing stays locked.
            L.d("Lock: the phone has no screen lock any more")
            unlockAll()
            return
        }
        cover.say(null)
        val app = cover.kind == LockRules.Cover.APP
        ask(a, if (app) "Unlock Swift" else "Unlock incognito tabs", null, cover) { ok, why ->
            // Unlocking Swift opens its incognito tabs with it: one question, not two in a row.
            if (ok) unlockAll() else covers[a]?.say(why)
        }
    }

    /** One of [a]'s screens covered: Swift's logo, what is locked, and the way in. */
    private class Cover(val a: Activity, var kind: LockRules.Cover) {
        /** Swift's own look for the cover's views, also over the one screen that isn't in it (the QR scanner is its library's). */
        private val ctx: Context = if (a is androidx.appcompat.app.AppCompatActivity) a else {
            ContextThemeWrapper(a, R.style.Theme_Swift).also { it.theme.applyStyle(Looks.accent.overlay, true) }
        }
        private val screen = Screen(ctx) { inFront() }
        private val title = Ui.text(ctx, Ui.Type.TITLE, null).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, Ui.XXL), Ui.dp(ctx, Ui.XXL), Ui.dp(ctx, Ui.XXL), 0)
        }

        /** Why the last try didn't unlock, in Android's words (too many tries, say). */
        private val note = Ui.text(ctx, Ui.Type.BODY_SECONDARY, null).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, Ui.XXL), Ui.dp(ctx, Ui.S), Ui.dp(ctx, Ui.XXL), 0)
            visibility = View.GONE
        }
        // Not from a cover on its way out (it fades for a moment after it was taken down).
        private val others = Sheets.wideButton(ctx, "See other tabs", outlined = true) { if (covers[a] === this) seeOtherTabs(a) }

        /** Back, while the cover is up: out of a locked Swift, or to the other tabs. */
        private val back = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (kind == LockRules.Cover.APP) a.moveTaskToBack(true) else seeOtherTabs(a)
            }
        }

        /** What is under the cover, with its say to a screen reader and its focus as they were. */
        private class Under(val view: View, val spoken: Int, val focus: Int?)

        private val under = ArrayList<Under>()
        private val hidden = ArrayList<WeakReference<Dialog>>()
        private var focused: WeakReference<View>? = null
        private var statusBefore = false
        private var asksInFront = false

        init {
            val column = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, Ui.dp(ctx, Ui.XXL), 0, Ui.dp(ctx, Ui.XXL))
            }
            // The logo as big as on Swift's start screen, which this follows at a locked start.
            column.addView(ImageView(ctx).apply {
                setImageDrawable(Ui.logo(ctx))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(Ui.dp(ctx, 96), Ui.dp(ctx, 96)))
            column.addView(title)
            column.addView(note)
            column.addView(Sheets.wideButton(ctx, "Unlock") { unlock(a) }.apply {
                (layoutParams as ViewGroup.MarginLayoutParams).topMargin = Ui.dp(ctx, 32)
            })
            column.addView(others)
            // In the chosen colours (the buttons take the theme's nearest accent otherwise).
            Palette.paint(column)
            // It scrolls when the screen is too short for it (a turned phone, big letters), and doesn't
            // stretch across a wide one.
            screen.addView(ScrollView(ctx).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                addView(MaxWidthLayout(ctx).apply {
                    addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
                })
            })
        }

        /**
         * Over the whole window: above the screen's own views and the page (a view of the window's
         * own, as the night light's layer is, so the page's surface doesn't show through it).
         */
        fun putUp() {
            val decor = a.window.decorView as ViewGroup
            focused = decor.findFocus()?.let { WeakReference(it) }
            val bars = WindowCompat.getInsetsController(a.window, decor)
            statusBefore = bars.isAppearanceLightStatusBars
            decor.addView(screen, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // The cover is up; none of the rest may undo that.
            try {
                // What is underneath goes quiet: nothing there has the focus (a keyboard's keys) or a
                // say to a screen reader, and the on-screen keyboard goes.
                for (i in 0 until decor.childCount) {
                    val v = decor.getChildAt(i)
                    if (v === screen) continue
                    under += Under(v, v.importantForAccessibility, (v as? ViewGroup)?.descendantFocusability)
                    v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    (v as? ViewGroup)?.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                }
                // The night light's layer stays over it, as over everything.
                NightLight.layer(a)?.bringToFront()
                screen.requestFocus()
                (a.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(decor.windowToken, 0)
                // Out of screenshots and the recent apps screen while it is locked.
                SecureScreen.lock(a, true)
                // Android's bars lie over the cover: their icons for its colour (the browser's own bar
                // may be dark, or a site's colour). The screen's own come back with [takeDown].
                val light = ColorUtils.calculateLuminance(Palette.color(ctx, R.color.page_bg)) > 0.5
                bars.isAppearanceLightStatusBars = light
                if (EdgeToEdge.navColour(a) != null) bars.isAppearanceLightNavigationBars = light
                // Dialogs and sheets are windows of their own, above this one: they wait, hidden.
                for (d in dialogs.mapNotNull { it.get() }) if (d.isShowing && activityOf(d.context) === a) hide(d)
            } catch (e: Exception) {
                L.w("Lock: the cover is up, but not all that goes with it", e)
            }
        }

        /** Its words, "See other tabs" for incognito only, and Back as the cover's own. */
        fun show(kind: LockRules.Cover) {
            this.kind = kind
            val app = kind == LockRules.Cover.APP
            val words = if (app) "Swift is locked" else "Incognito tabs are locked"
            if (title.text?.toString() != words) {
                title.text = words
                ViewCompat.setAccessibilityPaneTitle(screen, words)
            }
            others.visibility = if (app) View.GONE else View.VISIBLE
            // Added last (again), so asked first: the browser adds its own Back as it is built, which
            // can be after the cover went up.
            (a as? ComponentActivity)?.let {
                back.remove()
                it.onBackPressedDispatcher.addCallback(back)
            }
        }

        /** A dialog or sheet of this screen's waits out of sight until the cover goes. */
        fun hide(d: Dialog) {
            try {
                d.hide()
                hidden += WeakReference(d)
            } catch (e: Exception) {
                L.w("Lock: a window stayed over the cover", e)
            }
        }

        fun say(why: CharSequence?) {
            note.text = why
            note.visibility = if (why.isNullOrBlank()) View.GONE else View.VISIBLE
        }

        /** The question, now or as soon as this window is the one in front (it isn't yet as Swift comes back). */
        fun askWhenInFront() {
            if (screen.hasWindowFocus()) unlock(a) else asksInFront = true
        }

        private fun inFront() {
            if (!asksInFront) return
            asksInFront = false
            if (covers[a] === this && resumed?.get() === a && asking == null) unlock(a)
        }

        /** [unlocked]: the windows that waited show again; otherwise (left for the other tabs) they close. */
        fun takeDown(unlocked: Boolean) {
            asksInFront = false
            back.remove()
            // Whatever of this goes wrong, the cover itself still goes (below).
            try {
                for (u in under) {
                    u.view.importantForAccessibility = u.spoken
                    if (u.focus != null) (u.view as? ViewGroup)?.descendantFocusability = u.focus
                }
                val bars = WindowCompat.getInsetsController(a.window, a.window.decorView)
                bars.isAppearanceLightStatusBars = wantedStatus[a] ?: statusBefore
                // The bottom bar's icons from the colour the screen has painted its room in, as Looks sets them.
                EdgeToEdge.navColour(a)?.takeIf { Color.alpha(it) == 255 }?.let { Looks.paintNavigationBar(a, it) }
                for (ref in hidden) {
                    val d = ref.get()?.takeIf { it.isShowing } ?: continue
                    if (unlocked) d.show() else d.cancel()
                }
                // The keys go back where they were: to the page, not to a text field (its keyboard would come up).
                focused?.get()?.takeIf { it.isAttachedToWindow && it !is EditText }?.requestFocus()
            } catch (e: Exception) {
                L.w("Lock: not all under the cover came back as it was", e)
            }
            val gone = { (screen.parent as? ViewGroup)?.removeView(screen) }
            if (!screen.isShown || !Motion.enabled(a)) {
                gone()
                return
            }
            val fade = Runnable {
                try {
                    Motion.fadeOut(screen, toDy = 0) { gone() }
                } catch (e: Exception) {
                    gone()
                }
            }
            // Over locked incognito tabs the page view was empty ([hides]): the page that is in it only
            // now (the unlocked tab's, or another tab's) gets a moment to be drawn first.
            val pageIsNew = kind == LockRules.Cover.INCOGNITO || (TabManager.ui?.activity === a && TabManager.current?.incognito == true)
            if (pageIsNew) screen.postDelayed(fade, Motion.SHORT) else fade.run()
        }

        /** Its screen closed, and its views with it. */
        fun closed() {
            back.remove()
        }
    }

    /** The cover itself: opaque, over the whole window (under Android's bars too), taking every touch. */
    @SuppressLint("ViewConstructor")
    private class Screen(ctx: Context, private val inFront: () -> Unit) : FrameLayout(ctx) {
        init {
            // Opaque whatever the colour chosen: nothing shows through it.
            setBackgroundColor(ColorUtils.setAlphaComponent(Palette.color(ctx, R.color.page_bg), 255))
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
            isSoundEffectsEnabled = false
            // A mouse's wheel too.
            setOnGenericMotionListener { _, _ -> true }
            ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
                fit(insets)
                insets
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            fit(ViewCompat.getRootWindowInsets(this))
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            // Android 10 doesn't tell a view added to the window later about its bars: asked at each new size.
            post { fit(ViewCompat.getRootWindowInsets(this)) }
        }

        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            super.onWindowFocusChanged(hasWindowFocus)
            if (hasWindowFocus) inFront()
        }

        /** What is on it keeps clear of Android's bars and the screen's cut-outs; its colour runs on under them. */
        private fun fit(insets: WindowInsetsCompat?) {
            val bars = insets?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()) ?: return
            if (paddingLeft != bars.left || paddingTop != bars.top || paddingRight != bars.right || paddingBottom != bars.bottom) {
                setPadding(bars.left, bars.top, bars.right, bars.bottom)
            }
        }
    }

    /**
     * A dialog or sheet of [a]'s has just opened (Immersive.show, where they all come through). Over a
     * covered screen it waits hidden until the cover goes: what's new at a locked start, a page's question.
     */
    fun onDialog(a: Activity?, d: Dialog) {
        dialogs.removeAll { it.get()?.isShowing != true }
        dialogs += WeakReference(d)
        if (a != null) covers[a]?.hide(d)
    }

    // ------------------------------------------------------------------ Settings and the saved passwords

    /**
     * A lock's switch in Settings was tapped ([what]: its name, [on]: what it would become): [apply]
     * runs once the unlock is given, so nobody else can change it. On a phone without a screen lock
     * no lock turns on (nothing could unlock it); one left on there locks nothing and may be turned off.
     */
    fun change(a: Activity, what: String, on: Boolean, apply: () -> Unit) {
        if (!hasScreenLock()) {
            if (on) {
                Messages.show(a, NO_SCREEN_LOCK, long = true)
            } else {
                apply()
                settingsChanged()
            }
            return
        }
        ask(a, what, "Confirm it's you to change this", null) { ok, why ->
            if (ok) {
                apply()
                settingsChanged()
            } else if (why != null && !a.isFinishing) {
                Messages.show(a, why, long = true)
            }
        }
    }

    /** A lock was turned off: what it had locked is open. */
    private fun settingsChanged() {
        val prefs = SwiftApp.prefs
        if (!prefs.lockApp) appLocked = false
        if (!prefs.lockIncognito && incognitoLocked) {
            incognitoLocked = false
            followInBrowser()
        }
        showAll()
    }

    /**
     * "Lock saved passwords": asks, then [then] once unlocked (closed, the passwords don't open).
     * False when the setting is off or the phone has no screen lock: Settings' own check from before
     * 3.2.1 goes on as it was.
     */
    fun forPasswords(a: Activity, then: () -> Unit): Boolean {
        if (!SwiftApp.prefs.lockPasswords || !hasScreenLock()) return false
        ask(a, "Saved passwords", "Confirm it's you to see them", null) { ok, why ->
            if (ok) then() else if (why != null && !a.isFinishing) Messages.show(a, why, long = true)
        }
        return true
    }

    // ------------------------------------------------------------------ Android's question

    /**
     * Android's own unlock question over [a]. [done]: unlocked or not, and Android's words for why
     * not when there is something to say (too many tries; nothing when it was simply closed).
     */
    private fun ask(a: Activity, title: String, subtitle: String?, cover: Cover?, done: (Boolean, CharSequence?) -> Unit) {
        stopAsking()
        val q = Question(a, cover, SystemClock.elapsedRealtime(), done)
        asking = q
        try {
            val prompt = BiometricPrompt.Builder(a).setTitle(title)
            if (subtitle != null) prompt.setSubtitle(subtitle)
            // A fingerprint or a face, or the phone's PIN, pattern or password. No button of Swift's
            // own on it: Android allows none beside its own way to the PIN.
            if (Build.VERSION.SDK_INT >= 30) {
                prompt.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            } else {
                @Suppress("DEPRECATION")
                prompt.setDeviceCredentialAllowed(true)
            }
            prompt.build().authenticate(q.signal, a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = asked(q, true, null)

                // A finger that isn't known (onAuthenticationFailed) leaves the question up; this is its end.
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    if (asking === q) L.d("Lock: not unlocked (Android's answer $errorCode)")
                    when (LockRules.failure(errorCode)) {
                        LockRules.Failure.CANCELLED -> asked(q, false, null)
                        LockRules.Failure.OTHER -> asked(q, false, errString)
                        LockRules.Failure.NO_SCREEN_LOCK -> {
                            asked(q, false, errString)
                            // Taken off the phone while Swift was locked: nothing stays locked (see unlock).
                            if (!hasScreenLock() && (appLocked || incognitoLocked)) unlockAll()
                        }
                    }
                }
            })
        } catch (e: Exception) {
            L.w("Lock: Android's unlock question didn't start", e)
            asked(q, false, "Swift couldn't ask for your screen lock just now. Try again in a moment.")
        }
    }

    /** [q] ended with Android's answer. */
    private fun asked(q: Question, ok: Boolean, why: CharSequence?) {
        // One already taken back (stopAsking): Android still says it was cancelled.
        if (asking !== q) return
        asking = null
        askedUntil = SystemClock.elapsedRealtime()
        // A screen of Swift's is on show: if it went out of sight meanwhile, only for the question's own screen.
        if (started > 0) hiddenWhileAsked = 0L
        q.done(ok, why)
    }

    /** Takes the open question back. [quiet]: as if none had been asked (the next covered screen asks by itself). */
    private fun stopAsking(quiet: Boolean = false) {
        val q = asking ?: return
        asking = null
        if (!quiet) askedUntil = SystemClock.elapsedRealtime()
        if (started > 0) hiddenWhileAsked = 0L
        try {
            q.signal.cancel()
        } catch (e: Exception) {
            L.w("Lock: Android's unlock question couldn't be closed", e)
        }
        q.done(false, null)
    }

    private fun activityOf(context: Context): Activity? {
        var c: Context? = context
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }
}

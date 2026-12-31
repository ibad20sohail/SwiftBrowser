package com.swiftbrowser.ui

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.adblock.AdBlock
import com.swiftbrowser.adblock.AdLevel
import com.swiftbrowser.core.Crash

import com.swiftbrowser.core.Diagnostics
import com.swiftbrowser.core.L
import com.swiftbrowser.core.Prefs
import com.swiftbrowser.core.Profiles
import com.swiftbrowser.core.SiteSettings
import com.swiftbrowser.core.TopSites
import com.swiftbrowser.core.Updates
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.download.Downloads
import com.swiftbrowser.engine.Engine
import com.swiftbrowser.media.Helper
import com.swiftbrowser.tabs.BrowserUi
import com.swiftbrowser.tabs.LastTab
import com.swiftbrowser.tabs.Tab
import com.swiftbrowser.tabs.TabGroup
import com.swiftbrowser.tabs.TabManager
import com.swiftbrowser.tabs.TabRules
import com.swiftbrowser.tabs.Thumbnails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebResponse
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity(), BrowserUi {

    override val activity: AppCompatActivity get() = this

    private lateinit var prefs: Prefs
    lateinit var gecko: SwiftGeckoView
        private set

    /** The bar over selected text (2.6). 3.0: let go of in onDestroy (the pages keep it otherwise, and this screen with it). */
    private val selectionMenuLazy = lazy { SelectionMenu(this) }
    private val selectionMenu by selectionMenuLazy
    private lateinit var root: FrameLayout
    private lateinit var appBar: View

    /** 3.2.1: Chrome's bar: its buttons in two groups around the address pill (BarLayout). */
    private lateinit var toolbar: BarLayout

    /** 3.2.1: the hairline and the loading line, just outside the bar on the page's side of it ([placeBarEdge]). */
    private lateinit var barEdge: View
    private lateinit var profileChip: TextView
    private lateinit var incognitoIcon: ImageView
    private lateinit var urlBox: View
    private lateinit var urlEdit: EditText
    private lateinit var urlIcon: ImageView
    private lateinit var urlMic: ImageButton
    private lateinit var urlScan: ImageButton
    private lateinit var urlClear: ImageButton
    private lateinit var videoBtn: View
    private lateinit var tabsCount: TextView
    private lateinit var menuBtn: ImageButton
    private lateinit var homeBtn: ImageButton

    /** Kept here: arranging the address bar (2.2) takes it out of the toolbar for a moment. */
    private lateinit var tabsBtn: View
    private lateinit var progress: ProgressBar
    private lateinit var gestureLayer: GestureFrameLayout
    private lateinit var home: HomeView
    private lateinit var crashView: View
    private lateinit var pageCover: View
    private lateinit var suggestionsList: RecyclerView
    private lateinit var ptrIndicator: LoadingIndicator
    private lateinit var hud: TextView
    private lateinit var findBar: View

    /** 3.0.12: the frame around [findBar] that rides with the keyboard ([applyBottomShift]). */
    private lateinit var findBarBox: View
    private lateinit var findEdit: EditText
    private lateinit var findCount: TextView
    /** The tab grid: made the first time it opens (2.3), so starting Swift doesn't build it. */
    private var switcherView: TabSwitcherView? = null
    private val switcher: TabSwitcherView
        get() = switcherView ?: (findViewById<android.view.ViewStub>(R.id.tab_switcher_stub).inflate() as TabSwitcherView).also {
            switcherView = it
            Palette.paint(it)
            setupSwitcher(it)
        }

    /** The tab grid is open (asking doesn't make it). */
    private val switcherOpen: Boolean get() = switcherView?.isOpen == true
    private lateinit var tabSwipe: TabSwipe

    private val handler = Handler(Looper.getMainLooper())
    private val suggestionAdapter = SuggestionAdapter({ bottomBar }, ::onSuggestion, ::fillSuggestion, ::onPageCard, ::removeSuggestion)
    private var suggestJob: Job? = null

    /** 3.2.4: the search engine's suggestions on show, kept while the next ones are fetched (SearchSuggest). */
    private var engineShown: List<String> = emptyList()

    /** 3.4.0: what was typed when [engineShown] was put on show. */
    private var engineShownFor = ""

    /** 3.4.0: questions the engine hasn't answered yet (their keys), see [askEngine]. */
    private val asking = HashSet<String>()

    /** 3.4.0: shows the engine's suggestions as they are now under what is typed; null until its own rows are read. */
    private var redrawSuggestions: (() -> Unit)? = null
    private var editing = false
    private var fullscreenTab: Tab? = null
    private var volumeAccumulator = 0f
    private var lastBlocked: Pair<String, Long>? = null

    /** Tabs the screen has shown; a tab not in here is new and gets the "new tab" animation. */
    private val seenTabs = HashSet<Long>()

    // What the toolbar currently shows, so repeated updates (progress, ad counter) touch no views.
    private var shownUrlText: String? = null
    private var shownUrlIcon = 0
    private var shownLoading = false
    private var styledIncognito: Boolean? = null
    private var homeShownFor: Tab? = null

    /** 3.2.8: the tab whose home page was last left for a page, and how far it was scrolled. */
    private var homePlace: Pair<Long, Int>? = null

    /** 3.2.8: the tab going back to its home page now (Back), while it does. */
    private var homeReturning: Tab? = null

    /** 3.2.8: Back from [tab]'s first page to the home page it was opened from. */
    private fun backToHome(tab: Tab) {
        homeReturning = tab
        TabManager.returnHome(tab)
        homeReturning = null
    }

    /** Reloaded once more after its reload for a theme change has finished, see onCreate. */
    private var themeReloadTab: Tab? = null
    private var themeReloadStarted = false

    // Toolbar that slides away while scrolling down a page (top or bottom of the screen).
    private var toolbarPx = 0
    private var bottomBar = false
    private var settleAnim: ValueAnimator? = null

    /**
     * 3.0.4: the strip of the open tab's group by the address bar (GroupStrip), made the first time
     * it's needed. While the tab is in a group and has a page, the strip's height is part of the bar
     * ([barPx]): the engine keeps room for both, and both hide on scroll.
     */
    private var groupStrip: GroupStrip? = null
    private var stripPx = 0

    /** The strip's height the open tab wants; it becomes [stripPx] as that tab's page goes on screen. */
    private var stripWanted = 0

    /** The address bar and, while there is one, the group strip: the engine's dynamic toolbar. */
    private val barPx: Int get() = toolbarPx + stripPx
    private val toolbarDivider: View by lazy { findViewById(R.id.toolbar_divider) }

    /** Which way the finger last moved the toolbar: -1 away, +1 back. */
    private var fingerDirection = 0
    private var toolbarShown = 0f

    /** 3.0.12: how far from its place the bottom of the screen is still drawn while the keyboard comes or goes. */
    private var bottomShift = 0f

    /** 3.0.12: this screen was started from the launcher (its task's first intent), see [backStaysInSwift]. */
    private var launcherStart = false
    private var toolbarWanted = true
    private var lastScrollY = -1f
    private var lastUserScrollAt = 0L

    /** 3.2.5: "Back to the top" over long pages (PageTop). */
    private var pageTop: PageTop? = null

    // Toolbar contents are redrawn in batches, and not while the toolbar is hidden.
    private var toolbarStale = false
    private var toolbarRefreshPosted = false
    private val toolbarRefresh = Runnable {
        toolbarRefreshPosted = false
        if (toolbarWanted && fullscreenTab == null) refreshToolbarNow() else toolbarStale = true
    }

    // Pull to refresh.
    private var ptrRefreshing = false

    /** 3.0.3: the pull, or the swipe from an edge, has gone far enough to act (a tick once, as it gets there). */
    private var pullArmed = false
    private var edgeArmed = false
    private var ptrStartedAt = 0L

    private var pendingPermission: ((Boolean) -> Unit)? = null
    private var pendingFiles: ((List<Uri>?) -> Unit)? = null
    private var pendingActivityResult: GeckoResult<Intent>? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val cb = pendingPermission
            pendingPermission = null
            cb?.invoke(result.isNotEmpty() && result.values.all { it })
        }

    private val fileLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val cb = pendingFiles
            pendingFiles = null
            if (r.resultCode != Activity.RESULT_OK || r.data == null) {
                cb?.invoke(null)
                return@registerForActivityResult
            }
            val data = r.data!!
            val uris = ArrayList<Uri>()
            data.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris.add(it) } }
            if (uris.isEmpty()) data.data?.let { uris.add(it) }
            cb?.invoke(uris)
        }

    /** Results from the history, bookmarks and settings screens: a URL to open. */
    private val openUrlLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            // 3.2.1: Settings' row of the profile in use asks for the profiles list, which is this screen's
            // (once this screen is back in front).
            if (r.data?.getBooleanExtra(EXTRA_PROFILES, false) == true) {
                window.decorView.post { if (!isFinishing && !isDestroyed) Sheets.profiles(this) }
            }
            val url = r.data?.getStringExtra(EXTRA_URL) ?: return@registerForActivityResult
            if (r.data?.getBooleanExtra(EXTRA_NEW_TAB, false) == true) TabManager.newTab(url, incognito = false)
            else openInCurrent(url)
        }

    private val intentSenderLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
            val pending = pendingActivityResult ?: return@registerForActivityResult
            pendingActivityResult = null
            if (r.resultCode == Activity.RESULT_OK) pending.complete(r.data ?: Intent())
            else pending.completeExceptionally(IllegalStateException("Cancelled"))
        }

    private val voiceLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            // 3.0: heard words only open web pages (see UrlUtils.toUrlOrSearch).
            if (r.resultCode == Activity.RESULT_OK && !text.isNullOrBlank()) navigate(text, trusted = false)
        }

    private val current: Tab? get() = TabManager.current

    /** 3.0: between onStart and onStop. */
    private var visibleToUser = false

    override val onScreen: Boolean get() = visibleToUser

    // 3.2.1: nor is a locked incognito tab's page, which waits out of the view for its unlock (AppLock.hides).
    override val pageOnScreen: Boolean
        get() = built && visibleToUser && !switcherOpen && current?.let { !it.showsHome && !AppLock.hides(it) } == true

    /**
     * 3.3.0: the small window was closed after Android had stopped the screen in it (kept as on screen
     * then): out of sight now, as onStop would have had it.
     */
    fun leftAfterWindow() {
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) || !visibleToUser) return
        visibleToUser = false
        val keepPlaying = prefs.keepPlaying && current?.playing == true
        current?.session?.let { if (it.isOpen && !keepPlaying) it.setActive(false) }
    }

    /** 3.3.0: the small window shows the open tab's page: it is drawn and runs, whatever state the screen is in. */
    fun keepPageActive() {
        if (isInPictureInPictureMode) visibleToUser = true
        current?.session?.let { if (it.isOpen) it.setActive(true) }
    }

    /**
     * 3.3.1: in the small window the page is laid out bigger than the window (its longer side
     * [WINDOW_PAGE_DP] wide) and drawn smaller to fit. Laid out at the window's own size (about 200 by
     * 110), sites take it for a tiny player and some stop their video there: YouTube paused it at
     * every moment it played ("tiny mode"; tried on the phone: at 360 by 200 it still did, at 720 by
     * 405 it plays on).
     */
    fun keepPageWide(on: Boolean) {
        // Every time (as the window comes, too): the screen may have shrunk before Android said it is the window.
        pageKeptWide = on
        fitPage(gestureLayer.width, gestureLayer.height)
    }

    private var pageKeptWide = false

    private fun fitPage(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val long = Math.round(WINDOW_PAGE_DP * resources.displayMetrics.density)
        val wide = pageKeptWide && isInPictureInPictureMode && maxOf(w, h) < long
        val match = android.view.ViewGroup.LayoutParams.MATCH_PARENT
        val lw = if (!wide) match else if (w >= h) long else Math.round(long.toFloat() * w / h)
        val lh = if (!wide) match else if (w >= h) Math.round(long.toFloat() * h / w) else long
        val scale = if (wide) w.toFloat() / lw else 1f
        gecko.pivotX = 0f
        gecko.pivotY = 0f
        gecko.scaleX = scale
        gecko.scaleY = scale
        val lp = gecko.layoutParams ?: return
        if (lp.width != lw || lp.height != lh) {
            lp.width = lw
            lp.height = lh
            // Not in the middle of this layout pass.
            gecko.post { gecko.layoutParams = lp }
        }
    }

    /** 3.0: the open tab's page is made active (drawn) only when it can be seen ([pageOnScreen]). */
    private fun activateIfSeen() {
        current?.session?.let { if (it.isOpen && pageOnScreen) it.setActive(true) }
    }

    // ------------------------------------------------------------------ lifecycle

    /** The browser on this screen is built (2.7: just after the start screen is shown, see [build]). */
    private var built = false

    /** Swift's start screen while the browser is built behind it (2.7). */
    private var startScreen: StartScreen? = null

    /** What waits for the start screen to have gone (2.7), so its glide stays smooth. */
    private val afterStart = ArrayList<() -> Unit>()

    /**
     * 3.0.13: Swift opened on a site, without its start screen: what waits for the start screen waits
     * for the browser's first frame instead (the windows of what's new, the tab grid built ahead).
     */
    private var waitsForFirstFrame = false

    /**
     * 3.0.5: something asked for Swift while its start screen showed (a link, a shortcut, a
     * notification). Android restoring a closed Swift also has saved state, which alone would mean
     * "nothing new to open": this says there is.
     */
    private var intentWaits = false

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Swift)
        Looks.apply(this)
        appliedColors = Palette.signature
        super.onCreate(savedInstanceState)
        prefs = SwiftApp.prefs
        launcherStart = intent?.action == Intent.ACTION_MAIN && intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true
        if (android.os.Build.VERSION.SDK_INT >= 31) handOverStartScreen()
        // Rebuilt (a dark mode switch, a change of colours): at once, as before. 3.0.5: only in a Swift
        // that is already running. When Android closed it in the background it comes back with saved
        // state too, and that is a real start, with the start screen.
        if (savedInstanceState != null && SwiftApp.browserBuilt) {
            build(savedInstanceState)
            return
        }
        // 3.0.13: Swift opening on a site shows the browser at once, without the start screen and its
        // loader (the page waits for the ad blocker under Swift's own colour, see showStartupUntilReady).
        val opening = TabManager.tabToOpen()
        if (!StartRules.startScreen(openingLink(intent, savedInstanceState), openingNewTab(intent, savedInstanceState), tabOpening(intent, opening)?.let { !it.showsHome })) {
            waitsForFirstFrame = true
            build(savedInstanceState)
            return
        }
        // Android shows no screen of its own while Swift starts (2.7, Theme.Swift.Launch): Swift's
        // start screen is drawn first, in your colours, and the browser is built right after it is
        // on screen. 3.0.13: only when Swift opens on the home page.
        val start = StartScreen(this).also { startScreen = it }
        setContentView(start.view)
        EdgeToEdge.install(this)
        // 3.0.5: with the home page open, nothing would start the ad blocker until a page is asked for.
        AdBlock.wakeUp()
        // The status bar (until full screen hides it) in the same colour.
        EdgeToEdge.statusColour(this, Palette.color(this, R.color.page_bg))
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
        applySystemBars()
        val buildNow = Runnable { if (!isFinishing && !isDestroyed) build(savedInstanceState) }
        afterNextFrame { buildNow.run() }
        // Not drawn while the screen is off, say: built anyway.
        handler.postDelayed(buildNow, 1500)
    }

    /** 3.0.13: another app hands Swift a web address or a search at this start: it opens as a page. */
    private fun openingLink(i: Intent?, saved: Bundle?): Boolean {
        if (i == null || saved != null || i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return false
        return when (i.action) {
            Intent.ACTION_VIEW -> i.dataString?.let { UrlUtils.isHttp(it) } == true
            Intent.ACTION_SEND -> !i.getStringExtra(Intent.EXTRA_TEXT).isNullOrBlank()
            Intent.ACTION_WEB_SEARCH -> !i.getStringExtra("query").isNullOrBlank()
            Intent.ACTION_PROCESS_TEXT -> !i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT).isNullOrBlank()
            else -> false
        }
    }

    /** 3.0.13: a shortcut, the widget or a tile asks for a new tab or a search: the home page. */
    private fun openingNewTab(i: Intent?, saved: Bundle?): Boolean =
        i != null && saved == null && i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 &&
            i.action in setOf(ACTION_NEW_TAB, ACTION_INCOGNITO, ACTION_SEARCH)

    /** 3.0.13: the tab this start shows: the one a notification asks for, or the one open last. */
    private fun tabOpening(i: Intent?, opening: Tab?): Tab? {
        // 3.2.5: only Swift's own notifications may pick the tab (TabIntents).
        val id = TabIntents.tabOf(i)
        if (id == Long.MIN_VALUE) return opening
        return TabManager.tabs.firstOrNull { it.id == id } ?: opening
    }

    /**
     * 3.0.12: Android 12+ shows a start screen of its own first when Swift is opened from the home
     * screen. values-v31 makes it like Swift's (its background, and the logo in the same place and
     * size), so Swift's start screen simply takes over. From Android 13 the next start's one is also
     * in Swift's own look (light or dark), whatever the phone's. (Not handed over with a fade:
     * Android waits for Swift to take it, and Swift is busy building the browser right then, so it
     * stayed up to 2 s with nothing said, instead of Swift's "Starting the browser...".)
     */
    @androidx.annotation.RequiresApi(31)
    private fun handOverStartScreen() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            // 3.2.1: following the phone, the start screen does too: its own theme, which is the phone's look.
            splashScreen.setSplashScreenTheme(
                when {
                    prefs.themeMode == Looks.SYSTEM -> android.content.res.Resources.ID_NULL
                    prefs.darkMode -> R.style.Theme_Swift_Launch_Dark
                    else -> R.style.Theme_Swift_Launch_Light
                },
            )
        }
    }

    /**
     * [action] once the next frame of this screen is on the display (2.7): the start screen before
     * the browser is built, the browser's first frame before the glide (so it doesn't jump).
     */
    private fun afterNextFrame(action: () -> Unit) {
        window.addOnFrameMetricsAvailableListener(object : android.view.Window.OnFrameMetricsAvailableListener {
            private var done = false

            override fun onFrameMetricsAvailable(w: android.view.Window, m: android.view.FrameMetrics, dropped: Int) {
                if (done) return
                done = true
                handler.post {
                    window.removeOnFrameMetricsAvailableListener(this)
                    action()
                }
            }
        }, handler)
    }

    private fun build(savedInstanceState: Bundle?) {
        if (built) return
        // 3.0.13: a real start of Swift (not this screen made again for a change of look, say).
        val realStart = !(savedInstanceState != null && SwiftApp.browserBuilt)
        setContentView(R.layout.activity_main)
        EdgeToEdge.install(this)
        Palette.paint(findViewById<View>(android.R.id.content))
        bindViews()
        toolbarPx = resources.getDimensionPixelSize(R.dimen.toolbar_height)
        applyToolbarPosition()
        setupToolbar()
        setupFindBar()
        setupGestures()
        setupPullToRefresh()
        setupHome()
        setupTabSwipe()

        gecko.setActivityContextDelegate { this }
        // The toolbar floats over the page and slides away; the page is told how much of it is hidden.
        gecko.setDynamicToolbarMaxHeight(barPx)
        applyToolbarShown(barPx.toFloat())

        TabManager.ui = this
        // 3.2.1: a playing video carries on in Android's small window when Swift is left.
        PictureInPicture.attach(this)
        Engine.activityDelegate = GeckoRuntime.ActivityDelegate { pending ->
            val result = GeckoResult<Intent>()
            pendingActivityResult = result
            try {
                intentSenderLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
            } catch (e: Exception) {
                pendingActivityResult = null
                result.completeExceptionally(e)
            }
            result
        }
        val back = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleBack()
        }
        onBackPressedDispatcher.addCallback(this, back)
        // 3.0.12: when Back would only send Swift away, Android 14+ does it with its home-screen preview.
        PredictiveBack.follow(this, back) { backStaysInSwift() }

        TabManager.tabs.forEach { seenTabs.add(it.id) }
        val had = TabManager.current
        val takesIntent = savedInstanceState == null || intentWaits
        // 3.2.3: no blank tab first when the screen is rebuilt with no tab open (the empty grid shows
        // again), or when Swift was opened for a link or a new tab (that tab is the only one made).
        val rebuiltWithNoTab = !realStart && had == null
        val intentSaved = if (intentWaits) null else savedInstanceState
        val intentOpensTab = takesIntent && (openingLink(intent, intentSaved) || openingNewTab(intent, intentSaved))
        if (LastTab.tabFirst(TabManager.tabToOpen() != null, rebuiltWithNoTab, intentOpensTab)) {
            val tab = TabManager.ensureCurrent()
            seenTabs.add(tab.id)
            // When it had to choose the tab, ensureCurrent told this screen already (2.6: not twice).
            if (had === tab) onTabSelected(tab)
        }
        onTabsChanged()
        if (takesIntent) handleIntent(intent)
        intentWaits = false
        // 3.2.3: still no tab (rebuilt with none open, or the link wasn't one): the empty grid, or a new tab.
        if (current == null) {
            if (rebuiltWithNoTab) showEmptyGrid(moves = false) else seenTabs.add(TabManager.ensureCurrent().id)
        }
        SwiftApp.messageAfterThemeChange?.let { m ->
            SwiftApp.messageAfterThemeChange = null
            root.post { if (!isFinishing) snack(m, long = true) }
        }
        if (SwiftApp.reloadAfterThemeChange) {
            SwiftApp.reloadAfterThemeChange = false
            // Sites that pick their colours when the page loads follow on reload. Google notices the
            // change during that load and only uses it from the next one, so it gets a second reload.
            // 3.0: never a page that plays (or played) a video, or is in full screen: it would start over.
            current?.let {
                if (!it.isHome && UrlUtils.isHttp(it.url) && !it.playing && !it.videoPlaying && !it.fullscreen) {
                    TabManager.reload(it)
                    themeReloading = true
                    if (UrlUtils.site(it.url)?.startsWith("google.") == true) themeReloadTab = it
                }
            }
        }
        // 3.0: a page that was in full screen when this screen was rebuilt (a change of colours) stays in it.
        current?.let { if (it.fullscreen && it.session?.isOpen == true) onFullScreen(it, true) }
        // Full screen first: the dialogs below keep it (see Immersive).
        applySystemBars()
        SystemBars.keepHidden(this) { fullscreenTab == null }
        showCrashReportIfAny()
        showProblemIfAny()
        showStartupUntilReady(realStart)
        whenStarted { Looper.myQueue().addIdleHandler {
            // The tab grid, a few seconds on (2.6), so the first tap on the tabs button doesn't build it.
            // 3.2.1: the menu isn't made ahead any more: Chrome's popup is made as it opens.
            handler.postDelayed({
                Looper.myQueue().addIdleHandler {
                    if (!isFinishing && switcherView == null) switcher
                    false
                }
            }, 3000)
            false
        } }
        com.swiftbrowser.engine.DataSaver.listener = { active ->
            if (active && prefs.dataSaver) snack("On mobile data: pages load without pictures (Data saver)")
        }
        com.swiftbrowser.engine.Power.listener = {
            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) announceBattery()
        }
        setupEdgeSwipe()
        // A newer Swift on GitHub? 3.0.9: asked at each start, a few seconds in, and offered in a window
        // (a message at the bottom was easy to miss), at each start until it is installed.
        // 3.0.11: not while Swift's VPN is still connecting (its block makes every request fail; it took
        // 5-6 s at a fresh start in a problem report): asked once the block lifts, for up to a minute.
        var updateWaits = 0
        val updateCheck = object : Runnable {
            override fun run() {
                if (isFinishing) return
                if (com.swiftbrowser.engine.Engine.networkBlocked && updateWaits++ < 30) {
                    handler.postDelayed(this, 2_000)
                    return
                }
                Updates.checkNow(prefs, force = false) { r -> if (startWindowsDone) offerUpdate(r) else updateFound = r }
            }
        }
        handler.postDelayed(updateCheck, 4_000)
        if (savedInstanceState == null) whenStarted {
            if (isFinishing) return@whenStarted
            // 3.0.8: a Google backup Android put back (Swift installed again, a new phone) is offered
            // first; what's new waits for the next start. 3.0.9: a newer Swift only when neither shows.
            lifecycleScope.launch {
                val found = withContext(Dispatchers.IO) { com.swiftbrowser.core.GoogleBackup.toOffer(this@MainActivity) }
                if (isFinishing) return@launch
                val shown = if (found != null) {
                    BackupUi.offerOnStart(this@MainActivity, found)
                    true
                } else {
                    WhatsNew.showOnStart(this@MainActivity)
                }
                startWindowsDone = true
                if (shown) updateOffered = true else (updateFound ?: Updates.remembered(prefs))?.let { offerUpdate(it) }
                // 3.2.1: once, at a start with none of those windows (so never a new install's first): the
                // offer to make Swift the default browser.
                if (!shown) com.swiftbrowser.core.DefaultBrowser.offerOnce(this@MainActivity)
            }
        }
        // Housekeeping once the app has settled: the weekly backup, and the cache when the phone is
        // almost full.
        handler.postDelayed({ if (!isFinishing) startupChores() }, 20_000)
        Downloads.addListener(updateDownloadListener)
        Downloads.addListener(downloadRingListener)
        showDownloadRing()
        Downloads.all().filter { VpnUi.isSetupFile(it) }.mapTo(setupFilesSeen) { it.id }
        Downloads.addListener(setupFileListener)
        Downloads.all().filter { isTakeout(it) }.mapTo(chromeFilesSeen) { it.id }
        Downloads.addListener(chromeFileListener)
        built = true
        SwiftApp.browserBuilt = true
        startScreen?.let { start ->
            // Back on top of the browser just built, until that has been drawn once; then the logo
            // glides into the home page's (or the start screen fades, when a site is open).
            findViewById<android.view.ViewGroup>(android.R.id.content).addView(start.view)
            afterNextFrame {
                if (isDestroyed) return@afterNextFrame
                start.finish(home.logoMark.takeIf { home.visibility == View.VISIBLE }) {
                    startScreen = null
                    afterStart.forEach { it() }
                    afterStart.clear()
                }
            }
        }
        // 3.0.13: opened on a site without the start screen: what waited for it follows the first frame.
        if (waitsForFirstFrame) {
            afterNextFrame {
                waitsForFirstFrame = false
                if (isDestroyed) return@afterNextFrame
                afterStart.forEach { it() }
                afterStart.clear()
            }
        }
        // Started (and resumed) while the start screen showed: what those do, now.
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) started()
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) resumed()
    }

    /** [action] once the start screen has gone (at once without one; 3.0.13: after the first frame when it was skipped). */
    private fun whenStarted(action: () -> Unit) {
        if (startScreen == null && !waitsForFirstFrame) action() else afterStart += action
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // While the start screen shows, the browser handles it once built.
        if (built) {
            handleIntent(intent)
        } else {
            setIntent(intent)
            intentWaits = true
        }
    }

    private fun startupChores() {
        lifecycleScope.launch {
            val freed = withContext(Dispatchers.IO) { com.swiftbrowser.core.Storage.freeSpaceIfLow(this@MainActivity) }
            if (freed > 0) snack("Your phone is almost full: Swift freed ${UrlUtils.formatBytes(freed)} of saved files", long = true)
            // 3.4.0: what Swift saved ahead goes when it is old or too much.
            com.swiftbrowser.offline.SavedPages.tidy()
            // 3.0: history over a year old goes, once a week at most.
            withContext(Dispatchers.IO) { SwiftApp.db.pruneHistoryIfDue(prefs) }
            // Update APKs stay in the download folder after installing (about 150 MB each).
            val oldApks = withContext(Dispatchers.IO) { com.swiftbrowser.core.Updates.deleteOldApks(this@MainActivity) }
            if (oldApks > 0) snack("Deleted the old update file (${UrlUtils.formatBytes(oldApks)})")
            // 3.2.5: once a week, Swift tidies its temporary files and says if it grew a lot (SelfCheck).
            val grew = withContext(Dispatchers.IO) { com.swiftbrowser.core.SelfCheck.runIfDue(this@MainActivity) }
            if (grew > 0 && !isFinishing) {
                com.swiftbrowser.core.SelfCheck.said()
                snack(com.swiftbrowser.core.SelfCheck.message(grew), "Storage", long = true) { openSettings("STORAGE") }
            }
            // 2.2: Proton's free VPN files stop working after a year unless extended.
            // A dialog (2.6): the reminder is too long for a message at the bottom. 3.2.8: never over a
            // video or an address being typed: at the next start then.
            if (isFinishing || fullscreenTab != null || editing) return@launch
            com.swiftbrowser.vpn.Vpn.expiringToRemind()?.let { loc ->
                MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle("Your VPN location needs renewing")
                    .setMessage(VpnUi.expiryText(loc))
                    .setPositiveButton("Open Proton") { _, _ -> TabManager.newTab(com.swiftbrowser.vpn.Vpn.PROTON_DOWNLOADS, incognito = false) }
                    .setNegativeButton("Later", null)
                    // 3.0: done at Proton already: another year, from here.
                    .setNeutralButton("I extended it") { _, _ -> VpnUi.markExtended(this@MainActivity, loc) }
                    .showImmersive()
            }
        }
    }

    // ------------------------------------------------------------------ address bar buttons (2.2)

    /** The buttons next to the address as arranged in Settings (ToolbarButtons). */
    private var toolbarLayout: ToolbarButtons.Layout? = null

    /** Buttons made for the address bar when chosen (new tab, reload, share, bookmark, VPN, scan). */
    private val extraButtons = HashMap<String, ImageButton>()

    /** The page whose bookmark star the toolbar shows (asked of the database once per page). */
    private var bookmarkShownFor: String? = null

    private fun toolbarView(key: String): View = when (key) {
        "profile" -> profileChip.parent as View
        "home" -> homeBtn
        "tabs" -> tabsBtn
        "menu" -> menuBtn
        ToolbarButtons.VIDEO -> videoBtn
        else -> extraButtons.getOrPut(key) { toolbarButton(key) }
    }

    private fun toolbarButton(key: String): ImageButton {
        val b = ToolbarButtons.button(key)
        return ImageButton(this, null, 0, R.style.Swift_ToolbarButton).apply {
            setImageResource(b.icon)
            contentDescription = b.label
            imageTintList = ColorStateList.valueOf(iconColor())
            // 3.2.1: as tall as the bar, and as wide as Chrome's (ToolbarButtons.widthDp).
            layoutParams = LinearLayout.LayoutParams(dp(ToolbarButtons.widthDp(key)), LinearLayout.LayoutParams.MATCH_PARENT)
            Ui.pressable(this, Motion.PRESS_ICON)
            // The ripple of the bar it joins.
            if (barRippleDark == true) background = Ui.rippleBorderless(this@MainActivity, Ui.RIPPLE_ON_DARK)
            // 3.0.3: holding it shows its name.
            androidx.appcompat.widget.TooltipCompat.setTooltipText(this, b.label)
            setOnClickListener { toolbarAction(key) }
        }
    }

    private fun toolbarAction(key: String) {
        val tab = current ?: return
        when (key) {
            "new_tab" -> TabManager.newTab(incognito = tab.incognito)
            "reload" -> if (tab.loading) tab.session?.stop() else TabManager.reload(tab)
            "share" -> if (UrlUtils.isHttp(tab.url)) share(tab.url)
            "bookmark" -> if (UrlUtils.isHttp(tab.url)) toggleBookmark(tab)
            "vpn" -> showVpnSheet()
            "scan" -> scanQr()
        }
    }

    /**
     * 3.2.6: the empty address bar's hint, as long as its room takes: a text field can't end a hint
     * with "…", so a narrow bar (the new tab page scrolled down, upright) showed "Search or type wet".
     */
    private fun fitUrlHint() {
        val room = urlEdit.width - urlEdit.paddingLeft - urlEdit.paddingRight
        val full = com.swiftbrowser.core.SearchEngine.current.hint
        val hint = if (room <= 0) full else listOf(full, "Search or type URL", "Search")
            .firstOrNull { urlEdit.paint.measureText(it) <= room } ?: "Search"
        if (urlEdit.hint?.toString() != hint) urlEdit.hint = hint
    }

    /**
     * Puts the chosen buttons on their sides of the address: at start, and after Settings changed them.
     * 3.2.1: in the bar's two groups, with the places of the two that come and go by themselves (the
     * video button, and the profile's when it isn't arranged into the bar: ToolbarButtons.places).
     */
    private fun applyToolbarButtons() {
        val l = ToolbarButtons.layout()
        if (toolbarLayout?.encode() == l.encode()) return
        toolbarLayout = l
        val places = ToolbarButtons.places(l)
        toolbar.leftButtons.removeAllViews()
        toolbar.rightButtons.removeAllViews()
        for (key in places.left) toolbar.leftButtons.addView(toolbarView(key))
        for (key in places.right) toolbar.rightButtons.addView(toolbarView(key))
        barButtonsShown = null
        showBarButtons()
        bookmarkShownFor = null
        updateToolbarExtras()
    }

    /** 3.2.1: what [showBarButtons] last showed the buttons for (null: newly arranged): the same again touches no views. */
    private var barButtonsShown: ToolbarButtons.State? = null

    /**
     * 3.2.1: which of the bar's buttons show now, as in Chrome (ToolbarButtons.shows): New tab on pages
     * only, a page's videos in its place while there are any, and the profile's button on the new tab
     * page (always, when it was arranged into the bar). The one that takes a place comes in with the
     * usual pop; the one leaving it goes at once, so the address keeps its width.
     */
    private fun showBarButtons() {
        val l = toolbarLayout ?: return
        val tab = current ?: return
        val state = ToolbarButtons.State(home = tab.showsHome, incognito = tab.incognito, video = tab.media.isNotEmpty() && fullscreenTab == null)
        if (state == barButtonsShown) return
        barButtonsShown = state
        for (key in ToolbarButtons.places(l).all) {
            val show = ToolbarButtons.shows(key, l, state)
            val v = toolbarView(key)
            if (key == ToolbarButtons.VIDEO || key == "new_tab") showSlot(v, show) else v.visibility = if (show) View.VISIBLE else View.GONE
        }
    }

    /**
     * 3.2.1: [v], one of two buttons that share a place, shows or not. Coming, it pops in as the bar's
     * small buttons do; going, it is gone at once, as its place is the other's from the same moment.
     */
    private fun showSlot(v: View, show: Boolean) {
        if (show) {
            Motion.pop(v, true)
            return
        }
        if (v.visibility == View.GONE) return
        v.animate().cancel()
        v.setTag(R.id.motion_hiding, null)
        v.visibility = View.GONE
        v.alpha = 1f
        v.scaleX = 1f
        v.scaleY = 1f
    }

    /** Reload turns into stop while loading, the star fills on a bookmarked page, VPN takes the accent while on. */
    private fun updateToolbarExtras() {
        if (extraButtons.isEmpty()) return
        val tab = current ?: return
        val normal = iconColor()
        for ((key, b) in extraButtons) {
            var tint = normal
            when (key) {
                "reload" -> {
                    Motion.swapIcon(b, if (tab.loading) R.drawable.ic_close else R.drawable.ic_refresh)
                    b.contentDescription = if (tab.loading) "Stop" else "Reload"
                }
                "share" -> {
                    val ok = UrlUtils.isHttp(tab.url)
                    b.isEnabled = ok
                    b.alpha = if (ok) 1f else Ui.DISABLED_ALPHA
                }
                "bookmark" -> {
                    val page = "${tab.profileId} ${tab.url}"
                    if (bookmarkShownFor != page) {
                        bookmarkShownFor = page
                        b.tag = UrlUtils.isHttp(tab.url) && SwiftApp.db.isBookmarked(tab.profileId, tab.url)
                    }
                    val on = b.tag == true
                    setBarIcon(b, if (on) R.drawable.ic_star else R.drawable.ic_star_border, if (UrlUtils.isHttp(tab.url)) 1f else Ui.DISABLED_ALPHA)
                    if (on) tint = barAccent()
                }
                "vpn" -> {
                    val on = com.swiftbrowser.vpn.Vpn.state == com.swiftbrowser.vpn.Vpn.State.ON
                    // 3.0.4: and its key filled, as Swift's icons are when on.
                    setBarIcon(b, OnIcons.of(R.drawable.ic_vpn, on))
                    if (on) tint = barAccent()
                }
            }
            // Only when it changed (2.6): this runs on every page update.
            if (b.imageTintList?.defaultColor != tint) b.imageTintList = ColorStateList.valueOf(tint)
        }
    }

    /** How solid each of the bar's icons was last set to be (see [setBarIcon]). */
    private val barIconAlpha = HashMap<View, Float>()

    /**
     * [b] shows [res] at [restAlpha]. A new icon comes in with a short fade; this runs on every page
     * update, so nothing is touched while nothing changes.
     */
    private fun setBarIcon(b: ImageButton, res: Int, restAlpha: Float = 1f) {
        val shown = b.getTag(R.id.motion_icon) as? Int
        if (shown == res) {
            if (barIconAlpha[b] != restAlpha) {
                barIconAlpha[b] = restAlpha
                b.alpha = restAlpha
            }
            return
        }
        b.setTag(R.id.motion_icon, res)
        b.setImageResource(res)
        barIconAlpha[b] = restAlpha
        if (shown == null || !b.isShown) {
            b.alpha = restAlpha
            return
        }
        b.alpha = 0f
        Motion.anim(b, Motion.ICON, Motion.enter).alpha(restAlpha).start()
    }

    /** Adds or removes the page's bookmark (the menu's star and the toolbar's). */
    fun toggleBookmark(tab: Tab) {
        val pid = tab.profileId
        val url = tab.url
        if (SwiftApp.db.isBookmarked(pid, url)) {
            TabManager.io.execute {
                val row = SwiftApp.db.bookmark(pid, url)
                SwiftApp.db.removeBookmark(pid, url)
                // Undo (2.6) puts it back as it was: its name, folder and date.
                if (row != null) runOnUiThread {
                    snack("Bookmark removed", "Undo") {
                        TabManager.io.execute { SwiftApp.db.importBookmark(pid, row.url, row.title, row.created, row.folder) }
                        if (current?.url == url) extraButtons["bookmark"]?.tag = true
                        bookmarkShownFor = null
                        updateToolbarExtras()
                    }
                }
            }
            extraButtons["bookmark"]?.tag = false
        } else {
            val title = tab.title
            TabManager.io.execute { SwiftApp.db.addBookmark(pid, url, title) }
            // 3.0.12: its name, address and folder can be changed straight away, as Chrome offers.
            snack("Bookmarked", "Edit") { editNewBookmark(pid, url) }
            extraButtons["bookmark"]?.tag = true
        }
        bookmarkShownFor = "$pid $url"
        updateToolbarExtras()
    }

    /** 3.0.12: the "Bookmarked" message's Edit: the bookmark just made (read after its saving, on the same thread). */
    private fun editNewBookmark(pid: Long, url: String) {
        TabManager.io.execute {
            val row = SwiftApp.db.bookmark(pid, url)
            runOnUiThread {
                if (row == null || isFinishing) return@runOnUiThread
                BookmarkEditor.edit(this, row, pid) {
                    // A changed address may leave this page without its star.
                    bookmarkShownFor = null
                    updateToolbarExtras()
                }
            }
        }
    }

    // ------------------------------------------------------------------ QR codes (2.2)

    private val qrScan = registerForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { r ->
        r.contents?.let { onScanned(it) }
    }

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            launchScan()
        } else {
            snack("Swift needs the camera to scan QR codes", "Settings", long = true) {
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
    }

    /** The camera, for a QR code: a web address can be opened, other text searched, either copied or shared. */
    fun scanQr() {
        stopEditing()
        if (checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            launchScan()
        } else {
            cameraPermission.launch(android.Manifest.permission.CAMERA)
        }
    }

    private fun launchScan() {
        try {
            qrScan.launch(
                com.journeyapps.barcodescanner.ScanOptions()
                    .setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                    .setPrompt("Point the camera at a QR code")
                    .setBeepEnabled(false)
                    .setOrientationLocked(false)
                    .setCaptureActivity(QrScanActivity::class.java),
            )
        } catch (_: Exception) {
            snack("The camera can't be opened")
        }
    }

    private fun onScanned(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        val wifi = QrCodes.wifi(text)
        // 3.0: every code first shows what it holds, a web address included (where it really
        // goes, in big letters); only web pages open, never javascript:, data: or file: addresses.
        val address = if (wifi == null) UrlUtils.addressOf(text, trusted = false) else null
        when {
            wifi != null -> {
                val actions = ArrayList<Sheets.Action>()
                if (wifi.password.isNotEmpty()) actions += Sheets.Action(R.drawable.ic_copy, "Copy password", primary = true) { copy(wifi.password) }
                actions += Sheets.Action(R.drawable.ic_wifi, "Wi-Fi settings", primary = true) {
                    try {
                        startActivity(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))
                    } catch (_: Exception) {
                    }
                }
                Sheets.actions(
                    this, "Wi-Fi: ${wifi.name}",
                    if (wifi.password.isEmpty()) "No password" else "Password: ${wifi.password}",
                    actions, iconRes = R.drawable.ic_wifi,
                )
            }
            address != null -> Sheets.actions(
                this, UrlUtils.siteName(address).ifBlank { address }, "Link from the QR code",
                listOf(
                    Sheets.Action(R.drawable.ic_open_new, "Open", primary = true) {
                        val tab = current
                        if (tab != null && (tab.showsHome || tab.isBlank)) openInCurrent(address) else TabManager.newTab(address, incognito = tab?.incognito == true)
                    },
                    Sheets.Action(R.drawable.ic_copy, "Copy", primary = true) { copy(text) },
                    Sheets.Action(R.drawable.ic_share, "Share", primary = true) { share(text) },
                ),
                fullAddress = address, iconRes = R.drawable.ic_qr,
            )
            else -> Sheets.actions(
                // Tapping it shows the whole text.
                this, "Text from the QR code", if (text.length > 40) text.take(40).trimEnd() + "…" else text,
                listOf(
                    // Always a search, whatever the text looks like.
                    Sheets.Action(R.drawable.ic_search, "Search", primary = true) {
                        stopEditing()
                        openInCurrent(UrlUtils.searchUrl(text))
                    },
                    Sheets.Action(R.drawable.ic_copy, "Copy", primary = true) { copy(text) },
                    Sheets.Action(R.drawable.ic_share, "Share", primary = true) { share(text) },
                ),
                fullAddress = text.take(2000), iconRes = R.drawable.ic_qr,
            )
        }
    }

    // ------------------------------------------------------------------ VPN (2.1)

    /** Android's one-time "allow VPN" question. */
    private val vpnPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) {
        VpnUi.onPermission(this, it.resultCode == RESULT_OK)
    }
    private var shownVpnState: com.swiftbrowser.vpn.Vpn.State? = null
    private val vpnListener: () -> Unit = { onVpnChanged() }

    /** The Google account's photo on the profile button follows sign-ins (3.0). */
    private val accountListener: () -> Unit = { updateProfileChip() }

    /** Setup files (.conf) already finished: each new one is offered as a VPN location once. */
    /**
     * 3.0.11: Google Takeout's .zip (named takeout-….zip) finished downloading: offered to bring into
     * Swift, once. 3.2.5: a passwords .csv no longer is (Google Password Manager keeps passwords).
     */
    private val chromeFilesSeen = HashSet<Long>()
    private val chromeFileListener: () -> Unit = {
        for (d in Downloads.all()) {
            if (!isTakeout(d) || !chromeFilesSeen.add(d.id)) continue
            snack("Downloaded ${d.fileName}", "Bring into Swift", long = true) {
                ChromeImportUi.takeout(this, android.net.Uri.fromFile(java.io.File(d.filePath)))
            }
        }
    }

    private fun isTakeout(d: Downloads.Item): Boolean {
        val name = d.fileName.lowercase()
        return d.status == Downloads.DONE && name.startsWith("takeout") && name.endsWith(".zip")
    }

    private val setupFilesSeen = HashSet<Long>()
    private val setupFileListener: () -> Unit = {
        for (d in Downloads.all()) {
            if (!VpnUi.isSetupFile(d) || !setupFilesSeen.add(d.id)) continue
            snack("Downloaded ${d.fileName}", "Add to VPN", long = true) { VpnUi.addDownloaded(this, d) }
        }
    }

    fun showVpnSheet() {
        VpnUi.sheet(this, vpnPermission) {
            openUrlLauncher.launch(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_TOPIC, "VPN"))
        }
    }

    /** 3.2.3: the new tab page's VPN switch turns it on at [loc], with Android's permission asked first if need be. */
    fun turnOnVpn(loc: com.swiftbrowser.vpn.Vpn.Location?) = VpnUi.turnOn(this, vpnPermission, loc)

    private fun onVpnChanged() {
        val vpn = com.swiftbrowser.vpn.Vpn
        val state = vpn.state
        val before = shownVpnState
        shownVpnState = state
        updateVpnBadge()
        updateToolbarExtras()
        if (before == null || before == state) return
        when (state) {
            com.swiftbrowser.vpn.Vpn.State.ON -> {
                val where = vpn.current()?.let { "${it.flag} ${it.countryName}" } ?: ""
                TabManager.onOnline()
                val note = vpn.switchNote
                vpn.switchNote = null
                if (note != null) {
                    snack(note, "Reload", long = true) { current?.let { TabManager.reload(it) } }
                } else {
                    snack("VPN on · $where", "Reload") { current?.let { TabManager.reload(it) } }
                }
            }
            // 3.0.11: switching to another location is always automatic (it was a setting), so every
            // other location was tried already: the VPN sheet is the way on.
            com.swiftbrowser.vpn.Vpn.State.FAILED -> if (vpn.wanted) {
                snack(vpn.error ?: "The VPN isn't connected", "VPN") { showVpnSheet() }
            }
            // 3.0.7: it turned itself off (no internet, or no location answered): why, once; pages
            // that waited for it load now.
            com.swiftbrowser.vpn.Vpn.State.OFF -> vpn.error?.let { why ->
                TabManager.onOnline()
                snack(why, "VPN", long = true) { showVpnSheet() }
            }
            else -> Unit
        }
    }

    /** "VPN" at the end of the address while it is on (or should be); tapping it opens the VPN sheet. */
    private val vpnBadge by lazy { findViewById<TextView>(R.id.vpn_badge) }
    private var vpnBadgeShown: Any? = null

    /** The colours the badge has, and its fade from one state's to the next. */
    private var vpnBadgeFill = 0
    private var vpnBadgeInk = 0
    private var vpnBadgeAnim: ValueAnimator? = null

    private fun updateVpnBadge() {
        val badge = vpnBadge
        val vpn = com.swiftbrowser.vpn.Vpn
        val (show, fill, ink, text) = when {
            editing -> Quad(false, 0, 0, "")
            vpn.state == com.swiftbrowser.vpn.Vpn.State.ON -> Quad(true, Looks.accent.container, Looks.accent.onContainer, "VPN")
            vpn.wanted && vpn.state == com.swiftbrowser.vpn.Vpn.State.CONNECTING -> Quad(true, R.color.surface_alt, R.color.text_secondary, "VPN…")
            vpn.wanted -> Quad(true, R.color.danger_container, R.color.on_danger_container, "VPN off")
            else -> Quad(false, 0, 0, "")
        }
        // Coming into sight it pops; a change while it is there cross-fades (never both at once: they share its animation).
        val appearing = show && (badge.visibility != View.VISIBLE || badge.getTag(R.id.motion_hiding) == true)
        Motion.pop(badge, show)
        if (!show) {
            // Hiding stops a change of its words on the way: they are the ones shown next time.
            (badge.getTag(R.id.motion_text) as? CharSequence)?.let {
                badge.text = it
                badge.setTag(R.id.motion_text, null)
            }
            return
        }
        // Asked on every key typed: only redone when it changed (2.6).
        val key = listOf(fill, ink, text, Looks.accent, VpnUi.label())
        if (key == vpnBadgeShown) return
        vpnBadgeShown = key
        val toFill = color(fill)
        val toInk = color(ink)
        val shape = badge.background as? android.graphics.drawable.GradientDrawable ?: Ui.shape(this, toFill, 12).also { badge.background = it }
        vpnBadgeAnim?.cancel()
        vpnBadgeAnim = null
        if (appearing || vpnBadgeFill == 0 || !Motion.enabled(this)) {
            badge.setTag(R.id.motion_text, null)
            badge.text = text
            shape.setColor(toFill)
            badge.setTextColor(toInk)
        } else {
            Motion.swapText(badge, text)
            val fromFill = vpnBadgeFill
            val fromInk = vpnBadgeInk
            vpnBadgeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = Motion.SHORT
                interpolator = Motion.standard
                addUpdateListener {
                    val t = it.animatedFraction.toDouble()
                    shape.setColor(BarTones.blend(fromFill, toFill, t))
                    badge.setTextColor(BarTones.blend(fromInk, toInk, t))
                }
                start()
            }
        }
        vpnBadgeFill = toFill
        vpnBadgeInk = toInk
        badge.contentDescription = VpnUi.label()
        badge.setOnClickListener { showVpnSheet() }
        // Holding it: switch country straight away (2.3).
        badge.setOnLongClickListener {
            Haptics.tick(it)
            VpnUi.quickSwitch(this, vpnPermission) { showVpnSheet() }
            true
        }
    }

    private data class Quad(val show: Boolean, val fill: Int, val ink: Int, val text: String)

    /** The accent this screen was drawn with: a new one (chosen in Settings) redraws it. */
    private var appliedColors: String? = null

    override fun onStart() {
        super.onStart()
        visibleToUser = true
        taskRoot = isTaskRoot
        // 3.2.4: a screenshot of incognito brings a note, once (Android 14+).
        ScreenshotNotice.start(this) { if (switcherOpen) switcherView?.showingIncognito == true else current?.incognito == true }
        handler.removeCallbacks(restAfterPlaying)
        if (built) started()
    }

    private fun started() {
        if (appliedColors != null && appliedColors != Palette.signature) {
            recreate()
            return
        }
        Looks.sync()
        Looks.watchClock(true)
        // 3.0.4: the home screen widget catches up with the look ("Dark at night" may have turned meanwhile).
        SearchWidget.refresh(this)
        // Settings → Look & screen may have moved the address bar.
        if (bottomBar != prefs.toolbarAtBottom) applyToolbarPosition()
        // 3.0.4: ... or turned websites' colours in it on or off.
        barKey = null
        updateBarColours(animate = false)
        // 3.0.4: Settings → Browsing & tabs may have turned the group strip on or off.
        updateGroupStrip()
        // Settings → Browsing may have changed the search engine, Look & screen the address bar's buttons.
        fitUrlHint()
        applyToolbarButtons()
        bookmarkShownFor = null
        updateToolbarExtras()
        // 3.2.8: scrolled down in it, the news stays as it is being read.
        if (home.visibility == View.VISIBLE) current?.let { home.show(it.incognito, returning = home.place > 0) }
        // Settings may have changed the text size for all sites; the site on screen may have its own.
        current?.let { Engine.showTextScaleFor(UrlUtils.site(it.url), it.incognito) }
        Diagnostics.setOnScreen(true)
        com.swiftbrowser.media.PlaybackService.setOnScreen(true)
        // 3.0: only when it can be seen (not under the home page either).
        activateIfSeen()
        // 3.0: the open tab's page process ended while Swift was away: its page loads again now.
        current?.let { TabManager.reviveOnReturn(it) }
    }

    override fun onResume() {
        super.onResume()
        if (built) resumed()
    }

    private fun resumed() {
        // The battery saver started (or ended) while Swift was away: said now (2.3).
        announceBattery()
        NightLight.attach(this)
        com.swiftbrowser.offline.SaveAhead.onResume()
        // A change of theme rebuilds this screen behind Settings and leaves it started, so coming
        // back doesn't pass through onStart: colours chosen after that are caught here.
        if (appliedColors != null && appliedColors != Palette.signature) recreate()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!built) return
        // Android is short of memory (2.3): pictures that can be loaded again go first.
        if (level >= TRIM_MEMORY_RUNNING_LOW && level != TRIM_MEMORY_UI_HIDDEN) home.releasePictures()
        if (level >= TRIM_MEMORY_RUNNING_CRITICAL && level != TRIM_MEMORY_UI_HIDDEN) PreviewLoader.trim()
    }

    override fun onPause() {
        // A fresh picture for the tab switcher, also kept for the next start.
        if (built) current?.let { captureThumbnail(it, null) }
        com.swiftbrowser.offline.SaveAhead.onPause()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // 3.3.0: some phones (Xiaomi's) stop the screen while it shows in the small window: still seen.
        val inWindow = isInPictureInPictureMode
        visibleToUser = inWindow
        ScreenshotNotice.stop(this)
        if (!built) return
        Looks.watchClock(false)
        Diagnostics.setOnScreen(false)
        com.swiftbrowser.media.PlaybackService.setOnScreen(false)
        // 3.0: the open tab was in use until now (idle tabs and Inactive tabs count from here).
        current?.let { TabManager.leftTab(it) }
        TabManager.flushSaves()
        com.swiftbrowser.engine.DataUsage.sample()
        com.swiftbrowser.engine.DataUsage.save()
        if (!isChangingConfigurations) {
            // A playing page stays active so its video or music goes on (keep playing in the
            // background): an active page also keeps the engine's page process from being closed.
            val keepPlaying = (prefs.keepPlaying && current?.playing == true) || inWindow
            current?.session?.let { if (it.isOpen && !keepPlaying) it.setActive(false) }
            // 3.0.2: other tabs let go of their pages a minute after none of Swift's screens shows
            // (TabManager.inSight), not a minute after this one is covered by Settings or the player;
            // 3.0.11: so do the ad blocker's list updates (they were started here).
        }
        updateKeepScreenOn()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (!built) {
            super.onDestroy()
            return
        }
        com.swiftbrowser.vpn.Vpn.removeListener(vpnListener)
        // 3.2.1: a menu left open goes with this screen (it would still count as open on the screen made next).
        ChromeMenu.dismiss(animate = false)
        // 3.0.13: the ad blocker's Load now message belongs to this screen.
        loadNowPill?.dismiss()
        loadNowPill = null
        com.swiftbrowser.core.GoogleAccounts.removeListener(accountListener)
        AdBlock.removeListener(adListener)
        // 3.0: a tab being left lets its page rest now (its picture's answer would come to a screen that's gone).
        leavingDone?.invoke()
        leavingDone = null
        leavingTab = null
        // 3.0: the pages keep no hold on this screen (rebuilt for a change of theme, say).
        if (selectionMenuLazy.isInitialized()) {
            val menu = selectionMenu
            for (t in TabManager.tabs) t.session?.let { if (it.selectionActionDelegate === menu) it.selectionActionDelegate = null }
        }
        Downloads.removeListener(updateDownloadListener)
        Downloads.removeListener(downloadRingListener)
        Downloads.removeListener(setupFileListener)
        Downloads.removeListener(chromeFileListener)
        if (TabManager.ui === this) TabManager.ui = null
        if (Engine.activityDelegate != null) Engine.activityDelegate = null
        home.listener = null
        switcherView?.listener = null
        gestureLayer.pullListener = null
        gestureLayer.fingerListener = null
        settleAnim?.cancel()
        barAnim?.cancel()
        vpnBadgeAnim?.cancel()
        com.swiftbrowser.engine.DataSaver.listener = null
        com.swiftbrowser.engine.Power.listener = null
        gestureLayer.edgeListener = null
        gestureLayer.listener = null
        gestureLayer.page = null
        gecko.releaseSession()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Engine.runtime.configurationChanged(newConfig)
    }

    /**
     * 3.2.1: every other screen this one opens (Settings, Downloads, a share sheet, a file chooser)
     * comes through here. Opening one isn't leaving Swift: no picture-in-picture then (PictureInPicture).
     */
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        PictureInPicture.onOwnLaunch(this)
        super.startActivityForResult(intent, requestCode, options)
    }

    private fun bindViews() {
        root = findViewById(R.id.root)
        appBar = findViewById(R.id.app_bar)
        toolbar = findViewById(R.id.toolbar)
        barEdge = findViewById(R.id.bar_edge)
        profileChip = findViewById(R.id.profile_chip)
        incognitoIcon = findViewById(R.id.incognito_icon)
        urlBox = findViewById(R.id.url_box)
        urlEdit = findViewById(R.id.url_edit)
        // 3.2.6: the hint as long as fits, again when the bar's width changes (turning the phone).
        urlEdit.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) urlEdit.post { fitUrlHint() } }
        urlIcon = findViewById(R.id.url_icon)
        urlIcon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        urlIcon.contentDescription = "Site settings"
        // 18 dp to look at (in a 24 dp box), 48 dp to tap (2.6). 3.2.1: 40 dp, the pill's whole height
        // and no further into the address than before (it now starts 32 dp into the pill).
        Ui.touchArea(urlIcon, urlIcon.parent as android.view.ViewGroup, URL_ICON_TOUCH_DP)
        // The site's icon (or the warning that it isn't secure) opens that site's settings.
        // 3.2.1: Chrome's two sliders in its place on a secure page; a tap does the same.
        urlIcon.setOnClickListener {
            val tab = current
            val site = tab?.takeIf { !editing && !it.showsHome && UrlUtils.isHttp(it.url) }?.let { UrlUtils.site(it.url) }
            if (site == null) startEditing() else Sheets.siteSettings(this, site, tab)
        }
        Ui.pressable(urlIcon, Motion.PRESS_ICON, morph = false)
        // 3.2.1: a tap anywhere on the pill (its round ends too) starts typing, not only one on its text;
        // without a click sound, as a tap on the text has none.
        urlBox.isSoundEffectsEnabled = false
        urlBox.setOnClickListener { if (!editing) startEditing() }
        urlMic = findViewById(R.id.url_mic)
        urlScan = findViewById(R.id.url_scan)
        urlClear = findViewById(R.id.url_clear)
        for (v in listOf<View>(urlMic, urlScan, urlClear)) Ui.pressable(v, Motion.PRESS_ICON, morph = false)
        videoBtn = findViewById(R.id.video_btn)
        tabsCount = findViewById(R.id.tabs_count)
        menuBtn = findViewById(R.id.menu_btn)
        homeBtn = findViewById(R.id.home_btn)
        tabsBtn = findViewById(R.id.tabs_btn)
        progress = findViewById(R.id.progress)
        // 3.0.12: rounded, with a gap before the rest of the way (ProgressLine), like Swift's other bars.
        ProgressLine.apply(progress)
        gestureLayer = findViewById(R.id.gesture_layer)
        gecko = findViewById(R.id.gecko)
        gestureLayer.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ -> fitPage(r - l, b - t) }
        home = findViewById(R.id.home)
        crashView = findViewById(R.id.crash_view)
        pageCover = findViewById(R.id.page_cover)
        suggestionsList = findViewById(R.id.suggestions)
        ptrIndicator = findViewById(R.id.ptr_indicator)
        // 3.2.5: "Back to the top" over long pages; not in full screen, on the new tab page, while typing or with the tabs open.
        pageTop = PageTop(findViewById(R.id.content), { current?.let { !it.showsHome && !it.crashed } == true && fullscreenTab == null && !editing && !switcherOpen },
            { if (bottomBar) toolbarShown else 0f }, { current?.session })
        hud = findViewById(R.id.hud)
        // As the player's own gesture readout.
        hud.typeface = Ui.MEDIUM
        findBar = findViewById(R.id.find_bar)
        findBarBox = findViewById(R.id.find_bar_box)
        findEdit = findViewById(R.id.find_edit)
        findCount = findViewById(R.id.find_count)
        // 3.0.12: the bottom of the screen rides with the keyboard (see applyBottomShift).
        BottomGlide(root) { applyBottomShift(it) }
        // Swift's own font on every Android (it takes the phone's place by itself only below Android 9).
        Ui.size(urlEdit, Ui.Type.BODY)
        Ui.size(findEdit, Ui.Type.BODY)
        Ui.size(vpnBadge, Ui.Type.SMALL)
        Ui.pressable(vpnBadge, Motion.PRESS_BUTTON)
        // 3.2.1: the tab count and the profile's letter in the medium weight, as Chrome's are. The letter is
        // part of the profile's round picture: like the tab count, it keeps its size whatever the phone's font size.
        tabsCount.typeface = Ui.medium(Ui.Type.CAPTION)
        profileChip.typeface = Ui.medium(Ui.Type.CAPTION)
        profileChip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, ToolbarButtons.AVATAR_LETTER_DP)
        // 3.2.1: the find box as the address pill: its icon in a 24 dp place (it was 20).
        ContextCompat.getDrawable(this, R.drawable.ic_find)?.mutate()?.let {
            val size = Ui.dp(this, Ui.ICON_IN_BOX)
            it.setBounds(0, 0, size, size)
            findEdit.setCompoundDrawablesRelative(it, null, null, null)
        }
        findBar.foreground = findLine
        // The crashed tab in the toolkit's look: an icon in a soft circle and the title style.
        findViewById<ImageView>(R.id.crash_icon).apply {
            val inset = Ui.dp(this@MainActivity, 18)
            background = Ui.circle(Ui.accentContainer(this@MainActivity))
            setImageDrawable(Ui.icon(this@MainActivity, R.drawable.ic_error, Ui.accent(this@MainActivity)))
            setPadding(inset, inset, inset, inset)
        }
        Ui.style(findViewById<TextView>(R.id.crash_title), Ui.Type.TITLE)
        // Drawn above the pull-to-refresh circle, without a shadow on the page.
        appBar.elevation = dp(8f)
        appBar.outlineProvider = null
        // 3.2.1: and its hairline and loading line with it.
        barEdge.elevation = appBar.elevation
        barEdge.outlineProvider = null
        com.swiftbrowser.vpn.Vpn.addListener(vpnListener)
        com.swiftbrowser.core.GoogleAccounts.addListener(accountListener)
        shownVpnState = com.swiftbrowser.vpn.Vpn.state
        updateVpnBadge()
        // The toolbar's buttons give the same small press as every button in the app.
        for (v in listOf<View>(homeBtn, tabsBtn, menuBtn, videoBtn, profileChip.parent as View)) Ui.pressable(v, Motion.PRESS_ICON)
        // 3.0.3: holding an icon-only button shows its name (the tab button keeps its own hold menu).
        for (v in listOf<View>(homeBtn, menuBtn, videoBtn)) {
            v.contentDescription?.let { androidx.appcompat.widget.TooltipCompat.setTooltipText(v, it) }
        }
        // 3.0.4: the address box and the find box keep one shape each, tinted in the bar's colours (paintBar).
        // 3.2.1: the address pill's is the bar's own (BarLayout), which also changes its corners.
        findEdit.background = findShape
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        // 3.2.5: a tab asked for by another app (without this run's key) is passed by (TabIntents).
        val tabId = TabIntents.tabOf(intent)
        TabIntents.clear(intent)
        if (tabId != Long.MIN_VALUE) {
            TabManager.tabs.firstOrNull { it.id == tabId }?.let { t ->
                switcherView?.close()
                if (t !== current) TabManager.select(t)
            }
            return
        }
        // 3.2.4: a button of Swift's own in Android's share sheet (Copy link, QR code, Open in incognito).
        if (ShareSheet.handle(this, intent)) return
        if (intent.action in SHORTCUTS && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            val action = intent.action
            intent.action = Intent.ACTION_MAIN
            stopEditing()
            // 3.2.3: with no tab open, the QR scanner and the VPN come over the empty tab grid (they open no tab).
            if (current != null || (action != ACTION_SCAN && action != ACTION_VPN)) switcherView?.close()
            ChromeMenu.dismiss()
            when (action) {
                ACTION_NEW_TAB -> TabManager.newTab(incognito = false)
                ACTION_INCOGNITO -> TabManager.newTab(incognito = true)
                // The widget's bar and the New tab tile (2.6): a new tab (or the empty one open), ready to type.
                ACTION_SEARCH -> {
                    val open = current
                    if (open == null || open.incognito || !open.isBlank) TabManager.newTab(incognito = false)
                    root.post { if (!isFinishing) startEditing() }
                }
                ACTION_SCAN -> root.post { if (!isFinishing) scanQr() }
                ACTION_VPN -> root.post { if (!isFinishing) showVpnSheet() }
            }
            return
        }
        intent.getStringExtra(EXTRA_OPEN_FILE)?.let { path ->
            intent.removeExtra(EXTRA_OPEN_FILE)
            // Only Swift's own downloads (another app could otherwise make Swift show its private files).
            // 3.4.0: and the pages it saved for offline.
            if (Downloads.all().none { it.filePath == path } && !com.swiftbrowser.offline.SavedPages.isSavedFile(path)) return
            openFileInTab(path)
            return
        }
        // 3.4.0: a saved page's own address, from the list of saved pages.
        intent.getStringExtra(EXTRA_OPEN_PAGE)?.let { page ->
            intent.removeExtra(EXTRA_OPEN_PAGE)
            if (UrlUtils.isHttp(page)) {
                stopEditing()
                switcherView?.close()
                TabManager.newTab(page, parent = openedFrom(), incognito = false)
            }
            return
        }
        val url = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { text ->
                Regex("https?://\\S+").find(text)?.value ?: UrlUtils.toUrlOrSearch(text)
            }
            Intent.ACTION_WEB_SEARCH -> intent.getStringExtra("query")?.let { UrlUtils.searchUrl(it) }
            // 3.2.1: text selected in another app, "Search with Swift" (SearchSelection): a search, or the
            // address when it is one. Not typed here: it only ever opens web pages.
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.let { UrlUtils.toUrlOrSearch(it.toString(), trusted = false) }
            // 3.2.1: a site's notification was tapped: its page hears of it, and the site's tab shows
            // (the site in a new tab when none has it open).
            com.swiftbrowser.engine.SiteNotifications.ACTION_TAP -> com.swiftbrowser.engine.SiteNotifications.tapped(intent)
            else -> null
        }
        // Other apps can send Swift only web addresses (not file:, content: or javascript: ones).
        if (!url.isNullOrBlank() && UrlUtils.isHttp(url)) {
            // 3.0: not again when Swift is opened from the recent apps (Android hands it the same link).
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
            stopEditing()
            switcherView?.close()
            // 3.0: a tab already showing exactly this address is shown instead of a new one (tabs piled
            // up); a new one closes when Back leaves its first page, and Android returns to that app.
            val open = TabManager.profileTabs().firstOrNull { TabRules.sameAddress(it.url, url) }
            if (open != null) {
                if (open !== current) TabManager.select(open)
                // 3.0.5: with the home page over it the link would seem to do nothing.
                if (open.homeShown) leaveHome(open)
            } else {
                TabManager.newTab(url, incognito = false).backTo = Tab.BACK_APP
            }
        }
    }

    // ------------------------------------------------------------------ toolbar & address bar

    private fun setupToolbar() {
        profileChip.setOnClickListener { Sheets.profiles(this) }
        tabsBtn.setOnClickListener { tabsTapped() }
        tabsBtn.setOnLongClickListener {
            tabButtonMenu()
            true
        }
        menuBtn.setOnClickListener {
            stopEditing()
            // 3.2.1: Chrome's menu, growing out of the button (it was a sheet of tiles from the bottom).
            AppMenu.show(this, menuBtn)
        }
        homeBtn.setOnClickListener { goHome() }
        videoBtn.setOnClickListener { current?.let { Sheets.videos(this, it) } }
        findViewById<View>(R.id.crash_reload).setOnClickListener {
            crashView.visibility = View.GONE
            current?.let { TabManager.revive(it) }
        }

        suggestionsList.layoutManager = LinearLayoutManager(this).apply { reverseLayout = bottomBar }
        suggestionsList.adapter = suggestionAdapter
        // Rows change at once while typing; only the search engine's late results move them (refreshSuggestions).
        suggestionsList.itemAnimator = null
        suggestionsList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard()
            }
        })

        // Start editing only on a real tap. (Android hands focus back to the only focusable
        // view when it is cleared, so focus changes alone can't be trusted.)
        root.isFocusableInTouchMode = true
        urlEdit.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> addressHeld = false
                // A hold opened the address menu instead.
                android.view.MotionEvent.ACTION_UP -> if (!editing && !addressHeld) startEditing()
            }
            false
        }
        // Whatever the keyboard's action key is called (Go, Search, Done, Enter), it searches.
        urlEdit.setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == KeyEvent.ACTION_DOWN) navigate(urlEdit.text.toString())
            true
        }
        urlEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                // Typed at the end, or typed over the part the completion added (it is selected).
                typedAtEnd = !completing && s != null && count > 0 && start + count == s.length &&
                    (count > before || start == completedAt)
                if (!completing) completedAt = -1
            }

            override fun afterTextChanged(s: Editable?) {
                if (!editing || completing) return
                updateUrlButtons()
                val typed = s?.toString() ?: ""
                if (typedAtEnd && s != null) complete(s)
                // The first row is what Go opens: the completed address when there is one.
                refreshSuggestions(typed, s?.toString() ?: typed)
            }
        })
        urlClear.setOnClickListener { urlEdit.setText("") }
        // Holding the address (not while typing): copy it, or paste an address and go.
        urlEdit.setOnLongClickListener {
            if (editing) return@setOnLongClickListener false
            addressHeld = true
            addressMenu()
            true
        }
        urlMic.setOnClickListener { voiceSearch() }
        urlScan.setOnClickListener { scanQr() }
        // 3.0.5: the bar's width changes as its buttons come and go: whether the address fades is looked at again.
        urlEdit.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (!editing && right - left != oldRight - oldLeft) Ui.fadeTextEnd(urlEdit, on = true)
        }
    }

    /** The address bar was held: letting go doesn't start typing. */
    private var addressHeld = false

    /** Sites the address completes to as it's typed (2.6), most visited first. */
    private var completionHosts: List<String> = emptyList()
    private var completing = false
    private var typedAtEnd = false

    /** Where the completion's added part starts, while it is there; -1 otherwise. */
    private var completedAt = -1

    private fun loadCompletions() {
        val pid = Profiles.currentId
        lifecycleScope.launch {
            completionHosts = withContext(Dispatchers.IO) {
                try {
                    val db = SwiftApp.db
                    // 3.2.8: sites opened a few times, or bookmarked; "m." doesn't count (SearchWords).
                    com.swiftbrowser.core.SearchWords.completions(db.visitedUrls(pid, 400), db.bookmarks(pid).map { it.url })
                } catch (e: Exception) {
                    emptyList()
                }
            }
        }
    }

    /**
     * Typing "you" completes it to "youtube.com" (2.6), the added part selected: Go opens the site,
     * typing on replaces it, and backspace takes it away. Not while the keyboard is still composing a word.
     */
    private fun complete(s: Editable) {
        val typed = s.toString()
        if (typed.length < 2 || typed.any { it == ' ' || it == '/' || it == ':' || it == '?' }) return
        if (android.view.inputmethod.BaseInputConnection.getComposingSpanStart(s) != -1) return
        if (urlEdit.selectionStart != typed.length || urlEdit.selectionEnd != typed.length) return
        val lower = typed.lowercase()
        val host = completionHosts.firstOrNull { it.length > lower.length && it.startsWith(lower) } ?: return
        completing = true
        try {
            s.append(host.substring(typed.length))
            urlEdit.setSelection(typed.length, s.length)
            completedAt = typed.length
        } finally {
            completing = false
        }
    }

    private fun addressMenu() {
        val tab = current ?: return
        Haptics.hold(urlBox)
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = try {
            cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        } catch (_: Exception) {
            null
        }?.takeIf { it.isNotEmpty() && it.length < 2000 }
        // Reader view's own addresses aren't ones to copy or share.
        val page = !tab.showsHome && !tab.isBlank && !Helper.isReaderUrl(tab.url)
        val actions = ArrayList<Sheets.Action>()
        if (clip != null) {
            // 3.0: copied text only goes to web pages; "javascript:", "data:" or "file:" text is searched for.
            val isAddress = UrlUtils.addressOf(clip, trusted = false) != null
            actions += Sheets.Action(if (isAddress) R.drawable.ic_open_new else R.drawable.ic_search, if (isAddress) "Paste and go" else "Paste and search", primary = true) { navigate(clip, trusted = false) }
        }
        if (page) {
            actions += Sheets.Action(R.drawable.ic_copy, "Copy", primary = true) { copy(tab.url) }
            actions += Sheets.Action(R.drawable.ic_share, "Share", primary = true) { share(tab.url) }
        }
        actions += Sheets.Action(R.drawable.ic_edit, if (page) "Edit" else "Type", primary = true) { startEditing() }
        Sheets.actions(
            this,
            if (page) tab.displayTitle else if (clip != null) "Copied text" else null,
            if (page) UrlUtils.siteName(tab.url) else clip?.take(80),
            actions,
            icon = if (page) com.swiftbrowser.core.Favicons.cached(tab.url) else null,
            fullAddress = if (page) tab.url else clip,
        )
    }

    fun startEditing(fromHomeSearch: Boolean = false) {
        if (fullscreenTab != null) return
        val wasEditing = editing
        editing = true
        pageTop?.hide()
        // 3.0.4: typing goes with Swift's own colours (the suggestions below are in them), not a website's.
        updateBarColours(animate = true)
        showToolbar()
        // 3.0.4: the group strip makes way for the suggestions (its room stays: the page doesn't move).
        showGroupStrip()
        // 3.2.1: the pill is seen growing into the box unless it was hidden (over the new tab page) or
        // comes sliding from that page's own search box.
        if (!wasEditing) setToolbarEditing(true, morph = urlBox.visibility == View.VISIBLE && !fromHomeSearch)
        val tab = current
        // 3.2.1: as in Chrome, the box opens empty on a page, whose address its card under the box offers
        // (share, copy, edit); the words of a search are still there to change, as before.
        val text = if (tab == null || tab.isBlank || tab.homeShown) "" else UrlUtils.searchQuery(tab.url).orEmpty()
        urlBox.visibility = View.VISIBLE
        // 3.0.8: never half faded in (it may have been coming in as the home page scrolled).
        urlBox.alpha = 1f
        // 3.0.5: the whole address plainly while typing: no fading at its end.
        Ui.fadeTextEnd(urlEdit, on = false)
        completing = true
        urlEdit.setText(text)
        completing = false
        urlEdit.selectAll()
        if (!wasEditing) loadCompletions()
        setUrlIcon(com.swiftbrowser.core.SearchEngine.current.icon)
        if (!wasEditing) showSuggestionsList()
        suggestionsList.visibility = View.VISIBLE
        updateUrlButtons()
        if (!urlEdit.hasFocus()) urlEdit.requestFocus()
        showKeyboard(urlEdit)
        refreshSuggestions("")
        // 3.4.0: the way to the search engine is open before the first letter (not in incognito, nor with Data saver).
        if (!wasEditing && prefs.searchSuggestions && tab?.incognito != true && !com.swiftbrowser.engine.DataSaver.active) {
            lifecycleScope.launch(Dispatchers.IO) { Suggestions.connect() }
        }
        if (fromHomeSearch && !wasEditing && home.visibility == View.VISIBLE) slideSearchIntoBar()
    }

    /**
     * The home page's search box moves into the address bar: the bar starts where the box is and
     * slides to its place, while the box fades away. Only views of the app move (no page drawing).
     */
    private fun slideSearchIntoBar() {
        val box = home.searchBox
        val from = IntArray(2)
        val to = IntArray(2)
        box.getLocationOnScreen(from)
        urlBox.getLocationOnScreen(to)
        val dy = (from[1] + box.height / 2f) - (to[1] + urlBox.height / 2f)
        if (abs(dy) < dp(8f)) return
        // The bar is drawn outside the toolbar while it travels.
        toolbar.clipChildren = false
        (appBar as android.view.ViewGroup).clipChildren = false
        urlBox.animate().cancel()
        urlBox.translationY = dy
        Motion.anim(urlBox, Motion.PAGE_MS, Motion.page).translationY(0f).withEndAction {
            toolbar.clipChildren = true
            (appBar as android.view.ViewGroup).clipChildren = true
        }.start()
        box.animate().cancel()
        Motion.anim(box, Motion.PAGE_MS, Motion.page).alpha(0f).translationY(-dy / 3f).start()
    }

    /** The home page's search box comes back (Back from typing on the home page). */
    private fun restoreHomeSearch() {
        val box = home.searchBox
        if (box.alpha == 1f && box.translationY == 0f) return
        box.animate().cancel()
        Motion.anim(box, Motion.PAGE_MS, Motion.page).alpha(1f).translationY(0f).start()
    }

    /**
     * While typing, the address takes the whole toolbar: the buttons around it fade away and the
     * field widens, and they come back after. A short animation of the toolbar's own views.
     * 3.2.1: Chrome's: the pill grows into the box while the buttons fade and move aside, and back
     * (BarLayout.setTyping; [morph]: the pill is seen doing it). No loading line while typing.
     */
    private fun setToolbarEditing(on: Boolean, morph: Boolean = true) {
        toolbar.setTyping(on, animate = appBar.isShown, morph = morph)
        if (on) updateProgress() else refreshToolbarNow()
    }

    /**
     * 3.2.1: the suggestions fade in as Chrome's do, in the time the pill takes to grow into the box
     * (they only fade: where they are is the keyboard's to move over a bar at the bottom, see
     * [applyBottomShift]).
     */
    private fun showSuggestionsList() {
        // From their start each time (the open page's card is first), not where the list was left.
        suggestionsList.scrollToPosition(0)
        suggestionsList.animate().cancel()
        suggestionsList.alpha = 0f
        Motion.anim(suggestionsList, BarMotion.FOCUS_MS, BarMotion.focus).alpha(1f).withLayer().start()
    }

    fun stopEditing() {
        if (!editing) return
        editing = false
        // 3.2.4: the next typing starts with no suggestions of the last one.
        engineShown = emptyList()
        engineShownFor = ""
        redrawSuggestions = null
        // 3.0.4: back to the website's colour, if it has one.
        updateBarColours(animate = true)
        showGroupStrip()
        // 3.2.1: over the new tab page the pill goes out of sight at once (updateHome, below): only the buttons come back.
        setToolbarEditing(false, morph = current?.let { !it.showsHome || home.searchAway } ?: true)
        urlBox.animate().cancel()
        urlBox.translationY = 0f
        suggestJob?.cancel()
        // 3.2.1: in the time the box takes to shrink back.
        if (suggestionsList.visibility == View.VISIBLE) Motion.fadeOut(suggestionsList, toDy = 0, duration = BarMotion.FOCUS_MS)
        restoreHomeSearch()
        updateUrlButtons()
        hideKeyboard()
        if (!gecko.requestFocus()) root.requestFocus()
        shownUrlText = null
        shownUrlIcon = 0
        current?.let { updateHome(it) }
        updateUrlBar()
    }

    /**
     * The box's own buttons: voice search and the QR scanner while it is empty, the cross to clear it
     * while it isn't; none on a page. 3.2.1: the one coming pops in, the ones leaving go at once (they
     * share their place, and the pill is on its way back to its size).
     */
    private fun updateUrlButtons() {
        updateVpnBadge()
        val empty = urlEdit.text.isNullOrEmpty()
        showSlot(urlClear, editing && !empty)
        showSlot(urlMic, editing && empty)
        showSlot(urlScan, editing && empty)
    }

    /** [trusted]: typed into the address bar (see UrlUtils.toUrlOrSearch). */
    private fun navigate(text: String, trusted: Boolean = true) {
        val url = UrlUtils.toUrlOrSearch(text, trusted)
        if (url.isBlank()) return
        stopEditing()
        openInCurrent(url)
    }

    /** A file Swift saved (a page as PDF): the engine shows it. */
    fun openFileInTab(path: String) {
        stopEditing()
        switcherView?.close()
        TabManager.newTab(android.net.Uri.fromFile(java.io.File(path)).toString(), parent = openedFrom(), incognito = false)
    }

    /** 3.4.0: the tab a file or a saved page was opened from: Back closes it and shows that tab, instead of leaving Swift. */
    private fun openedFrom(): com.swiftbrowser.tabs.Tab? = current?.takeIf { !it.incognito }

    override fun showMessage(text: String, action: String?, long: Boolean, urgent: Boolean, onAction: (() -> Unit)?) =
        snack(text, action, long, urgent, onAction)

    fun openInCurrent(url: String) {
        val tab = current
        if (tab == null) {
            TabManager.newTab(url)
            return
        }
        TabManager.load(tab, url)
        gecko.requestFocus()
    }

    fun voiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search")
        if (intent.resolveActivity(packageManager) == null) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Voice search isn't available")
                .setMessage("Voice search uses Google's speech recognition, which comes with the Google app. Install or enable the Google app on your phone to use it.")
                .setPositiveButton(android.R.string.ok, null)
                .showImmersive()
            return
        }
        try {
            voiceLauncher.launch(intent)
        } catch (e: Exception) {
            snack("Couldn't start voice search")
        }
    }

    private fun refreshSuggestions(text: String, full: String = text) {
        suggestJob?.cancel()
        val pid = Profiles.currentId
        // 3.0: what's typed in an incognito tab never goes to the search engine, nor a web address
        // being typed or pasted (it can say where you are, and who: links carry sign-in codes).
        val google = prefs.searchSuggestions && current?.incognito != true && !UrlUtils.looksLikeAddress(text)
        // 3.4.0: asked at once, at every letter, next to the lookups below (it waited for them and for a
        // pause in typing, and the next letter threw the answer away: none came until the typing stopped).
        val key = if (google && text.isNotBlank()) Suggestions.engineKey(text) else null
        redrawSuggestions = null
        if (key != null) askEngine(text, key)
        suggestJob = lifecycleScope.launch {
            // 3.2.3: no row repeating what is typed (it read as an echo under the address bar): Enter
            // goes to it, or searches it, straight from the bar.
            val head = ArrayList<Suggestion>()
            if (text.isBlank()) copiedLink()?.let { head += Suggestion(Suggestion.Kind.CLIPBOARD, "Link you copied", it) }
            val tabs = openTabMatches(text)
            val local = withContext(suggestThread) { Suggestions.local(pid, text) }
                .filter { s -> tabs.none { it.url == s.url } && !(s.kind == Suggestion.Kind.HISTORY && s.url in removedSuggestions) }
            // 3.2.1: before anything is typed, as in Chrome: the open page's card, and the most visited
            // sites in a row (the home page's shortcuts: not over the home page, which shows them itself,
            // nor in incognito, where it has none).
            val page = if (text.isBlank()) pageCard() else null
            val tiles = if (text.isBlank() && current?.let { !it.incognito && !it.showsHome } == true) {
                val hidden = prefs.hiddenTiles
                withContext(suggestThread) { runCatching { TopSites.load(SwiftApp.db, pid, hidden) }.getOrDefault(emptyList()) }
            } else {
                emptyList()
            }
            fun groups(fromEngine: List<Suggestion>) = listOf(
                SuggestionAdapter.Group(null, head),
                SuggestionAdapter.Group("Search suggestions", fromEngine),
                SuggestionAdapter.Group("Open tabs", tabs),
                SuggestionAdapter.Group("Bookmarks", local.filter { it.kind == Suggestion.Kind.BOOKMARK }),
                SuggestionAdapter.Group(if (text.isBlank()) "Recent sites" else "History", local.filter { it.kind == Suggestion.Kind.HISTORY }),
            )
            fun rows(words: List<String>) = words.map { Suggestion(Suggestion.Kind.SEARCH, it, UrlUtils.searchUrl(it)) }
            // 3.4.0: the best of what the engine has said so far (SearchSuggest.now), again as each answer
            // comes; in place at once, as Chrome's (they faded in and slid at every letter).
            fun engineNow() = if (key == null) emptyList() else SearchSuggest.now(text, key in asking, engineShown, engineShownFor) { typed ->
                SearchSuggest.cached(Suggestions.engineKey(typed))
            }
            fun show(words: List<String>) {
                engineShown = words
                engineShownFor = text
                suggestionAdapter.show(groups(rows(words)), text, page, tiles)
            }
            show(engineNow())
            redrawSuggestions = {
                val words = engineNow()
                if (words != engineShown) show(words)
            }
        }
    }

    /**
     * 3.4.0: asks the engine for the suggestions of [text] ([key]) unless it did already. The answer is
     * kept and shown whatever was typed meanwhile, as far as it still fits (SearchSuggest.now).
     */
    private fun askEngine(text: String, key: String) {
        if (SearchSuggest.cached(key) != null || !asking.add(key)) return
        lifecycleScope.launch {
            try {
                SearchSuggest.remember(key, withContext(Dispatchers.IO) { Suggestions.fromEngine(text) })
            } finally {
                asking.remove(key)
            }
            if (editing) redrawSuggestions?.invoke()
        }
    }

    /** 3.2.1: the page that is open, for its card over the suggestions; null over the home page and on Swift's own pages. */
    private fun pageCard(): SuggestionAdapter.Page? {
        val tab = current ?: return null
        val url = tab.url
        if (tab.showsHome || tab.isBlank || !UrlUtils.isHttp(url) || Helper.isReaderUrl(url) || AdBlock.isBlockedPage(url)) return null
        return SuggestionAdapter.Page(tab.displayTitle, UrlUtils.siteName(url) + AddressText.rest(url), url)
    }

    /** 3.2.1: the buttons of the open page's card: share it, copy its address, or put the address in the box to change it. */
    private fun onPageCard(action: SuggestionAdapter.PageAction, page: SuggestionAdapter.Page) {
        when (action) {
            SuggestionAdapter.PageAction.SHARE -> {
                stopEditing()
                share(page.url)
            }
            SuggestionAdapter.PageAction.COPY -> copy(page.url)
            SuggestionAdapter.PageAction.EDIT -> {
                urlEdit.setText(page.url)
                urlEdit.setSelection(urlEdit.text.length)
                showKeyboard(urlEdit)
            }
        }
    }

    /** A web address on the clipboard (not the page that is open), offered when the address bar opens. */
    private fun copiedLink(): String? {
        val text = com.swiftbrowser.core.CopiedLink.read(this) ?: return null
        if (text.isEmpty() || text.length > 2000 || text.contains(' ') || text.contains('\n')) return null
        val url = when {
            UrlUtils.isHttp(text) -> text
            BARE_ADDRESS.matches(text) -> "https://$text"
            else -> return null
        }
        return url.takeIf { it != current?.url }
    }

    /**
     * Open tabs (other than this one) whose title or address has the typed words: "Switch to tab".
     * 3.0: a page open in two tabs is offered once, and not when it's the page of this tab.
     */
    private fun openTabMatches(text: String): List<Suggestion> {
        val q = text.trim()
        if (q.length < 2) return emptyList()
        val here = current
        val herePage = here?.url?.let { UrlUtils.stripFragment(it) }
        // 3.2.8: this profile's tabs only, as the tab grid (another's opened its page with its sign-ins).
        return (if (here?.incognito == true) TabManager.incognitoTabs() else TabManager.profileTabs()).asSequence()
            .filter { it !== here && !it.isBlank }
            .filter { com.swiftbrowser.core.SearchWords.found(q, it.displayTitle, it.url) }
            .filter { UrlUtils.stripFragment(it.url) != herePage }
            .distinctBy { UrlUtils.stripFragment(it.url) }
            .take(3)
            .map { Suggestion(Suggestion.Kind.TAB, it.displayTitle, it.url, it.id) }
            .toList()
    }

    /** 3.2.8: pages taken out of the suggestions, until the history has let go of them (or Undo). */
    private val removedSuggestions = HashSet<String>()

    /** 3.2.8: what is typed in the address box, without the part Swift completed. */
    private fun typedText(): String = urlEdit.text.toString().let { if (completedAt in 0..it.length) it.substring(0, completedAt) else it }

    /** 3.2.8: a suggestion from the history was held: it leaves the history, with Undo. */
    private fun removeSuggestion(s: Suggestion) {
        val pid = Profiles.currentId
        Haptics.hold(urlBox)
        // Before anything is typed, one row stands for all of a site's pages: asked first.
        val host = UrlUtils.host(s.url)
        if (typedText().isBlank() && host != null) {
            Dialogs.confirm(this, "Remove ${UrlUtils.siteName(s.url)}?", "All its pages leave your history. You stay signed in.", "Remove", danger = true) {
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { runCatching { SwiftApp.db.deleteHistoryOfHost(pid, host) } }
                    if (editing) refreshSuggestions(typedText())
                }
            }
            return
        }
        removedSuggestions += s.url
        val again = { if (editing) refreshSuggestions(typedText()) }
        again()
        undoSnack("Removed from your history", undo = {
            removedSuggestions -= s.url
            again()
        }, commit = {
            TabManager.io.execute {
                try {
                    SwiftApp.db.deleteHistoryUrl(pid, s.url)
                } catch (e: Exception) {
                    L.w("Couldn't remove a page from the history", e)
                }
                handler.post { removedSuggestions -= s.url }
            }
        })
    }

    /** The arrow on a suggestion: it goes into the address box to keep typing. */
    private fun fillSuggestion(s: Suggestion) {
        val t = if (s.kind == Suggestion.Kind.SEARCH || s.kind == Suggestion.Kind.GO) s.title else s.url
        urlEdit.setText(t)
        urlEdit.setSelection(urlEdit.text.length)
    }

    private fun onSuggestion(s: Suggestion) {
        stopEditing()
        if (s.kind == Suggestion.Kind.TAB) {
            TabManager.tabs.firstOrNull { it.id == s.tabId }?.let {
                TabManager.select(it)
                return
            }
        }
        openInCurrent(s.url)
    }

    private fun updateUrlBar() {
        if (editing) return
        val tab = current
        // 3.0.8: over the home page the bar stands in for its search box: the search hint and engine,
        // not the address of the page under it.
        val onHome = tab?.showsHome == true
        val url = if (onHome) null else tab?.url
        val query = UrlUtils.searchQuery(url)
        val reader = Helper.isReaderUrl(url)
        val saved = url?.startsWith("file://") == true
        val blocked = AdBlock.isBlockedPage(url)
        val page = tab != null && !onHome && !tab.isBlank && query == null && !reader && !saved && !blocked
        val site = when {
            blocked -> "Page blocked · " + UrlUtils.siteName(AdBlock.blockedPageTarget(url))
            // 3.2.5: the article's site, not the title its page chose (that could name any site).
            reader -> "Reader view" + UrlUtils.siteName(com.swiftbrowser.media.HelperRules.readerArticle(url)).let { if (it.isEmpty()) "" else " · $it" }
            // 3.4.0: a page saved for offline: its site, and when it was saved.
            saved -> savedPageLabel(url) ?: ("Saved page · " +
                Uri.decode(url.orEmpty().substringAfterLast('/')).removeSuffix(".pdf"))
            // While reading, just the site (the whole address shows when the bar is tapped).
            // 3.0: a site name too long for the bar shows its end, where it says whose site it is.
            else -> query ?: UrlUtils.siteName(url).let { if (UrlUtils.isHttp(url)) fitSiteName(it) else it }
        }
        // 3.2.1: as Chrome writes a page's address: after the site's name the rest of it, in the bar's
        // softer colour, running out of the pill's end. Not after a name that had to be shortened.
        val rest = if (page && UrlUtils.isHttp(url) && site == UrlUtils.siteName(url)) AddressText.rest(url) else ""
        val text = site + rest
        if (text != shownUrlText) {
            shownUrlText = text
            val shown: CharSequence = if (rest.isEmpty()) text else android.text.SpannableString(text).apply {
                setSpan(restInk, site.length, text.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            urlEdit.setText(shown)
            // 3.0.5: text too long for the bar fades out at its end (its own check; nothing changes while it fits).
            Ui.fadeTextEnd(urlEdit, on = true)
        }
        val icon = when {
            blocked -> R.drawable.ic_shield
            reader -> R.drawable.ic_reader
            saved -> R.drawable.ic_offline
            // 3.0: with search words, the logo of the engine whose page it is.
            !page -> (com.swiftbrowser.core.SearchEngine.ofResults(url)?.takeIf { query != null } ?: com.swiftbrowser.core.SearchEngine.current).icon
            // Only a site opened over plain http gets the warning (an https page that failed to
            // load isn't "not secure").
            UrlUtils.scheme(url) == "http" -> R.drawable.ic_not_secure
            // 3.2.1: Chrome's mark of a page's own controls (two sliders), where the site's own icon or a
            // globe was; what a tap opens is the same (the site's settings).
            UrlUtils.scheme(url) == "https" -> R.drawable.ic_tune
            else -> R.drawable.ic_globe
        }
        urlIcon.contentDescription = if (icon == R.drawable.ic_not_secure) "Not secure. Site settings" else if (page) "Site settings" else null
        if (icon != shownUrlIcon) setUrlIcon(icon)
    }

    /** 3.4.0: "Saved 28 Dec · bbc.com" over a page saved for offline; null for any other file. */
    private fun savedPageLabel(url: String?): String? {
        if (!com.swiftbrowser.offline.SavedPages.isSavedUrl(url)) return null
        val page = com.swiftbrowser.offline.SavedPages.byUrl(url) ?: return "Saved page"
        return "Saved ${savedDates.text(page.time)} · ${UrlUtils.siteName(page.url)}"
    }

    private val savedDates by lazy { ShortDates(this) }

    /** 3.2.1: the softer colour of the rest of the address after the site's name; it follows the bar's colours ([paintRest]). */
    private val restInk by lazy { InkSpan(color(R.color.text_secondary)) }

    /** 3.2.1: the rest of the address in [colour], the bar's softer one: also each step while the bar's colours change. */
    private fun paintRest(colour: Int) {
        if (restInk.colour == colour) return
        restInk.colour = colour
        // Put on the same text again, so the text is drawn anew in it.
        val text = urlEdit.text ?: return
        val start = text.getSpanStart(restInk)
        if (start >= 0) text.setSpan(restInk, start, text.getSpanEnd(restInk), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    /** The text box's width the site name was last fitted to (3.0); 0 until it's laid out. */
    private var urlFitWidth = 0
    private var urlFitWatched = false

    /**
     * 3.0: [site] as it fits the address bar: "…" and its end when it's too long, so
     * "accounts.google.com.verify-session.example.net" can't hide its real owner past the edge.
     */
    private fun fitSiteName(site: String): String {
        if (!urlFitWatched) {
            urlFitWatched = true
            // The bar narrows and widens as its buttons come and go (typing, the tab grid, turning
            // the phone): the name is fitted again to the width it ends up with.
            urlEdit.addOnLayoutChangeListener { v, left, _, right, _, _, _, _, _ ->
                val width = right - left - urlEdit.totalPaddingLeft - urlEdit.totalPaddingRight
                if (width == urlFitWidth) return@addOnLayoutChangeListener
                urlFitWidth = width
                // 3.2.1: only a name that comes out differently is set again (the pill's width changes
                // at every step of its way back from the box).
                if (!editing) v.post { updateUrlBar() }
            }
        }
        val width = urlFitWidth.takeIf { it > 0 } ?: (urlEdit.width - urlEdit.totalPaddingLeft - urlEdit.totalPaddingRight)
        if (width <= 0) return site
        // Measured once per site and width (the bar is updated many times while a page loads).
        lastFit?.let { (s, w, fitted) -> if (s == site && w == width) return fitted }
        val paint = urlEdit.paint
        return UrlUtils.hostEnd(site) { paint.measureText(it) <= width }.also { lastFit = Triple(site, width, it) }
    }

    private var lastFit: Triple<String, Int, String>? = null

    private fun setUrlIcon(res: Int) {
        val changed = res != shownUrlIcon
        shownUrlIcon = res
        urlIcon.setImageResource(res)
        urlIcon.imageTintList = urlIconTint(res)
        updateNotSecureBacking()
        if (changed) fadeInUrlIcon()
    }

    /** The address's icon changed: it comes in with a short fade (a security mark doesn't spin, see [Motion.swapIcon]). */
    private fun fadeInUrlIcon() {
        if (!urlIcon.isShown) return
        urlIcon.animate().cancel()
        urlIcon.alpha = 0f
        Motion.anim(urlIcon, Motion.ICON, Motion.enter).alpha(1f).start()
    }

    /** Whether the open lock has its circle behind it now. */
    private var notSecureBacked = false

    /** On Swift's own bar the open lock sits on a soft red circle, as "VPN off" does; on a website's colour it stays in the bar's red. */
    private fun updateNotSecureBacking() {
        val backed = shownUrlIcon == R.drawable.ic_not_secure && barShown?.site != true
        if (backed == notSecureBacked) return
        notSecureBacked = backed
        urlIcon.background = if (backed) Ui.circle(color(R.color.danger_container)) else null
    }

    /** The address's icon [res] in the bar's colours (3.0.4: a website's too); a search engine's logo as it is. */
    private fun urlIconTint(res: Int): ColorStateList? = when {
        com.swiftbrowser.core.SearchEngine.isLogo(res) -> null
        res == R.drawable.ic_not_secure && barShown?.site != true -> ColorStateList.valueOf(color(R.color.on_danger_container))
        res == R.drawable.ic_not_secure -> ColorStateList.valueOf(barShown?.danger ?: Ui.danger(this))
        else -> ColorStateList.valueOf(iconColor())
    }

    /** The tab whose loading the bar shows, and whether it is gliding to the end before fading. */
    private var progressTab: Tab? = null
    private var progressEnding = false
    private var progressAnim: android.animation.ObjectAnimator? = null

    /**
     * The loading bar glides forward instead of jumping, and when the page is done it runs to the
     * end and fades. Switching tabs or opening the home page hides it at once. 3.2.1: so does typing
     * an address (the line would lie over the suggestions).
     */
    private fun updateProgress() {
        val tab = current
        val show = tab != null && tab.loading && fullscreenTab == null && !tab.showsHome && !editing
        if (!show) {
            val finished = tab != null && tab === progressTab && !tab.loading && fullscreenTab == null && !tab.showsHome
            progressTab = null
            if (progress.visibility != View.VISIBLE || progressEnding) return
            if (finished) {
                progressEnding = true
                // 3.0.12: the whole way (1000 of 1000; it said 100, a tenth, so the line faded wherever it was).
                glideProgress(1000, 160)
                progress.animate().alpha(0f).setStartDelay(160).setDuration(Motion.NORMAL).withEndAction { resetProgress() }.start()
            } else {
                resetProgress()
            }
            return
        }
        if (tab !== progressTab || progressEnding) {
            // A new load (or another tab): start from the beginning.
            resetProgress()
            progressTab = tab
            progress.visibility = View.VISIBLE
        }
        glideProgress(tab!!.progress.coerceIn(5, 100) * 10, 260)
    }

    private fun glideProgress(target: Int, ms: Long) {
        if (target <= progress.progress && target != 1000) return
        progressAnim?.cancel()
        // While the page loads, the bar is set at once (2.6): gliding redrew the window every frame
        // while the phone was busiest. Only its run to the end glides.
        if (target < 1000) {
            progress.progress = target
            return
        }
        progressAnim = android.animation.ObjectAnimator.ofInt(progress, "progress", progress.progress, target).apply {
            duration = ms
            interpolator = Motion.standard
            start()
        }
    }

    private fun resetProgress() {
        progressAnim?.cancel()
        progress.animate().cancel()
        progressEnding = false
        progress.visibility = View.INVISIBLE
        progress.alpha = 1f
        progress.progress = 0
    }

    private fun updateProfileChip() {
        home.updateProfile()
        val p = Profiles.current()
        // Read before a photo first replaces it.
        val circle = chipCircle
        // The Google account's photo when the profile is signed in (3.0), otherwise its coloured letter.
        val photo = com.swiftbrowser.core.GoogleAccounts.picture(this, p.id)
        if (photo != null) {
            profileChip.text = ""
            profileChip.backgroundTintList = null
            // 3.2.1: drawn at 24 dp in the middle of the button's place (52 x 56 dp), like its circle (bg_profile_chip).
            val side = dp((ToolbarButtons.WIDE_DP - ToolbarButtons.AVATAR_DP) / 2)
            val above = dp((Ui.BAR_HEIGHT - ToolbarButtons.AVATAR_DP) / 2)
            profileChip.background = android.graphics.drawable.InsetDrawable(photo, side, above, side, above)
        } else {
            profileChip.text = Profiles.initial(p)
            if (profileChip.background !== circle) profileChip.background = circle
            profileChip.backgroundTintList = ColorStateList.valueOf(p.color)
        }
        val account = com.swiftbrowser.core.GoogleAccounts.get(p.id)
        profileChip.contentDescription = "Profile: ${p.name}" + (account?.let { ", signed in as ${it.email}" } ?: "")
    }

    /** The profile button's own circle, kept while a Google photo takes its place (3.0). */
    private val chipCircle by lazy { profileChip.background }

    /** Incognito tabs get a dark toolbar whatever the theme, like in Chrome. */
    private fun applyIncognitoStyle(incognito: Boolean) {
        if (styledIncognito == incognito) return
        styledIncognito = incognito
        // 3.0: the keyboard learns nothing typed in incognito: no suggestions, nothing for its
        // dictionary or history (Gboard and others honour this on Android 7 too).
        for (field in listOf(urlEdit, findEdit)) {
            val options = field.imeOptions and android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING.inv()
            field.imeOptions = if (incognito) options or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING else options
            val type = field.inputType and android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS.inv()
            field.inputType = if (incognito) type or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS else type
        }
        // The suggestions in the same colours (2.6). 3.0.4: the bar's, the find bar's and the status
        // bar's go with the bar's colours (updateBarColours): incognito's, Swift's or a website's.
        // 3.2.1: Chrome's colour behind the suggestions' cards (SuggestLook).
        suggestionsList.setBackgroundColor(SuggestLook.of(this, incognito).behind)
        suggestionAdapter.incognito = incognito
        styledTabCount = null
        profileChip.visibility = if (incognito) View.GONE else View.VISIBLE
        incognitoIcon.visibility = if (incognito) View.VISIBLE else View.GONE
        shownUrlIcon = 0
        bookmarkShownFor = null
        // 3.2.1: no New tab button in incognito, as in Chrome.
        showBarButtons()
        updateBarColours(animate = true)
        styleTabCount()
        updateToolbarExtras()
    }

    /**
     * The bar's icons, in its colours as they are now (3.0.4: a website's too). 3.2.1: in the colour of
     * its text, as Chrome's are (they were in the softer one, which hints and the rest of an address keep).
     */
    private fun iconColor(): Int =
        barShown?.text ?: color(if (current?.incognito == true) R.color.incognito_text else R.color.text_primary)

    /** 3.0.4: the accent's bits on the bar (a filled star, the VPN on, the loading line), readable on its colour. */
    private fun barAccent(): Int = barShown?.accent ?: Ui.accent(this)

    // 3.0.11: incognito pages may always appear in screenshots and recent apps (it was a setting, off at
    // first), so the browser's screen no longer keeps itself out of them.

    // ------------------------------------------------------------------ 3.0.4: the bar's colours

    /** The colours the bar shows now (on their way to new ones while they change). */
    private var barShown: BarColours? = null

    /** What the bar's colours were last worked out from: the same again changes nothing. */
    private var barKey: Any? = null
    private var barAnim: ValueAnimator? = null

    /** Whether the status bar's icons are dark (on a light colour), as last set. */
    private var statusIconsDark: Boolean? = null

    /** The find box's shape, tinted in the bar's colours (3.2.1: the address pill's is the bar's own, BarLayout.setPillColour). */
    private val findShape by lazy { ContextCompat.getDrawable(this, R.drawable.bg_url)!!.mutate() }

    /** 3.2.1: whether the bar's colours were last worked out for typing an address: a change of that moves with the box ([BarMotion]). */
    private var barTyping = false

    private val findButtons by lazy { listOf<ImageView>(findViewById(R.id.find_prev), findViewById(R.id.find_next), findViewById(R.id.find_close)) }

    /** The find bar's top hairline, in the bar's colours (its foreground). */
    private val findLine by lazy {
        android.graphics.drawable.GradientDrawable().apply { setSize(-1, Ui.dp(this@MainActivity, 1).coerceAtMost(2)) }
    }

    /** Whether the bar's buttons have a dark bar's ripple; null until first painted. */
    private var barRippleDark: Boolean? = null

    /** Light ripples on a dark bar, also in the light look (a website's dark colour, incognito): only when that changes. */
    private fun paintBarRipples(dark: Boolean) {
        barRippleDark = dark
        val tint = if (dark) Ui.RIPPLE_ON_DARK else null
        val buttons = listOf<View>(menuBtn, homeBtn, tabsBtn, videoBtn, urlMic, urlScan, urlClear) + findButtons + extraButtons.values
        for (b in buttons) b.background = Ui.rippleBorderless(this, tint)
    }

    /**
     * The website's colour for the bar now (its theme-color, fit for the bar: BarTones.forBar), or null
     * for Swift's own: not in incognito, while typing an address or in full screen, nor on Swift's own
     * pages (the home page, reader view, documents, saved pages, the crash view; an error page says no
     * colour, see TabDelegates.onPageStop). 3.0.11: always on (no longer a setting).
     */
    private fun siteColourFor(tab: Tab?): Int? {
        if (tab == null || tab.incognito || editing || fullscreenTab != null) return null
        if (tab.showsHome || tab.crashed || !UrlUtils.isHttp(tab.url)) return null
        val c = tab.siteColour ?: return null
        return BarTones.forBar(c, color(R.color.toolbar_bg), Palette.isNight(this))
    }

    /** The bar's colours for [tab], with the website's colour [site] (null: Swift's own, or incognito's). */
    private fun barColoursFor(tab: Tab?, site: Int?): BarColours {
        val incognito = tab?.incognito == true
        val accent = Ui.accent(this)
        val danger = Ui.danger(this)
        if (site != null) return BarColours.forSite(site, accent, danger)
        pictureBarInk(tab)?.let { return BarColours.overPicture(it, color(R.color.surface_alt), danger) }
        // 3.2.1: while an address is typed, Chrome's: the box on the colour behind the suggestions, and
        // no line under the bar (in incognito, incognito's own two greys: SuggestLook).
        if (editing) {
            val look = SuggestLook.of(this, incognito)
            return BarColours.plain(look.behind, look.card, look.text, look.soft, BarTones.onBar(accent, look.behind, look.text), danger)
        }
        if (incognito) {
            // 3.2.1: the accent's bits in incognito's light text where the accent itself would hardly show on its dark bar.
            val bar = color(R.color.incognito_toolbar)
            val text = color(R.color.incognito_text)
            return BarColours(bar, color(R.color.incognito_url), text, color(R.color.incognito_hint), color(R.color.incognito_url), BarTones.onBar(accent, bar, text), danger)
        }
        // 3.2.1: over the new tab page the bar is part of the page, as in Chrome: the page's colour and no
        // line; the pill (there once the page's own search box has scrolled away) in that box's colour.
        if (tab?.showsHome == true && !tab.crashed) {
            return BarColours.plain(color(R.color.home_bg), color(R.color.home_search_bg), color(R.color.text_primary), color(R.color.text_secondary), accent, danger)
        }
        return BarColours(
            color(R.color.toolbar_bg), color(R.color.surface_alt), color(R.color.text_primary),
            color(R.color.text_secondary), color(R.color.divider), accent, danger,
        )
    }

    /**
     * 3.0.5: the colour of the bar's buttons while the home page's picture runs on behind the bar:
     * the page at its top with a picture. Null for a solid bar: typing an address, scrolled down, and
     * everywhere else.
     */
    private fun pictureBarInk(tab: Tab?): Int? {
        if (tab == null || !tab.showsHome || tab.incognito || tab.crashed || editing || fullscreenTab != null || !home.atTop) return null
        return home.barInk()
    }

    /** The status bar's colour for the bar's [bar]: over a see-through bar, as the top of the picture is (it can't show the picture itself). */
    /** 3.0.12: the colour of Android's bottom bar under the address bar: the bar's, solid (see-through over the home picture). */
    private fun navColour(bar: Int): Int =
        if (android.graphics.Color.alpha(bar) == 255) bar
        else androidx.core.graphics.ColorUtils.compositeColors(bar, color(R.color.toolbar_bg))

    private fun statusColour(bar: Int): Int =
        if (android.graphics.Color.alpha(bar) == 255) bar
        else androidx.core.graphics.ColorUtils.compositeColors(bar, home.pictureTopColour() ?: color(R.color.toolbar_bg))

    /**
     * The bar takes the colours it should have now: a website's, Swift's or incognito's. A change
     * fades in [BAR_COLOUR_MS] ([animate]: a tab switch, another page, typing an address), only the
     * bar's own views redrawn; at once with Android's animations off. Cheap when nothing changed: it
     * comes with every update of the open tab.
     */
    private fun updateBarColours(animate: Boolean) {
        if (!::gecko.isInitialized) return
        val tab = current
        val site = siteColourFor(tab)
        val key = listOf(site, tab?.incognito == true, editing, tab?.showsHome == true, tab?.crashed == true, fullscreenTab != null, pictureBarInk(tab), home.barPicture)
        if (key == barKey) return
        barKey = key
        val target = barColoursFor(tab, site)
        // The status bar's icons dark or light at once (changing them redraws the system's bars).
        val status = statusColour(target.bar)
        // 3.0.12: Swift's card in the recent apps screen in the bar's colour (told once, at the new colour).
        Looks.paintTaskCard(this, status)
        val dark = Contrast.ratio(BarTones.BLACK, status) > Contrast.ratio(BarTones.WHITE, status)
        if (dark != statusIconsDark) {
            statusIconsDark = dark
            // 3.2.1: through AppLock: its cover has icons of its own, and these come back when it goes.
            AppLock.statusIcons(this, dark)
        }
        val from = barShown
        barAnim?.cancel()
        barAnim = null
        // 3.2.1: into typing an address and out of it, the colours change with the box, in its time and at its pace.
        val withBox = editing != barTyping
        barTyping = editing
        // 3.0.5: nothing left to see through (the picture was taken away): no fade over what is underneath.
        val nothingBehind = from != null && android.graphics.Color.alpha(from.bar) < 255 && home.barPicture == null
        if (from == null || from == target || !animate || nothingBehind || !Motion.enabled(this) || !appBar.isShown) {
            paintBar(target)
            return
        }
        barAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (withBox) BarMotion.FOCUS_MS else BAR_COLOUR_MS
            interpolator = if (withBox) BarMotion.focus else Motion.standard
            addUpdateListener { paintBar(BarColours.between(from, target, it.animatedFraction)) }
            start()
        }
    }

    /** Paints the bar and what belongs to it in [c]: also each step while its colours change. */
    private fun paintBar(c: BarColours) {
        barShown = c
        toolbar.setBackgroundColor(c.bar)
        toolbarDivider.setBackgroundColor(c.line)
        EdgeToEdge.statusColour(this, statusColour(c.bar))
        // 3.0.12: Android's own bottom bar: under the address bar in its colour; under a page, Swift's background.
        Looks.paintNavigationBar(this, if (bottomBar) navColour(c.bar) else color(R.color.page_bg))
        // 3.2.1: with the tab grid over the screen, both rooms are (partly) in the grid's colour.
        paintGridBars()
        // 3.0.5: the picture's share behind a bar that isn't solid; nothing to draw behind a solid one.
        val behind = if (android.graphics.Color.alpha(c.bar) < 255) home.barPicture else null
        if (appBar.background !== behind) appBar.background = behind
        toolbar.setPillColour(c.pill)
        urlEdit.setTextColor(c.text)
        urlEdit.setHintTextColor(c.icon)
        paintRest(c.icon)
        // 3.2.1: the bar's icons in the colour of its text, as Chrome's are; hints keep the softer one.
        val icons = ColorStateList.valueOf(c.text)
        for (b in listOf(menuBtn, homeBtn, urlClear, urlScan, urlMic)) b.imageTintList = icons
        if (shownUrlIcon > 0) urlIcon.imageTintList = urlIconTint(shownUrlIcon)
        updateNotSecureBacking()
        if (c.dark != barRippleDark) paintBarRipples(c.dark)
        // The accent's bits: itself, or the bar's text colour on a website's colour close to it.
        val accent = ColorStateList.valueOf(c.accent)
        progress.progressTintList = accent
        ((videoBtn as android.view.ViewGroup).getChildAt(0) as? ImageView)?.imageTintList = accent
        (menuBtn.foreground as? ProgressRing)?.setColour(c.accent)
        updateToolbarExtras()
        styleTabCount()
        // The find bar in the same colours (2.6).
        findBar.setBackgroundColor(c.bar)
        findLine.setColor(c.line)
        findShape.setTint(c.pill)
        findEdit.setTextColor(c.text)
        findEdit.setHintTextColor(c.icon)
        androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(findEdit, icons)
        styleFindCount()
        for (b in findButtons) b.imageTintList = icons
        groupStrip?.paint(c)
    }

    // ------------------------------------------------------------------ home page

    private fun setupHome() {
        home.listener = object : HomeView.Listener {
            override fun onSearchBoxClicked() = startEditing(fromHomeSearch = true)

            override fun onVoiceSearch() = voiceSearch()

            override fun onTileClicked(url: String) = openInCurrent(url)

            override fun onTileLongClicked(tile: TopSites.Tile, anchor: View) = tileMenu(tile)

            override fun onAddTile() = editTile(null)

            override fun onStoryClicked(story: com.swiftbrowser.news.Story) = openInCurrent(story.url)

            override fun onStoryLongClicked(story: com.swiftbrowser.news.Story) = storyMenu(story)

            override fun onHomeBarChanged() = updateBarColours(animate = true)

            override fun onHomeSearchAway(away: Boolean) = homeSearchAway(away)

            override fun onNewsSettings() {
                openUrlLauncher.launch(Intent(this@MainActivity, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_TOPIC, "NEWS"))
            }

            override fun onContinueClicked(item: com.swiftbrowser.media.Unfinished.Item) {
                openInCurrent(item.url)
                // An article opens in reader view again, where it was left.
                if (!item.video) current?.readerOnLoad = item.url
            }

            override fun onContinueLongClicked(item: com.swiftbrowser.media.Unfinished.Item) = continueMenu(item)

            override fun onProfileClicked() = Sheets.profiles(this@MainActivity)
        }
    }

    /**
     * Sites set to "Open articles in reader view" (2.3): each page once (going back to it from
     * reader view stays on it), not the front page, and nothing said when a page has no article.
     */
    private fun autoReader(tab: Tab, attempt: Int = 0) {
        val url = tab.url
        if (!UrlUtils.isHttp(url) || Helper.isReaderUrl(url) || !SiteSettings.autoReader(UrlUtils.site(url), tab.incognito)) return
        val path = Uri.parse(url).path
        if (path.isNullOrEmpty() || path == "/") return
        val page = url.substringBefore('#')
        if (page in tab.autoReaderDone) return
        tab.quietReader = true
        if (Helper.startReader(tab)) {
            tab.autoReaderDone.add(page)
            return
        }
        tab.quietReader = false
        // The page's helper hasn't connected yet when it has just finished loading: a moment later.
        if (attempt < 5) handler.postDelayed({ if (current === tab && tab.url == url && !tab.loading) autoReader(tab, attempt + 1) }, 400)
    }

    /** Says once that the battery saver started, and that it ended if that was said. */
    private fun announceBattery() {
        val power = com.swiftbrowser.engine.Power
        if (power.saving && !power.noticeShown) {
            power.noticeShown = true
            snack("Battery low: Swift is saving power", "Settings") {
                openUrlLauncher.launch(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_TOPIC, "SPEED"))
            }
        } else if (!power.saving && power.noticeShown) {
            power.noticeShown = false
            snack("Battery saver off: Swift is back to full speed")
        }
    }

    /** Holding a card in the home page's "Continue" (2.3). */
    private fun continueMenu(item: com.swiftbrowser.media.Unfinished.Item) {
        val actions = listOf(
            Sheets.Action(R.drawable.ic_open_new, "New tab", primary = true) {
                val tab = TabManager.newTab(item.url, incognito = false)
                if (!item.video) tab.readerOnLoad = item.url
            },
            Sheets.Action(R.drawable.ic_share, "Share", primary = true) { share(item.url) },
            Sheets.Action(R.drawable.ic_copy, "Copy", primary = true) { copy(item.url) },
            Sheets.Action(R.drawable.ic_close, "Remove from Continue", danger = true) { home.removeContinue(item) },
        )
        Sheets.actions(this, item.title.ifBlank { item.url }, item.caption, actions, com.swiftbrowser.core.Favicons.cached(item.url))
    }

    /** Holding a story in the home page's news. */
    private fun storyMenu(story: com.swiftbrowser.news.Story) {
        val actions = listOf(
            Sheets.Action(R.drawable.ic_open_new, "New tab", primary = true) { TabManager.newTab(story.url, incognito = false) },
            Sheets.Action(R.drawable.ic_incognito, "Incognito", primary = true) { TabManager.newTab(story.url, incognito = true) },
            Sheets.Action(R.drawable.ic_share, "Share", primary = true) { share(story.url) },
            Sheets.Action(R.drawable.ic_copy, "Copy", primary = true) { copy(story.url) },
            Sheets.Action(R.drawable.ic_block, "Hide stories from ${story.source}", danger = true) {
                com.swiftbrowser.news.News.hideSource(story.source)
                home.refreshNews(keepPlace = true)
                snack("Stories from ${story.source} are hidden", "Undo") {
                    prefs.newsHidden = prefs.newsHidden - story.source
                    home.refreshNews(keepPlace = true)
                }
            },
        )
        Sheets.actions(this, story.title, story.source, actions, com.swiftbrowser.core.Favicons.cached(story.sourceUrl ?: story.url))
    }

    /** Holding a home page shortcut. */
    private fun tileMenu(tile: TopSites.Tile) {
        val pid = Profiles.currentId
        val actions = ArrayList<Sheets.Action>()
        actions += Sheets.Action(R.drawable.ic_open_new, "New tab", primary = true) { TabManager.newTab(tile.url, incognito = false) }
        actions += Sheets.Action(R.drawable.ic_incognito, "Incognito", primary = true) { TabManager.newTab(tile.url, incognito = true) }
        actions += Sheets.Action(R.drawable.ic_edit, "Edit", primary = true) { editTile(tile) }
        if (TopSites.pinned(pid).firstOrNull()?.url != tile.url) {
            actions += Sheets.Action(R.drawable.ic_up, "Move to the start") {
                TopSites.moveToStart(pid, tile)
                home.refreshTiles()
            }
        }
        actions += Sheets.Action(R.drawable.ic_delete, "Remove", primary = true, danger = true) {
            // Also kept out of the most visited sites, or it would come straight back.
            val before = TopSites.pinned(pid)
            val wasHidden = tile.key in prefs.hiddenTiles
            if (tile.pinned) TopSites.unpin(pid, tile)
            prefs.hiddenTiles = prefs.hiddenTiles + tile.key
            home.refreshTiles()
            snack("Removed ${tile.label}", "Undo") {
                if (tile.pinned) TopSites.setPinned(pid, before)
                if (!wasHidden) prefs.hiddenTiles = prefs.hiddenTiles - tile.key
                home.refreshTiles()
            }
        }
        Sheets.actions(this, tile.label, UrlUtils.siteName(tile.url), actions, com.swiftbrowser.core.Favicons.cached(tile.url), fullAddress = tile.url)
    }

    /** Adds a shortcut ([old] null) or changes one; changed shortcuts stay where they are. */
    private fun editTile(old: TopSites.Tile?) {
        val pad = dp(20f).toInt()
        val name = EditText(this).apply {
            hint = "Name"
            setSingleLine()
            setText(old?.label.orEmpty())
        }
        val address = EditText(this).apply {
            hint = "Address, e.g. youtube.com"
            setSingleLine()
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            setText(old?.url ?: current?.url?.takeIf { UrlUtils.isHttp(it) }.orEmpty())
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(8f).toInt(), pad, 0)
            addView(name)
            addView(address)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (old == null) "Add a shortcut" else "Edit shortcut")
            .setView(box)
            .setPositiveButton(if (old == null) "Add" else "Save", null)
            .setNegativeButton(android.R.string.cancel, null)
            .showImmersive()
        // A wrong address keeps the dialog open with what was typed (2.6), saying what's wrong.
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)?.setOnClickListener {
            val url = UrlUtils.toUrlOrSearch(address.text.toString())
            if (!UrlUtils.isHttp(url) || UrlUtils.searchQuery(url) != null && !address.text.contains('.')) {
                address.error = "That isn't a web address"
                address.requestFocus()
                return@setOnClickListener
            }
            dialog.dismiss()
            val pid = Profiles.currentId
            if (old == null) TopSites.addPinned(pid, url, name.text.toString().trim())
            else TopSites.editPinned(pid, old, url, name.text.toString().trim())
            home.refreshTiles()
            // Its real icon (the site's big app icon, else its favicon), not just a letter.
            UrlUtils.host(url)?.let { host ->
                com.swiftbrowser.core.Favicons.onPageIcon(url, url.substringBefore("://") + "://" + host + "/apple-touch-icon.png")
            }
        }
    }

    private fun updateHome(tab: Tab) {
        val show = tab.showsHome && fullscreenTab == null
        // 3.0.13: the home page shown over a page still waiting under its cover: the cover (drawn
        // above the home page) goes, or the home page would be hidden under it.
        if (show && coverWaitsForPaint === tab) stopCoverWait()
        if (show) {
            // 3.0.10: back on it while it was leaving: it stays.
            val wasLeaving = homeLeaving != null || home.leaving
            if (wasLeaving) {
                handler.removeCallbacks(homeLeaveTimeout)
                homeLeaving = null
                home.leaving = false
                home.animate().cancel()
                home.alpha = 1f
            }
            if (home.visibility != View.VISIBLE || homeShownFor !== tab) {
                pageTop?.reset()
                // 3.2.8: Back from a page opened here: to the place it was opened from (the story it
                // was), not the top. Another tab's, a new one's or the Home button's starts at the top.
                val place = homePlace?.takeIf { homeReturning === tab && it.first == tab.id }?.second
                home.show(tab.incognito, returning = place != null)
                if (place != null) home.restorePlace(place) else home.scrollToTop()
                homePlace = null
                homeShownFor = tab
                if (!editing) {
                    home.searchBox.alpha = 1f
                    home.searchBox.translationY = 0f
                }
            }
            home.visibility = View.VISIBLE
        } else if (home.visibility == View.VISIBLE && homeLeaving == null && !home.leaving) {
            homePlace = homeShownFor?.let { it.id to home.place }
            homeShownFor = null
            if (built && tab === current && Motion.enabled(this) && !switcherOpen) {
                // 3.0.10: a site opened from it: the home page stays until the site has drawn something
                // (it vanished at once, leaving a white page while the site loaded), then fades.
                homeLeaving = tab
                home.leaving = true
                // A site just asked for (the tab may not count as loading yet: its session is made first);
                // Back to a page already there fades at once.
                val opening = tab.loading || System.currentTimeMillis() - tab.userNavAt < 2000
                if (opening) handler.postDelayed(homeLeaveTimeout, HOME_LEAVE_MAX_MS) else fadeHomeAway()
            } else {
                hideHomeNow()
            }
        }
        // 3.0.8: on the home page the address bar shows only once its search box has scrolled away.
        val urlVisibility = if (show && !editing && !home.searchAway) View.INVISIBLE else View.VISIBLE
        if (urlBox.visibility != urlVisibility) {
            urlBox.animate().cancel()
            urlBox.alpha = 1f
            urlBox.visibility = urlVisibility
        }
        // 3.2.1: over the new tab page the bar has the profile's button and no New tab button, as Chrome's has.
        showBarButtons()
        // 3.0.4: the group strip goes with the page (not over the home page).
        showGroupStrip()
        // 3.0.4: and so does a website's colour (the home page has Swift's).
        updateBarColours(animate = true)
        // 3.2.1: the page came on screen or went under the home page, or it is another tab's now:
        // whether leaving Swift takes its video into the small window follows.
        PictureInPicture.update(this)
    }

    /**
     * 3.0.8: the home page's search box scrolled out of sight ([away]) or back: the address bar comes in
     * with a short fade in its place (and goes again), so searching stays one tap away.
     */
    private fun homeSearchAway(away: Boolean) {
        val tab = current ?: return
        if (!tab.showsHome || editing || fullscreenTab != null) return
        refreshToolbarNow()
        urlBox.animate().cancel()
        if (away) {
            if (urlBox.visibility != View.VISIBLE) {
                urlBox.alpha = 0f
                urlBox.visibility = View.VISIBLE
            }
            Motion.anim(urlBox, Motion.SHORT).alpha(1f).start()
        } else if (urlBox.visibility == View.VISIBLE) {
            Motion.anim(urlBox, Motion.SHORT).alpha(0f).withEndAction {
                if (!editing && current?.showsHome == true && !home.searchAway) urlBox.visibility = View.INVISIBLE
                urlBox.alpha = 1f
            }.start()
        }
    }

    /** The home button: the home page over the tab's page; Back returns to the page. */
    private fun goHome() {
        val tab = current ?: return
        stopEditing()
        closeFind()
        if (tab.showsHome) {
            home.scrollToTop()
            return
        }
        tab.homeShown = true
        // 3.0: its page was in use until now.
        TabManager.leftTab(tab)
        // The page underneath needs no drawing (unless it is playing and should go on). 3.0: its
        // picture for the tab grid is taken first.
        val keepPlaying = prefs.keepPlaying && tab.playing
        captureThumbnail(tab) {
            if (!keepPlaying && tab.homeShown) tab.session?.let { if (it.isOpen) it.setActive(false) }
        }
        showToolbar()
        updateHome(tab)
        home.animate().cancel()
        home.alpha = 0f
        home.translationY = dp(24f)
        Motion.anim(home, Motion.PAGE_MS, Motion.page).alpha(1f).translationY(0f).withLayer().start()
        refreshToolbarNow()
    }

    private fun leaveHome(tab: Tab) {
        tab.homeShown = false
        activateIfSeen()
        updateHome(tab)
        refreshToolbarNow()
    }

    // ------------------------------------------------------------------ tab switcher

    private fun setupSwitcher(s: TabSwitcherView) {
        s.listener = object : TabSwitcherView.Listener {
            override fun onTabChosen(tab: Tab) {
                val switched = tab !== current
                if (switched) TabManager.select(tab)
                s.close(pageRect())
                // 3.0.3: once, the quicker way to do that (it was there all along, hardly found).
                if (switched && !prefs.hintBarSwipe && TabManager.swipeOrder(tab).size >= 2) {
                    prefs.hintBarSwipe = true
                    handler.postDelayed({ if (!isFinishing) snack("Tip: swipe the address bar sideways to go to the next or previous tab", long = true) }, 700)
                }
            }

            // 3.2.1: the new tab first, so its page's place is known; then a blank page grows over the
            // grid from the button, as in Chrome.
            override fun onNewTab(incognito: Boolean) {
                TabManager.newTab(incognito = incognito)
                s.closeForNewTab(pageRect())
            }

            override fun onNewTabInGroup(group: TabGroup) {
                TabManager.newTabInGroup(group)
                s.closeForNewTab(pageRect())
            }

            // 3.0: not a page under the home page (pageOnScreen).
            override fun onSwitcherClosed() {
                gridForNoTab = false
                activateIfSeen()
                // 3.2.1: the page is on screen again.
                PictureInPicture.update(this@MainActivity)
            }

            // 3.2.1: the rooms of the status bar and of Android's bottom bar go to the grid's colour as
            // it comes over the screen, and back to the address bar's as it leaves (Chrome's do).
            override fun onSwitcherBars(colour: Int, share: Float) {
                gridBars = if (share > 0f) colour to share else null
                if (gridBars != null) paintGridBars() else barShown?.let { paintSystemBars(statusColour(it.bar), if (bottomBar) navColour(it.bar) else color(R.color.page_bg)) }
            }

            // Swift for Android 10: the home page (its picture, cards and news) isn't drawn under the open
            // grid. See-through, not hidden: whether it shows stays as it is (a view that is fully
            // see-through isn't drawn at all).
            override fun onSwitcherCovers(covers: Boolean) {
                if (covers && home.visibility == View.VISIBLE && home.alpha == 1f && homeLeaving == null) {
                    home.alpha = 0f
                    homeUnderGrid = true
                } else if (!covers && homeUnderGrid) {
                    homeUnderGrid = false
                    home.alpha = 1f
                }
            }
        }
    }

    /** Swift for Android 10: the home page is see-through under the open tab grid (see onSwitcherCovers). */
    private var homeUnderGrid = false

    /**
     * 3.2.1: the tab grid's colour and how far it has come over the screen (0 to 1), while any of it
     * shows (see onSwitcherBars); null without the grid.
     */
    private var gridBars: Pair<Int, Float>? = null

    /**
     * 3.2.1: with the tab grid over the screen, the rooms of the status bar and of Android's bottom
     * bar are that far in the grid's colour, whatever the address bar under it has ([paintBar] goes
     * on painting it, a website's colour too).
     */
    private fun paintGridBars() {
        val (grid, share) = gridBars ?: return
        val bar = barShown ?: return
        val under = if (bottomBar) navColour(bar.bar) else color(R.color.page_bg)
        paintSystemBars(
            androidx.core.graphics.ColorUtils.blendARGB(statusColour(bar.bar), grid, share),
            androidx.core.graphics.ColorUtils.blendARGB(under, grid, share),
        )
    }

    /** 3.2.1: the status bar's room in [status] and Android's bottom bar's in [nav], their own icons dark or light to show on them. */
    private fun paintSystemBars(status: Int, nav: Int) {
        EdgeToEdge.statusColour(this, status)
        Looks.paintNavigationBar(this, nav)
        val dark = Contrast.ratio(BarTones.BLACK, status) > Contrast.ratio(BarTones.WHITE, status)
        if (dark != statusIconsDark) {
            statusIconsDark = dark
            WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = dark
        }
    }

    /** Holding the tab button: the quick things to do with tabs. */
    private fun tabButtonMenu() {
        val tab = current ?: return
        Haptics.hold(tabsBtn)
        val actions = listOf(
            Sheets.Action(R.drawable.ic_add, "New tab", primary = true) { TabManager.newTab(incognito = false) },
            Sheets.Action(R.drawable.ic_incognito, "Incognito tab", primary = true) { TabManager.newTab(incognito = true) },
            Sheets.Action(R.drawable.ic_reopen, "Recent tabs", primary = true) { openList(RecentTabsActivity::class.java) },
            Sheets.Action(R.drawable.ic_close, "Close tab", primary = true, danger = true) { TabManager.close(tab, undoable = true) },
        )
        Sheets.actions(this, "Tabs", "${(if (tab.incognito) TabManager.incognitoTabs() else TabManager.profileTabs()).size} open", actions)
    }

    /** [moves]: 3.2.3: false: there at once, without coming over the page (Swift is being left). */
    fun openTabSwitcher(moves: Boolean = true) {
        if (switcherOpen) return
        ChromeMenu.dismiss()
        stopEditing()
        closeFind()
        val tab = current
        switcher.open(tab?.incognito == true, if (moves) pageRect() else null)
        // 3.2.1: with the grid over the page, leaving Swift doesn't take a video into the small window.
        PictureInPicture.update(this)
        if (tab == null) return
        captureThumbnail(tab) {
            if (switcherOpen) {
                // 3.2.1: the page's picture is there: the grid comes over the page now, the picture
                // shrinking into its card (it waited for it, as Chrome's does).
                switcher.pictureTaken(tab)
                // Nothing on the page needs drawing while the grid covers it.
                if (current === tab) tab.session?.let { if (it.isOpen) it.setActive(false) }
            }
        }
    }

    /** Where the page (or home page) is on the screen, in the tab grid's coordinates. */
    private fun pageRect(): android.graphics.Rect {
        val bar = visibleBarPx()
        val at = IntArray(2)
        val grid = IntArray(2)
        root.getLocationInWindow(at)
        switcher.getLocationInWindow(grid)
        val dy = at[1] - grid[1]
        return android.graphics.Rect(0, dy + if (bottomBar) 0 else bar, root.width, dy + root.height - if (bottomBar) bar else 0)
    }

    /**
     * 3.0: the tab being left while its picture for the tab grid is taken: the page view keeps its
     * page until then, and the new tab's goes on screen after ([syncSession]). Pictures were taken
     * after every page load before, each a full-screen read-back that held up the page's drawing.
     */
    private var leavingTab: Tab? = null

    /** What lets the left tab's page rest once its picture is taken (TabManager.select). */
    private var leavingDone: (() -> Unit)? = null

    override fun onLeavingTab(tab: Tab, done: () -> Unit) {
        val s = tab.session
        // Only a page on screen: the tab grid took its picture as it opened, and out of sight or under
        // the home page there is nothing to take.
        if (s == null || !s.isOpen || gecko.session !== s || tab.showsHome || switcherOpen || !visibleToUser || leavingTab != null) {
            done()
            return
        }
        // 3.0.13: nor a page playing a video: its picture comes out one colour and is thrown away
        // (TabRules.looksBlank), yet it costs a whole-screen copy from the graphics chip, which on a
        // 2 GB phone is short of memory just then, and the switch waited up to 0.4 s for it.
        if (tab.playing && tab.videoPlaying) {
            done()
            return
        }
        leavingTab = tab
        leavingDone = done
        val finish = object : Runnable {
            override fun run() {
                if (leavingTab !== tab) return
                handler.removeCallbacks(this)
                leavingTab = null
                leavingDone = null
                done()
                if (isDestroyed) return
                current?.let { syncSession(it) }
                if (coverWaitsForLeaving) {
                    coverWaitsForLeaving = false
                    // 3.0.11: and only once the new tab's page has drawn (stopCoverWait).
                    if (coverWaitsForPaint == null) fadePageCover()
                }
            }
        }
        // Not for long, whatever the engine does; the picture is shrunk and saved after.
        handler.postDelayed(finish, 400)
        Thumbnails.capture(gecko, tab, gecko.height - toolbarShown.roundToInt(), taken = { finish.run() })
    }

    private fun captureThumbnail(tab: Tab, done: (() -> Unit)?) {
        if (tab.session == null || tab.isHome || gecko.session !== tab.session) {
            done?.invoke()
            return
        }
        Thumbnails.capture(gecko, tab, gecko.height - toolbarShown.roundToInt(), done)
    }

    // ------------------------------------------------------------------ BrowserUi

    /** Sites already offered "Show images" on mobile data (Data saver), this run. */
    private val imagesOffered = HashSet<String>()

    private fun offerImages(tab: Tab) {
        if (!com.swiftbrowser.engine.DataSaver.active || tab.showsHome || !UrlUtils.isHttp(tab.url)) return
        val site = UrlUtils.site(tab.url) ?: return
        if (!imagesOffered.add(site)) return
        snack("Pictures are off on mobile data (Data saver)", "Show", long = true) {
            com.swiftbrowser.engine.DataSaver.showImagesOn(site)
            // Once the engine has the new setting.
            handler.postDelayed({ if (current === tab) TabManager.reload(tab) }, 400)
        }
    }

    // ------------------------------------------------------------------ continue watching

    private var resumeChip: View? = null
    private var resumeChipFor: Tab? = null
    private var resumeChipPage: String? = null

    /** "Continue from 42:10": stays until used, closed, or the video gets there by itself. */
    override fun showResumeChip(tab: Tab, position: String, onResume: () -> Unit) {
        // 3.2.1: nor over the video in picture-in-picture's small window.
        if (tab !== current || PictureInPicture.showsPageOnly(this)) return
        hideResumeChip(null)
        resumeChipFor = tab
        resumeChipPage = tab.url.substringBefore('#')
        val pad = dp(14f).toInt()
        val chip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(pad, 0, dp(4f).toInt(), 0)
            background = Ui.ripple(this@MainActivity, android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(24f)
                setColor(color(Looks.accent.primary))
            }, 24)
            elevation = dp(6f)
            Ui.pressable(this, Motion.PRESS_BUTTON)
            addView(TextView(this@MainActivity).apply {
                text = "Continue from $position"
                Ui.size(this, Ui.Type.BODY, keepFont = true)
                setTextColor(color(Looks.accent.onPrimary))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, 0, dp(6f).toInt(), 0)
                playIcon(this, color(Looks.accent.onPrimary))
            })
            addView(ImageButton(this@MainActivity).apply {
                setImageResource(R.drawable.ic_close)
                imageTintList = ColorStateList.valueOf(color(Looks.accent.onPrimary))
                background = null
                contentDescription = "Close"
                setOnClickListener { hideResumeChip(null) }
            }, LinearLayout.LayoutParams(dp(40f).toInt(), dp(40f).toInt()))
            setOnClickListener {
                onResume()
                hideResumeChip(null)
            }
        }
        val lp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(48f).toInt(), android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL)
        lp.bottomMargin = dp(24f).toInt() + if (bottomBar) barPx else 0
        root.addView(chip, lp)
        // 3.2.8: offered once the video has left full screen (see enterFullscreen).
        if (fullscreenTab != null) chip.visibility = View.GONE
        chip.alpha = 0f
        chip.translationY = dp(16f)
        Motion.anim(chip, Motion.DIALOG, Motion.enter).alpha(1f).translationY(0f).start()
        resumeChip = chip
        // Not for ever: after two minutes the offer goes.
        handler.postDelayed(hideChipLater, 120_000)
    }

    private val hideChipLater = Runnable { hideResumeChip(null) }

    override fun hideResumeChip(tab: Tab?) {
        if (tab != null && tab !== resumeChipFor) return
        handler.removeCallbacks(hideChipLater)
        val chip = resumeChip ?: return
        resumeChip = null
        resumeChipFor = null
        resumeChipPage = null
        Motion.anim(chip, Motion.SHORT, Motion.exit).alpha(0f).translationY(dp(16f)).withEndAction { root.removeView(chip) }.start()
    }

    /** The play mark before a chip's words, in the words' colour. */
    private fun playIcon(tv: TextView, ink: Int) {
        val size = dp(18f).toInt()
        val mark = Ui.icon(this, R.drawable.ic_play, ink)?.apply { setBounds(0, 0, size, size) }
        tv.setCompoundDrawablesRelative(mark, null, null, null)
        tv.compoundDrawablePadding = dp(6f).toInt()
    }

    override fun onTabSelected(tab: Tab) {
        selectionMenu.dismiss()
        // 3.0.9: a woken tab's picture, waiting for its page, doesn't stay over another tab's.
        tabSwipe.onTabShown(tab)
        // 3.0.11: nor does a new tab's cover (animateNewTab sets it again for another new tab below).
        if (coverWaitsForPaint != null && coverWaitsForPaint !== tab) stopCoverWait()
        // 3.2.1: the menu is about the tab it opened on: it doesn't stay over another one (a link another app sent).
        AppMenu.onTabShown(tab)
        if (resumeChipFor != null && resumeChipFor !== tab) hideResumeChip(null)
        // What this tab's page asked while it wasn't on screen (an alert, a sign-in) shows now (2.6).
        tab.session?.let { s -> root.post { if (current === tab) com.swiftbrowser.tabs.SessionFactory.prompts.showWaiting(s) } }
        Engine.showTextScaleFor(UrlUtils.site(tab.url), tab.incognito)
        // 3.0.7: Lite mode's engine-wide parts (GIFs, fonts) as the site on screen has it.
        Engine.showLiteFor(UrlUtils.site(tab.url))
        val isNew = seenTabs.add(tab.id)
        // 3.0.4: its group strip, or none: the bar's height for its page is known before the page is shown.
        updateGroupStrip()
        syncSession(tab)
        crashView.visibility = if (tab.crashed) View.VISIBLE else View.GONE
        val wasFullscreen = fullscreenTab
        if (wasFullscreen != null && wasFullscreen !== tab) {
            exitFullscreen()
            // 3.0: its page leaves full screen too, so it isn't still in it (with the bars back) when you return.
            wasFullscreen.session?.let { if (it.isOpen && wasFullscreen.fullscreen) it.exitFullScreen() }
        }
        closeFind()
        if (editing) stopEditing()
        cancelPullRefresh()
        lastScrollY = -1f
        pageTop?.reset()
        shownLoading = tab.loading
        showToolbar()
        applyIncognitoStyle(tab.incognito)
        updateAll()
        // 3.3.0: a tab with a page kept from before (the first time each tab is opened after Swift
        // starts) shows its last picture, as a tab woken later does: it was treated as a new tab, under
        // a plain dark cover until its page drew its top, then jumped to where it was (the flash).
        val restored = tab.wokeUp && !tab.showsHome && !TabManager.waitsForAdBlocker(tab)
        if (isNew && !restored) {
            animateNewTab(tab)
        } else if (!tab.showsHome && TabManager.waitsForAdBlocker(tab)) {
            // 3.0.13: its page waits for the ad blocker (Swift is starting): Swift's colour until it is
            // drawn, not last time's picture (it showed, then the colour, then the page). 3.2.5: the
            // cover itself shows that picture on the colour until the page is drawn (StartPicture).
            tab.wokeUp = false
            showStartCover(tab)
        } else if (tab.wokeUp) {
            tab.wokeUp = false
            // 3.3.0: where its page is scrolled is heard anew from the page loaded again (TabSwipe waits for it).
            tab.pageY = 0f
            tabSwipe.coverUntilDrawn(tab)
        }
        updateAdBlockWait()
        // 3.2.3: a tab opened while the grid showed for no tab (a QR code, a page from Settings or
        // Recent tabs): the grid goes and shows it. After the grid's own New tab or card has closed it.
        if (gridForNoTab) root.post {
            if (current === tab && LastTab.closesGrid(gridForNoTab, switcherOpen, switcherOpen && switcher.inPane)) switcher.close(pageRect())
        }
    }

    /** Shows the tab's engine session in the page view (or nothing for the home page). */
    private fun syncSession(tab: Tab) {
        // 3.0: not while the tab being left has its picture taken: this follows then (onLeavingTab).
        if (leavingTab != null) return
        // 3.2.1: a locked incognito tab's page stays out of the view until it is unlocked (AppLock), so
        // nothing of it can show around the lock's cover, not even for a frame.
        val session = tab.session.takeUnless { AppLock.hides(tab) }
        // 3.0.4: with room for its group strip (or without) before its page is in the view, so the
        // page is laid out once (the view hands the height to the page it gets). The page leaving goes
        // first (as setSession would let go of it), so it isn't laid out again for a bar it won't have.
        if (stripPx != stripWanted && gecko.session != null && gecko.session !== session) gecko.releaseSession()
        applyStripHeight()
        // 3.0: only an open one: a pop-up's is opened by the engine just after its tab is shown.
        if (session != null && session.isOpen) {
            if (session.selectionActionDelegate !== selectionMenu) session.selectionActionDelegate = selectionMenu
            // Android's autofill (Google Password Manager) for this tab's kind, before its page is in the view.
            gecko.setAutofillEnabled(com.swiftbrowser.core.GooglePasswords.autofill(tab.incognito))
            if (gecko.session !== session) gecko.setSession(session)
            prioritize(session)
        } else if (gecko.session != null) {
            gecko.releaseSession()
            prioritize(null)
        }
    }

    /** Swift for Android 10: the session told it is the one on show (the engine gives its page's process priority). */
    private var highSession: org.mozilla.geckoview.GeckoSession? = null

    private fun prioritize(session: org.mozilla.geckoview.GeckoSession?) {
        if (highSession === session) return
        // 3.4.0: a page left stays held while memory is fine (TabManager.holdPages).
        highSession?.takeIf { it.isOpen }?.let { it.setPriorityHint(TabManager.hintInBackground(it)) }
        highSession = session
        session?.setPriorityHint(org.mozilla.geckoview.GeckoSession.PRIORITY_HIGH)
    }

    override fun onTabsChanged() {
        // While an incognito tab is open, the engine's own messages aren't logged (2.7).
        com.swiftbrowser.core.Health.quiet = TabManager.tabs.any { it.incognito }
        val n = (if (current?.incognito == true) TabManager.incognitoTabs() else TabManager.profileTabs()).size
        // 3.2.1: Chrome's mark: the number in its rounded square, smaller with two figures.
        TabCountMark.show(tabsCount, n)
        styleTabCount()
        // How many, for screen readers too (2.6).
        val group = current?.let { TabManager.groupOf(it) }
        tabsBtn.contentDescription = "$n ${if (n == 1) "tab" else "tabs"}" + if (group != null) " (group ${TabManager.groupTitle(group)})" else ""
        updateProfileChip()
        // 3.0.4: the group's tabs came, went, moved, or it was renamed or recoloured.
        updateGroupStrip()
        if (switcherOpen) switcher.refresh()
        // 3.2.1: locked incognito tabs ask before they show (AppLock): it is told another tab may be on screen.
        AppLock.browserChanged(this)
    }

    private var styledTabCount: Long? = null

    /** 3.0.4: the tab count's own outline, recoloured in place (also while the bar's colours change). */
    private var tabCountShape: android.graphics.drawable.GradientDrawable? = null

    /**
     * The tab button takes the colour of the open tab's group, so you can tell you're in one. 3.0.4:
     * otherwise the bar's colours (a website's too), and on a website's colour the group's only where
     * it stands out. 3.2.1: Chrome's mark (TabCountMark): its square and its number in one colour, the
     * bar's text colour like the other buttons (the square was in the softer one).
     */
    private fun styleTabCount() {
        val tab = current
        val group = tab?.let { TabManager.groupOf(it) }
        val incognito = tab?.incognito == true
        val bar = barShown
        val plain = bar?.text ?: color(if (incognito) R.color.incognito_text else R.color.text_primary)
        val ink = group?.let { g ->
            val c = color(TabGroup.colorRes(g.color))
            if (bar != null && bar.site) BarTones.onBar(c, bar.bar, bar.text) else c
        } ?: plain
        val key = ink.toLong()
        if (key == styledTabCount) return
        styledTabCount = key
        tabsCount.setTextColor(ink)
        val shape = tabCountShape?.also { TabCountMark.recolour(this, it, ink) } ?: TabCountMark.outline(this, ink).also { tabCountShape = it }
        if (tabsCount.background !== shape) tabsCount.background = shape
        // Its spoken label (how many tabs) is set in onTabsChanged.
    }

    override fun onTabUpdated(tab: Tab) {
        // 3.0.13: a page that waited for the ad blocker under Swift's colour now loads: from now on the
        // cover gives up after a while, as a new tab's does (not while it waits, however long that is).
        if (tab === coverWaitsForPaint && !coverLimitRunning && !TabManager.isRestoring(tab)) {
            coverLimitRunning = true
            handler.removeCallbacks(coverPaintTimeout)
            handler.postDelayed(coverPaintTimeout, START_PAGE_LIMIT_MS)
        }
        // 3.3.1: the start's page finished loading: its cover can go (startCoverLetGo).
        if (tab === coverWaitsForPaint && coverIsStart) startCoverLetGo(tab)
        // 3.3.0: a woken tab's picture waits for its page to have loaded (TabSwipe).
        if (tab === current && ::tabSwipe.isInitialized) tabSwipe.onTabUpdated(tab)
        if (tab !== current) {
            // 3.0.4: another tab of the open tab's group has a new title or page: its chip follows.
            if (tab.groupId != null && tab.groupId == current?.groupId) showGroupStrip()
            return
        }
        // 3.0.4: a new tab of a group that leaves its home page for a page makes room for the strip
        // first (syncSession), and the strip follows the page's title.
        updateGroupStrip()
        syncSession(tab)
        val pageStarted = tab.loading && !shownLoading
        if (pageStarted) {
            selectionMenu.dismiss()
            if (themeReloadTab === tab) themeReloadStarted = true
            // A new page: bring the toolbar back like Chrome does.
            lastScrollY = -1f
            pageTop?.reset()
            showToolbar()
            if (ptrRefreshing) finishPullRefresh()
        }
        if (!tab.loading && shownLoading) {
            val wanted = tab.readerOnLoad
            if (wanted != null) {
                tab.readerOnLoad = null
                if (UrlUtils.site(tab.url) == UrlUtils.site(wanted) && !Helper.isReaderUrl(tab.url)) Helper.startReader(tab)
            } else {
                autoReader(tab)
            }
            if (themeReloadTab === tab && themeReloadStarted) {
                themeReloadTab = null
                handler.postDelayed({ if (current === tab) TabManager.reload(tab) }, 500)
            }
        }
        Engine.showTextScaleFor(UrlUtils.site(tab.url), tab.incognito)
        // 3.0.7: Lite mode's engine-wide parts (GIFs, fonts) as the site on screen has it.
        Engine.showLiteFor(UrlUtils.site(tab.url))
        if (tab.loading != shownLoading || pageStarted) {
            com.swiftbrowser.engine.DataSaver.onSiteShown(UrlUtils.site(tab.url))
            if (!tab.loading) offerImages(tab)
        }
        shownLoading = tab.loading
        updateHome(tab)
        if (resumeChipFor != null && (resumeChipFor !== tab || resumeChipPage != tab.url.substringBefore('#'))) hideResumeChip(null)
        if (pageStarted) refreshToolbarNow() else requestToolbarRefresh()
        if (switcherOpen) switcher.refreshTab(tab)
        // 3.0.13: Load now only while the open page waits for the ad blocker.
        if (loadNowPill != null || !startupDone()) updateAdBlockWait()
        if (unfilteredUntil != 0L && tab.badge == "!") checkUnfiltered()
    }

    /**
     * Progress, the ad counter and the address change many times while a page loads or scrolls.
     * Every toolbar redraw makes the app's window draw a frame, which competes with the page for
     * the GPU and holds up touch handling, so they are drawn at most about 6 times a second.
     */
    private fun requestToolbarRefresh() {
        if (toolbarRefreshPosted) return
        toolbarRefreshPosted = true
        handler.postDelayed(toolbarRefresh, 160)
    }

    private fun refreshToolbarNow() {
        if (current == null) return
        toolbarStale = false
        updateUrlBar()
        updateProgress()
        // 3.2.1: a page's videos take the New tab button's place while there are any (ToolbarButtons.shows).
        showBarButtons()
        updateToolbarExtras()
    }

    private fun updateAll() {
        val tab = current ?: return
        shownUrlText = null
        shownUrlIcon = 0
        onTabUpdated(tab)
        refreshToolbarNow()
        onTabsChanged()
    }

    override fun onTabOpenedInBackground(tab: Tab) {
        seenTabs.add(tab.id)
        bumpTabCount()
        snack("Opened in a new tab", "Switch") { TabManager.select(tab) }
    }

    override fun onTabsClosed(tabs: List<Tab>) {
        val text = when {
            tabs.size > 1 -> "${tabs.size} tabs closed"
            tabs.firstOrNull()?.incognito == true -> "Incognito tab closed"
            else -> "Tab closed"
        }
        // Many tabs at once (a group, the inactive tabs): more time to take it back.
        snack(text, "Undo", long = tabs.size > 1) {
            // 3.2.3: the tabs come back into the grid that is open, which stays (it opened for no tab).
            gridForNoTab = false
            TabManager.undoClose()
        }
    }

    /** 3.2.3: the last tab closed: no new tab opens by itself; the tab grid shows, empty, with its New tab button (as Chrome's). */
    override fun onNoTab() {
        if (isFinishing || isDestroyed) return
        selectionMenu.dismiss()
        hideResumeChip(null)
        if (fullscreenTab != null) exitFullscreen()
        showEmptyGrid(moves = LastTab.gridMoves(leavingSwift))
    }

    /**
     * 3.2.3: the last tab is about to close as Swift is left ([closeAndLeave]): the empty grid is put
     * there without its motion, for when Swift comes back.
     */
    private var leavingSwift = false

    /** 3.2.3: the grid shows because no tab is open: a tab opened from outside it (onTabSelected) has it go. */
    private var gridForNoTab = false

    /** 3.2.3: the tab grid, shown because no tab is open; [moves]: it comes over the screen as usual, else it is there at once. */
    private fun showEmptyGrid(moves: Boolean) {
        gridForNoTab = true
        openTabSwitcher(moves)
    }

    /** 3.2.3: [close] closes tabs as Swift is being left (Back to the app that sent the tab, Quit): no grid moving in meanwhile. */
    fun closeAndLeave(close: () -> Unit) {
        leavingSwift = true
        try {
            close()
        } finally {
            leavingSwift = false
        }
    }

    override fun releaseSession(session: GeckoSession) {
        if (gecko.session === session) gecko.releaseSession()
    }

    override fun onTabCrashed(tab: Tab) {
        if (tab === current) {
            Motion.fadeIn(crashView, fromDy = 0)
            showToolbar()
            updateGroupStrip()
            // 3.0.4: the crash view is Swift's: Swift's colours.
            updateBarColours(animate = true)
            // 3.2.1: nothing plays any more (the page's end doesn't say so): no small window on leaving.
            PictureInPicture.update(this)
        }
    }

    /** 3.0.4: the open tab's page said its colour (or that it has none): the bar takes it. */
    override fun onSiteColour(tab: Tab) {
        if (tab === current) updateBarColours(animate = true)
    }

    override fun onPlayingChanged(tab: Tab) {
        // 3.0.4: the tab grid's speakers follow any tab's sound (and its mute).
        if (switcherOpen) switcher.refreshSound(tab)
        if (tab !== current) return
        updateKeepScreenOn()
        // 3.2.1: whether leaving Swift now takes its video into the small window (and, in it, its button).
        PictureInPicture.update(this)
        // Swift for Android 10: out of sight, a page kept active for its video or music (onStop) rests
        // a little after that stops, and is active again when it plays on (from the notification).
        if (built && !visibleToUser && prefs.keepPlaying) {
            handler.removeCallbacks(restAfterPlaying)
            if (tab.playing) tab.session?.let { if (it.isOpen) it.setActive(true) } else handler.postDelayed(restAfterPlaying, 30_000)
        }
    }

    private val restAfterPlaying = Runnable {
        val tab = current ?: return@Runnable
        if (!visibleToUser && !tab.playing) tab.session?.let { if (it.isOpen) it.setActive(false) }
    }

    /**
     * The screen stays on only while the open tab is really playing a video: not while it is
     * paused or has ended (even in full screen), and not for sound alone.
     */
    private fun updateKeepScreenOn() {
        val tab = current
        val on = tab != null && tab.playing && (fullscreenTab === tab || tab.media.isNotEmpty() || tab.videoPlaying)
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun requestAndroidPermissions(permissions: Array<String>, callback: (Boolean) -> Unit) {
        val missing = permissions.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            callback(true)
            return
        }
        pendingPermission?.invoke(false)
        pendingPermission = callback
        permissionLauncher.launch(missing.toTypedArray())
    }

    override fun pickFiles(mimeTypes: Array<String>, multiple: Boolean, camera: Boolean, callback: (List<Uri>?) -> Unit) {
        // Android's picker, where the camera is too for a page asking for a new photo.
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (mimeTypes.size == 1) mimeTypes[0] else "*/*"
            if (mimeTypes.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
        }
        pendingFiles?.invoke(null)
        pendingFiles = callback
        try {
            fileLauncher.launch(intent)
        } catch (e: Exception) {
            pendingFiles = null
            callback(null)
        }
    }

    override fun showExtensionPopup(session: GeckoSession) {
        val sheet = BottomSheetDialog(this)
        val view = GeckoView(this)
        val height = (resources.displayMetrics.heightPixels * 0.75).toInt()
        sheet.setContentView(view, android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, height))
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.isDraggable = false
        view.setAutofillEnabled(false)
        view.setSession(session)
        sheet.setOnDismissListener {
            view.releaseSession()
            session.close()
        }
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCloseRequest(s: GeckoSession) = sheet.dismiss()
        }
        sheet.showImmersive()
    }

    // ------------------------------------------------------------------ toolbar that hides while scrolling

    /**
     * The address bar at the top (the page moves down under it) or at the bottom (it covers the
     * bottom of the page, which the engine leaves free; the page itself never moves).
     */
    private fun applyToolbarPosition() {
        bottomBar = prefs.toolbarAtBottom
        val gravity = if (bottomBar) android.view.Gravity.BOTTOM else android.view.Gravity.TOP
        (appBar.layoutParams as FrameLayout.LayoutParams).gravity = gravity
        appBar.layoutParams = appBar.layoutParams
        // 3.0.5: the home page's picture also fills the bar's room, at whichever end that is.
        home.setBarReach(if (bottomBar) 0 else toolbarPx, if (bottomBar) toolbarPx else 0)
        // 3.2.1: the hairline just outside the bar on the page's side of it, the loading line beyond the
        // hairline: under a bar at the top, over one at the bottom.
        (barEdge.layoutParams as FrameLayout.LayoutParams).let { lp ->
            lp.gravity = gravity
            lp.topMargin = if (bottomBar) 0 else toolbarPx
            lp.bottomMargin = if (bottomBar) toolbarPx else 0
            barEdge.layoutParams = lp
        }
        for ((v, atBar) in listOf(toolbarDivider to true, progress to false)) {
            val lp = v.layoutParams as FrameLayout.LayoutParams
            lp.gravity = if (atBar == bottomBar) android.view.Gravity.BOTTOM else android.view.Gravity.TOP
            v.layoutParams = lp
        }
        // Views that fill the page area leave the toolbar's room at its end of the screen. 3.0.4: the
        // home page, the crash view and the suggestions show without the group strip; the covers
        // over the page leave its room too (placePageCovers).
        for (v in listOf<View>(home, crashView, suggestionsList)) {
            val lp = v.layoutParams as FrameLayout.LayoutParams
            lp.topMargin = if (bottomBar) 0 else toolbarPx
            lp.bottomMargin = if (bottomBar) toolbarPx else 0
            v.layoutParams = lp
        }
        placePageCovers()
        placeGroupStrip()
        // With the bar below, the best suggestion is the one next to it.
        (suggestionsList.layoutManager as? LinearLayoutManager)?.reverseLayout = bottomBar
        // 3.2.1: the first card starts at the bar's edge (4 dp from the box, as in Chrome); the room
        // after the last one is at the list's far end.
        suggestionsList.setPadding(0, if (bottomBar) dp(SUGGESTIONS_END_DP) else 0, 0, if (bottomBar) 0 else dp(SUGGESTIONS_END_DP))
        // 3.0.12: nothing at the bottom carries the keyboard's glide on to the bar's new end.
        if (!bottomBar) suggestionsList.translationY = 0f
        applyToolbarShown(toolbarShown)
        // 3.0.12: Android's bottom bar takes the colour of what is now above it.
        barShown?.let { paintBar(it) }
    }

    /** The new tab's cover and the next tab's picture (swiping the bar) cover the page: below the bar and the strip. */
    private fun placePageCovers() {
        for (v in listOf<View>(pageCover, findViewById(R.id.swipe_peek))) {
            val lp = v.layoutParams as FrameLayout.LayoutParams
            val top = if (bottomBar) 0 else barPx
            val bottom = if (bottomBar) barPx else 0
            if (lp.topMargin == top && lp.bottomMargin == bottom) continue
            lp.topMargin = top
            lp.bottomMargin = bottom
            v.layoutParams = lp
        }
    }

    /**
     * [shown]: how much of the bar shows, 0 to [barPx]. 3.0.4: the address bar and the group strip
     * move as one: at the top the bar goes first and the strip after it, at the bottom the same way
     * down; the page (at the top) or the engine's clipping (both) follow the whole height.
     */
    private fun applyToolbarShown(shown: Float) {
        toolbarShown = shown
        val bar = barPx
        if (shown >= bar) hiddenBySwipe = false
        if (bottomBar) {
            // 3.0.12: plus how far the keyboard's coming or going still leaves it from its place.
            appBar.translationY = bar - shown + bottomShift
            gestureLayer.translationY = 0f
        } else {
            appBar.translationY = shown - bar
            gestureLayer.translationY = shown
        }
        groupStrip?.translationY = appBar.translationY
        placeBarEdge()
        pageTop?.place()
        // The engine lays pages out for a fully shown toolbar (see setDynamicToolbarMaxHeight); a
        // negative clipping moves elements fixed to the bottom of the screen down by the hidden part.
        gecko.setVerticalClipping((shown - bar).roundToInt())
    }

    /**
     * 3.2.1: the hairline and the loading line (R.id.bar_edge), which lie just outside the bar over
     * the page's edge, move with the bar. Once the bar is out of sight they are too: they would be
     * left at the screen's edge.
     */
    private fun placeBarEdge() {
        barEdge.translationY = appBar.translationY
        val seen = if (toolbarShown > 0f) View.VISIBLE else View.INVISIBLE
        if (barEdge.visibility != seen) barEdge.visibility = seen
    }

    /**
     * 3.0.12: the keyboard (or Android's bars) moved the bottom of the screen ([BottomGlide]): what sits
     * at the bottom is drawn [y] from its new place, easing to 0, so it rides up with the keyboard and
     * down again instead of jumping: the find bar always, and with the bar at the bottom the address
     * bar, the group strip on it and the suggestions over it; the tab grid's own bars too.
     */
    private fun applyBottomShift(y: Float) {
        bottomShift = y
        findBarBox.translationY = y
        if (bottomBar) {
            appBar.translationY = barPx - toolbarShown + y
            groupStrip?.translationY = appBar.translationY
            placeBarEdge()
            suggestionsList.translationY = y
        }
        switcherView?.setBottomShift(y)
    }

    private fun showToolbar() = setToolbarWanted(true)


    private fun hideToolbar() = setToolbarWanted(false)

    /**
     * The toolbar snaps in and out in a single frame. Sliding it would redraw the app's window and
     * move the page's surface on every frame of the slide, right while the page is scrolling.
     */
    private fun setToolbarWanted(show: Boolean) {
        // In full screen the toolbar stays away; leaving full screen brings it back.
        if (fullscreenTab != null) return
        val target = if (show) barPx.toFloat() else 0f
        if (toolbarWanted == show && toolbarShown == target) return
        settleAnim?.cancel()
        toolbarWanted = show
        applyToolbarShown(target)
        if (show && toolbarStale) refreshToolbarNow()
    }

    private fun canAutoHideToolbar(): Boolean {
        val tab = current ?: return false
        return prefs.hideToolbarOnScroll && !editing && fullscreenTab == null && !ptrRefreshing &&
            findBar.visibility != View.VISIBLE && !switcherOpen && !tab.showsHome && !tab.crashed
    }

    override fun onPageScroll(tab: Tab, scrollY: Float, byUser: Boolean) {
        // 3.3.0: a woken page put back where it was scrolled: its picture can go (TabSwipe).
        if (tab === current && ::tabSwipe.isInitialized) tabSwipe.onPageScrolled(tab)
        // 3.3.1: and so can the start's cover.
        if (tab === coverWaitsForPaint && coverAwaitingScroll && tab.pageY > 0f) startCoverOnScreen(tab)
        if (tab !== current || fullscreenTab != null) return
        if (byUser) lastUserScrollAt = SystemClock.uptimeMillis()
        pageTop?.scrolled(scrollY, gecko.height.toFloat(), byUser)
        val last = lastScrollY
        lastScrollY = scrollY
        if (hiddenBySwipe && !toolbarWanted) {
            // Hidden by a swipe: the page's own shift right after doesn't bring it back; scrolling does
            // (any scroll when the bar doesn't hide while scrolling, else as usual: scrolling back up).
            if (!byUser || SystemClock.uptimeMillis() - swipeHiddenAt < 500) return
            if (!prefs.hideToolbarOnScroll) {
                settleToolbar(true)
                return
            }
        }
        // Back at the top after a fling upwards (not the engine making up for the toolbar's own move).
        if (!toolbarWanted && scrollY <= barPx / 2f && last >= 0f && scrollY < last && !gestureLayer.fingerDown &&
            settleAnim == null && SystemClock.uptimeMillis() - lastToolbarMoveAt > 400
        ) {
            settleToolbar(true)
        }
    }

    /**
     * Chrome-like: the toolbar slides by exactly as much as the finger moves the page, and only
     * while the page itself scrolls. It is never left half-way: see [onFingerUp].
     */
    private fun onFingerMove(dy: Float) {
        if (!canAutoHideToolbar() || !gecko.touchScrollsPage()) return
        // Only once the page is really scrolling, not while the finger is still deciding.
        if (SystemClock.uptimeMillis() - lastUserScrollAt > 300) return
        val target = (toolbarShown + dy).coerceIn(0f, barPx.toFloat())
        if (target == toolbarShown) return
        settleAnim?.cancel()
        settleAnim = null
        fingerDirection = if (dy < 0) -1 else 1
        moveToolbar(target)
    }

    /** The finger let go half-way: the toolbar finishes the way it was going. */
    private fun onFingerUp() {
        if (toolbarShown <= 0f || toolbarShown >= barPx) return
        settleToolbar(fingerDirection > 0)
    }

    private var lastToolbarMoveAt = 0L

    private fun moveToolbar(shown: Float) {
        lastToolbarMoveAt = SystemClock.uptimeMillis()
        val wasShown = toolbarWanted
        toolbarWanted = shown > 0f
        applyToolbarShown(shown)
        if (toolbarWanted && !wasShown && toolbarStale) refreshToolbarNow()
    }

    /** A short, straight slide to fully shown or fully hidden. */
    private fun settleToolbar(show: Boolean) {
        val target = if (show) barPx.toFloat() else 0f
        settleAnim?.cancel()
        if (toolbarShown == target) {
            settleAnim = null
            return
        }
        val distance = abs(target - toolbarShown) / barPx
        settleAnim = ValueAnimator.ofFloat(toolbarShown, target).apply {
            duration = (140 * distance).toLong().coerceAtLeast(50)
            interpolator = LinearInterpolator()
            addUpdateListener { moveToolbar(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (settleAnim === animation) settleAnim = null
                }
            })
            start()
        }
    }

    override fun onToolbarRequest(tab: Tab, show: Boolean) {
        if (tab !== current) return
        if (show) showToolbar() else if (canAutoHideToolbar()) hideToolbar()
    }

    // ------------------------------------------------------------------ 3.0.4: the group strip

    /** What the group strip does for the open tab now (TabRules.strip). */
    private fun stripState(): TabRules.Strip {
        val tab = current ?: return TabRules.Strip.NONE
        return TabRules.strip(
            enabled = prefs.groupStrip,
            grouped = TabManager.groupOf(tab) != null,
            hasPage = !tab.isHome,
            fullScreen = fullscreenTab != null,
            pageShown = !tab.showsHome && !tab.crashed,
            typing = editing,
        )
    }

    /**
     * The open tab's group as a strip of its tabs by the address bar (Settings → Browsing & tabs).
     * Its room is part of the bar while the tab is in a group and has a page, also while the strip
     * makes way for the home page, the crash view or typing an address: the page isn't laid out
     * again for those. Cheap when nothing changed (it comes with every update of the open tab).
     */
    private fun updateGroupStrip() {
        // The bar's views are there from the start of build (what TabManager says comes after).
        if (!::gecko.isInitialized) return
        stripWanted = if (stripState() == TabRules.Strip.NONE) 0 else dp(STRIP_DP)
        // Not while the view still shows another tab's page (the tab being left, for its picture):
        // the new page's room comes with it (syncSession).
        if (leavingTab == null && (gecko.session == null || gecko.session === current?.session)) applyStripHeight()
        showGroupStrip()
    }

    /** The bar's room for the engine with the strip's ([stripWanted]); the bar stays shown or hidden as it was. */
    private fun applyStripHeight() {
        if (stripPx == stripWanted) return
        stripPx = stripWanted
        placePageCovers()
        if (fullscreenTab == null) {
            settleAnim?.cancel()
            settleAnim = null
            gecko.setDynamicToolbarMaxHeight(barPx)
            applyToolbarShown(if (toolbarWanted) barPx.toFloat() else 0f)
        }
        showGroupStrip()
    }

    /** Shows the strip with the open tab's group as it is now, or hides it. */
    private fun showGroupStrip() {
        if (!::gecko.isInitialized) return
        // Its room is still to be made (or taken away) with the next page: it stays as it is until then.
        if (stripPx != stripWanted) return
        val tab = current
        val group = tab?.let { TabManager.groupOf(it) }
        if (tab == null || group == null || stripPx == 0 || stripState() != TabRules.Strip.SHOWN) {
            // No line under the empty bar over the home page (its address box is hidden there).
            toolbarDivider.visibility = if (home.visibility == View.VISIBLE && !editing) View.INVISIBLE else View.VISIBLE
            groupStrip?.let { if (it.visibility != View.GONE && !stripLeaving) fadeStripAway(it) }
            return
        }
        // The strip's own hairline is at the page's edge; the bar's would be between the two.
        toolbarDivider.visibility = View.INVISIBLE
        val strip = groupStrip ?: makeGroupStrip()
        strip.show(group, TabManager.tabsIn(group), tab)
        if (strip.visibility != View.VISIBLE || stripLeaving) {
            stripLeaving = false
            strip.animate().cancel()
            if (strip.visibility != View.VISIBLE) {
                strip.translationY = appBar.translationY
                strip.alpha = 0f
                strip.visibility = View.VISIBLE
            }
            Motion.anim(strip, Motion.SHORT, Motion.enter).alpha(1f).withLayer().start()
        }
    }

    /** The strip is fading away: for the bar's height it has gone already (see [visibleBarPx]). */
    private var stripLeaving = false

    private fun fadeStripAway(strip: GroupStrip) {
        stripLeaving = true
        strip.animate().cancel()
        Motion.anim(strip, Motion.PAGE_OUT_MS, Motion.exit).alpha(0f).withLayer().withEndAction {
            stripLeaving = false
            strip.visibility = View.GONE
            strip.alpha = 1f
        }.start()
    }

    private fun makeGroupStrip(): GroupStrip {
        val strip = GroupStrip(this)
        strip.listener = object : GroupStrip.Listener {
            override fun onTabChosen(tab: Tab) {
                if (tab !== current && tab in TabManager.tabs) TabManager.select(tab)
            }

            // Its usual menu, as when its card is held in the tab grid.
            override fun onTabHeld(tab: Tab) = TabMenu.show(this@MainActivity, tab)

            override fun onNewTab(group: TabGroup) {
                TabManager.newTabInGroup(group)
            }
        }
        // Above the page's covers, as the bar is, and without a shadow.
        strip.elevation = appBar.elevation
        strip.outlineProvider = null
        strip.visibility = View.GONE
        val content = appBar.parent as android.view.ViewGroup
        content.addView(strip, content.indexOfChild(appBar) + 1, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(STRIP_DP)))
        groupStrip = strip
        placeGroupStrip()
        return strip
    }

    /** The strip on the page's side of the bar: below it at the top of the screen, above it at the bottom. */
    private fun placeGroupStrip() {
        val strip = groupStrip ?: return
        val lp = strip.layoutParams as FrameLayout.LayoutParams
        lp.gravity = if (bottomBar) android.view.Gravity.BOTTOM else android.view.Gravity.TOP
        lp.topMargin = if (bottomBar) 0 else toolbarPx
        lp.bottomMargin = if (bottomBar) toolbarPx else 0
        strip.layoutParams = lp
        strip.setLineAtTop(bottomBar)
        strip.translationY = appBar.translationY
        // 3.0.4: in the bar's colours and style (a pill of its own when the bar floats).
        barShown?.let { strip.paint(it) }
    }

    /** How much of the bar shows (px): the group strip's room counts only while the strip itself shows. */
    private fun visibleBarPx(): Int {
        val hiddenStrip = if (stripPx > 0 && (groupStrip?.visibility != View.VISIBLE || stripLeaving)) stripPx else 0
        return (toolbarShown.roundToInt() - hiddenStrip).coerceAtLeast(0)
    }

    // ------------------------------------------------------------------ pull to refresh

    private val ptrTimeout = Runnable { finishPullRefresh() }

    private fun setupPullToRefresh() {
        gestureLayer.page = gecko
        gestureLayer.fingerListener = object : GestureFrameLayout.FingerListener {
            override fun onFingerMove(dy: Float) = this@MainActivity.onFingerMove(dy)
            override fun onFingerUp() = this@MainActivity.onFingerUp()
        }
        gestureLayer.pullListener = object : GestureFrameLayout.PullListener {
            override fun canPull(): Boolean {
                val tab = current ?: return false
                return prefs.pullToRefresh && !ptrRefreshing && fullscreenTab == null && !editing && !switcherOpen &&
                    findBar.visibility != View.VISIBLE && tab.session != null && !tab.showsHome &&
                    toolbarWanted && toolbarShown >= barPx
            }

            override fun onPull(distance: Float) {
                val offset = pullOffset(distance)
                val trigger = dp(64f)
                ptrIndicator.animate().cancel()
                ptrIndicator.visibility = View.VISIBLE
                ptrIndicator.translationY = ptrHiddenY() + offset
                ptrIndicator.rotation = offset * 2.2f
                ptrIndicator.alpha = (offset / trigger).coerceIn(0.2f, 1f)
                val scale = 0.6f + 0.4f * (offset / trigger).coerceAtMost(1f)
                ptrIndicator.scaleX = scale
                ptrIndicator.scaleY = scale
                // 3.0.12: a still shape turned by the finger, grey until a let-go would reload.
                ptrIndicator.still = true
                ptrIndicator.colour = color(if (offset >= trigger) Looks.accent.primary else R.color.text_secondary)
                if (offset >= trigger && !pullArmed) Haptics.tick(ptrIndicator)
                pullArmed = offset >= trigger
            }

            override fun onPullEnd(distance: Float) {
                pullArmed = false
                if (pullOffset(distance) >= dp(64f)) startPullRefresh() else hidePullIndicator()
            }
        }
    }

    /** The finger moves twice as far as the circle, up to a limit. */
    private fun pullOffset(distance: Float) = (distance * 0.5f).coerceAtMost(dp(110f))

    /** Circle tucked under the bottom edge of the toolbar (3.0.4: of the group strip below it). */
    private fun ptrHiddenY() = (if (bottomBar) 0 else barPx) - dp(16f) - dp(40f)

    private fun startPullRefresh() {
        val tab = current ?: return hidePullIndicator()
        ptrRefreshing = true
        ptrStartedAt = System.currentTimeMillis()
        ptrIndicator.colour = color(Looks.accent.primary)
        Motion.anim(ptrIndicator, Motion.SHORT).translationY(ptrHiddenY() + dp(56f)).scaleX(1f).scaleY(1f).alpha(1f).start()
        // 3.0.12: the shape moves (changes form and turns by itself) until the reload has started.
        ptrIndicator.still = false
        handler.removeCallbacks(ptrTimeout)
        handler.postDelayed(ptrTimeout, 6000)
        shownLoading = false
        TabManager.reload(tab)
    }

    /** The reload started: let the spinner turn a little longer, then put it away. */
    private fun finishPullRefresh() {
        if (!ptrRefreshing) return
        val wait = (600 - (System.currentTimeMillis() - ptrStartedAt)).coerceAtLeast(0)
        handler.removeCallbacks(ptrTimeout)
        handler.postDelayed({
            ptrRefreshing = false
            hidePullIndicator()
        }, wait)
    }

    private fun cancelPullRefresh() {
        handler.removeCallbacks(ptrTimeout)
        ptrRefreshing = false
        ptrIndicator.animate().cancel()
        ptrIndicator.visibility = View.GONE
    }

    private fun hidePullIndicator() {
        if (ptrIndicator.visibility != View.VISIBLE) return
        ptrIndicator.animate().cancel()
        Motion.anim(ptrIndicator, Motion.SHORT, Motion.exit).scaleX(0.3f).scaleY(0.3f).alpha(0f).withEndAction {
            if (!ptrRefreshing) ptrIndicator.visibility = View.GONE
        }.start()
    }

    // ------------------------------------------------------------------ new tab animation

    private fun animateNewTab(tab: Tab) {
        bumpTabCount()
        if (tab.isHome) {
            home.animate().cancel()
            home.alpha = 0f
            home.translationY = dp(24f)
            Motion.anim(home, Motion.PAGE_MS, Motion.page).alpha(1f).translationY(0f).withLayer().start()
        } else {
            // The page view can't be animated itself; fade a cover off it instead.
            pageCover.setBackgroundColor(color(if (tab.incognito) R.color.incognito_bg else R.color.page_bg))
            pageCover.animate().cancel()
            pageCover.alpha = 1f
            pageCover.translationY = 0f
            pageCover.visibility = View.VISIBLE
            // 3.0: while the tab left has its picture taken (onLeavingTab), the view still shows that
            // tab's page: the cover stays whole until the new tab's page is in it.
            coverWaitsForLeaving = leavingTab != null
            // 3.0.11: and until the new page has really drawn, not for a set time: the cover used to fade
            // at once and the engine's own colour (grey in the dark look) showed until the site's first
            // paint. Not for ever: a page that never paints gives the cover up after NEW_TAB_COVER_MAX_MS.
            coverWaitsForPaint = tab
            coverPaintSeen = false
            coverIsStart = false
            // A page still loading must draw some of its content (its first frame is only the engine's
            // background); one that loaded behind, opened in the background, is there with its first frame.
            coverNeedsContent = tab.loading
            handler.removeCallbacks(coverPaintTimeout)
            // 3.0.13: a page that first waits for the ad blocker (a link from another app as Swift
            // starts) gets its time limit once it loads (onTabUpdated): it ran out while it waited.
            coverLimitRunning = !TabManager.isRestoring(tab)
            if (coverLimitRunning) handler.postDelayed(coverPaintTimeout, NEW_TAB_COVER_MAX_MS)
        }
    }

    /**
     * 3.0.13: [tab]'s page waits for the ad blocker as Swift starts (it used to be under the start-up
     * screen with its loader): its area shows Swift's own colour, as a new tab's does, under the bar
     * with its loading line, until the page is drawn. No time limit while it waits ([onTabUpdated]
     * starts one once the page loads); Load now comes as a message ([updateAdBlockWait]).
     */
    private fun showStartCover(tab: Tab) {
        // 3.2.5: with the tab's picture from last time on the colour, when it has one (StartPicture).
        StartPicture.show(pageCover, tab, color(if (tab.incognito) R.color.incognito_bg else R.color.page_bg)) {
            coverWaitsForPaint === tab && !coverPaintSeen
        }
        pageCover.animate().cancel()
        pageCover.alpha = 1f
        pageCover.translationY = 0f
        pageCover.visibility = View.VISIBLE
        coverWaitsForLeaving = false
        coverWaitsForPaint = tab
        coverPaintSeen = false
        coverIsStart = true
        coverAwaitingScroll = false
        coverNeedsContent = true
        handler.removeCallbacks(coverPaintTimeout)
        coverLimitRunning = !TabManager.isRestoring(tab)
        if (coverLimitRunning) handler.postDelayed(coverPaintTimeout, START_PAGE_LIMIT_MS)
    }

    /** 3.0.11: the new tab whose page the cover waits for (see [animateNewTab]); null when it doesn't wait. */
    private var coverWaitsForPaint: Tab? = null
    private var coverPaintSeen = false
    private var coverNeedsContent = true
    private val coverPaintTimeout = Runnable { stopCoverWait() }

    /** 3.0.13: the cover's time limit runs (a start's cover gets one only once its page loads). */
    private var coverLimitRunning = false

    /**
     * 3.3.1: the cover is the start's (its page waited for the ad blocker, under the tab's picture): it
     * goes once the page has loaded and is back where it was scrolled, as a woken tab's picture does
     * (TabSwipe). It went at the page's first paint: a page only half drawn showed (no styles yet, its
     * pictures' descriptions), then the page.
     */
    private var coverIsStart = false

    /** 3.3.1: the start's page has loaded at its top: a moment for the engine to scroll it back. */
    private var coverAwaitingScroll = false
    private val coverScrollWaited = Runnable { coverWaitsForPaint?.let { if (coverAwaitingScroll) startCoverOnScreen(it) } }

    /**
     * 3.0.11: the waited-for tab's page drew something. The engine says so before the picture reaches
     * the screen (by over a second on a slow GPU), so, as the start-up screen does, the cover goes once
     * the page can be read back from the screen, or after START_PAGE_DRAW_MS whatever happens.
     */
    private fun coverPagePainted(tab: Tab) {
        if (tab !== coverWaitsForPaint || coverPaintSeen) return
        coverPaintSeen = true
        // 3.3.1: the start's cover waits for the page to have loaded (startCoverLetGo); its time limit runs.
        if (coverIsStart) {
            startCoverLetGo(tab)
            return
        }
        handler.removeCallbacks(coverPaintTimeout)
        handler.postDelayed(coverPaintTimeout, START_PAGE_DRAW_MS)
        if (tab.session?.isOpen == true && gecko.session === tab.session) {
            gecko.capturePixels().accept({ picture ->
                picture?.recycle()
                if (coverWaitsForPaint === tab) stopCoverWait()
            }, { _ -> if (coverWaitsForPaint === tab) stopCoverWait() })
        } else {
            stopCoverWait()
        }
    }

    /**
     * 3.3.1: the start's page drew: its cover goes once the page has loaded and is back where it was
     * scrolled (the engine does that just after loading; a page that was at its top gets a moment for
     * it), and that is on the screen.
     */
    private fun startCoverLetGo(tab: Tab) {
        if (tab !== coverWaitsForPaint || !coverIsStart || !coverPaintSeen || tab.loading || coverAwaitingScroll) return
        if (tab.pageY > 0f) {
            startCoverOnScreen(tab)
            return
        }
        coverAwaitingScroll = true
        handler.postDelayed(coverScrollWaited, START_SCROLL_WAIT_MS)
    }

    /** 3.3.1: the start's page is ready under its cover: the cover goes once that is on the screen. */
    private fun startCoverOnScreen(tab: Tab) {
        handler.removeCallbacks(coverScrollWaited)
        if (tab !== coverWaitsForPaint) return
        coverAwaitingScroll = false
        if (tab.session?.isOpen == true && gecko.session === tab.session) {
            gecko.capturePixels().accept({ picture ->
                picture?.recycle()
                if (coverWaitsForPaint === tab) stopCoverWait()
            }, { _ -> if (coverWaitsForPaint === tab) stopCoverWait() })
        } else {
            stopCoverWait()
        }
    }

    /** 3.0.11: the cover waits no more for the new tab's page: it fades, unless the tab left is still having its picture taken. */
    private fun stopCoverWait() {
        handler.removeCallbacks(coverPaintTimeout)
        handler.removeCallbacks(coverScrollWaited)
        coverAwaitingScroll = false
        if (coverWaitsForPaint == null) return
        coverWaitsForPaint = null
        coverLimitRunning = false
        if (!coverWaitsForLeaving && !isDestroyed) fadePageCover()
    }

    /** 3.0.10: the tab whose site, opened from the home page, the home page waits for before fading. */
    private var homeLeaving: Tab? = null
    private val homeLeaveTimeout = Runnable { fadeHomeAway() }

    private fun fadeHomeAway() {
        handler.removeCallbacks(homeLeaveTimeout)
        if (homeLeaving == null) return
        homeLeaving = null
        home.animate().cancel()
        Motion.anim(home, Motion.PAGE_MS, Motion.exit).alpha(0f).withEndAction {
            if (home.leaving && homeLeaving == null) hideHomeNow()
        }.start()
    }

    private fun hideHomeNow() {
        handler.removeCallbacks(homeLeaveTimeout)
        homeLeaving = null
        home.animate().cancel()
        if (home.visibility == View.VISIBLE) home.releasePictures()
        home.visibility = View.GONE
        home.alpha = 1f
        home.leaving = false
        // The line under the bar comes back with the page.
        showGroupStrip()
    }

    /** 3.0: the new tab's cover fades once the tab left has its picture (see [animateNewTab]). */
    private var coverWaitsForLeaving = false

    private fun fadePageCover() {
        Motion.anim(pageCover, Motion.PAGE_MS, Motion.page).alpha(0f).translationY(0f).withLayer().withEndAction {
            pageCover.visibility = View.GONE
        }.start()
    }

    private fun bumpTabCount() = Motion.bump(tabsCount, 1.2f)

    // ------------------------------------------------------------------ pop-ups, redirects, external apps

    override fun onBlocked(tab: Tab, url: String, popup: Boolean) {
        if (tab !== current || isFinishing) return
        val now = System.currentTimeMillis()
        lastBlocked?.let { (u, t) -> if (u == url && now - t < 1500) return }
        lastBlocked = url to now
        val host = UrlUtils.host(url) ?: url
        val text = if (popup) "Blocked a pop-up to $host" else "Blocked a redirect to $host"
        snack(text, "Open") {
            if (popup) TabManager.newTab(url, parent = tab) else TabManager.load(tab, url)
        }
    }

    private fun torrentAdded() = snack("Added to your downloads", "View") { openDownloads() }

    /** A .torrent file a page sent: read (it is small), then its panel. */
    private fun readTorrent(tab: Tab, response: WebResponse) {
        lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    response.body?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            // No torrent file is this big: something else.
                            if (out.size() > 20 * 1024 * 1024) return@use null
                        }
                        out.toByteArray()
                    }
                }.getOrNull()
            }
            closeIfOnlyDownload(tab, response.uri)
            // 3.0: from an incognito tab, the panel says the torrent isn't incognito.
            if (bytes == null) snack("Couldn't read this torrent file") else TorrentSheet.file(this@MainActivity, bytes, tab.incognito) { torrentAdded() }
        }
    }

    override fun onExternalApp(tab: Tab, url: String, offer: Boolean) {
        if (tab !== current) return
        // 3.2.5: who asks, by name; one question at a time (Tab.askingAppAt, SessionFactory drops others).
        val asker = UrlUtils.siteName(tab.url).ifEmpty { "This page" }
        // 2.9.2: magnet links are torrents, which Swift downloads itself.
        if (url.startsWith("magnet:", ignoreCase = true)) {
            // 3.2.5: without a tap, only offered: the panel comes if the user taps the message.
            if (offer) {
                val page = tab.url
                snack("$asker wanted to open a torrent", "Open") { if (tab === current && tab.url == page) onExternalApp(tab, url) }
                return
            }
            tab.askingAppAt = System.currentTimeMillis()
            TorrentSheet.magnet(this, url, tab.incognito, from = asker, onClose = { tab.askingAppAt = 0L }) { torrentAdded() }
            return
        }
        val intent = try {
            if (url.startsWith("intent:")) Intent.parseUri(url, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, Uri.parse(url))
        } catch (e: Exception) {
            return
        }
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.component = null
        intent.selector = null
        // 3.0: as in Chrome, a page can't hand another app a way into Swift's own files: no
        // permissions to read or write what a link points to, nothing attached, and no content: or
        // file: links at all (they could reach the Private folder, downloads, problem reports).
        intent.flags = intent.flags and (
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            ).inv()
        intent.clipData = null
        // 3.2.5: an offer that can't be made good is no offer (no fallback page loads without a tap either).
        if (offer && (UrlUtils.isLocalFile(intent.scheme) || packageManager.resolveActivity(intent, 0) == null)) return
        if (UrlUtils.isLocalFile(intent.scheme)) {
            L.w("A page's link to an app pointed at a file on the phone: not opened")
            val fallback = intent.getStringExtra("browser_fallback_url")
            if (fallback != null && UrlUtils.isHttp(fallback)) TabManager.load(tab, fallback) else snack("This link can't be opened")
            return
        }
        val resolved = packageManager.resolveActivity(intent, 0)
        if (resolved == null) {
            val fallback = intent.getStringExtra("browser_fallback_url")
            if (fallback != null && UrlUtils.isHttp(fallback)) TabManager.load(tab, fallback)
            else snack("No app on your phone can open this link")
            return
        }
        val app = resolved.loadLabel(packageManager)
        // 3.2.5: followed without a tap: a message the user may tap (it goes by itself); never opened without it.
        if (offer) {
            val page = tab.url
            snack("$asker wanted to open $app", "Open") {
                // 3.2.5: only for the tab and page that offered it (not another tab's, after switching).
                if (tab !== current || tab.url != page) return@snack
                try {
                    startActivity(intent)
                } catch (e: Exception) {
                    snack("Couldn't open the app")
                }
            }
            return
        }
        tab.askingAppAt = System.currentTimeMillis()
        MaterialAlertDialogBuilder(this)
            .setTitle("Open in $app?")
            .setMessage("$asker wants to open $app.")
            .setPositiveButton("Open") { _, _ ->
                try {
                    startActivity(intent)
                } catch (e: Exception) {
                    snack("Couldn't open the app")
                }
            }
            .setNegativeButton("Stay here", null)
            .setOnDismissListener { tab.askingAppAt = 0L }
            .showImmersive()
    }

    // ------------------------------------------------------------------ downloads

    override fun onExternalResponse(tab: Tab, response: WebResponse) {
        val disposition = response.headers["Content-Disposition"]
        val mime = response.headers["Content-Type"]?.substringBefore(';')?.trim()
        val name = UrlUtils.fileName(response.uri, disposition, mime)
        val size = response.headers["Content-Length"]?.toLongOrNull() ?: -1
        // 2.9.2: a .torrent file opens the torrent panel instead of being saved.
        if (mime == "application/x-bittorrent" || name.endsWith(".torrent", ignoreCase = true)) {
            readTorrent(tab, response)
            return
        }
        val start = {
            withStorage {
                // 3.2.8: for when it is asked for again (a resume, a later try): some sites want to know where from.
                val again = HashMap<String, String>()
                again["user-agent"] = com.swiftbrowser.engine.UserAgent.forTab(tab.desktop)
                UrlUtils.refererFor(tab.url, response.uri)?.let { again["referer"] = it }
                Downloads.startFromResponse(tab.profileId, response, name, mime, tab.url, tab.incognito, again)
                snack("Downloading $name", "View") { openDownloads() }
            }
        }
        if (!prefs.confirmDownloads) {
            start()
            closeIfOnlyDownload(tab, response.uri)
            return
        }
        var started = false
        MaterialAlertDialogBuilder(this)
            .setTitle("Download file?")
            .setMessage(name + if (size > 0) "\n${UrlUtils.formatBytes(size)}" else "")
            .setPositiveButton("Download") { _, _ ->
                started = true
                start()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener {
                if (!started) {
                    try {
                        response.body?.close()
                    } catch (_: Exception) {
                    }
                }
                closeIfOnlyDownload(tab, response.uri)
            }
            .showImmersive()
    }

    /**
     * A tab opened just for a file (a link to a download, a file opened from another app) shows
     * nothing; it closes, so it doesn't ask to download again every time Swift starts.
     */
    private fun closeIfOnlyDownload(tab: Tab, fileUrl: String) {
        if (tab.canGoBack || tab !in TabManager.tabs) return
        if (tab.url != fileUrl && !tab.isBlank) return
        L.d("Closing a tab that only led to a download")
        TabManager.close(tab)
    }

    /** Asks for storage access once; downloads go to the app's own folder if refused. */
    fun withStorage(action: () -> Unit) {
        // 3.2.1: once, a moment into a download: Android may stop it in the background, and how to prevent that.
        com.swiftbrowser.core.KeepRunning.hintOnDownload(this)
        if (Downloads.hasStoragePermission(this)) {
            action()
            NotificationAccess.askOnce(this)
        } else {
            requestAndroidPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                action()
                // 3.0.6: a download's progress and "Downloaded" are notifications (Android 13+ asks first).
                NotificationAccess.askOnce(this)
            }
        }
    }

    /** Downloads a link or media file found on the page. */
    fun downloadUrl(tab: Tab, url: String, nameHint: String? = null, again: Boolean = false) {
        if (url.startsWith("blob:") || url.startsWith("mediasource:")) {
            snack("This video is streamed in pieces. Use the download button in the address bar.")
            return
        }
        if (url.startsWith("data:") || !UrlUtils.isHttp(url)) {
            snack("This link can't be downloaded")
            return
        }
        if (!again && sameDownload(tab, url) { downloadUrl(tab, url, nameHint, again = true) }) return
        Helper.lookupHeaders(url) { found ->
            val headers = HashMap(found)
            if (!headers.containsKey("referer") && UrlUtils.isHttp(tab.url)) headers["referer"] = tab.url
            // 3.0.1: the browser name the page saw (a desktop tab's is the desktop one).
            if (headers.keys.none { it.equals("user-agent", true) }) headers["user-agent"] = com.swiftbrowser.engine.UserAgent.forTab(tab.desktop)
            if (url.contains(".m3u8", ignoreCase = true)) {
                Sheets.downloadHls(this, tab, url, headers)
                return@lookupHeaders
            }
            withStorage {
                val name = nameHint ?: UrlUtils.fileName(url, null, null)
                Downloads.startUrl(tab.profileId, url, name, UrlUtils.mimeFromName(name), headers, tab.url, tab.incognito)
                snack("Downloading $name", "View") { openDownloads() }
            }
        }
    }

    /**
     * 3.0.1: [url] was downloaded before in [tab]'s profile (incognito or not). Still going: Downloads
     * shows it instead of a second copy. Finished, with its file still there: Show or Download again
     * ([again]). True when that was handled here; false: download as usual.
     */
    fun sameDownload(tab: Tab, url: String, again: () -> Unit): Boolean {
        val item = Downloads.findSame(url, tab.profileId, tab.incognito) ?: return false
        val there = item.filePath.isNotEmpty() && java.io.File(item.filePath).exists()
        return when (com.swiftbrowser.download.DownloadRules.again(item.status, there)) {
            com.swiftbrowser.download.DownloadRules.Again.NEW -> false
            com.swiftbrowser.download.DownloadRules.Again.BUSY -> {
                snack("${item.fileName} is already downloading", "View") { openDownloads() }
                true
            }
            com.swiftbrowser.download.DownloadRules.Again.DONE -> {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Downloaded before")
                    .setMessage("${item.fileName} is already in your downloads.")
                    .setPositiveButton("Download again") { _, _ -> again() }
                    .setNeutralButton("Show") { _, _ -> openDownloads() }
                    .setNegativeButton(android.R.string.cancel, null)
                    .showImmersive()
                true
            }
        }
    }

    fun openDownloads() {
        startActivity(Intent(this, DownloadsActivity::class.java))
    }

    fun openList(cls: Class<out Activity>) {
        openUrlLauncher.launch(Intent(this, cls))
    }

    /**
     * 3.2.1: Settings on one of its pages ([topic]: the page's name there, as "ABOUT"), for the menu's
     * "Help and feedback". [only]: Back leaves Settings from that page instead of showing the rest.
     */
    fun openSettings(topic: String, only: Boolean = false) {
        openUrlLauncher.launch(
            Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_TOPIC, topic).putExtra(SettingsActivity.EXTRA_ONLY, only),
        )
    }

    // ------------------------------------------------------------------ context menu

    override fun onContextMenu(tab: Tab, element: GeckoSession.ContentDelegate.ContextElement) {
        // On a full-screen video a held finger means double speed, not this menu.
        if (fullscreenTab != null && prefs.videoTaps) return
        val actions = ArrayList<Sheets.Action>()
        val link = element.linkUri
        val src = element.srcUri
        val isImage = element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE
        val isMedia = element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO ||
            element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_AUDIO
        val mediaWord = if (element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_AUDIO) "sound" else "video"
        if (link != null) {
            // The main things to do with a link are the big buttons; a picture inside the link
            // gets its own rows below.
            actions += Sheets.Action(R.drawable.ic_open_new, "New tab", primary = true) { TabManager.newTab(link, parent = tab) }
            actions += Sheets.Action(R.drawable.ic_tab, "Background", primary = true) { TabManager.newTab(link, parent = tab, select = false) }
            if (!tab.incognito) actions += Sheets.Action(R.drawable.ic_incognito, "Incognito", primary = true) { TabManager.newTab(link, parent = tab, incognito = true) }
            actions += Sheets.Action(R.drawable.ic_share, "Share", primary = true) { share(link) }
            // 3.0.11: a look at the page in a sheet, without a tab.
            if (UrlUtils.isHttp(link)) actions += Sheets.Action(R.drawable.ic_visibility, "Preview") { LinkPreview.show(this, tab, link) }
            actions += Sheets.Action(R.drawable.ic_copy, "Copy link") { copy(link) }
            element.linkText?.trim()?.takeIf { it.isNotEmpty() && it != link }?.let { text ->
                actions += Sheets.Action(R.drawable.ic_link_text, "Copy link text") { copy(text) }
            }
            actions += Sheets.Action(R.drawable.ic_download, "Download link") { downloadUrl(tab, link) }
        }
        if (src != null) {
            val main = link == null
            when {
                isImage -> {
                    actions += Sheets.Action(R.drawable.ic_image, if (main) "Open" else "Open picture", primary = main) { TabManager.newTab(src, parent = tab) }
                    actions += Sheets.Action(R.drawable.ic_download, if (main) "Save" else "Save picture", primary = main) { downloadUrl(tab, src) }
                    if (main && UrlUtils.isHttp(src)) actions += Sheets.Action(R.drawable.ic_share, "Share", primary = true) { share(src) }
                    actions += Sheets.Action(R.drawable.ic_link, if (main) "Copy" else "Copy picture link", primary = main) { copy(src) }
                    // 3.0.11: find where else it is, what it shows (only a picture on the web has an address to send).
                    if (UrlUtils.isHttp(src)) actions += Sheets.Action(R.drawable.ic_search, "Search this picture") {
                        TabManager.newTab(com.swiftbrowser.core.SearchEngine.current.pictureSearchUrl(src), parent = tab)
                    }
                }
                isMedia -> {
                    actions += Sheets.Action(R.drawable.ic_download, if (main) "Save" else "Save $mediaWord", primary = main) { downloadUrl(tab, src) }
                    if (UrlUtils.isHttp(src)) actions += Sheets.Action(R.drawable.ic_movie, if (main) "Open" else "Open $mediaWord", primary = main) { TabManager.newTab(src, parent = tab) }
                    actions += Sheets.Action(R.drawable.ic_link, if (main) "Copy" else "Copy $mediaWord link", primary = main) { copy(src) }
                }
            }
        }
        if (actions.isEmpty()) return
        Haptics.hold(gecko)
        // What it is (the link's words, a picture's description), then its address.
        val title = (element.linkText ?: element.title ?: element.altText)?.trim()?.replace(Regex("\\s+"), " ")?.take(140)
            ?.takeIf { it.isNotEmpty() && it != link }
            ?: when (element.type) {
                GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE -> "Picture"
                GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO -> "Video"
                GeckoSession.ContentDelegate.ContextElement.TYPE_AUDIO -> "Sound"
                else -> null
            }
        val target = link ?: src
        Sheets.actions(
            this,
            title,
            target?.let { UrlUtils.siteName(it) },
            actions,
            icon = if (isImage && src != null) null else target?.let { com.swiftbrowser.core.Favicons.cached(it) },
            fullAddress = target?.takeIf { !it.startsWith("data:") },
            preview = src.takeIf { isImage },
        )
    }

    fun copy(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("link", text))
        if (Messages.saysCopied) snack("Copied")
    }

    fun share(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            // 3.2.4: with Swift's own buttons for a web address on Android 14 and later (ShareSheet).
            startActivity(ShareSheet.chooser(this, intent, text))
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ full-screen video

    override fun onFullScreen(tab: Tab, fullScreen: Boolean) {
        if (tab !== current) return
        // 3.2.1: in picture-in-picture's small window the bars stay away whatever the page does.
        if (PictureInPicture.onPageFullScreen(this, tab, fullScreen)) return
        if (fullScreen) {
            // 3.2.8: without 3.2.5's "… is full screen" message: the user's choice, nothing covers a video.
            enterFullscreen(tab)
            EdgeToEdge.overCutout(this, true)
            showVideoBrightness()
        } else {
            exitFullscreen()
        }
    }

    /**
     * 3.2.1: picture-in-picture's small window shows the page alone ([on]): Swift's bars and what it
     * lays over the page go as they do for a full-screen video, without asking the page for full
     * screen (PictureInPicture has its video fill the page instead). [shrinking]: the screen is
     * about to shrink into the window with the video on show, so without full screen's moment of
     * black. Off: the bars are back, unless the page is in full screen itself by then.
     */
    fun showPageOnly(tab: Tab, on: Boolean, shrinking: Boolean = false) {
        if (on) {
            Messages.dismiss()
            hideResumeChip(null)
            selectionMenu.dismiss()
            switcherView?.close()
            if (fullscreenTab == null) {
                enterFullscreen(tab)
                if (shrinking) fadeFullscreenCover()
            }
            // 3.2.8: the video's own brightness isn't the whole phone's round the small window.
            setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        } else if (fullscreenTab != null && fullscreenTab?.fullscreen != true) {
            exitFullscreen()
        } else if (fullscreenTab != null) {
            showVideoBrightness()
        }
    }

    /** 3.2.8: a video in full screen is as bright as it was last made by swiping, if it was. */
    private fun showVideoBrightness() {
        if (prefs.videoGestures && prefs.videoBrightness > 0f) setBrightness(prefs.videoBrightness.coerceIn(VIDEO_DIM_LEAST, 1f))
    }

    private fun setBrightness(b: Float) {
        if (window.attributes.screenBrightness != b) window.attributes = window.attributes.apply { screenBrightness = b }
    }

    private fun enterFullscreen(tab: Tab) {
        // 3.0.11: Swift no longer turns the screen itself ("Turn full-screen videos sideways" is gone):
        // the phone's own auto-rotate decides.
        coverFullscreenSwitch(turns = false)
        ChromeMenu.dismiss()
        stopEditing()
        cancelPullRefresh()
        applyToolbarShown(0f)
        fullscreenTab = tab
        // 3.2.8: nothing covers the video: messages wait, and "Continue from…" is there again after it.
        Messages.setQuiet(this, true)
        resumeChip?.visibility = View.GONE
        pageTop?.hide()
        appBar.visibility = View.GONE
        // 3.0.4: the group strip goes too (its room with the bar's, below).
        updateGroupStrip()
        // The video gets the whole screen: no room is kept for the toolbar, as in Firefox. Without
        // this the page stays laid out below a toolbar-high empty strip.
        gecko.setDynamicToolbarMaxHeight(0)
        gecko.setVerticalClipping(0)
        findBar.visibility = View.GONE
        // 3.2.1: the video button goes through the one place that shows the bar's buttons (it comes back with the bar).
        showBarButtons()
        hideSystemBars()
        gestureLayer.setVideoMode(true, swipes = prefs.videoGestures, taps = prefs.videoTaps)
        updateKeepScreenOn()
    }

    private fun exitFullscreen() {
        handler.removeCallbacks(fullscreenBackFallback)
        if (fullscreenTab == null) return
        coverFullscreenSwitch(turns = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
        fullscreenTab = null
        appBar.visibility = View.VISIBLE
        // 3.0.4: with the group strip's room again when the tab is in a group (it shows with updateAll, below).
        stripWanted = if (stripState() == TabRules.Strip.NONE) 0 else dp(STRIP_DP)
        stripPx = stripWanted
        placePageCovers()
        gecko.setDynamicToolbarMaxHeight(barPx)
        toolbarWanted = false
        showToolbar()
        applySystemBars()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        gestureLayer.setVideoMode(false, swipes = false, taps = false)
        brightnessSwiped = false
        setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        hud.visibility = View.GONE
        EdgeToEdge.overCutout(this, false)
        updateKeepScreenOn()
        updateAll()
        resumeChip?.visibility = View.VISIBLE
        Messages.setQuiet(this, false, messageOffset())
    }

    // ------------------------------------------------------------------ 3.0.10: full screen through black

    // A view in the page's own box (where the new tab's cover is), not over the window: with the
    // page's surface filling the screen, neither a drawing over the window nor a view added to it showed.
    private var fullscreenCover: View? = null
    private var coveredSize = 0L
    private val liftFullscreenCover = Runnable { fadeFullscreenCover() }
    private val fullscreenSizeWatch = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
        val size = (v.width.toLong() shl 32) or v.height.toLong()
        if (size != coveredSize) {
            coveredSize = size
            // The window has its new size: the page gets a moment to draw in it.
            handler.removeCallbacks(liftFullscreenCover)
            handler.postDelayed(liftFullscreenCover, (FULLSCREEN_SETTLE_MS * animationScale()).toLong())
        }
    }

    /**
     * Into or out of full screen: black over the screen while the phone turns and the page lays
     * itself out again at the new size (that jumped in view), then the video fades in.
     */
    private fun coverFullscreenSwitch(turns: Boolean) {
        if (!Motion.enabled(this) || !built) return
        val decor = window.decorView
        val host = pageCover.parent as? android.view.ViewGroup ?: return
        val cover = fullscreenCover ?: View(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            alpha = 0f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }.also {
            host.addView(it, android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
            fullscreenCover = it
        }
        cover.animate().cancel()
        cover.animate().alpha(1f).setDuration(90).start()
        coveredSize = (decor.width.toLong() shl 32) or decor.height.toLong()
        decor.removeOnLayoutChangeListener(fullscreenSizeWatch)
        decor.addOnLayoutChangeListener(fullscreenSizeWatch)
        handler.removeCallbacks(liftFullscreenCover)
        // Lifted after the new size (above), or after this long at most (shorter when the phone doesn't turn).
        val most = if (turns) FULLSCREEN_COVER_MAX_MS else FULLSCREEN_COVER_STILL_MS
        handler.postDelayed(liftFullscreenCover, (most * animationScale()).toLong())
    }

    /** The phone's animation speed (1: normal), so the cover's waits keep step with its fades. */
    private fun animationScale(): Float =
        android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f).coerceIn(0f, 10f)

    private fun fadeFullscreenCover() {
        handler.removeCallbacks(liftFullscreenCover)
        window.decorView.removeOnLayoutChangeListener(fullscreenSizeWatch)
        val cover = fullscreenCover ?: return
        cover.animate().cancel()
        cover.animate().alpha(0f).setDuration(220).setInterpolator(Motion.standard).withEndAction {
            if (fullscreenCover === cover) {
                (cover.parent as? android.view.ViewGroup)?.removeView(cover)
                fullscreenCover = null
            }
        }.start()
    }

    // ------------------------------------------------------------------ 3.0.10: the dark/light picture

    /** The page reloads in the new colours (onCreate after a dark/light switch): the picture waits for it. */
    private var themeReloading = false
    private var themePictureFade: (() -> Unit)? = null
    private val themePictureTimeout = Runnable { releaseThemePicture() }

    /** The page view and where it is in the window, for the picture taken before a switch (null: no page in sight). */
    fun pageForPicture(): Pair<SwiftGeckoView, android.graphics.Rect>? {
        if (!::gecko.isInitialized || gecko.session == null || home.visibility == View.VISIBLE || gecko.visibility != View.VISIBLE) return null
        if (gecko.width <= 0 || gecko.height <= 0) return null
        val at = IntArray(2)
        gecko.getLocationInWindow(at)
        return gecko to android.graphics.Rect(at[0], at[1], at[0] + gecko.width, at[1] + gecko.height)
    }

    /** ThemeFade's picture fades once the reloaded page is drawn (or after a moment); false: no reload to wait for. */
    fun afterPageRedrawn(fade: () -> Unit): Boolean {
        if (!themeReloading) return false
        themeReloading = false
        themePictureFade = fade
        handler.postDelayed(themePictureTimeout, THEME_PICTURE_MAX_MS)
        return true
    }

    private fun releaseThemePicture() {
        handler.removeCallbacks(themePictureTimeout)
        val fade = themePictureFade ?: return
        themePictureFade = null
        fade()
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    /**
     * Full screen browsing (menu or Settings): Android's status and navigation bars are hidden; a
     * swipe in from the top or bottom edge shows them for a moment over the page.
     */
    fun applySystemBars() {
        // A full-screen video keeps them hidden either way.
        if (fullscreenTab != null) return
        if (prefs.fullScreen) hideSystemBars()
        else WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Dialogs (e.g. playback speed) bring the system bars back on Android 7; hide them again.
        // Also follows a change made in Settings.
        if (!hasFocus) return
        if (fullscreenTab != null) hideSystemBars() else applySystemBars()
    }

    private val hideHud = Runnable {
        hud.animate().cancel()
        hud.animate().alpha(0f).setDuration(150).withEndAction { hud.visibility = View.GONE }.start()
    }

    private fun setupGestures() {
        gestureLayer.listener = object : GestureFrameLayout.Listener {
            override fun onSwipe(leftSide: Boolean, delta: Float) {
                if (leftSide) changeBrightness(delta) else changeVolume(delta)
            }

            override fun onSwipeEnd() {
                if (brightnessSwiped) {
                    brightnessSwiped = false
                    // 3.2.8: the next video in full screen starts with it.
                    window.attributes.screenBrightness.takeIf { it >= 0f }?.let { prefs.videoBrightness = it.coerceIn(VIDEO_DIM_LEAST, 1f) }
                }
                handler.removeCallbacks(hideHud)
                handler.postDelayed(hideHud, 700)
            }

            override fun onDoubleTap(leftSide: Boolean) {
                val tab = fullscreenTab ?: return
                val step = if (leftSide) -prefs.videoSkip else prefs.videoSkip
                val now = SystemClock.uptimeMillis()
                // Taps in a row add up, as in YouTube: +10, +20, +30 s...
                skipRun = if (now - lastSkipAt < 1200 && (skipRun > 0) == (step > 0)) skipRun + step else step
                lastSkipAt = now
                Helper.seek(tab, step.toDouble())
                showHud(if (leftSide) R.drawable.ic_fast_rewind else R.drawable.ic_fast_forward, "${if (skipRun > 0) "+" else "−"}${abs(skipRun)} s", if (leftSide) -1 else 1)
                handler.postDelayed(hideHud, 700)
            }

            override fun onHold(start: Boolean) {
                val tab = fullscreenTab
                val rate = prefs.videoHoldTenths / 10.0
                if (tab != null) Helper.holdSpeed(tab, start, rate)
                if (start && tab != null) {
                    showHud(R.drawable.ic_fast_forward, formatSpeed(rate))
                } else {
                    handler.removeCallbacks(hideHud)
                    if (hud.visibility == View.VISIBLE) hideHud.run()
                }
            }
        }
    }

    /** 3.2.8: the brightness was changed by the swipe under way. */
    private var brightnessSwiped = false

    private var skipRun = 0
    private var lastSkipAt = 0L

    fun formatSpeed(rate: Double): String =
        (if (rate % 1.0 == 0.0) rate.toInt().toString() else rate.toString().trimEnd('0')) + "×"

    private fun tinted(res: Int) = ContextCompat.getDrawable(this, res)?.mutate()?.also { it.setTint(0xFFFFFFFF.toInt()) }

    private fun changeBrightness(delta: Float) {
        val lp = window.attributes
        var b = lp.screenBrightness
        if (b < 0) b = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        b = (b + delta * 1.2f).coerceIn(0.02f, 1f)
        lp.screenBrightness = b
        window.attributes = lp
        brightnessSwiped = true
        showHud(R.drawable.ic_brightness, "${(b * 100).toInt()}%")
    }

    private fun changeVolume(delta: Float) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        volumeAccumulator += delta * max * 1.2f
        var cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val steps = volumeAccumulator.toInt()
        if (steps != 0) {
            cur = (cur + steps).coerceIn(0, max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, cur, 0)
            volumeAccumulator -= steps
        }
        showHud(R.drawable.ic_volume, "${if (max > 0) cur * 100 / max else 0}%")
    }

    /** A double tap's readout on its side of the screen, where the eyes are; the rest in the middle (as the player's). */
    private fun placeHud(side: Int) {
        val lp = hud.layoutParams as? FrameLayout.LayoutParams ?: return
        val gravity = when {
            side < 0 -> android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
            side > 0 -> android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END
            else -> android.view.Gravity.CENTER
        }
        if (lp.gravity == gravity) return
        lp.gravity = gravity
        lp.marginStart = if (side != 0) dp(48f).toInt() else 0
        lp.marginEnd = if (side != 0) dp(48f).toInt() else 0
        hud.layoutParams = lp
    }

    private fun showHud(icon: Int, text: String, side: Int = 0) {
        placeHud(side)
        hud.text = text
        hud.setCompoundDrawablesRelativeWithIntrinsicBounds(tinted(icon), null, null, null)
        if (hud.visibility != View.VISIBLE || hud.alpha < 1f) {
            hud.animate().cancel()
            if (hud.visibility != View.VISIBLE) hud.alpha = 0f
            hud.visibility = View.VISIBLE
            hud.animate().alpha(1f).setDuration(120).start()
        }
        handler.removeCallbacks(hideHud)
    }

    // ------------------------------------------------------------------ find in page

    private fun setupFindBar() {
        findEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                dimFindButtons()
                find(s?.toString() ?: "", backwards = false, again = false)
            }
        })
        findEdit.setOnEditorActionListener { _, _, _ ->
            find(findEdit.text.toString(), backwards = false, again = true)
            true
        }
        findViewById<View>(R.id.find_next).setOnClickListener { find(findEdit.text.toString(), false, true) }
        findViewById<View>(R.id.find_prev).setOnClickListener { find(findEdit.text.toString(), true, true) }
        findViewById<View>(R.id.find_close).setOnClickListener { closeFind() }
        for (b in findButtons) Ui.pressable(b, Motion.PRESS_ICON, morph = false)
        dimFindButtons()
    }

    /** Previous and Next look unavailable with nothing typed (they still answer, as before). */
    private fun dimFindButtons() {
        val alpha = if (findEdit.text.isNullOrEmpty()) Ui.DISABLED_ALPHA else 1f
        findButtons[0].alpha = alpha
        findButtons[1].alpha = alpha
    }

    /** The count in the bar's soft colour; "0/0" (nothing found) in its red. */
    private fun styleFindCount() {
        findCount.setTextColor(if (findCount.text.toString() == "0/0") barShown?.danger ?: Ui.danger(this) else barShown?.icon ?: color(R.color.text_secondary))
    }

    fun openFind() {
        if (current?.session == null) return
        selectionMenu.dismiss()
        stopEditing()
        showToolbar()
        Motion.fadeIn(findBar, fromDy = 16, duration = Motion.SHORT)
        // 3.2.8: the last search is there, ready to go on with (Enter, or the arrows) or to type over.
        findWaits = true
        findEdit.setText(current?.let { if (it.incognito) it.findText else lastFind }.orEmpty())
        findWaits = false
        findFor = null
        findCount.text = ""
        styleFindCount()
        findEdit.requestFocus()
        findEdit.selectAll()
        showKeyboard(findEdit)
    }

    /** 3.2.8: the last search in a page (an incognito tab's is kept with the tab: [Tab.findText]). */
    private var lastFind = ""

    /** 3.2.8: what the engine is searching the page for now; null: nothing yet. */
    private var findFor: String? = null

    /** 3.2.8: the last search is being put in the box: the page isn't searched until it is asked for. */
    private var findWaits = false

    private fun closeFind() {
        if (findBar.visibility != View.VISIBLE) return
        findFor = null
        Motion.fadeOut(findBar, toDy = 0, duration = Motion.PAGE_OUT_MS)
        current?.session?.finder?.clear()
        hideKeyboard()
    }

    private fun find(text: String, backwards: Boolean, again: Boolean) {
        if (findWaits) return
        val tab = current ?: return
        val finder = tab.session?.finder ?: return
        if (text.isEmpty()) {
            findFor = null
            finder.clear()
            findCount.text = ""
            styleFindCount()
            return
        }
        finder.displayFlags = GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL or GeckoSession.FINDER_DISPLAY_DRAW_LINK_OUTLINE
        val flags = if (backwards) GeckoSession.FINDER_FIND_BACKWARDS else 0
        if (tab.incognito) tab.findText = text else lastFind = text
        val goesOn = again && findFor == text
        findFor = text
        finder.find(if (goesOn) null else text, flags).accept({ r ->
            if (r != null) {
                // 3.2.6: found more often than the engine counts (1,000 times): it gives no count then,
                // which showed as "0/0" in red, as if nothing was found.
                findCount.text = when {
                    r.total > 0 -> "${r.current.coerceAtLeast(1)}/${r.total}"
                    r.found -> "1000+"
                    else -> "0/0"
                }
                styleFindCount()
            }
        }, { _ -> })
    }

    // ------------------------------------------------------------------ back button

    /**
     * Swift for Android 10: [isTaskRoot] as it was when this screen came on show. Asking Android is a
     * call to another process, and [backStaysInSwift] is asked before every frame.
     */
    private var taskRoot = true

    /**
     * 3.0.12: whether [handleBack] has something to do in Swift (everything but its last step,
     * leaving Swift), for [PredictiveBack]. Kept to the same order and tests as handleBack.
     */
    private fun backStaysInSwift(): Boolean {
        // Android sends Swift to the background on its own only when this screen was started from the
        // launcher; started any other way (a link from another app, a shortcut) its Back would close
        // the browser instead, so Swift's own Back stays (it sends Swift to the background too).
        if (!launcherStart || !taskRoot) return true
        // 3.2.3: the empty tab grid's Back leaves Swift (handleBack).
        val tab = current ?: return !switcherOpen || LastTab.back(switcher.inPane, false) != LastTab.Back.LEAVE
        // 3.2.1: the menu isn't asked about: open, it has a Back of its own (ChromeMenu), which comes before this screen's.
        return switcherOpen || fullscreenTab != null ||
            findBar.visibility == View.VISIBLE || editing ||
            tab.homeShown || TabManager.isRestoring(tab) || (tab.canGoBack && tab.session != null) ||
            (tab.leftHome && !tab.isHome) ||
            (tab.parentId != null && !tab.pinned && TabManager.tabs.any { it.id == tab.parentId }) ||
            (tab.backTo != null && !tab.pinned)
    }

    private fun handleBack() {
        val tab = current
        when {
            // 3.2.3: on the empty grid (no tab open) Back leaves Swift, as with nothing else to go back to.
            switcherOpen -> when (LastTab.back(switcher.inPane, tab != null)) {
                LastTab.Back.STEP -> switcher.back()
                LastTab.Back.CLOSE_GRID -> switcher.close(pageRect())
                LastTab.Back.LEAVE -> moveTaskToBack(true)
            }
            fullscreenTab != null -> leaveFullscreenOnBack(tab)
            findBar.visibility == View.VISIBLE -> closeFind()
            editing -> stopEditing()
            tab == null -> finish()
            tab.homeShown -> leaveHome(tab)
            // 3.0: its page is still to be restored (waiting for the ad blocker at start): it can't go
            // back yet, and closing it or leaving Swift would lose it.
            TabManager.isRestoring(tab) -> Unit
            tab.canGoBack && tab.session != null -> TabManager.goBack(tab)
            tab.leftHome && !tab.isHome -> backToHome(tab)
            // 3.0.4: not a pinned one (it leaves Swift instead, below).
            tab.parentId != null && !tab.pinned && TabManager.tabs.any { it.id == tab.parentId } -> TabManager.close(tab)
            // A tab another app sent closes and Android goes back to that app (2.6).
            tab.backTo != null && !tab.pinned -> {
                // 3.2.3: if it was the last tab, the empty grid waits for Swift's return without moving in now.
                closeAndLeave { TabManager.close(tab) }
                moveTaskToBack(true)
            }
            else -> moveTaskToBack(true)
        }
    }

    /**
     * 3.2.1: whether the menu's Back button has a step to take: one of the steps [handleBack] takes
     * inside the tab (from the home page shown over its page, through its pages, to the home page it
     * was opened from), by the same tests. Never out of the tab or out of Swift, as in Chrome.
     */
    fun canStepBack(tab: Tab): Boolean = tab.homeShown ||
        (!TabManager.isRestoring(tab) && ((tab.canGoBack && tab.session != null) || (tab.leftHome && !tab.isHome)))

    /** 3.2.1: the menu's Back button: that step (see [canStepBack]). */
    fun stepBack(tab: Tab) {
        when {
            tab !== current -> Unit
            tab.homeShown -> leaveHome(tab)
            TabManager.isRestoring(tab) -> Unit
            tab.canGoBack && tab.session != null -> TabManager.goBack(tab)
            tab.leftHome && !tab.isHome -> backToHome(tab)
        }
    }

    /**
     * Back in full screen: the page is asked to leave it, and says so (onFullScreen). 3.0: a page
     * that isn't in full screen any more (its process ended and it was loaded again) sends no answer,
     * so the screen leaves full screen itself; so it does if the page doesn't answer in 2 s.
     */
    private fun leaveFullscreenOnBack(tab: Tab?) {
        val s = tab?.session
        if (tab == null || tab !== fullscreenTab || !tab.fullscreen || s == null || !s.isOpen) {
            exitFullscreen()
            return
        }
        s.exitFullScreen()
        handler.removeCallbacks(fullscreenBackFallback)
        handler.postDelayed(fullscreenBackFallback, 2000)
    }

    /** 3.0: the page didn't answer Back in full screen (see [leaveFullscreenOnBack]); taken off by [exitFullscreen]. */
    private val fullscreenBackFallback = Runnable {
        val tab = fullscreenTab ?: return@Runnable
        L.w("Tab ${tab.id}: its page didn't leave full screen; leaving it anyway")
        tab.fullscreen = false
        exitFullscreen()
    }

    // ------------------------------------------------------------------ start-up screen

    /** The ad blocker got ready (or its settings changed: it may have been switched off). */
    private val adListener: () -> Unit = { handler.post { if (!isDestroyed) onAdBlockerChanged() } }

    private fun onAdBlockerChanged() {
        // 3.0.13: Load now goes once the ad blocker is ready; the page's cover goes when it is drawn.
        updateAdBlockWait()
        if (!startupDone()) return
        AdBlock.removeListener(adListener)
        if (!AdBlock.ready) return
        // 3.0: a page that loaded before it was ready (Load now, or one opened in the first seconds)
        // says so. uBlock Origin's sign for it ("!") can come a moment later.
        unfilteredUntil = SystemClock.uptimeMillis() + 10_000
        checkUnfiltered()
        handler.postDelayed({ checkUnfiltered() }, 1500)
    }

    /** 3.0: until when (uptime) uBlock Origin's "!" on the open page is said: just after it got ready. */
    private var unfilteredUntil = 0L

    /** Tabs already told that their page's ads weren't blocked. */
    private val unfilteredSaid = HashSet<Long>()

    /** The open tab's page loaded before the ad blocker was ready: uBlock Origin marks it "!" (requests it never saw). */
    private fun checkUnfiltered() {
        if (SystemClock.uptimeMillis() > unfilteredUntil) {
            unfilteredUntil = 0L
            return
        }
        val tab = current ?: return
        if (tab.badge != "!" || tab.showsHome || !UrlUtils.isHttp(tab.url) || AdBlock.levelFor(tab.url) == AdLevel.OFF) return
        if (!unfilteredSaid.add(tab.id)) return
        snack("Ads weren't blocked on this page", "Reload", long = true) { if (tab in TabManager.tabs) TabManager.reload(tab) }
    }

    // 3.0.13: the start-up screen with its loader is gone. A site's page that waits for the ad blocker
    // as Swift starts shows Swift's own colour under the bar and its loading line (showStartCover),
    // and after 8 s a message offers to load it at once.

    /** 3.0.13: "The ad blocker is still starting · Load now", while it shows. */
    private var loadNowPill: Messages.Handle? = null
    private val showLoadNow = Runnable { addLoadNow() }

    /**
     * When the app starts, the open page waits for the engine and the ad blocker, so that no ads
     * slip through before its filters are loaded. 3.0.13: the browser shows meanwhile (no start-up
     * screen any more): the page's area in Swift's colour until the page is drawn ([showStartCover];
     * at a real start also for a page that no longer waits but hasn't been drawn yet), the bar with its
     * loading line, and Load now after 8 s ([updateAdBlockWait]). The home page needs none of it.
     */
    private fun showStartupUntilReady(realStart: Boolean) {
        val tab = current
        if (realStart && tab != null && !tab.showsHome && !pageAlreadyThere(tab) && coverWaitsForPaint !== tab) showStartCover(tab)
        if (!startupDone()) AdBlock.addListener(adListener)
        updateAdBlockWait()
    }

    /** 3.0.5: its page is still there from before (Swift's screen was closed, not Swift): nothing to wait for. */
    private fun pageAlreadyThere(tab: Tab) = tab.session?.isOpen == true && tab.restoreToken == 0 && !tab.loading

    /**
     * 3.0.13: while the open page waits for the ad blocker (Swift is starting), 8 s after Swift started
     * a message offers to load it at once, without ad blocking; it goes once the wait is over. Counted
     * from the start of Swift's process, so a screen made again or a tab chosen later keeps the clock.
     * Another message can take its place for a while: it comes back 4 s later if the page still waits.
     */
    private fun updateAdBlockWait() {
        val tab = current
        val waits = tab != null && !tab.showsHome && TabManager.waitsForAdBlocker(tab) && !startupDone()
        if (!waits) {
            handler.removeCallbacks(showLoadNow)
            loadNowPill?.dismiss()
            loadNowPill = null
            return
        }
        if (loadNowPill?.isShowing == true) return
        val replaced = loadNowPill != null
        loadNowPill = null
        val waited = SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()
        val due = if (replaced) LOAD_NOW_AGAIN_MS else (LOAD_NOW_AFTER_MS - waited).coerceAtLeast(0L)
        handler.removeCallbacks(showLoadNow)
        if (due == 0L) addLoadNow() else handler.postDelayed(showLoadNow, due)
    }

    /** 3.0: 8 s on, the waiting page can be loaded at once, without the ad blocker. */
    private fun addLoadNow() {
        val tab = current ?: return
        if (isFinishing || tab.showsHome || !TabManager.waitsForAdBlocker(tab) || startupDone()) return
        if (loadNowPill?.isShowing == true) return
        loadNowPill = Messages.sticky(this, "The ad blocker is still starting", "Load now", messageOffset()) { loadNow() }
    }

    /** 3.0: the waiting pages load now (a page that let ads through says so once the ad blocker is ready). */
    private fun loadNow() {
        handler.removeCallbacks(showLoadNow)
        loadNowPill?.dismiss()
        loadNowPill = null
        AdBlock.loadWaitingNow()
        updateAdBlockWait()
    }

    private fun startupDone() = AdBlock.ready || AdBlock.global == AdLevel.OFF

    // ------------------------------------------------------------------ swipe the toolbar to switch tabs

    private fun setupTabSwipe() {
        val host = object : TabSwipe.Host {
            override fun whenOnScreen(tab: Tab, then: () -> Unit) {
                if (tab !== current || tab.session?.isOpen != true || gecko.session !== tab.session) {
                    then()
                    return
                }
                // As the start-up's and a new tab's covers: what can be read back from the screen is on it.
                gecko.capturePixels().accept({ picture ->
                    picture?.recycle()
                    then()
                }, { _ -> then() })
            }

            override fun canSwipeTabs(rawX: Float, rawY: Float): Boolean {
                val tab = current ?: return false
                if (editing || fullscreenTab != null || switcherOpen || ChromeMenu.isShowing) return false
                if (findBar.visibility == View.VISIBLE) return false
                if (!toolbarWanted || toolbarShown < barPx || TabManager.swipeOrder(tab).size < 2) return false
                // 3.0.4: on the bar itself.
                val at = IntArray(2)
                toolbar.getLocationOnScreen(at)
                return rawX >= at[0] && rawX < at[0] + toolbar.width && rawY >= at[1] && rawY < at[1] + toolbar.height
            }

            override fun neighbourTab(next: Boolean): Tab? {
                val tab = current ?: return null
                val order = TabManager.swipeOrder(tab)
                val i = order.indexOf(tab)
                return if (i < 0) null else order.getOrNull(if (next) i + 1 else i - 1)
            }

            override fun switchToTab(tab: Tab) {
                if (tab !== current && tab in TabManager.tabs) TabManager.select(tab)
            }

            override fun backgroundOf(tab: Tab): Int =
                color(if (tab.incognito) R.color.incognito_bg else if (tab.isHome) R.color.home_bg else R.color.page_bg)
        }
        tabSwipe = TabSwipe(host, findViewById(R.id.swipe_peek), findViewById(R.id.swipe_peek_image), findViewById(R.id.swipe_peek_title))
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!built) return super.dispatchTouchEvent(ev)
        com.swiftbrowser.offline.SaveAhead.onTouched()
        // 3.3.0: a woken tab's picture waits for its page; a touch means the page is wanted now.
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) tabSwipe.onTouched()
        // 3.3.1: as does the start's cover, once its page has drawn.
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && coverIsStart && coverPaintSeen && coverWaitsForPaint != null) {
            L.d("The start's cover went for a touch")
            stopCoverWait()
        }
        // 3.2.1: under the lock's cover (AppLock) the bar's own swipes rest: every touch is the cover's.
        if (AppLock.covers(this)) return super.dispatchTouchEvent(ev)
        // An address bar swipe takes the rest of its gesture.
        if (barSwipeTaken) {
            // Taken early on the bar (see barSwipe): it still hides the bar once long enough.
            barSwipe(ev)
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) barSwipeTaken = false
            return true
        }
        if (barSwipe(ev)) {
            barSwipeTaken = true
            // The page, the address bar and a tab swipe that may have started let go of the touch.
            val cancel = MotionEvent.obtain(ev)
            cancel.action = MotionEvent.ACTION_CANCEL
            tabSwipe.onTouchEvent(cancel)
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
            return true
        }
        return when (tabSwipe.onTouchEvent(ev)) {
            TabSwipe.Result.PASS -> super.dispatchTouchEvent(ev)
            TabSwipe.Result.STARTED -> {
                // The address bar and buttons under the finger let go of the touch.
                val cancel = MotionEvent.obtain(ev)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
                true
            }
            TabSwipe.Result.CONSUMED -> true
        }
    }

    // ------------------------------------------------------------------ address bar swipes

    /** 1: a swipe on the bar may hide it; 2: a swipe in from the screen's edge may show it. */
    private var barSwipeMode = 0
    private var barSwipeTaken = false
    private var barSwipeX = 0f
    private var barSwipeY = 0f

    /** The bar was hidden by a swipe (only scrolling, or a swipe from the edge, brings it back). */
    private var hiddenBySwipe = false
    private var swipeHiddenAt = 0L

    /**
     * Settings → Look & screen → Address bar swipes: swiping up on the address bar hides it (down
     * when it is at the bottom), only while it shows; swiping down from the top edge of the screen
     * (up from the bottom edge) shows it again, only while it is hidden. Sideways swipes stay tab
     * swipes. True when [ev] completes such a swipe.
     */
    private fun barSwipe(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                barSwipeMode = 0
                val tab = current ?: return false
                val mode = prefs.barSwipes
                if (mode == 0 || editing || fullscreenTab != null || switcherOpen || ChromeMenu.isShowing || tab.showsHome ||
                    findBar.visibility == View.VISIBLE
                ) {
                    return false
                }
                barSwipeX = ev.rawX
                barSwipeY = ev.rawY
                barSwipeMode = when {
                    mode and Prefs.SWIPE_HIDE != 0 && toolbarWanted && toolbarShown >= barPx && within(toolbar, ev) -> 1
                    mode and Prefs.SWIPE_SHOW != 0 && toolbarShown <= 0f && atScreenEdge(ev) -> 2
                    else -> 0
                }
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (barSwipeMode == 0) return false
                val dx = ev.rawX - barSwipeX
                val dy = ev.rawY - barSwipeY
                // Hiding goes away from the bar's edge of the screen, showing towards the page.
                val along = when (barSwipeMode) {
                    1 -> if (bottomBar) dy else -dy
                    else -> if (bottomBar) -dy else dy
                }
                val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop
                if ((abs(dx) > slop && abs(dx) > abs(dy)) || along < -slop) {
                    // Sideways (a tab swipe) or the other way: not an address bar swipe.
                    barSwipeMode = 0
                    return false
                }
                if (along > dp(28f) && abs(dy) > abs(dx) * 1.5f) {
                    val hide = barSwipeMode == 1
                    barSwipeMode = 0
                    hiddenBySwipe = hide
                    if (hide) swipeHiddenAt = SystemClock.uptimeMillis()
                    settleToolbar(!hide)
                    Haptics.tick(appBar)
                    return true
                }
                // On the bar, a clear move up is already the swipe: the address lets go of the touch, so
                // a slow swipe doesn't also open its long-press menu.
                if (barSwipeMode == 1 && !barSwipeTaken && along > slop && abs(dy) > abs(dx) * 1.5f) return true
                return false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> barSwipeMode = 0
        }
        return false
    }

    private fun within(v: View, ev: MotionEvent): Boolean {
        val at = IntArray(2)
        v.getLocationOnScreen(at)
        return ev.rawX >= at[0] && ev.rawX < at[0] + v.width && ev.rawY >= at[1] && ev.rawY < at[1] + v.height
    }

    /** A thin strip at the page's top edge (bottom edge when the address bar is at the bottom). */
    private fun atScreenEdge(ev: MotionEvent): Boolean {
        val page = findViewById<View>(R.id.content)
        val at = IntArray(2)
        page.getLocationOnScreen(at)
        val strip = dp(32f)
        return if (bottomBar) ev.rawY > at[1] + page.height - strip && ev.rawY <= at[1] + page.height
        else ev.rawY >= at[1] && ev.rawY < at[1] + strip
    }

    override fun onPageDrawn(tab: Tab, contentful: Boolean) {
        if (tab === current) tabSwipe.onPageDrawn(tab, contentful)
        // 3.0.10: the site opened from the home page has something on screen: the home page fades now.
        if (contentful && tab === homeLeaving) fadeHomeAway()
        // 3.0.10: the page reloaded in the new colours is there: the picture of the old screen fades.
        if (contentful && tab === current) releaseThemePicture()
        // 3.0.11: a new tab's page drew: its cover can go (once it is on the screen). 3.0.13: and the
        // cover of a page that waited for the ad blocker as Swift started.
        if (contentful || !coverNeedsContent) coverPagePainted(tab)
    }

    // ------------------------------------------------------------------ updates

    /** 3.0.9: the start's own windows (the Google backup's offer, what's new) have had their turn. */
    private var startWindowsDone = false

    /** 3.0.9: a newer Swift found before they had. */
    private var updateFound: Updates.Release? = null

    /** 3.0.9: a newer Swift is offered once a start. */
    private var updateOffered = false

    /** 3.0.9: in a window, once a start; not while it is downloading already. */
    private fun offerUpdate(r: Updates.Release) {
        if (updateOffered || isFinishing) return
        // After the window about the last run's problem, not over it.
        if (problemShowing) {
            updateFound = r
            return
        }
        // 3.2.8: never over a video or an address being typed: at the next start instead (it is remembered).
        if (fullscreenTab != null || editing) return
        if (Updates.coming(r) != null) return
        updateOffered = true
        confirmUpdate(r)
    }

    /** What's new, then the download; Android's installer opens when it is done. */
    fun confirmUpdate(r: Updates.Release) {
        val size = if (r.size > 0) " (${UrlUtils.formatBytes(r.size)})" else ""
        // 3.0.9: downloaded before but not installed (the installer was left): straight to it.
        val ready = Updates.ready(r)
        MaterialAlertDialogBuilder(this)
            .setTitle("Swift ${r.version} is available")
            .setMessage(com.swiftbrowser.core.ReleaseNotes.plain(r.notes).ifBlank { "A new version of Swift is available." }.take(1500) +
                if (ready != null) "\n\nIt has downloaded already. Tabs and settings are kept." else "\n\nThe update$size downloads now; then Android asks to install it. Tabs and settings are kept.")
            .setPositiveButton(if (ready != null) "Install" else "Download") { _, _ ->
                if (ready != null) {
                    // 3.2.5: the installer gets Swift's own checked copy (Updates.whenGenuine).
                    Updates.whenGenuine(this, ready) { intent ->
                        try {
                            startActivity(intent)
                        } catch (_: Exception) {
                            snack("Open the downloaded update from Downloads to install it")
                        }
                    }
                    return@setPositiveButton
                }
                withStorage {
                    val item = Downloads.startUrl(Profiles.currentId, r.apkUrl, r.apkName, "application/vnd.android.package-archive", emptyMap(), null)
                    Updates.downloadId = item.id
                    updateVersion = r.version
                    updateBarHidden = false
                    showUpdateProgress()
                }
            }
            .setNegativeButton("Later", null)
            .showImmersive()
    }

    private var updateVersion = ""
    private var updateBar: Messages.Handle? = null
    /** "Hide" was tapped: the progress doesn't come back until the download ends. */
    private var updateBarHidden = false

    /** While Swift's own update downloads: how far it got, at the bottom of the screen. */
    private fun showUpdateProgress() {
        val item = Updates.downloadId.takeIf { it >= 0 }?.let { Downloads.get(it) }
        if (item == null || item.status == Downloads.DONE || item.status == Downloads.FAILED) {
            updateBar?.dismiss()
            updateBar = null
            if (item?.status == Downloads.FAILED) snack("The update didn't download: ${item.error ?: "no connection"}", "Downloads") { openDownloads() }
            return
        }
        val pct = item.percent
        val text = "Downloading Swift $updateVersion… " + if (pct >= 0) "$pct%" else UrlUtils.formatBytes(item.done)
        val fraction = if (pct >= 0) pct / 100f else null
        val bar = updateBar
        if (bar != null && bar.isShowing) {
            bar.setText(text)
            bar.setProgress(fraction)
        } else if (!updateBarHidden) {
            updateBar = Messages.sticky(this, text, "Hide", messageOffset()) { updateBarHidden = true }
            updateBar?.setProgress(fraction)
        }
    }

    // ------------------------------------------------------------------ 3.0.3: the tab button and the menu's ring

    /**
     * A tap on the tab button opens the grid, at once. 3.2.2: two taps in a row no longer go back to the
     * tab before: every single tap had to wait 300 ms to see whether a second one followed, and the
     * grid felt slow to open.
     */
    private fun tabsTapped() = openTabSwitcher()

    private val downloadRing by lazy { ProgressRing(this).also { it.setColour(barAccent()) } }
    private val downloadRingListener: () -> Unit = { showDownloadRing() }

    /** While downloads run, a ring round the menu button shows how far they have come (torrents too). */
    private fun showDownloadRing() {
        val running = Downloads.all().filter { it.status == Downloads.RUNNING || it.status == Downloads.QUEUED || it.status == Downloads.CONVERTING }
        if (running.isEmpty()) {
            downloadRing.fraction = null
            menuBtn.foreground = null
            return
        }
        val known = running.map { it.percent }.filter { it >= 0 }
        downloadRing.fraction = if (known.size == running.size) known.average().toFloat() / 100f else -1f
        if (menuBtn.foreground !== downloadRing) {
            // 3.0.4: the accent, or the bar's text colour on a website's colour close to it.
            downloadRing.setColour(barAccent())
            menuBtn.foreground = downloadRing
        }
    }

    private val updateDownloadListener: () -> Unit = {
        if (Updates.downloadId >= 0 && updateBar != null) showUpdateProgress()
        val id = Updates.downloadId
        val item = if (id >= 0) Downloads.get(id) else null
        if (item != null && item.status == Downloads.DONE) {
            Updates.downloadId = -1
            updateBar?.dismiss()
            updateBar = null
            // 3.0: only a genuine Swift update (signed like this one) goes to Android's installer.
            // 3.2.5: from Swift's own checked copy, which no other app can swap.
            Updates.whenGenuine(this, item) { intent ->
                try {
                    startActivity(intent)
                } catch (_: Exception) {
                    snack("Open the downloaded update from Downloads to install it")
                }
            }
        }
    }

    // ------------------------------------------------------------------ swipe from the edges

    private lateinit var edgeArrow: ImageView

    /** Swiping in from the left edge of a page goes back, from the right edge forward. */
    private fun setupEdgeSwipe() {
        val size = dp(44f).toInt()
        edgeArrow = ImageView(this).apply {
            setBackgroundResource(R.drawable.bg_ptr)
            Palette.paint(this)
            elevation = dp(4f)
            val pad = dp(10f).toInt()
            setPadding(pad, pad, pad, pad)
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(edgeArrow, FrameLayout.LayoutParams(size, size, android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START))
        gestureLayer.edgeListener = object : GestureFrameLayout.EdgeListener {
            override fun canEdgeSwipe(fromLeft: Boolean): Boolean {
                val tab = current ?: return false
                return prefs.edgeSwipe && fullscreenTab == null && !editing && !tab.showsHome && tab.session != null &&
                    (if (fromLeft) tab.canGoBack else tab.canGoForward)
            }

            override fun onEdgeSwipe(fromLeft: Boolean, distance: Float) {
                val trigger = dp(96f)
                val progress = (distance / trigger).coerceIn(0f, 1f)
                val travel = size + dp(20f)
                edgeArrow.animate().cancel()
                edgeArrow.visibility = View.VISIBLE
                edgeArrow.setImageResource(if (fromLeft) R.drawable.ic_back else R.drawable.ic_forward)
                edgeArrow.translationX = if (fromLeft) -size + progress * travel else root.width - progress * travel
                edgeArrow.alpha = 0.35f + 0.65f * progress
                edgeArrow.imageTintList = ColorStateList.valueOf(color(if (progress >= 1f) Looks.accent.primary else R.color.text_secondary))
                if (progress >= 1f && !edgeArmed) Haptics.tick(edgeArrow)
                edgeArmed = progress >= 1f
            }

            override fun onEdgeSwipeEnd(fromLeft: Boolean, distance: Float) {
                edgeArmed = false
                val tab = current
                if (distance >= dp(96f) && tab != null) {
                    if (fromLeft) TabManager.goBack(tab) else TabManager.goForward(tab)
                }
                val out = if (fromLeft) -size.toFloat() else root.width.toFloat()
                edgeArrow.animate().translationX(out).alpha(0f).setDuration(160).withEndAction {
                    edgeArrow.visibility = View.GONE
                }.start()
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    fun snack(text: String, action: String? = null, long: Boolean = false, urgent: Boolean = false, onAction: (() -> Unit)? = null) {
        Messages.show(this, text, action.takeIf { onAction != null }, long = long, bottomOffset = messageOffset(), urgent = urgent, onAction = onAction)
    }

    /** 3.0.12: a message with Undo; [commit] runs once it has gone (however it went) unless Undo was tapped. */
    fun undoSnack(text: String, undo: () -> Unit, commit: () -> Unit) {
        var undone = false
        Messages.show(this, text, "Undo", bottomOffset = messageOffset(), onDismiss = { if (!undone) commit() }) {
            undone = true
            undo()
        }
    }

    /** Messages sit above the address bar when it is at the bottom and showing (3.0.4: and the group strip above it). */
    private fun messageOffset(): Int =
        if (bottomBar && appBar.visibility == View.VISIBLE) visibleBarPx() else 0

    private fun showKeyboard(view: View) {
        view.post {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(root.windowToken, 0)
    }

    private fun color(res: Int) = Palette.color(this, res)

    private fun dp(v: Float) = v * resources.displayMetrics.density

    /** 3.0.3: whole pixels, for view sizes. */
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun showCrashReportIfAny() {
        val report = Crash.pending(this) ?: return
        val text = report.take(3500)
        val view = TextView(this).apply {
            setText(text)
            setTextIsSelectable(true)
            Ui.size(this, Ui.Type.SMALL, keepFont = true)
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(view) }
        MaterialAlertDialogBuilder(this)
            .setTitle("Swift closed unexpectedly last time")
            .setView(scroll)
            .setPositiveButton("Copy report") { _, _ ->
                copy(report)
                Crash.clear(this)
            }
            .setNegativeButton("Dismiss") { _, _ -> Crash.clear(this) }
            .showImmersive()
        L.d("Showed crash report")
    }

    /** The previous run ended badly (not by a crash in the app's own code, see above). */
    /** 3.0.9: the window about the last run's problem is coming or open: a newer Swift waits for it. */
    private var problemShowing = false

    private fun showProblemIfAny() {
        val problem = Diagnostics.problem ?: return
        val detail = Diagnostics.problemDetail
        Diagnostics.clearProblem()
        problemShowing = true
        // 3.0.8: once Android's log of that run's end is read (a moment at most), which can tell that
        // its drawing ran out of graphics memory; the crash's own notes only said "abort in libc.so".
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { com.swiftbrowser.core.Health.awaitEndOfPreviousRun(3000) }
            if (!isFinishing && !isDestroyed) showProblem(problem, detail, com.swiftbrowser.core.Health.endedOutOfGraphicsMemory)
        }
    }

    private fun showProblem(problem: Diagnostics.Problem, detail: String?, outOfGraphicsMemory: Boolean) {
        val reason = if (outOfGraphicsMemory) {
            "It ran out of graphics memory (Android's drawing), most likely with a long or heavy video and little memory left."
        } else {
            Diagnostics.plainReason(detail)
        }
        val (title, text) = when (problem) {
            Diagnostics.Problem.CLOSED_BY_ANDROID -> "Swift was closed while you used it" to
                // 3.0.11: not "keep fewer tabs in memory": with memory low Swift keeps only the open one
                // loaded already, and it happened with one tab loaded (a long video) in a problem report.
                "Android closed Swift while it was on screen. On a phone with little memory that almost always means it ran out of memory: " +
                "a long video on a heavy site, or very heavy pages such as Google's AI answers, can do that.\n\n" +
                "To make it less likely: close other apps and the tabs you don't need.\n\nIf it keeps happening, send a report."
            // 3.2.8: Android said why, and it wasn't memory.
            Diagnostics.Problem.NOT_RESPONDING -> "Swift stopped responding" to
                "Swift was busy for too long last time, so it was closed.\n\nIf it keeps happening, send a report (with the last 3 days' logs): it helps find out why."
            Diagnostics.Problem.CLOSED -> "Swift was closed while you used it" to
                "Android closed Swift while it was on screen. ${if (outOfGraphicsMemory) reason.orEmpty() else ""}".trim() +
                "\n\nIf it keeps happening, send a report (with the last 3 days' logs): it helps find out why."
            Diagnostics.Problem.ENGINE_CRASH -> "Swift's engine crashed" to
                "The Firefox engine inside Swift crashed last time. " + (reason?.let { "$it\n\n" } ?: "\n\n") +
                (detail?.let { "Details: $it\n\n" } ?: "") + "Sending a report (with the last 3 days' logs) helps find out why."
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(text)
            .setPositiveButton("OK", null)
            .setNeutralButton("Send report") { _, _ -> shareProblemReport() }
            .showImmersive()
            .setOnDismissListener {
                problemShowing = false
                if (startWindowsDone) updateFound?.let { offerUpdate(it) }
            }
    }

    /** The problem report with this run's settings; see Diagnostics. */
    fun shareProblemReport() = Diagnostics.shareReport(this)

    /** For the video sheet: picks a quality of an HLS stream, then downloads it (3.0: with its separate [audio], if any). */
    fun startHlsDownload(tab: Tab, playlistUrl: String, headers: Map<String, String>, quality: String?, audio: String? = null) {
        withStorage {
            val base = tab.title.ifBlank { UrlUtils.host(tab.url) ?: "video" }
            val title = if (quality != null) "$base $quality" else base
            Downloads.startHls(tab.profileId, playlistUrl, title, headers, tab.url, tab.incognito, audio)
            snack("Downloading video", "View") { openDownloads() }
        }
    }

    companion object {
        /** 3.0.4: the group strip's height (dp). */
        private const val STRIP_DP = 40

        /** 3.3.1: the longer side of the page in the small window (dp), see [keepPageWide]. */
        private const val WINDOW_PAGE_DP = 720f

        /** 3.0.4: how long the bar's colours take to change (a website's colour coming or going). */
        private const val BAR_COLOUR_MS = 200L

        /** 3.2.1: the room after the last of the suggestions (dp). */
        private const val SUGGESTIONS_END_DP = 8

        /** 3.2.1: how big the place to tap the address's icon is (dp): the pill's height. */
        private const val URL_ICON_TOUCH_DP = 40

        /** 3.0: how long (from Swift's start) a page waits for the ad blocker before Load now is offered. */
        private const val LOAD_NOW_AFTER_MS = 8000L

        /** 3.0.13: Load now again after another message took its place, if the page still waits. */
        private const val LOAD_NOW_AGAIN_MS = 4000L

        /**
         * 3.0.5: how long a start's page cover waits for a page that is loading before it lets go of it.
         * 3.3.1: 15 s (12 before), as a woken tab's picture: the cover now waits for the page to have
         * loaded, not only drawn (a touch shows the page at once).
         */
        private const val START_PAGE_LIMIT_MS = 15_000L

        /** 3.3.1: how long a start's page that loaded at its top is given to be scrolled back to where it was. */
        private const val START_SCROLL_WAIT_MS = 300L

        /** 3.0.5: the longest a cover waits for a painted page to reach the screen (see coverPagePainted). */
        private const val START_PAGE_DRAW_MS = 1500L

        /** "example.com/page": an address without its https:// (made once, 2.6). */
        private val BARE_ADDRESS = Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)*\\.[a-z]{2,}(/\\S*)?$", RegexOption.IGNORE_CASE)

        /** Address bar look-ups, one at a time (2.6): what fast typing replaced is skipped, not piled up. */
        private val suggestThread = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread({
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                r.run()
            }, "suggest")
        }.asCoroutineDispatcher()

        /** 3.0.10: full screen's black: kept this long after the window's new size, this long at most. */
        private const val FULLSCREEN_SETTLE_MS = 250L
        private const val FULLSCREEN_COVER_MAX_MS = 900L
        private const val FULLSCREEN_COVER_STILL_MS = 350L

        /** 3.0.10: the old screen's picture waits this long at most for the page reloaded in the new colours. */
        private const val THEME_PICTURE_MAX_MS = 1500L

        /** 3.0.10: the home page waits this long at most for the site opened from it to draw. */
        private const val HOME_LEAVE_MAX_MS = 1500L

        /** 3.0.11: a new tab's cover waits this long at most for its page to draw (a slow site, a page that never paints). */
        private const val NEW_TAB_COVER_MAX_MS = 6000L

        const val EXTRA_URL = "url"
        const val EXTRA_OPEN_PAGE = "open_page"
        const val EXTRA_NEW_TAB = "new_tab"

        /** 3.2.1: from Settings' main page: show the profiles list (what the profile button opens). */
        const val EXTRA_PROFILES = "profiles"

        /** Opens this tab (from the playback notification). */
        const val EXTRA_TAB_ID = "tab_id"

        /** Opens this file in a new tab (a page saved as PDF, from Downloads). */
        const val EXTRA_OPEN_FILE = "open_file"

        /** App icon shortcuts (res/xml/shortcuts.xml, 2.3). */
        const val ACTION_NEW_TAB = "com.swiftbrowser.action.NEW_TAB"
        /** 3.2.8: the least brightness a full-screen video starts with, however dark it was made last time. */
        private const val VIDEO_DIM_LEAST = 0.1f

        const val ACTION_INCOGNITO = "com.swiftbrowser.action.INCOGNITO"
        const val ACTION_SCAN = "com.swiftbrowser.action.SCAN"

        /** The home screen widget's search bar and the New tab tile (2.6). */
        const val ACTION_SEARCH = "com.swiftbrowser.action.SEARCH"


        /** From the VPN quick settings tile, when a location or Android's permission is needed. */
        const val ACTION_VPN = "com.swiftbrowser.action.VPN"
        private val SHORTCUTS = setOf(ACTION_NEW_TAB, ACTION_INCOGNITO, ACTION_SCAN, ACTION_VPN, ACTION_SEARCH)

        /** The square outline around the tab count, in [color]. */
        fun tabCountBackground(ctx: Context, color: Int) = android.graphics.drawable.GradientDrawable().apply {
            val density = ctx.resources.displayMetrics.density
            setStroke((2 * density).roundToInt(), color)
            cornerRadius = 4 * density
        }
    }
}

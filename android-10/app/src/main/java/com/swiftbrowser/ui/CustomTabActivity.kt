package com.swiftbrowser.ui

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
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
import androidx.appcompat.widget.TooltipCompat
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.adblock.AdBlock
import com.swiftbrowser.adblock.NavPolicy
import com.swiftbrowser.core.Diagnostics
import com.swiftbrowser.core.Favicons
import com.swiftbrowser.core.GoogleAccounts
import com.swiftbrowser.core.GooglePasswords
import com.swiftbrowser.core.L
import com.swiftbrowser.core.LiteLevel
import com.swiftbrowser.core.Profiles
import com.swiftbrowser.core.SiteSettings
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.customtabs.CustomTabRules
import com.swiftbrowser.engine.DataSaver
import com.swiftbrowser.engine.Engine
import com.swiftbrowser.engine.Power
import com.swiftbrowser.engine.UserAgent
import com.swiftbrowser.media.Helper
import com.swiftbrowser.tabs.TabManager
import com.swiftbrowser.tabs.TabRules
import com.swiftbrowser.vpn.Vpn
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.NavigationDelegate.LoadRequest
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.SlowScriptResponse
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 3.2.1: the page of a small window ([CustomTabActivity]) and what the window knows of it. It stays
 * while Android makes the window again (the phone turned dark or was given another text size), so
 * the page isn't loaded again for that; it closes with the window.
 */
class CustomTabPage : ViewModel() {
    var session: GeckoSession? = null

    /** The profile the page belongs to: the one open in Swift as the window opened. */
    var profileId = 0L
    var url = ""
    var title = ""
    var canGoBack = false
    var secure = false
    var loading = false
    var progress = 0
    var fullscreen = false

    /** The site's desktop version (Site settings), as a tab has it. */
    var desktop = false

    /** A page has shown in the window: it wasn't opened only for a file that Swift downloads. */
    var shown = false

    /** The page couldn't load for lack of a connection (or waits for the VPN): it loads again when there is one, as its error page says. */
    var waitsForConnection = false

    /** When the page was last loaded on purpose: opened, reloaded or gone back to. */
    var userNavAt = 0L

    /** The link tapped last, as the page's helper says it: Swift's pop-up rule goes by it (NavPolicy). */
    var lastClick: NavPolicy.Click? = null

    /** Closes the page (its engine session); the window makes a new one when it shows a page again. */
    fun closeSession() {
        val s = session ?: return
        session = null
        try {
            s.close()
        } catch (e: Exception) {
            L.w("Small window: closing its page failed", e)
        }
    }
}

/**
 * 3.2.1: the small browser window Swift shows over another app that opens a link "in a custom tab"
 * (Gmail, X and many others ask for one), as Chrome and Firefox do: the page under a slim bar with
 * Close, the page's title and site, Share and a menu with "Open in Swift". Close, or Back on its
 * first page, returns to the app. LinkActivity sends the links here.
 *
 * Its page is not one of Swift's tabs. It has the open profile (so its sign-ins) and the engine
 * settings a tab has, the ad blocker filters it as it does every page, and it is kept in history;
 * but it isn't in the tab grid, and it closes with the window. What only a tab does is handed to
 * Swift itself, by "Open in Swift": a download, a link that wants a new window, a site that asks
 * for your location.
 */
class CustomTabActivity : AppCompatActivity() {
    private lateinit var page: CustomTabPage
    private lateinit var gecko: SwiftGeckoView
    private lateinit var bar: View
    private lateinit var titleView: TextView
    private lateinit var siteRow: View
    private lateinit var siteView: TextView
    private lateinit var markView: ImageView
    private lateinit var progress: ProgressBar
    private lateinit var colours: BarColours

    /** The link the window was opened with (or the page it was on when Android closed it in the background). */
    private var first = ""

    /** The app the window is over, when Android says which (LinkActivity). */
    private var caller: String? = null

    /**
     * On screen, or coming to it as the window opens; not between onStop and onStart. The page is
     * drawn, and its scripts run at full speed, only then (from before its first page is asked for:
     * a page that loads while it rests isn't drawn or kept in history).
     */
    private var onScreen = true

    /** The colours this screen was made in: other ones (chosen in Swift's Settings meanwhile) make it again. */
    private var madeInColours: String? = null

    private val prompts = CustomTabPrompts(this)

    /** For answers the engine waits for a moment: they are given even if this screen has gone meanwhile. */
    private val answers = Handler(Looper.getMainLooper())

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        Looks.apply(this)
        madeInColours = Palette.signature
        super.onCreate(savedInstanceState)
        page = ViewModelProvider(this)[CustomTabPage::class.java]
        val kept = page.session?.isOpen == true
        first = savedInstanceState?.getString(STATE_URL) ?: intent?.dataString.orEmpty()
        // Only web pages: LinkActivity sends nothing else, and no other app can open this screen.
        if (!kept && !UrlUtils.isHttp(first)) {
            finish()
            return
        }
        caller = try {
            intent?.getStringExtra(EXTRA_CALLER)
        } catch (_: RuntimeException) {
            null
        }
        if (page.profileId == 0L) {
            val saved = savedInstanceState?.getLong(STATE_PROFILE, 0L) ?: 0L
            page.profileId = saved.takeIf { id -> Profiles.all().any { it.id == id } } ?: Profiles.currentId
        }
        // The site and the app, for the log (never the address).
        if (!kept) L.d("Small window: opened on ${UrlUtils.siteName(first)}${caller?.let { " from $it" }.orEmpty()}")
        colours = barColours()
        setContentView(buildScreen())
        EdgeToEdge.install(this)
        paintBars()
        val back = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        }
        onBackPressedDispatcher.addCallback(this, back)
        // When Back only closes the window, Android 14+ does it itself, with its look at the app below.
        PredictiveBack.follow(this, back) { page.fullscreen || canGoBack() }
        SystemBars.keepHidden(this) { !page.fullscreen }
        gecko.setActivityContextDelegate { this }
        showPage(if (kept) page.url else first)
        if (page.fullscreen) showFullScreen()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!::gecko.isInitialized) return
        outState.putString(STATE_URL, address())
        outState.putLong(STATE_PROFILE, page.profileId)
    }

    override fun onStart() {
        super.onStart()
        onScreen = true
        if (!::gecko.isInitialized) return
        if (madeInColours != Palette.signature) {
            // Its page stays as it is (CustomTabPage); only the screen around it is made again.
            recreate()
            return
        }
        val s = page.session
        if (s != null && s.isOpen) {
            activate(s)
            // Its site's text size and Lite level again (the browser's were back while it was out of sight).
            followSite(page.url)
        } else if (reloadWhenBack) {
            // Its page's process ended while the window was out of sight: loaded again now that it's back.
            reloadWhenBack = false
            reloadedAt = SystemClock.elapsedRealtime()
            showPage(address())
        }
        DataSaver.onlineListeners += connectionBack
        Vpn.addListener(connectionBack)
        // It may have come back while the window was out of sight.
        loadIfItWaited()
    }

    override fun onResume() {
        super.onResume()
        if (!::gecko.isInitialized) return
        NightLight.attach(this)
        // A passkey's screen (and the like) opens from this window while it is the one on show.
        if (Engine.activityDelegate !== engineActivities) {
            browserActivities = Engine.activityDelegate
            Engine.activityDelegate = engineActivities
        }
    }

    override fun onPause() {
        giveBackEngineActivities()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        onScreen = false
        DataSaver.onlineListeners -= connectionBack
        Vpn.removeListener(connectionBack)
        if (!::gecko.isInitialized || isChangingConfigurations) return
        // Out of sight its page rests: nothing plays on from a window that has no notification for it.
        page.session?.let {
            if (it.isOpen) {
                it.setActive(false)
                it.setPriorityHint(GeckoSession.PRIORITY_DEFAULT)
            }
        }
        // The engine has one text size and one Lite level for every page: the open tab's again.
        TabManager.current?.let {
            val site = UrlUtils.site(it.url)
            Engine.showTextScaleFor(site, it.incognito)
            Engine.showLiteFor(site)
        }
    }

    override fun onDestroy() {
        if (::gecko.isInitialized) {
            giveBackEngineActivities()
            prompts.closeAll()
            gecko.releaseSession()
            page.session?.let { letGo(it) }
            if (!isChangingConfigurations) page.closeSession()
        }
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Engine.runtime.configurationChanged(newConfig)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !::gecko.isInitialized) return
        // A dialog or the keyboard can bring Android's bars back: as they should be again.
        if (page.fullscreen) hideSystemBars() else SystemBars.apply(this)
    }

    // ------------------------------------------------------------------ the page

    /** The page into the window: the one Android kept while it made the window again, or a new one for [address]. */
    private fun showPage(address: String) {
        val keptSession = page.session?.takeIf { it.isOpen }
        val session = keptSession ?: newSession(address)
        setDelegates(session)
        // Android's autofill (Google Password Manager) as in a tab, set before the page is in the view.
        gecko.setAutofillEnabled(GooglePasswords.autofill(incognito = false))
        // Swift's page colour until a new page has drawn (not the engine's own, white in the dark look too).
        if (keptSession == null) gecko.coverUntilFirstPaint(color(R.color.page_bg))
        gecko.setSession(session)
        if (onScreen) activate(session)
        if (keptSession == null) load(session, address)
        updateBar()
        showProgress()
    }

    /**
     * A page view set up as SessionFactory sets up a normal tab's (it needs a Tab, so this mirrors
     * it): the profile's own cookies and sign-ins, the phone's (or, for a site set to it, the desktop)
     * version of sites, Swift's browser name. Not incognito. Unlike a tab's, its sound and video always
     * stop when it is out of sight: "Keep playing in the background" needs a tab.
     */
    private fun newSession(address: String): GeckoSession {
        page.desktop = SiteSettings.desktop(UrlUtils.site(address))
        val settings = GeckoSessionSettings.Builder()
            .contextId(Profiles.contextId(page.profileId))
            .usePrivateMode(false)
            .userAgentMode(if (page.desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .viewportMode(if (page.desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
            .suspendMediaWhenInactive(true)
            .build()
        settings.setUserAgentOverride(UserAgent.overrideFor(page.desktop))
        val session = GeckoSession(settings)
        session.open(Engine.runtime)
        page.session = session
        page.canGoBack = false
        page.secure = false
        return session
    }

    private fun setDelegates(session: GeckoSession) {
        session.navigationDelegate = navigation
        session.progressDelegate = loading
        session.contentDelegate = content
        session.historyDelegate = history
        session.permissionDelegate = permissions
        session.promptDelegate = prompts
        attachExtensions(session)
    }

    /** The page keeps no hold on this screen once it has gone (Android may keep the page for the screen it makes next). */
    private fun letGo(session: GeckoSession) {
        session.navigationDelegate = null
        session.progressDelegate = null
        session.contentDelegate = null
        session.historyDelegate = null
        session.permissionDelegate = null
        session.promptDelegate = null
        try {
            if (blockerAttached) AdBlock.extension?.let { session.webExtensionController.setTabDelegate(it, null) }
            if (helperAttached) Helper.extension?.let { session.webExtensionController.setMessageDelegate(it, null, HELPER_APP) }
        } catch (e: Exception) {
            L.w("Small window: couldn't let go of its extensions", e)
        }
        blockerAttached = false
        helperAttached = false
    }

    /** Drawn, its scripts at full speed and its process given priority, while it can be seen (as the open tab's page is). */
    private fun activate(session: GeckoSession) {
        session.setActive(true)
        session.setFocused(true)
        session.setPriorityHint(GeckoSession.PRIORITY_HIGH)
    }

    private fun load(session: GeckoSession, address: String) {
        page.url = address
        page.title = ""
        page.loading = true
        page.progress = 5
        page.shown = false
        page.waitsForConnection = false
        page.userNavAt = System.currentTimeMillis()
        followSite(address)
        // As a page opened from the address bar: once the ad blocker is ready, if it is still starting.
        val p = page
        AdBlock.whenReady(TabRules.USER_WAIT_MS) { if (p.session === session && session.isOpen) session.loadUri(address) }
    }

    /** The engine has one text size and one Lite level for all pages: they follow the site on screen, as with tabs. */
    private fun followSite(url: String) {
        val site = UrlUtils.site(url)
        Engine.showTextScaleFor(site)
        Engine.showLiteFor(site)
    }

    private fun reload() {
        val s = page.session
        if (s == null || !s.isOpen) {
            showPage(address())
            return
        }
        page.userNavAt = System.currentTimeMillis()
        page.waitsForConnection = false
        s.reload()
    }

    private fun canGoBack(): Boolean = page.canGoBack && page.session?.isOpen == true

    /** Android's Back: out of a full-screen video, then back through the window's pages, then back to the app. */
    private fun goBack() {
        val s = page.session
        when {
            page.fullscreen -> {
                page.fullscreen = false
                if (s != null && s.isOpen) s.exitFullScreen()
                showFullScreen()
            }
            canGoBack() -> {
                page.userNavAt = System.currentTimeMillis()
                page.waitsForConnection = false
                s?.goBack()
            }
            else -> finish()
        }
    }

    /**
     * The page's address for Share, Copy link and Open in Swift: always a web address (the site a
     * "page blocked" screen stands for; failing that, the link the window was opened with).
     */
    private fun address(): String {
        val url = page.url
        if (UrlUtils.isHttp(url)) return url
        if (AdBlock.isBlockedPage(url)) AdBlock.blockedPageTarget(url)?.takeIf { UrlUtils.isHttp(it) }?.let { return it }
        return first
    }

    /** The page's address as it is now, for the dialogs it asks for. */
    internal val pageUrl: String get() = page.url

    /** When the page was last loaded on purpose (a page's dialogs are counted from then). */
    internal val userNavAt: Long get() = page.userNavAt

    // ------------------------------------------------------------------ the bar

    /**
     * The bar's colours: the app's own colour for it when it sent one that suits Swift's look
     * (CustomTabRules.barColour), with text and icons light or dark, whichever reads on it, as on a
     * website's colour in the address bar; else Swift's own.
     */
    private fun barColours(): BarColours {
        val night = Palette.isNight(this)
        // For the look Swift is in: an app can send one colour for light and another for dark.
        val asked = try {
            CustomTabsIntent.getColorSchemeParams(intent, if (night) CustomTabsIntent.COLOR_SCHEME_DARK else CustomTabsIntent.COLOR_SCHEME_LIGHT).toolbarColor
        } catch (_: Exception) {
            null
        }
        val accent = Ui.accent(this)
        val danger = Ui.danger(this)
        val own = CustomTabRules.barColour(asked, night)
        if (own != null) return BarColours.forSite(own, accent, danger)
        return BarColours(
            color(R.color.toolbar_bg), color(R.color.surface_alt), color(R.color.text_primary),
            color(R.color.text_secondary), color(R.color.divider), accent, danger,
        )
    }

    private fun buildScreen(): View {
        val c = colours
        val icons = ColorStateList.valueOf(c.icon)
        // Light ripples on a dark bar, also in the light look (an app's dark colour).
        val ripple = if (c.dark) Ui.RIPPLE_ON_DARK else null
        // The address bar's buttons: 48 dp to tap, a small press, their name when held.
        fun button(icon: Int, name: String, onTap: () -> Unit) = ImageButton(this, null, 0, R.style.Swift_ToolbarButton).apply {
            setImageResource(icon)
            contentDescription = name
            imageTintList = icons
            background = Ui.rippleBorderless(this@CustomTabActivity, ripple)
            Ui.pressable(this, Motion.PRESS_ICON)
            TooltipCompat.setTooltipText(this, name)
            setOnClickListener { onTap() }
        }
        fun buttonSize() = LinearLayout.LayoutParams(resources.getDimensionPixelSize(R.dimen.toolbar_button_width), dp(48))

        titleView = Ui.text(this, Ui.Type.SUBTITLE, "", c.text).apply {
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
        }
        // A site name too long for the bar shows its end, where it says whose site it is.
        siteView = Ui.text(this, Ui.Type.CAPTION, "", c.icon).apply {
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.START
        }
        markView = ImageView(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        siteRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(markView, LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(Ui.XS) })
            addView(siteView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(titleView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(siteRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(c.bar)
            setPadding(dp(4), 0, dp(2), 0)
            addView(button(R.drawable.ic_close, "Close") { finish() }, buttonSize())
            addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(Ui.XS)
                marginEnd = dp(Ui.S)
            })
            addView(button(R.drawable.ic_share, "Share") { share(address()) }, buttonSize())
            addView(button(R.drawable.ic_more, "Menu") { showMenu() }.also { menuButton = it }, buttonSize())
        }
        // The page's loading line, as the address bar's: in the accent, or the bar's text colour where that wouldn't show.
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            isIndeterminate = false
            progressTintList = ColorStateList.valueOf(c.accent)
            visibility = View.INVISIBLE
        }
        ProgressLine.apply(progress)
        bar = FrameLayout(this).apply {
            addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // A hairline between the bar and the page (both are often white).
            addView(
                View(this@CustomTabActivity).apply { setBackgroundColor(c.line) },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1).coerceAtMost(2), Gravity.BOTTOM),
            )
            // 3.2.3: as thin as the address bar's loading line (1 dp; it was 3).
            addView(progress, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1), Gravity.BOTTOM))
        }
        gecko = SwiftGeckoView(this)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, resources.getDimensionPixelSize(R.dimen.toolbar_height)))
            addView(gecko, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    /** Android's status bar in the bar's colour, its icons dark on a light bar; Swift's card in the recent apps too. */
    private fun paintBars() {
        val colour = colours.bar
        EdgeToEdge.statusColour(this, colour)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
            Contrast.ratio(BarTones.BLACK, colour) > Contrast.ratio(BarTones.WHITE, colour)
        Looks.paintTaskCard(this, colour)
    }

    /** The page's title over its site, with a lock before a secure site's name and the open lock before one that isn't. */
    private fun updateBar() {
        val url = page.url
        val blocked = AdBlock.isBlockedPage(url)
        val title = if (blocked) "Page blocked" else page.title.trim()
        val site = UrlUtils.siteName(if (blocked) AdBlock.blockedPageTarget(url) else url)
        titleView.text = title
        // Until the page says its title, its site alone, in the middle of the bar.
        titleView.visibility = if (title.isEmpty()) View.GONE else View.VISIBLE
        siteView.text = site
        val mark = CustomTabRules.mark(page.secure, url)
        val icon = when {
            blocked -> R.drawable.ic_shield
            mark == CustomTabRules.Mark.SECURE -> R.drawable.ic_lock
            mark == CustomTabRules.Mark.NOT_SECURE -> R.drawable.ic_not_secure
            else -> R.drawable.ic_globe
        }
        val notSecure = !blocked && mark == CustomTabRules.Mark.NOT_SECURE
        markView.setImageResource(icon)
        markView.imageTintList = ColorStateList.valueOf(if (notSecure) colours.danger else colours.icon)
        siteRow.contentDescription = when {
            blocked -> site
            mark == CustomTabRules.Mark.SECURE -> "$site, secure connection"
            notSecure -> "$site, not secure"
            else -> site
        }
    }

    /** The loading line is gliding to its end before it fades. */
    private var progressEnding = false
    private var progressAnim: android.animation.ObjectAnimator? = null

    /** As the address bar's: set as the page loads, and when the page is done it runs to the end and fades. */
    private fun showProgress() {
        if (!page.loading) {
            if (progress.visibility != View.VISIBLE || progressEnding) return
            progressEnding = true
            progressAnim?.cancel()
            progressAnim = android.animation.ObjectAnimator.ofInt(progress, "progress", progress.progress, 1000).apply {
                duration = 160
                interpolator = Motion.standard
                start()
            }
            progress.animate().alpha(0f).setStartDelay(160).setDuration(Motion.NORMAL).withEndAction { resetProgress() }.start()
            return
        }
        // A new load: from the beginning.
        if (progressEnding) resetProgress()
        progress.visibility = View.VISIBLE
        val target = page.progress.coerceIn(5, 100) * 10
        if (target > progress.progress) progress.progress = target
    }

    private fun resetProgress() {
        progressAnim?.cancel()
        progress.animate().cancel()
        progressEnding = false
        progress.visibility = View.INVISIBLE
        progress.alpha = 1f
        progress.progress = 0
    }

    /** The three dots: where the menu grows from. */
    private var menuButton: View? = null

    /** 3.2.1: Chrome's menu, growing out of the three dots, as everywhere in Swift now (it was a sheet). */
    private fun showMenu() {
        val anchor = menuButton ?: return
        ChromeMenu.show(
            this, anchor,
            listOf(
                ChromeMenu.Item(R.drawable.ic_open_new, "Open in Swift") { openInSwift(address(), close = true) },
                ChromeMenu.Item(R.drawable.ic_copy, "Copy link") { copyText(this, address()) },
                ChromeMenu.Item(R.drawable.ic_refresh, "Reload") { reload() },
            ),
        )
    }

    private fun share(text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            startActivity(Intent.createChooser(send, "Share"))
        } catch (_: Exception) {
        }
    }

    private fun color(res: Int) = Palette.color(this, res)

    private fun dp(v: Int) = Ui.dp(this, v)

    // ------------------------------------------------------------------ messages

    /** A short message at the bottom of the window, optionally with a button. */
    internal fun say(text: String, action: String? = null, long: Boolean = false, urgent: Boolean = false, onAction: (() -> Unit)? = null) {
        if (isFinishing || isDestroyed) return
        Messages.show(this, text, action.takeIf { onAction != null }, long = long, urgent = urgent, onAction = onAction)
    }

    /** When the window last said that something needs Swift itself. */
    private var saidOpenAt = 0L

    /**
     * What a tab can do and this window doesn't (a site asking for your location, a date to pick): said,
     * with the way there, once in a while (a page may ask again and again).
     */
    internal fun sayOpenInSwift() {
        val now = SystemClock.elapsedRealtime()
        if (saidOpenAt != 0L && now - saidOpenAt < 5_000) return
        saidOpenAt = now
        say("Open in Swift to use this", "Open") { openInSwift(address(), close = true) }
    }

    // ------------------------------------------------------------------ on to Swift itself

    /**
     * [url] as a tab in Swift's browser, the way a link from another app gets there (a tab already
     * on it is shown instead; Back on its first page there comes back here). [close]: the window goes
     * (Open in Swift); otherwise it stays under Swift, for a link that wanted a window of its own.
     * [message]: said on Swift's screen as it comes up.
     */
    private fun openInSwift(url: String, close: Boolean, message: String? = null) {
        if (!UrlUtils.isHttp(url)) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url), this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            L.w("Small window: couldn't open the page in Swift", e)
            return
        }
        if (message != null) Messages.later(message)
        if (close) finish()
    }

    /** A file the page sends: Swift itself downloads it (its downloads belong to a tab's profile, folder and questions). */
    private fun download(response: WebResponse) {
        try {
            response.body?.close()
        } catch (_: Exception) {
        }
        // The file's own address, which Swift fetches again; one it can't fetch (made by the page): the page.
        val file = response.uri.takeIf { UrlUtils.isHttp(it) }
        // A window opened just for the file shows nothing: it closes. One with a page keeps it.
        openInSwift(file ?: address(), close = !page.shown && !page.canGoBack, message = "Opening in Swift to download")
    }

    /** The pop-up last said to be blocked, and when: the same one isn't said again at once. */
    private var lastBlocked: Pair<String, Long>? = null

    /** A pop-up was blocked, as a tab says it; Open takes it to Swift (this window has one page). */
    internal fun popupBlocked(url: String) {
        if (isFinishing || isDestroyed) return
        val now = System.currentTimeMillis()
        lastBlocked?.let { (u, t) -> if (u == url && now - t < 1500) return }
        lastBlocked = url to now
        val text = "Blocked a pop-up to ${UrlUtils.host(url) ?: url}"
        if (UrlUtils.isHttp(url)) say(text, "Open") { openInSwift(url, close = false) } else say(text)
    }

    /** Holding a link: the same sheet as a tab's, with what this window can do with it. */
    private fun linkMenu(element: GeckoSession.ContentDelegate.ContextElement) {
        val link = element.linkUri?.takeIf { UrlUtils.isHttp(it) } ?: return
        if (isFinishing || page.fullscreen) return
        Haptics.hold(gecko)
        val title = (element.linkText ?: element.title)?.trim()?.replace(Regex("\\s+"), " ")?.take(140)?.takeIf { it.isNotEmpty() && it != link }
        Sheets.actions(
            this, title, UrlUtils.siteName(link),
            listOf(
                Sheets.Action(R.drawable.ic_open_new, "Open in Swift", primary = true) { openInSwift(link, close = false) },
                Sheets.Action(R.drawable.ic_copy, "Copy link", primary = true) { copyText(this, link) },
                Sheets.Action(R.drawable.ic_share, "Share", primary = true) { share(link) },
            ),
            icon = Favicons.cached(link), fullAddress = link,
        )
    }

    // ------------------------------------------------------------------ other apps

    /**
     * A page's link to another app (intent:, market:, tel:, mailto:...), as a tab treats it
     * (MainActivity.onExternalApp, which needs a Tab): never opened without asking, and no way for a
     * page to hand another app Swift's files. [tapped]: the link was followed after a tap.
     */
    private fun leaveForApp(url: String, tapped: Boolean) {
        if (isFinishing || isDestroyed) return
        val intent = try {
            if (url.startsWith("intent:")) Intent.parseUri(url, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, Uri.parse(url))
        } catch (e: Exception) {
            return
        }
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.component = null
        intent.selector = null
        // No permissions to read or write what the link points to, nothing attached.
        intent.flags = intent.flags and (
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            ).inv()
        intent.clipData = null
        // Nor content: or file: links at all (they could reach Swift's own files).
        val local = UrlUtils.isLocalFile(intent.scheme)
        val resolved = if (local) null else packageManager.resolveActivity(intent, 0)
        val backToCaller = caller != null && resolved?.activityInfo?.packageName == caller
        // 3.2.5: after a tap at every level, and one question at a time.
        if (!CustomTabRules.mayAskForApp(tapped, backToCaller, askingApp)) {
            // 3.2.5: without a tap, offered in a message the user may tap (once per page); never
            // opened without it. Nothing while the window already asks.
            val onPage = UrlUtils.stripFragment(page.url.orEmpty())
            if (askingApp || resolved == null || appOfferedOn == onPage) {
                L.d("Small window: a page's link to an app ${if (askingApp) "while it already asks" else "without a tap"}: ignored")
                return
            }
            appOfferedOn = onPage
            say("${UrlUtils.siteName(page.url).ifEmpty { "This page" }} wanted to open ${resolved.loadLabel(packageManager)}", "Open") {
                // Not for a page the window has left since.
                if (UrlUtils.stripFragment(page.url.orEmpty()) != onPage) return@say
                try {
                    startActivity(intent)
                } catch (e: Exception) {
                    say("Couldn't open the app")
                }
            }
            return
        }
        val fallback = try {
            intent.getStringExtra("browser_fallback_url")?.takeIf { UrlUtils.isHttp(it) }
        } catch (_: RuntimeException) {
            null
        }
        if (local) L.w("Small window: a page's link to an app pointed at a file on the phone: not opened")
        if (resolved == null) {
            val s = page.session
            if (fallback != null && s != null && s.isOpen) s.loadUri(fallback)
            else say(if (local) "This link can't be opened" else "No app on your phone can open this link")
            return
        }
        val app = resolved.loadLabel(packageManager)
        askingApp = true
        MaterialAlertDialogBuilder(this)
            .setTitle("Open in $app?")
            // 3.2.5: who asks, by name.
            .setMessage("${UrlUtils.siteName(page.url).ifEmpty { "This page" }} wants to open $app.")
            .setPositiveButton("Open") { _, _ ->
                try {
                    startActivity(intent)
                } catch (e: Exception) {
                    say("Couldn't open the app")
                }
            }
            .setNegativeButton("Stay here", null)
            .setOnDismissListener { askingApp = false }
            .showImmersive()
    }

    /** 3.2.5: a page's question to open another app is on screen; others meanwhile are dropped. */
    private var askingApp = false

    /** 3.2.5: when a link to another app without a tap was last offered (elapsedRealtime), 0 for never. */
    private var appOfferedOn: String? = null

    // ------------------------------------------------------------------ the engine's reports

    private val navigation = object : GeckoSession.NavigationDelegate {
        override fun onLocationChange(
            session: GeckoSession, url: String?, perms: MutableList<ContentPermission>, hasUserGesture: Boolean,
        ) {
            if (url == null) return
            // The engine's own blank page while the window starts: it keeps the address it is loading.
            if (url == "about:blank" && page.loading) return
            page.url = url
            page.shown = true
            followSite(url)
            updateBar()
        }

        override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
            page.canGoBack = canGoBack
        }

        override fun onLoadRequest(session: GeckoSession, request: LoadRequest): GeckoResult<AllowOrDeny>? {
            val url = request.uri
            if (!UrlUtils.isWebScheme(url)) {
                leaveForApp(url, request.hasUserGesture)
                return GeckoResult.deny()
            }
            if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW) {
                // A new window: by the ad blocking level's pop-up rule, as in a tab (NavPolicy).
                val level = AdBlock.levelFor(request.triggerUri ?: page.url)
                return decidePopup(url) { waited -> NavPolicy.popup(level, request, page.lastClick, System.currentTimeMillis(), waited) }
            }
            // A site set to its desktop version gets it from the first request on (and others don't).
            applySiteDesktop(session, url)
            return null
        }

        // Frames trying to open apps (intent://, market://) are always ad tricks.
        override fun onSubframeLoadRequest(session: GeckoSession, request: LoadRequest): GeckoResult<AllowOrDeny>? =
            if (!UrlUtils.isWebScheme(request.uri)) GeckoResult.deny() else null

        /** An allowed new window (a link that opens in a new tab, a pop-up after a tap): this window has one page, so Swift opens it. */
        override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
            openInSwift(uri, close = false)
            return null
        }

        override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String>? {
            // As for a tab: no connection (or pages held back for the VPN) is waited out, a wrong address isn't.
            page.waitsForConnection = ErrorPage.waitsForConnection(error.code, DataSaver.online) ||
                (Engine.networkBlocked && error.category == WebRequestError.ERROR_CATEGORY_PROXY)
            return GeckoResult.fromValue(ErrorPage.create(uri, error))
        }
    }

    /** The connection is back, or the VPN connected (or was turned off): a page that failed for lack of it loads again. */
    private val connectionBack: () -> Unit = { loadIfItWaited() }

    private fun loadIfItWaited() {
        if (!page.waitsForConnection || !DataSaver.online || Engine.networkBlocked) return
        val s = page.session?.takeIf { it.isOpen } ?: return
        page.waitsForConnection = false
        L.d("Small window: connection back, loading the page again")
        s.reload()
    }

    private fun decidePopup(url: String, eval: (Boolean) -> NavPolicy.Decision): GeckoResult<AllowOrDeny>? = when (eval(false)) {
        NavPolicy.Decision.ALLOW -> null
        NavPolicy.Decision.BLOCK -> {
            popupBlocked(url)
            GeckoResult.deny()
        }
        NavPolicy.Decision.WAIT -> {
            // The page's report of the tap may still be on its way: decided a moment later.
            val result = GeckoResult<AllowOrDeny>()
            answers.postDelayed({
                if (eval(true) == NavPolicy.Decision.ALLOW) {
                    result.complete(AllowOrDeny.ALLOW)
                } else {
                    popupBlocked(url)
                    result.complete(AllowOrDeny.DENY)
                }
            }, 300)
            result
        }
    }

    /** Switches the page between the phone's and the desktop version of sites as the site's setting says (as SessionFactory does for a tab). */
    private fun applySiteDesktop(session: GeckoSession, url: String) {
        val site = UrlUtils.site(url) ?: return
        val want = SiteSettings.desktop(site)
        if (want == page.desktop) return
        page.desktop = want
        session.settings.setUserAgentMode(if (want) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
        session.settings.setUserAgentOverride(UserAgent.overrideFor(want))
        session.settings.setViewportMode(if (want) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
    }

    private val loading = object : GeckoSession.ProgressDelegate {
        override fun onPageStart(session: GeckoSession, url: String) {
            page.loading = true
            page.progress = 5
            slowNotices = 0
            // No lock carried over from the page before: the engine says when this one is secure.
            page.secure = false
            // Nor its title, under another site's name.
            if (UrlUtils.host(url) != UrlUtils.host(page.url)) page.title = ""
            // The extensions may have got ready since the window opened.
            attachExtensions(session)
            if (session.isOpen && onScreen) session.setActive(true)
            updateBar()
            showProgress()
        }

        override fun onPageStop(session: GeckoSession, success: Boolean) {
            page.loading = false
            page.progress = 100
            showProgress()
        }

        override fun onProgressChange(session: GeckoSession, progress: Int) {
            page.progress = progress
            showProgress()
        }

        override fun onSecurityChange(session: GeckoSession, securityInfo: GeckoSession.ProgressDelegate.SecurityInformation) {
            page.secure = securityInfo.isSecure
            updateBar()
        }
    }

    private val content = object : GeckoSession.ContentDelegate {
        override fun onTitleChange(session: GeckoSession, title: String?) {
            page.title = title.orEmpty()
            val url = page.url
            val pid = page.profileId
            if (UrlUtils.isHttp(url) && page.title.isNotBlank()) {
                val name = page.title
                inHistory("save a page's title in the history") { SwiftApp.db.setHistoryTitle(pid, url, name) }
            }
            updateBar()
        }

        override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
            if (page.fullscreen == fullScreen) return
            page.fullscreen = fullScreen
            showFullScreen()
        }

        override fun onContextMenu(session: GeckoSession, screenX: Int, screenY: Int, element: GeckoSession.ContentDelegate.ContextElement) =
            linkMenu(element)

        override fun onExternalResponse(session: GeckoSession, response: WebResponse) = download(response)

        override fun onSlowScript(session: GeckoSession, scriptFileName: String): GeckoResult<SlowScriptResponse>? = frozen()

        override fun onCrash(session: GeckoSession) = pageGone(session, crashed = true)

        override fun onKill(session: GeckoSession) = pageGone(session, crashed = false)
    }

    /** Kept in the profile's history as a tab's pages are (the same rule: real pages, not what only sent you on). */
    private val history = object : GeckoSession.HistoryDelegate {
        override fun onVisited(session: GeckoSession, url: String, lastVisitedURL: String?, flags: Int): GeckoResult<Boolean>? {
            val skip = GeckoSession.HistoryDelegate.VISIT_REDIRECT_SOURCE or
                GeckoSession.HistoryDelegate.VISIT_REDIRECT_SOURCE_PERMANENT or
                GeckoSession.HistoryDelegate.VISIT_UNRECOVERABLE_ERROR
            if (flags and GeckoSession.HistoryDelegate.VISIT_TOP_LEVEL == 0 || flags and skip != 0) return null
            if (!UrlUtils.isHttp(url)) return null
            val pid = page.profileId
            inHistory("add a page to the history") { SwiftApp.db.recordVisit(pid, url, "") }
            return GeckoResult.fromValue(true)
        }
    }

    /** History is written on the tabs' own thread; an error there (the phone full) is logged and Swift carries on. */
    private fun inHistory(what: String, write: () -> Unit) = TabManager.io.execute {
        try {
            write()
        } catch (e: Exception) {
            L.w("Couldn't $what", e)
        }
    }

    // ------------------------------------------------------------------ full-screen video

    /** A video in full screen has the whole screen: no bar, none of Android's bars, and the screen stays on. */
    private fun showFullScreen() {
        val on = page.fullscreen
        bar.visibility = if (on) View.GONE else View.VISIBLE
        if (on) {
            hideSystemBars()
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            SystemBars.apply(this)
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        // 3.2.8: nothing covers it, and it has the strip beside the camera too.
        EdgeToEdge.overCutout(this, on)
        Messages.setQuiet(this, on)
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    // ------------------------------------------------------------------ a page that stops working

    /** How many times this page's scripts were frozen; a new page starts at 0. */
    private var slowNotices = 0

    /**
     * A script of the page has been busy for a long time: Swift offers to stop it, and stops it
     * itself the second time, as for the open tab.
     */
    private fun frozen(): GeckoResult<SlowScriptResponse> {
        val name = UrlUtils.siteName(page.url)
        val site = name.ifBlank { "This page" }
        L.w("Small window: a script of ${name.ifBlank { "its page" }} isn't responding")
        slowNotices++
        if (slowNotices >= 2) {
            say("$site kept freezing, so Swift stopped its script")
            return GeckoResult.fromValue(SlowScriptResponse.STOP)
        }
        val result = GeckoResult<SlowScriptResponse>()
        val answered = AtomicBoolean(false)
        say("$site isn't responding", "Stop", long = true, urgent = true) {
            if (answered.compareAndSet(false, true)) result.complete(SlowScriptResponse.STOP)
        }
        // No answer while the message shows: the script carries on.
        answers.postDelayed({ if (answered.compareAndSet(false, true)) result.complete(SlowScriptResponse.CONTINUE) }, 8500)
        return result
    }

    /** When the page was last loaded again by itself after its process ended: once a minute at most. */
    private var reloadedAt = 0L

    /** Its process ended while the window was out of sight: loaded again when it is back. */
    private var reloadWhenBack = false

    /** The page's process crashed, or Android closed it for memory: loaded again as the open tab's is (TabRules.revive). */
    private fun pageGone(session: GeckoSession, crashed: Boolean) {
        L.w("Small window: its page process ${if (crashed) "crashed" else "ended"}; ${Diagnostics.memoryText()}")
        if (page.session !== session) return
        gecko.releaseSession()
        letGo(session)
        page.closeSession()
        page.loading = false
        page.canGoBack = false
        if (page.fullscreen) {
            page.fullscreen = false
            showFullScreen()
        }
        showProgress()
        val now = SystemClock.elapsedRealtime()
        when (TabRules.revive(now, reloadedAt, onScreen)) {
            TabRules.Revive.NOW -> {
                reloadedAt = now
                if (crashed) say("The page stopped working, so Swift loaded it again")
                showPage(address())
            }
            TabRules.Revive.WHEN_BACK -> reloadWhenBack = true
            // It ended again soon after Swift loaded it again: left for the user to try.
            TabRules.Revive.CRASH_PAGE -> if (!isFinishing && !isDestroyed) {
                Messages.sticky(this, "This page stopped working", "Reload") { showPage(address()) }
            }
        }
    }

    // ------------------------------------------------------------------ permissions

    /** The page at [uri] is at Lite mode [level] or above (its site's own level, or all sites'). */
    private fun liteAtLeast(uri: String?, level: LiteLevel): Boolean =
        LiteLevel.effective(SwiftApp.prefs.liteLevel, SiteSettings.liteLevel(UrlUtils.site(uri)), Power.saving).atLeast(level)

    /** When the window last said that sites can't use the camera or microphone. */
    private var mediaRefusedAt = 0L

    /**
     * What a tab allows without asking, by the same rules (SessionFactory): protected films, silent
     * videos that start by themselves, sound on the sites allowed it. Everything a tab would ask
     * about is refused here: your location (said, with the way to Swift) and a site inside the page
     * wanting its own cookies; and what a tab refuses too: notifications, the camera and microphone.
     */
    private val permissions = object : GeckoSession.PermissionDelegate {
        override fun onContentPermissionRequest(session: GeckoSession, perm: ContentPermission): GeckoResult<Int>? {
            val allow = when (perm.permission) {
                GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE ->
                    liteAtLeast(perm.uri, LiteLevel.HIGH) || SwiftApp.prefs.autoplayMuted
                GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> true
                // 3.2.5: by exact host, as in a tab.
                GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE -> SiteSettings.autoplay(com.swiftbrowser.core.PermissionRules.hostOf(perm.uri))
                GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> {
                    sayOpenInSwift()
                    false
                }
                else -> false
            }
            return GeckoResult.fromValue(if (allow) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_DENY)
        }

        override fun onAndroidPermissionsRequest(
            session: GeckoSession, permissions: Array<out String>?, callback: GeckoSession.PermissionDelegate.Callback,
        ) = callback.reject()

        override fun onMediaPermissionRequest(
            session: GeckoSession,
            uri: String,
            video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
            audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
            callback: GeckoSession.PermissionDelegate.MediaCallback,
        ) {
            callback.reject()
            // Said, not refused silently, as in a tab; once in a while, as a page may ask again and again.
            val now = SystemClock.elapsedRealtime()
            if (mediaRefusedAt == 0L || now - mediaRefusedAt > 10_000) {
                mediaRefusedAt = now
                say("Swift doesn't let sites use the camera or microphone")
            }
        }
    }

    // ------------------------------------------------------------------ the extensions

    private var blockerAttached = false
    private var helperAttached = false

    /**
     * uBlock Origin filters every page by itself. Two things need the page's own word, set here once
     * the extensions are there: the ad blocker's "page blocked" screen (for a phishing or malware
     * site), and the helper's reports of this page, of which the window takes three.
     */
    private fun attachExtensions(session: GeckoSession) {
        if (!blockerAttached) AdBlock.extension?.let { ext ->
            blockerAttached = true
            session.webExtensionController.setTabDelegate(ext, object : WebExtension.SessionTabDelegate {
                // It closes tabs it takes for ad pop-ups: never this window, which the user opened from an app.
                override fun onCloseTab(source: WebExtension?, session: GeckoSession): GeckoResult<AllowOrDeny> = GeckoResult.deny()

                // Only its own "page blocked" screen, as in a tab.
                override fun onUpdateTab(source: WebExtension, session: GeckoSession, details: WebExtension.UpdateTabDetails): GeckoResult<AllowOrDeny> {
                    val url = details.url ?: return GeckoResult.deny()
                    if (!url.startsWith(ext.metaData.baseUrl + "document-blocked.html")) return GeckoResult.deny()
                    session.loadUri(url)
                    return GeckoResult.allow()
                }
            })
        }
        if (!helperAttached) Helper.extension?.let { ext ->
            helperAttached = true
            session.webExtensionController.setMessageDelegate(ext, object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, port: WebExtension.Port) = fromHelper(message, port.sender)
                    })
                }

                override fun onMessage(nativeApp: String, message: Any, sender: WebExtension.MessageSender): GeckoResult<Any>? {
                    fromHelper(message, sender)
                    return null
                }
            }, HELPER_APP)
        }
    }

    /**
     * The helper's reports from the page's frames (only from them, as Helper checks for a tab): the
     * link just tapped (Swift's pop-up rule goes by it), the site's icon (for history and the menu),
     * and who is signed in to Google in this profile. The rest (videos to download, where a video was
     * left, the page's colour, addresses in forms) is a tab's.
     */
    private fun fromHelper(message: Any, sender: WebExtension.MessageSender?) {
        val msg = message as? JSONObject ?: return
        if (sender?.environmentType != WebExtension.MessageSender.ENV_TYPE_CONTENT_SCRIPT) return
        when (msg.optString("type")) {
            "click" -> page.lastClick = NavPolicy.Click(msg.optString("href"), System.currentTimeMillis())
            "icon" -> Favicons.onPageIcon(msg.optString("page"), msg.optString("href").ifBlank { null })
            "google-account" -> GoogleAccounts.onSeen(page.profileId, msg)
        }
    }

    // ------------------------------------------------------------------ files and passkeys

    private var pendingFiles: ((List<Uri>?) -> Unit)? = null

    private val fileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val cb = pendingFiles
        pendingFiles = null
        val data = r.data
        if (r.resultCode != Activity.RESULT_OK || data == null) {
            cb?.invoke(null)
            return@registerForActivityResult
        }
        val uris = ArrayList<Uri>()
        data.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris.add(it) } }
        if (uris.isEmpty()) data.data?.let { uris.add(it) }
        cb?.invoke(uris)
    }

    /** Lets the user choose files for a page's upload field, with Android's picker (the camera is there too); null when cancelled. */
    internal fun pickFiles(mimeTypes: Array<String>, multiple: Boolean, callback: (List<Uri>?) -> Unit) {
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

    private var pendingActivityResult: GeckoResult<Intent>? = null

    private val senderLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val pending = pendingActivityResult ?: return@registerForActivityResult
        pendingActivityResult = null
        if (r.resultCode == Activity.RESULT_OK) pending.complete(r.data ?: Intent())
        else pending.completeExceptionally(IllegalStateException("Cancelled"))
    }

    /**
     * Lets the engine open another app's screen for the page (a passkey). The engine has one such
     * way for all pages, the browser's: while this window is the one on show it is this window's, and
     * the browser's again after ([giveBackEngineActivities]).
     */
    private val engineActivities = GeckoRuntime.ActivityDelegate { pending ->
        val result = GeckoResult<Intent>()
        pendingActivityResult = result
        try {
            senderLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
        } catch (e: Exception) {
            pendingActivityResult = null
            result.completeExceptionally(e)
        }
        result
    }

    /** The browser's own way to open screens for the engine, as this window found it. */
    private var browserActivities: GeckoRuntime.ActivityDelegate? = null

    private fun giveBackEngineActivities() {
        // Not if the browser set its own meanwhile (it was made again), or took it away as it closed.
        if (Engine.activityDelegate === engineActivities) Engine.activityDelegate = browserActivities
        browserActivities = null
    }

    companion object {
        /** The app the window was opened by (its package), from LinkActivity. */
        const val EXTRA_CALLER = "com.swiftbrowser.customtab.caller"

        private const val STATE_URL = "url"
        private const val STATE_PROFILE = "profile"

        /** The name the helper's frames speak to Swift under (Helper). */
        private const val HELPER_APP = "swift"
    }
}

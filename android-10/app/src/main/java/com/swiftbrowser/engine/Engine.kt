package com.swiftbrowser.engine

import android.app.Application
import android.content.Context
import android.os.Process
import androidx.core.content.edit
import com.swiftbrowser.BuildConfig
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.adblock.AdBlock
import com.swiftbrowser.core.Diagnostics
import com.swiftbrowser.core.L
import com.swiftbrowser.core.Prefs
import com.swiftbrowser.core.SiteSettings
import com.swiftbrowser.media.Helper
import com.swiftbrowser.tabs.TabManager
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoPreferenceController.SetGeckoPreference
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebExtension
import java.io.File

/** The single Gecko runtime of the app plus the two bundled extensions. */
object Engine {
    const val UBO_ID = "uBlock0@raymondhill.net"
    const val HELPER_ID = "helper@swiftbrowser.app"
    private const val UBO_URI = "resource://android/assets/extensions/ublock/"
    private const val HELPER_URI = "resource://android/assets/extensions/helper/"

    /**
     * Bump when tools/ublock-patch/swift-bridge.js (or what tools/update_ublock.py changes) changes:
     * uBO keeps its upstream version number, so GeckoView would otherwise keep the previously
     * installed copy. 12: Swift for Android 10, without the URLhaus list and the pages Swift never shows.
     * 13: 3.2.5, the bridge's "ready" says when uBO's page started and how long its start took.
     */
    private const val UBO_BRIDGE_REV = 13

    private const val BRANCH = GeckoPreferenceController.PREF_BRANCH_USER

    lateinit var runtime: GeckoRuntime
        private set

    val executor: GeckoWebExecutor by lazy { GeckoWebExecutor(runtime) }

    /**
     * 3.0.7: the engine's data clearing (cookies, caches, site data). Its clear calls work from any
     * thread, and their answers can be waited for (poll) off the main thread.
     */
    lateinit var storage: org.mozilla.geckoview.StorageController
        private set

    /** Lets the UI start activities for Gecko (used by passkeys / WebAuthn). */
    var activityDelegate: GeckoRuntime.ActivityDelegate? = null

    private lateinit var app: Application
    private lateinit var prefs: Prefs

    fun init(app: Application, prefs: Prefs) {
        this.app = app
        this.prefs = prefs
        // uBlock Origin does the blocking: its malware and tracker lists replace Firefox's
        // Safe Browsing and tracking-protection lists, which cost CPU on every request and
        // over 10 MB of storage.
        removeSafeBrowsingData(app)
        removeTempFiles(app)
        val startupConfig = writeStartupConfig()
        val contentBlocking = ContentBlocking.Settings.Builder()
            .antiTracking(ContentBlocking.AntiTracking.NONE)
            .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.NONE)
            .safeBrowsing(ContentBlocking.SafeBrowsing.NONE)
            .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
            .build()
        val settings = GeckoRuntimeSettings.Builder()
            // uBlock Origin gets its own process, as in Firefox. Otherwise its filter matching and
            // list rebuilding run on the engine's main thread, and every page and search waits.
            .extensionsProcessEnabled(true)
            .contentBlocking(contentBlocking)
            .preferredColorScheme(colorScheme(prefs.darkMode))
            .aboutConfigEnabled(true)
            .consoleOutput(BuildConfig.DEBUG)
            .remoteDebuggingEnabled(BuildConfig.DEBUG)
            .lowMemoryDetection(true)
            .loginAutofillEnabled(prefs.offerPasswords || prefs.passwordsWithGoogle)
            .configFilePath(startupConfig)
            // Engine crashes are noted (in a process of their own) for the problem report.
            .crashHandler(CrashReportService::class.java)
            // Text size is Swift's own setting (Settings → Appearance), not the phone's.
            .automaticFontSizeAdjustment(false)
            .fontSizeFactor(prefs.textScale)
            .forceUserScalableEnabled(prefs.forceZoom)
            .build()
        runtime = GeckoRuntime.create(app, settings)
        // 3.2.5: for the start-up timings line (StartTimings).
        com.swiftbrowser.adblock.StartTimings.engineUp = android.os.SystemClock.uptimeMillis()
        // Since GeckoView 150 the engine no longer starts a page process as it is made: start one now,
        // so the first page doesn't wait for it.
        runtime.warmUp()
        // 3.0.7: taken here, on the main thread, the only one the engine hands it out on. Clearing
        // data asked for it on its own thread and Swift crashed ("Expected thread 1 (main)").
        storage = runtime.storageController
        shownTextScale = prefs.textScale
        // The builder's colour scheme doesn't reach pages after a restart: set it again (2.2).
        setDark(prefs.darkMode)
        applySecureDns()
        runtime.delegate = GeckoRuntime.Delegate {
            L.e("Gecko runtime shut down")
            // 3.0: the open tabs are saved first (their pages and history), as when Swift goes to
            // the background, and the log is written.
            TabManager.flushSavesAndWait()
            L.flushNow()
            Diagnostics.markCleanExit()
            Process.killProcess(Process.myPid())
        }
        // Saved passwords (2.6): the engine asks for a site's sign-ins and hands over new ones to keep.
        // With Google Password Manager (GooglePasswords) it gets none of Swift's, and Swift keeps none.
        runtime.autocompleteStorageDelegate = object : org.mozilla.geckoview.Autocomplete.StorageDelegate {
            override fun onLoginFetch(domain: String): GeckoResult<Array<org.mozilla.geckoview.Autocomplete.LoginEntry>> =
                if (prefs.passwordsWithGoogle) GeckoResult.fromValue(emptyArray()) else loginsFor(domain)

            override fun onLoginFetch(): GeckoResult<Array<org.mozilla.geckoview.Autocomplete.LoginEntry>> =
                if (prefs.passwordsWithGoogle) GeckoResult.fromValue(emptyArray()) else loginsFor(null)

            override fun onLoginSave(login: org.mozilla.geckoview.Autocomplete.LoginEntry) {
                if (prefs.passwordsWithGoogle) return
                loginIo.execute { com.swiftbrowser.core.Passwords.save(login) }
            }

            override fun onLoginUsed(login: org.mozilla.geckoview.Autocomplete.LoginEntry, usedFields: Int) {
                if (prefs.passwordsWithGoogle) return
                loginIo.execute { com.swiftbrowser.core.Passwords.used(login) }
            }

            // 3.0.11: saved addresses for forms (Prompts shows the pick). GeckoView 143 never hands one
            // over to save (its onAddressSave is only called by its own tests): AddressesUi asks.
            override fun onAddressFetch(): GeckoResult<Array<org.mozilla.geckoview.Autocomplete.Address>> = addressesForForms()
        }
        runtime.activityDelegate = GeckoRuntime.ActivityDelegate { pending ->
            activityDelegate?.onStartActivityForResult(pending)
                ?: GeckoResult.fromException(IllegalStateException("No activity"))
        }
        // 3.2.1: notifications of the sites the user allowed.
        SiteNotifications.attach(app, runtime)
        applyPerformancePrefs(prefs)
        // 3.0: the extensions' process started again if the engine gives up on it (see Helper).
        Helper.watchExtensionProcess(runtime)
        installExtensions(app)
    }

    private val loginIo = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** A site's saved sign-ins, read off the main thread. */
    private fun loginsFor(domain: String?): GeckoResult<Array<org.mozilla.geckoview.Autocomplete.LoginEntry>> {
        val result = GeckoResult<Array<org.mozilla.geckoview.Autocomplete.LoginEntry>>()
        loginIo.execute {
            val entries = try {
                com.swiftbrowser.core.Passwords.entries(domain)
            } catch (e: Exception) {
                L.w("Couldn't read saved passwords", e)
                emptyArray()
            }
            result.complete(entries)
        }
        return result
    }

    /**
     * 3.0.11: the current profile's addresses, read off the main thread. None while an incognito tab
     * is on screen (the engine doesn't say which tab asks; the pick in Prompts checks the tab too).
     */
    private fun addressesForForms(): GeckoResult<Array<org.mozilla.geckoview.Autocomplete.Address>> {
        if (TabManager.current?.incognito == true) return GeckoResult.fromValue(emptyArray())
        val result = GeckoResult<Array<org.mozilla.geckoview.Autocomplete.Address>>()
        loginIo.execute {
            val entries = try {
                com.swiftbrowser.core.Addresses.entries()
            } catch (e: Exception) {
                L.w("Couldn't read saved addresses (${e.javaClass.simpleName})")
                emptyArray()
            }
            result.complete(entries)
        }
        return result
    }

    /**
     * Engine settings for a phone with 2 GB of memory. They are queued until the engine has
     * started and are stored in Gecko's profile; the rendering choice applies after a restart.
     */
    private fun applyPerformancePrefs(prefs: Prefs) {
        val list = listOf<SetGeckoPreference<*>>(
            // Keep one previous page ready for an instant Back; each kept page holds its memory.
            SetGeckoPreference.setIntPref("browser.sessionhistory.max_total_viewers", 1, BRANCH),
            // Decoded images held in memory per process: 48 MB is plenty for a 720p screen. 3.0.6: more
            // on sharper screens (PhoneSize), where 48 MB left pictures of big sites empty.
            SetGeckoPreference.setIntPref("image.mem.surfacecache.max_size_kb", pictureMemoryKb(), BRANCH),
            // No guessing and prefetching of pages that may never be opened.
            SetGeckoPreference.setBoolPref("network.predictor.enabled", false, BRANCH),
            SetGeckoPreference.setBoolPref("network.prefetch-next", false, BRANCH),
            SetGeckoPreference.setBoolPref("network.dns.disablePrefetch", true, BRANCH),
            SetGeckoPreference.setBoolPref("dom.ipc.processPrelaunch.enabled", false, BRANCH),
            // Background workers of sites (mostly push-notification spam on these sites).
            SetGeckoPreference.setBoolPref("dom.serviceWorkers.enabled", false, BRANCH),
            // Firefox's own tracker and Safe Browsing lists: uBlock Origin covers them. This stops
            // their downloads (over 10 MB, refreshed every hour).
            SetGeckoPreference.setBoolPref("browser.safebrowsing.update.enabled", false, BRANCH),
            // Pages with touch handlers make scrolling wait for their (busy) script to answer;
            // start scrolling after 300 ms at most instead of 600.
            SetGeckoPreference.setIntPref("apz.content_response_timeout", 300, BRANCH),
            // No glow at the ends of pages: it is drawn by the app's window, frame by frame.
            SetGeckoPreference.setBoolPref("apz.overscroll.enabled", false, BRANCH),
            // Phones like this have no AV1 video hardware, and decoding AV1 with the CPU makes
            // videos stutter. Without it YouTube and others send H.264, which the hardware plays.
            SetGeckoPreference.setBoolPref("media.av1.enabled", false, BRANCH),
            // Streaming players (hls.js, dash) keep up to 150 MB of video in memory; on a 2 GB phone
            // that, with a movie site's ads, pushes Android to swap and the page freezes on taps
            // (2.5). Played video is let go sooner; players simply fetch a little more often.
            SetGeckoPreference.setIntPref("media.mediasource.eviction_threshold.video", 40 * 1024 * 1024, BRANCH),
            SetGeckoPreference.setIntPref("media.mediasource.eviction_threshold.audio", 10 * 1024 * 1024, BRANCH),
            // The numbers shown by the drawing-speed meter (Settings → Performance).
            SetGeckoPreference.setStringPref("gfx.webrender.debug.profiler-ui", DRAW_SPEED_UI, BRANCH),
            SetGeckoPreference.setBoolPref("gfx.webrender.debug.profiler", prefs.showDrawSpeed, BRANCH),
            SetGeckoPreference.setBoolPref("gfx.webrender.debug.gpu-time-queries", prefs.showDrawSpeed, BRANCH),
        ) + cachePrefs(prefs.cacheLimitMb) + lookPrefs(prefs.liteLevel == com.swiftbrowser.core.LiteLevel.OFF) + privacyPrefs(prefs) + formPrefs()
        GeckoPreferenceController.setGeckoPrefs(list).accept({ result ->
            val failed = result?.filterValues { !it }?.keys.orEmpty()
            if (failed.isNotEmpty()) L.w("Engine prefs not set: $failed")
        }, { e -> L.w("Engine prefs failed", e) })
        // Pages are always drawn with the graphics chip (2.7); a CPU choice saved in the profile by
        // an older Swift would override the start-up config.
        GeckoPreferenceController.clearGeckoUserPref(SOFTWARE_RENDERING_PREF)
    }

    private const val SOFTWARE_RENDERING_PREF = "gfx.webrender.software"

    /**
     * 3.0.11: forms. Saved addresses fill in for every country: "detect" kept them to eight (by the
     * engine's guess of the region), "on" is all of them. The engine's own "save this address?"
     * can't ask through GeckoView 143, so Swift asks itself (AddressesUi). And a strong password
     * offered on sign-up forms (Prompts), as the engine's defaults have it, set so it stays so.
     */
    private fun formPrefs() = listOf<SetGeckoPreference<*>>(
        SetGeckoPreference.setStringPref("extensions.formautofill.addresses.supported", "on", BRANCH),
        SetGeckoPreference.setBoolPref("extensions.formautofill.addresses.enabled", true, BRANCH),
        SetGeckoPreference.setBoolPref("extensions.formautofill.addresses.capture.enabled", false, BRANCH),
        SetGeckoPreference.setBoolPref("signon.generation.available", true, BRANCH),
        SetGeckoPreference.setBoolPref("signon.generation.enabled", true, BRANCH),
    )

    /**
     * 3.0.7: the web cache within the cache size chosen (CacheBudget). 3.0.5 let the engine size it
     * from the free space: it took hundreds of MB, filled within hours by the pieces of video that
     * video sites stream. A smaller size empties the oldest files on its own.
     */
    private fun cachePrefs(limitMb: Int) = listOf<SetGeckoPreference<*>>(
        SetGeckoPreference.setBoolPref("browser.cache.disk.smart_size.enabled", false, BRANCH),
        SetGeckoPreference.setIntPref("browser.cache.disk.capacity", com.swiftbrowser.core.CacheBudget.engineKb(limitMb), BRANCH),
        SetGeckoPreference.setIntPref("browser.cache.disk.max_entry_size", com.swiftbrowser.core.CacheBudget.maxFileKb(limitMb), BRANCH),
    )

    /** 3.0.7: the cache size changed in Settings. */
    fun applyCacheLimit() {
        GeckoPreferenceController.setGeckoPrefs(cachePrefs(prefs.cacheLimitMb)).accept({ result ->
            val failed = result?.filterValues { !it }?.keys.orEmpty()
            if (failed.isNotEmpty()) L.w("Cache prefs not set: $failed")
        }, { e -> L.w("Cache prefs failed", e) })
    }

    /** 3.0.6: the room for decoded pictures on this phone (48 MB on the Moto E4, as before). */
    private fun pictureMemoryKb(): Int {
        val kb = com.swiftbrowser.core.PhoneSize.pictureMemoryKb(
            com.swiftbrowser.core.PhoneSize.totalMemory(app),
            com.swiftbrowser.core.PhoneSize.screenPixels(app),
        )
        L.d("Picture memory: ${kb / 1024} MB")
        return kb
    }

    /**
     * Settings the engine must have before it starts, such as the drawing method: it is fixed when
     * the graphics process starts, so setting it later would only apply after a restart.
     */
    private fun writeStartupConfig(): String {
        val file = File(app.filesDir, "gecko-startup.yaml")
        val text = buildString {
            append("prefs:\n")
            // Always with the graphics chip (2.7): on older phones it was the faster one on heavy sites.
            append("  $SOFTWARE_RENDERING_PREF: false\n")
            // 3.1.0: on Xiaomi, Redmi and POCO phones the engine draws inside Swift, not in a process
            // of its own. Their Android closes that process seconds after Swift leaves the screen,
            // and from the second time refuses to start it again ("proc frequent died"): pages then
            // stayed black until Swift was restarted (seen on a Redmi 12C, HyperOS 1, Android 14).
            if (ownGraphicsProcessBreaks()) append("  layers.gpu-process.enabled: false\n")
            // 3.0.7: Lite mode Low and up (before, "Show sites as designed" off).
            if (prefs.liteLevel != com.swiftbrowser.core.LiteLevel.OFF) {
                // Frosted glass (backdrop-filter, e.g. YouTube's bottom bar and the badges on every
                // thumbnail) blurs whatever scrolls under it on every frame: far too slow on this
                // phone, on the GPU and the CPU alike. Sites show their plain see-through colour.
                append("  $BACKDROP_FILTER_PREF: false\n")
                // Sites that have a version without decorative animations use it.
                append("  $REDUCED_MOTION_PREF: 1\n")
            }
            // All tabs share one engine process for web pages on a 2 GB phone: each extra process
            // costs 60-100 MB, which it doesn't have (Android then closes Swift). 3.2.1: two on a
            // phone with more memory, as Firefox has (PhoneSize.pageProcesses).
            append("  dom.ipc.processCount: ${com.swiftbrowser.core.PhoneSize.pageProcesses(com.swiftbrowser.core.PhoneSize.totalMemory(app))}\n")
            // Background tabs share that process with the page on screen, so their scripts are held
            // back much more (2.7): timers at most every 10 s, and about half a percent of the CPU,
            // from 10 s after they loaded. Tabs playing sound are left alone by the engine.
            append("  dom.min_background_timeout_value: 10000\n")
            append("  dom.timeout.enable_budget_timer_throttling: true\n")
            append("  dom.timeout.throttling_delay: 10000\n")
            append("  dom.timeout.background_throttling_max_budget: 20\n")
            append("  dom.timeout.background_budget_regeneration_rate: 200\n")
            append("  dom.timeout.budget_throttling_max_delay: 60000\n")
            // 3.0: Safer browsing, see saferPrefs.
            if (prefs.saferBrowsing) for ((name, value) in saferPrefs(true)) append("  $name: $value\n")
        }
        try {
            if (!file.exists() || file.readText() != text) file.writeText(text)
        } catch (e: Exception) {
            L.w("Could not write the engine start-up config", e)
        }
        return file.path
    }

    /** 3.1.0: a phone whose Android won't restart the engine's graphics process (see [writeStartupConfig]). */
    private fun ownGraphicsProcessBreaks(): Boolean =
        listOf(android.os.Build.MANUFACTURER, android.os.Build.BRAND).any { it.lowercase() in setOf("xiaomi", "redmi", "poco") }

    /** Text size on all sites, 1 = as designed. Pages pick it up when they (re)load. */
    fun setTextScale(scale: Float) {
        shownTextScale = scale
        shownTextSite = null
        runtime.settings.setFontSizeFactor(scale)
    }

    private var shownTextScale = 0f

    /** The site [shownTextScale] was worked out for: page updates of the same site cost nothing. */
    private var shownTextSite: String? = null

    /** Whether that was in an incognito tab, which can have its own size for the site (3.0.1). */
    private var shownTextIncognito = false

    /**
     * The text size for the site on screen: its own (SiteSettings.textScale, 2.3) or the one for
     * all sites. The engine has one size for every page, so it follows the page on screen.
     */
    fun showTextScaleFor(site: String?, incognito: Boolean = false, force: Boolean = false) {
        if (!force && site == shownTextSite && incognito == shownTextIncognito && shownTextScale != 0f) return
        shownTextSite = site
        shownTextIncognito = incognito
        val scale = SiteSettings.textScale(site, incognito) ?: SwiftApp.prefs.textScale
        if (scale == shownTextScale) return
        shownTextScale = scale
        runtime.settings.setFontSizeFactor(scale)
    }

    /** Pinch-zooming even on sites that turn it off. */
    fun setForceZoom(on: Boolean) {
        runtime.settings.setForceUserScalableEnabled(on)
    }

    private const val BACKDROP_FILTER_PREF = "layout.css.backdrop-filter.enabled"
    private const val REDUCED_MOTION_PREF = "ui.prefersReducedMotion"

    /**
     * Glass blur and animations as sites designed them, or Swift's lighter version for slow phones.
     * Also set in the profile (not only at start-up), so a change shows when pages reload.
     */
    private fun lookPrefs(asDesigned: Boolean) = listOf<SetGeckoPreference<*>>(
        SetGeckoPreference.setBoolPref(BACKDROP_FILTER_PREF, asDesigned, BRANCH),
        SetGeckoPreference.setIntPref(REDUCED_MOTION_PREF, if (asDesigned) 0 else 1, BRANCH),
    )

    /**
     * 3.0.7: Lite mode's level for all sites changed (Prefs.liteLevel): frosted glass and "less
     * motion" (Off or not) are the engine's for every page, from its next start; the page styles
     * (Helper.sendLook) and the parts that follow the site on screen ([showLiteFor]) change now.
     */
    fun applyLiteLevel() {
        writeStartupConfig()
        GeckoPreferenceController.setGeckoPrefs(lookPrefs(prefs.liteLevel == com.swiftbrowser.core.LiteLevel.OFF)).accept({ result ->
            val failed = result?.filterValues { !it }?.keys.orEmpty()
            if (failed.isNotEmpty()) L.w("Look prefs not set: $failed")
        }, { e -> L.w("Look prefs failed", e) })
        com.swiftbrowser.media.Helper.sendLook()
        showLiteFor(shownLiteSite, force = true)
        // 3.0.13: Extreme blocks other sites' scripts (uBlock Origin's rules).
        AdBlock.applyLite()
    }

    /** The level [showLiteFor] last set the engine to, and for which site. */
    private var shownLite: com.swiftbrowser.core.LiteLevel? = null
    private var shownLiteSite: String? = null

    /**
     * 3.0.7: Lite mode's parts the engine has once for every page (GIFs, waiting for a site's font)
     * follow the site on screen: its own level, or the one for all sites (at least Medium while
     * saving battery). High: GIFs play once; Extreme: they stay still, and text shows at once in a
     * plain font while the site's own loads. Below High the engine's own defaults.
     */
    fun showLiteFor(site: String?, force: Boolean = false) {
        val level = com.swiftbrowser.core.LiteLevel.effective(prefs.liteLevel, SiteSettings.liteLevel(site), Power.saving)
        shownLiteSite = site
        if (!force && level == shownLite) return
        shownLite = level
        val list = ArrayList<SetGeckoPreference<*>>()
        val clear = ArrayList<String>()
        when {
            level.atLeast(com.swiftbrowser.core.LiteLevel.EXTREME) -> list += SetGeckoPreference.setStringPref(GIF_PREF, "none", BRANCH)
            level.atLeast(com.swiftbrowser.core.LiteLevel.HIGH) -> list += SetGeckoPreference.setStringPref(GIF_PREF, "once", BRANCH)
            else -> clear += GIF_PREF
        }
        if (level.atLeast(com.swiftbrowser.core.LiteLevel.EXTREME)) {
            list += SetGeckoPreference.setIntPref(FONT_WAIT_PREF, 0, BRANCH)
            list += SetGeckoPreference.setIntPref(FONT_WAIT_SHORT_PREF, 0, BRANCH)
            // 3.0.13: a page's repeating timers (polling, ad and tracking loops) run at most 20 times a
            // second; a one-off timer still runs at once.
            list += SetGeckoPreference.setIntPref(TIMER_MIN_PREF, EXTREME_TIMER_MS, BRANCH)
        } else {
            clear += FONT_WAIT_PREF
            clear += FONT_WAIT_SHORT_PREF
            clear += TIMER_MIN_PREF
        }
        if (list.isNotEmpty()) GeckoPreferenceController.setGeckoPrefs(list)
        for (name in clear) GeckoPreferenceController.clearGeckoUserPref(name)
    }

    /** 3.0.7: a site's own level or battery saving changed: the site on screen again. */
    fun refreshLite() {
        showLiteFor(shownLiteSite, force = true)
        // 3.0.13: a site's own level decides whether Extreme blocks its other sites' scripts.
        AdBlock.applyLite()
    }

    /** How GIFs (and other animated pictures) play: normal, once or none. */
    private const val GIF_PREF = "image.animation_mode"

    /** How long text waits for a site's own font before showing in a plain one (ms). */
    private const val FONT_WAIT_PREF = "gfx.downloadable_fonts.fallback_delay"
    private const val FONT_WAIT_SHORT_PREF = "gfx.downloadable_fonts.fallback_delay_short"

    /**
     * 3.0.13: the shortest wait of a page's repeating (nested) timer, 4 ms by default; Extreme makes it
     * [EXTREME_TIMER_MS]. One-off timers aren't held back by it.
     */
    private const val TIMER_MIN_PREF = "dom.min_timeout_value"
    private const val EXTREME_TIMER_MS = 50

    /** Frames per second, the time each frame takes and what it was spent on. */
    private const val DRAW_SPEED_UI =
        "FPS,Frame CPU total,Renderer,GPU,Texture cache update,Shader build time,Rendered picture tiles,Draw calls,Color passes,Alpha passes"

    /** Shows or hides the drawing-speed meter on pages, immediately. GPU timing is measured only meanwhile. */
    /**
     * Secure connections first (Settings → Privacy).
     * HTTPS-First rather than HTTPS-only: sites without a secure version still open (Swift says so,
     * see TabDelegates), as GeckoView has no way to let one such site through HTTPS-only mode.
     */
    private fun privacyPrefs(prefs: Prefs): List<SetGeckoPreference<*>> {
        return listOf(
            SetGeckoPreference.setBoolPref("dom.security.https_only_mode", false, BRANCH),
            SetGeckoPreference.setBoolPref("dom.security.https_only_mode_pbm", false, BRANCH),
            SetGeckoPreference.setBoolPref("dom.security.https_first", prefs.httpsOnly, BRANCH),
            SetGeckoPreference.setBoolPref("dom.security.https_first_pbm", prefs.httpsOnly, BRANCH),
            // 3.0: site names in other alphabets show as the engine's code for them ("xn--pple-43d.com"),
            // so a lookalike ("аpple.com" with a Cyrillic а) can't pass for the real site.
            SetGeckoPreference.setBoolPref("network.IDN_show_punycode", true, BRANCH),
        )
    }

    /** Who keeps the passwords changed (Settings): the engine's own sign-in filling, and the page view's autofill. */
    fun applyPasswordMode() {
        runtime.settings.setLoginAutofillEnabled(prefs.offerPasswords || prefs.passwordsWithGoogle)
        TabManager.ui?.applyAutofill()
    }

    fun applyPrivacyPrefs() {
        GeckoPreferenceController.setGeckoPrefs(privacyPrefs(SwiftApp.prefs))
    }

    /**
     * 3.0: Safer browsing (Settings → Privacy & security, off at first). Attacks on browsers mostly go
     * through what makes pages' scripts fast: the JavaScript compilers (Baseline, Ion; asm.js goes through
     * them) and WebAssembly. With it on, web pages go without them. Extensions and the engine's own
     * code keep them (the *_trustedprincipals prefs count extension pages as trusted), so uBlock
     * Origin keeps its speed. The compilers are chosen when the engine's processes start, so it comes
     * in the start-up config and applies after a restart; those values are defaults (not the
     * profile's own), so nothing is left behind when it's turned off again.
     */
    private fun saferPrefs(on: Boolean): Map<String, Boolean> = linkedMapOf(
        "javascript.options.baselinejit" to !on,
        "javascript.options.ion" to !on,
        "javascript.options.asmjs" to !on,
        "javascript.options.wasm" to !on,
        "javascript.options.jit_trustedprincipals" to on,
        "javascript.options.wasm_trustedprincipals" to true,
    )

    /** Prefs.saferBrowsing changed: from the next start (and in a page process the engine starts again). */
    fun applySaferBrowsing() {
        writeStartupConfig()
        val list = saferPrefs(prefs.saferBrowsing).map { (name, value) ->
            SetGeckoPreference.setBoolPref(name, value, GeckoPreferenceController.PREF_BRANCH_DEFAULT)
        }
        GeckoPreferenceController.setGeckoPrefs(list).accept({ result ->
            val failed = result?.filterValues { !it }?.keys.orEmpty()
            if (failed.isNotEmpty()) L.w("Safer browsing prefs not set: $failed")
        }, { e -> L.w("Safer browsing prefs failed", e) })
        L.d("Safer browsing ${if (prefs.saferBrowsing) "on" else "off"} from the next start")
    }

    /**
     * Secure DNS (2.2, Settings → Privacy & security): sites' names are looked up over HTTPS with the
     * chosen service instead of the network's own lookups, which anyone on the network can read.
     * When the service can't be reached the network's own is used, so Wi-Fi sign-in pages still work.
     */
    fun applySecureDns() {
        val uri = when (SwiftApp.prefs.secureDns) {
            "cloudflare" -> "https://mozilla.cloudflare-dns.com/dns-query"
            "quad9" -> "https://dns.quad9.net/dns-query"
            "google" -> "https://dns.google/dns-query"
            else -> null
        }
        val s = runtime.settings
        if (uri == null) {
            s.setTrustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_DISABLED)
        } else {
            s.setTrustedRecursiveResolverUri(uri)
            s.setTrustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_FIRST)
        }
    }

    /** Whether pages are held back now (see [setNetworkBlocked]). */
    @Volatile var networkBlocked = false
        private set

    /**
     * While the VPN should be on but isn't (connecting, or it dropped), nothing leaves the pages:
     * every request goes to a proxy that doesn't exist (nothing listens on port 9 of the phone), so
     * it fails at once, names included (no DNS lookups outside), and WebRTC may only use that proxy.
     * Afterwards the engine's own settings come back.
     */
    fun setNetworkBlocked(blocked: Boolean) {
        if (blocked == networkBlocked) return
        networkBlocked = blocked
        if (blocked) {
            GeckoPreferenceController.setGeckoPrefs(
                listOf(
                    SetGeckoPreference.setStringPref("network.proxy.http", "127.0.0.1", BRANCH),
                    SetGeckoPreference.setIntPref("network.proxy.http_port", 9, BRANCH),
                    SetGeckoPreference.setStringPref("network.proxy.ssl", "127.0.0.1", BRANCH),
                    SetGeckoPreference.setIntPref("network.proxy.ssl_port", 9, BRANCH),
                    SetGeckoPreference.setStringPref("network.proxy.socks", "127.0.0.1", BRANCH),
                    SetGeckoPreference.setIntPref("network.proxy.socks_port", 9, BRANCH),
                    SetGeckoPreference.setBoolPref("network.proxy.socks_remote_dns", true, BRANCH),
                    SetGeckoPreference.setStringPref("network.proxy.no_proxies_on", "", BRANCH),
                    SetGeckoPreference.setBoolPref("network.proxy.allow_hijacking_localhost", true, BRANCH),
                    SetGeckoPreference.setBoolPref("media.peerconnection.ice.proxy_only", true, BRANCH),
                    SetGeckoPreference.setIntPref("network.proxy.type", 1, BRANCH),
                ),
            )
        } else {
            for (name in BLOCK_PREFS) GeckoPreferenceController.clearGeckoUserPref(name)
        }
    }

    /** At start: pages are never held back by a previous run (these settings would survive it). */
    fun resetNetworkBlock() {
        networkBlocked = true
        setNetworkBlocked(false)
    }

    private val BLOCK_PREFS = listOf(
        "network.proxy.type", "network.proxy.http", "network.proxy.http_port", "network.proxy.ssl", "network.proxy.ssl_port",
        "network.proxy.socks", "network.proxy.socks_port", "network.proxy.socks_remote_dns", "network.proxy.no_proxies_on",
        "network.proxy.allow_hijacking_localhost", "media.peerconnection.ice.proxy_only",
    )

    fun setDrawSpeedMeter(enabled: Boolean) {
        GeckoPreferenceController.setGeckoPrefs(
            listOf(
                SetGeckoPreference.setBoolPref("gfx.webrender.debug.profiler", enabled, BRANCH),
                SetGeckoPreference.setBoolPref("gfx.webrender.debug.gpu-time-queries", enabled, BRANCH),
            ),
        )
    }

    /**
     * Files the engine left in its temporary folder (it can hold several MB); nothing uses them before
     * it starts. The folder is moved aside at once and deleted in the background (2.6), so start-up
     * doesn't wait for it.
     */
    private fun removeTempFiles(app: Application) {
        try {
            val temp = File(app.cacheDir, "gecko_temp")
            if (!temp.isDirectory) return
            val trash = File(app.cacheDir, "gecko_temp_old")
            if (trash.exists() || !temp.renameTo(trash)) {
                temp.listFiles()?.forEach { it.deleteRecursively() }
            }
            Thread({
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                trash.deleteRecursively()
            }, "temp-cleanup").start()
        } catch (e: Exception) {
            L.w("Could not remove temporary files", e)
        }
    }

    /** Lists downloaded before updates were turned off (e.g. by version 1.0). Runs before the engine starts. */
    private fun removeSafeBrowsingData(app: Application) {
        try {
            File(app.filesDir, "mozilla").listFiles()?.forEach { profile ->
                File(profile, "safebrowsing").takeIf { it.isDirectory }?.deleteRecursively()
            }
        } catch (e: Exception) {
            L.w("Could not remove Safe Browsing data", e)
        }
    }

    private fun installExtensions(app: Application) {
        val controller = runtime.webExtensionController
        val sp = app.getSharedPreferences("engine", Context.MODE_PRIVATE)
        val reinstallUbo = sp.getInt("ubo_bridge_rev", 0) != UBO_BRIDGE_REV
        val ubo = if (reinstallUbo) controller.installBuiltIn(UBO_URI) else controller.ensureBuiltIn(UBO_URI, UBO_ID)
        ubo.then { ext -> allowInPrivateTabs(ext) }.accept({ ext: WebExtension? ->
            if (ext == null) return@accept
            if (reinstallUbo) sp.edit { putInt("ubo_bridge_rev", UBO_BRIDGE_REV) }
            AdBlock.attach(ext)
            TabManager.onExtensionReady()
        }, { e: Throwable? -> L.e("uBlock Origin install failed", e) })

        controller.ensureBuiltIn(HELPER_URI, HELPER_ID).then { ext -> allowInPrivateTabs(ext) }.accept({ ext: WebExtension? ->
            if (ext == null) return@accept
            Helper.attach(ext)
            TabManager.onExtensionReady()
        }, { e: Throwable? -> L.e("Helper extension install failed", e) })
    }

    /** Extensions don't run in incognito tabs unless allowed. A failure here must not stop them elsewhere. */
    private fun allowInPrivateTabs(ext: WebExtension?): GeckoResult<WebExtension> {
        if (ext == null || ext.metaData.allowedInPrivateBrowsing) return GeckoResult.fromValue(ext)
        return runtime.webExtensionController.setAllowedInPrivateBrowsing(ext, true).then(
            GeckoResult.OnValueListener { updated -> GeckoResult.fromValue(updated ?: ext) },
            GeckoResult.OnExceptionListener { e ->
                L.w("Couldn't allow ${ext.id} in incognito tabs", e)
                GeckoResult.fromValue(ext)
            },
        )
    }

    private fun colorScheme(dark: Boolean) =
        if (dark) GeckoRuntimeSettings.COLOR_SCHEME_DARK else GeckoRuntimeSettings.COLOR_SCHEME_LIGHT

    /** Sites that support dark mode (prefers-color-scheme) switch immediately. */
    fun setDark(dark: Boolean) {
        runtime.settings.setPreferredColorScheme(colorScheme(dark))
    }
}

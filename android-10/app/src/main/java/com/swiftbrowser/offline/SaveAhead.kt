package com.swiftbrowser.offline

import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.adblock.AdBlock
import com.swiftbrowser.adblock.NavPolicy
import com.swiftbrowser.core.L
import com.swiftbrowser.core.Profiles
import com.swiftbrowser.core.TopSites
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.engine.DataSaver
import com.swiftbrowser.engine.Engine
import com.swiftbrowser.engine.Power
import com.swiftbrowser.media.Helper
import com.swiftbrowser.news.News
import com.swiftbrowser.tabs.TabManager
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoDisplay
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebExtension

/**
 * 3.4.0: "Save pages ahead" (Settings → Speed & memory, off until turned on): on Wi-Fi, while Swift is
 * open and nobody touches it, the home page's sites and the top news stories are saved to read offline,
 * one page at a time. Each is loaded in a page of its own that is in no tab, with a cookie jar of its
 * own: signed out everywhere, not in history, and emptied again afterwards. When and what is decided
 * by [SavedRules]; what was saved goes by itself (SavedPages.tidy).
 */
object SaveAhead {
    private const val CONTEXT = "save-ahead"
    private const val LOOK_MS = 10_000L
    private const val REST_MS = 15L * 60 * 1000

    /** After the page has loaded: its scripts put the rest of it in place. */
    private const val SETTLE_MS = 3_000L
    private const val LOAD_MS = 45_000L

    /** A page that couldn't be saved isn't tried again for this long. */
    private const val SKIP_MS = 12L * 3600 * 1000

    private val main = Handler(Looper.getMainLooper())
    private val looking = Runnable { look() }
    private var onScreen = false
    private var touchedAt = 0L
    private var choosing = false
    private var loader: Loader? = null

    /** Everything is saved: nothing is looked for (in history, the news) again before then. */
    private var restUntil = 0L

    /** What didn't work (address to when it may be tried again). */
    private val skip = HashMap<String, Long>()

    /** Something was loaded in [CONTEXT] since it was last emptied. */
    private var used = false

    fun onResume() {
        onScreen = true
        touchedAt = SystemClock.uptimeMillis()
        again()
    }

    fun onPause() {
        onScreen = false
        main.removeCallbacks(looking)
        loader?.stop()
        empty()
    }

    fun onTouched() {
        touchedAt = SystemClock.uptimeMillis()
    }

    /** The setting was turned on or off. */
    fun onSetting(on: Boolean) {
        if (on) {
            synchronized(this) { skip.clear() }
            restUntil = 0L
            SwiftApp.prefs.savedNewsAt = 0L
            again()
        } else {
            loader?.stop()
            main.removeCallbacks(looking)
            SavedPages.deleteAhead()
            empty()
        }
    }

    private fun again() {
        main.removeCallbacks(looking)
        if (onScreen && SwiftApp.prefs.saveAhead) main.postDelayed(looking, LOOK_MS)
    }

    private fun now(): SavedRules.Now = SavedRules.Now(
        on = SwiftApp.prefs.saveAhead,
        online = DataSaver.online,
        metered = DataSaver.onMobileData,
        dataSaver = SwiftApp.prefs.dataSaver,
        batterySaver = Power.batterySaverOn,
        held = Engine.networkBlocked || !AdBlock.ready || Helper.extension == null,
        busy = TabManager.tabs.any { it.playing } || TabManager.current?.let { it.loading && !it.showsHome } == true,
        quietFor = SystemClock.uptimeMillis() - touchedAt,
        free = SavedPages.free(),
    )

    private fun look() {
        again()
        if (loader != null || choosing || SystemClock.uptimeMillis() < restUntil || !SavedRules.maySave(now())) return
        val profileId = Profiles.currentId
        val hidden = SwiftApp.prefs.hiddenTiles
        choosing = true
        pickStories { fresh ->
            SavedPages.io.execute {
                val time = System.currentTimeMillis()
                val next = try {
                    val sites = TopSites.load(SwiftApp.db, profileId, hidden).map { it.url }
                    skip().let { SavedRules.next(SavedPages.all(), profileId, sites, fresh, it, time) }
                } catch (e: Exception) {
                    L.w("Couldn't choose a page to save ahead", e)
                    null
                }
                main.post {
                    choosing = false
                    if (next == null) {
                        restUntil = SystemClock.uptimeMillis() + REST_MS
                        empty()
                    } else if (onScreen && loader == null && SavedRules.maySave(now())) {
                        // (Touched meanwhile: the next look sees to it.)
                        val l = Loader(next, profileId)
                        loader = l
                        l.start()
                    }
                }
            }
        }
    }

    @Synchronized
    private fun skip(): Set<String> {
        val now = System.currentTimeMillis()
        skip.entries.removeAll { it.value < now }
        return skip.keys.toSet()
    }

    @Synchronized
    private fun leaveOut(url: String) {
        skip[SavedRules.key(url)] = System.currentTimeMillis() + SKIP_MS
    }

    /** The top stories, chosen anew a few times a day (every refresh of the news would mean ten more pages). */
    private fun pickStories(done: (List<String>) -> Unit) {
        val prefs = SwiftApp.prefs
        val now = System.currentTimeMillis()
        if (!prefs.newsEnabled) return done(emptyList())
        if (now - prefs.savedNewsAt in 0 until SavedRules.NEWS_AGAIN_MS) return done(prefs.savedNews)
        News.loadKept(SwiftApp.instance!!, "top") { list ->
            if (list.isNullOrEmpty()) return@loadKept done(emptyList())
            val stories = list.take(SavedRules.NEWS_STORIES).map { it.url }
            prefs.savedNewsAt = now
            prefs.savedNews = stories
            done(stories)
        }
    }

    /** What the pages left (cookies, site data) goes once there is nothing more to save. */
    private fun empty() {
        if (!used || loader != null) return
        used = false
        Engine.storage.clearDataForSessionContext(CONTEXT)
    }

    private fun finished(l: Loader) {
        if (loader !== l) return
        loader = null
        SavedPages.tidy()
        if (!onScreen) empty()
    }

    /** One page: loaded out of sight, saved, closed. */
    private class Loader(val url: String, val profileId: Long) {
        private var session: GeckoSession? = null
        private var display: GeckoDisplay? = null
        private var screen: ImageReader? = null
        private var screenThread: HandlerThread? = null
        private var page: WebExtension.Port? = null
        private var saving = false
        private val tooLong = Runnable {
            L.d("Saving ahead: ${UrlUtils.siteName(url)} didn't finish loading")
            end(false)
        }
        private val settled = Runnable { save() }

        fun start() {
            used = true
            L.d("Saving ahead: ${UrlUtils.siteName(url)}")
            val settings = GeckoSessionSettings.Builder().contextId(CONTEXT)
                .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
                .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
                .suspendMediaWhenInactive(true)
                .build()
            settings.setUserAgentOverride(com.swiftbrowser.engine.UserAgent.overrideFor(false))
            val s = GeckoSession(settings)
            session = s
            s.navigationDelegate = object : GeckoSession.NavigationDelegate {
                override fun onLoadRequest(session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny> =
                    if (UrlUtils.isHttp(request.uri) || request.uri == "about:blank") GeckoResult.allow() else GeckoResult.deny()

                override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? = null

                override fun onLoadError(session: GeckoSession, uri: String?, error: org.mozilla.geckoview.WebRequestError): GeckoResult<String>? {
                    L.d("Saving ahead: ${UrlUtils.siteName(url)} didn't load (error 0x${Integer.toHexString(error.code)})")
                    main.post { end(false) }
                    return null
                }
            }
            // Nothing is asked of the user for a page they don't see, and nothing may play by itself with sound.
            s.permissionDelegate = object : GeckoSession.PermissionDelegate {
                override fun onContentPermissionRequest(session: GeckoSession, perm: GeckoSession.PermissionDelegate.ContentPermission): GeckoResult<Int> =
                    GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
            }
            s.progressDelegate = object : GeckoSession.ProgressDelegate {
                override fun onPageStart(session: GeckoSession, url: String) = main.removeCallbacks(settled)

                override fun onPageStop(session: GeckoSession, success: Boolean) {
                    main.removeCallbacks(settled)
                    if (success && !saving) main.postDelayed(settled, SETTLE_MS)
                }
            }
            s.contentDelegate = object : GeckoSession.ContentDelegate {
                // It has the phone's size now, and keeps it: nothing more is drawn (nobody looks, and it costs battery).
                override fun onFirstComposite(session: GeckoSession) = dropScreen()

                override fun onCrash(session: GeckoSession) = end(false)

                override fun onKill(session: GeckoSession) = end(false)
            }
            Helper.attachSaver(s) { page = it }
            s.open(Engine.runtime)
            // The phone's own size, on a picture nobody looks at: the page is laid out as it would be in a tab.
            val m = SwiftApp.instance!!.resources.displayMetrics
            val reader = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBX_8888, 2, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
            // What is drawn until dropScreen is thrown away at once: with nobody to take it, the engine's drawing
            // waits for room, and Swift's own screen with it. On its own thread: dropScreen waits on the main one.
            val taker = HandlerThread("save-ahead-screen").apply { start() }
            reader.setOnImageAvailableListener({ r -> runCatching { r.acquireLatestImage()?.close() } }, Handler(taker.looper))
            screen = reader
            screenThread = taker
            display = s.acquireDisplay().apply {
                surfaceChanged(GeckoDisplay.SurfaceInfo.Builder(reader.surface).size(m.widthPixels, m.heightPixels).build())
            }
            main.postDelayed(tooLong, LOAD_MS)
            s.loadUri(url)
        }

        private fun save() {
            val port = page
            if (saving || session == null) return
            if (port == null) return end(false)
            saving = true
            main.removeCallbacks(tooLong)
            PageSaver.save(port, profileId, ahead = true, asked = url) { saved, _ ->
                if (saved != null && NavPolicy.isSignIn(saved.page.url)) {
                    // It led to a sign-in page: nothing to read.
                    SavedPages.delete(setOf(saved.page.id))
                    end(false)
                } else {
                    end(saved != null)
                }
            }
        }

        /** Swift leaves the screen, or the setting was turned off: not the page's fault. */
        fun stop() {
            page?.let { PageSaver.stop(it) }
            close()
            finished(this)
        }

        private fun end(ok: Boolean) {
            if (session == null) return
            if (!ok) leaveOut(url)
            close()
            finished(this)
        }

        private fun close() {
            main.removeCallbacks(tooLong)
            main.removeCallbacks(settled)
            val s = session ?: return
            session = null
            dropScreen()
            display?.let { runCatching { s.releaseDisplay(it) } }
            display = null
            runCatching { s.close() }
        }

        private fun dropScreen() {
            val reader = screen ?: return
            screen = null
            runCatching { display?.surfaceDestroyed() }
            screenThread?.quitSafely()
            screenThread = null
            reader.close()
        }
    }
}

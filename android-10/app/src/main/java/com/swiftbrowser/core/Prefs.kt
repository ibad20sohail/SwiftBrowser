package com.swiftbrowser.core

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.swiftbrowser.adblock.AdLevel

/** App settings, shown and changed on the settings screen. */
class Prefs(ctx: Context) {
    // Same file androidx.preference used in 1.0, so settings carry over.
    val sp: SharedPreferences = ctx.getSharedPreferences(ctx.packageName + "_preferences", Context.MODE_PRIVATE)

    /** Whether the app and pages are dark right now (follows [themeMode]; see Looks). */
    var darkMode: Boolean
        get() = sp.getBoolean(DARK_MODE, false)
        set(v) = sp.edit { putBoolean(DARK_MODE, v) }

    /**
     * Light, dark, dark at night, or as the phone is (Looks.LIGHT / DARK / NIGHT / SYSTEM). 3.2.1:
     * until one is chosen Swift follows the phone's own light or dark look, as Chrome does (it was
     * light).
     */
    var themeMode: Int
        get() = sp.getInt(THEME_MODE, 3)
        set(v) = sp.edit { putInt(THEME_MODE, v) }

    /**
     * Address bar swipes (2.1): [SWIPE_HIDE] swiping on the bar hides it, [SWIPE_SHOW] swiping in
     * from the screen's edge shows it again; both by default.
     */
    var barSwipes: Int
        get() = sp.getInt(BAR_SWIPES, SWIPE_HIDE or SWIPE_SHOW)
        set(v) = sp.edit { putInt(BAR_SWIPES, v) }

    /** The welcome cards were shown (first start of a new install, 2.0). */
    var welcomeDone: Boolean
        get() = sp.getBoolean(WELCOME_DONE, false)
        set(v) = sp.edit { putBoolean(WELCOME_DONE, v) }

    /** News on the home page (2.0). */
    var newsEnabled: Boolean
        get() = sp.getBoolean(NEWS_ENABLED, true)
        set(v) = sp.edit { putBoolean(NEWS_ENABLED, v) }

    /** Night light (2.3): 0 off, 1 at night, 2 always (see ui.NightLight). */
    var nightLight: Int
        get() = sp.getInt(NIGHT_LIGHT, 0)
        set(v) = sp.edit { putInt(NIGHT_LIGHT, v) }

    /** How warm the night light is: 1 low, 2 medium, 3 high. */
    var nightLightStrength: Int
        get() = sp.getInt(NIGHT_LIGHT_STRENGTH, 2)
        set(v) = sp.edit { putInt(NIGHT_LIGHT_STRENGTH, v) }

    /** 3.0.2: the order of the home page's parts (HomeOrder); empty for the default one. */
    var homeOrder: String
        get() = sp.getString(HOME_ORDER, "") ?: ""
        set(v) = sp.edit { putString(HOME_ORDER, v) }

    /** 3.0.4: behind the home page: "" Swift's colour, a gradient's name, "accent" or "picture" (HomeBackground). */
    var homeBackground: String
        get() = sp.getString(HOME_BACKGROUND, "") ?: ""
        set(v) = sp.edit { putString(HOME_BACKGROUND, v) }


    /** How clear the home page's picture is, 0..100: at 100 no colour lies over it at all (HomeBackground). */
    var homePictureClarity: Int
        get() = sp.getInt(HOME_PICTURE_CLARITY, 50).coerceIn(0, 100)
        set(v) = sp.edit { putInt(HOME_PICTURE_CLARITY, v) }

    /** The home page's "Continue" row: videos and articles left half-way (2.3). */
    var homeContinue: Boolean
        get() = sp.getBoolean(HOME_CONTINUE, true)
        set(v) = sp.edit { putBoolean(HOME_CONTINUE, v) }

    /** The news country's code, or empty for the phone's region (News.country). */
    var newsCountry: String
        get() = sp.getString(NEWS_COUNTRY, "") ?: ""
        set(v) = sp.edit { putString(NEWS_COUNTRY, v) }

    /** The news topics shown as chips (News.Topic keys); Top stories always is. */
    var newsTopics: Set<String>
        get() = sp.getStringSet(NEWS_TOPICS, null)?.toSet() ?: setOf("top", "world", "nation", "business", "tech", "sports", "entertainment")
        set(v) = sp.edit { putStringSet(NEWS_TOPICS, v) }

    /** 3.0: the news topic last chosen on the home page (News.Topic key); it stays when the screen is made again. */
    var newsTopic: String
        get() = sp.getString(NEWS_TOPIC, "top") ?: "top"
        set(v) = sp.edit { putString(NEWS_TOPIC, v) }

    /** Feeds of news sites the user added, in the order added. */
    var newsFeeds: List<String>
        get() = (sp.getString(NEWS_FEEDS, "") ?: "").split('\n').filter { it.isNotBlank() }
        set(v) = sp.edit { putString(NEWS_FEEDS, v.joinToString("\n")) }

    /** Sites whose stories are hidden (holding a story → Hide). */
    var newsHidden: Set<String>
        get() = sp.getStringSet(NEWS_HIDDEN, null)?.toSet() ?: emptySet()
        set(v) = sp.edit { putStringSet(NEWS_HIDDEN, v) }

    // 3.2.1: the menu is Chrome's list now, in one order (ui.AppMenu): the three settings below, of the
    // old menu of tiles, are read by nothing any more. They stay as they are, so what an older Swift
    // saved (and what its backups hold) still reads without trouble.

    /** Before 2.2: the old menu's first-page buttons (their keys). */
    val menuButtons: List<String>
        get() = (sp.getString(MENU_BUTTONS, null) ?: DEFAULT_MENU_BUTTONS).split(',').filter { it.isNotBlank() }

    /** 2.2 to 3.1: the old menu as arranged, page by page ("new_tab,incognito,…|recent,vpn,…"); null if never arranged. */
    var menuLayout: String?
        get() = sp.getString(MENU_LAYOUT, null)
        set(v) = sp.edit { if (v == null) remove(MENU_LAYOUT) else putString(MENU_LAYOUT, v) }

    /** 2.2 to 3.1: the old menu's buttons hidden while arranging (their keys). */
    var menuHidden: List<String>
        get() = (sp.getString(MENU_HIDDEN, null) ?: "").split(',').filter { it.isNotBlank() }
        set(v) = sp.edit { putString(MENU_HIDDEN, v.joinToString(",")) }

    /** 2.2: the buttons next to the address ("profile,home|tabs,menu"); null until arranged. */
    var toolbarLayout: String?
        get() = sp.getString(TOOLBAR_LAYOUT, null)
        set(v) = sp.edit { if (v == null) remove(TOOLBAR_LAYOUT) else putString(TOOLBAR_LAYOUT, v) }

    /** 2.2: secure DNS (DNS over HTTPS): "off", "cloudflare", "quad9" or "google". */
    var secureDns: String
        get() = sp.getString(SECURE_DNS, "cloudflare") ?: "cloudflare"
        set(v) = sp.edit { putString(SECURE_DNS, v) }

    /**
     * The accent colour's key (Accent.key): one of the presets, or "custom" ([accentCustom]). 3.2.1:
     * until one is chosen, "phone": the phone's own colours, as Chrome has them (it was blue).
     */
    var accent: String
        get() = sp.getString(ACCENT, "phone") ?: "phone"
        set(v) = sp.edit { putString(ACCENT, v) }

    /** 2.3: the colour picked for a custom accent. */
    var accentCustom: Int
        get() = sp.getInt(ACCENT_CUSTOM, 0xFF1B66E4.toInt())
        set(v) = sp.edit { putInt(ACCENT_CUSTOM, v) }

    /** 2.3: the background in light mode: "white", "warm", "cool" or "custom" ([lightBgCustom]). */
    var lightBg: String
        get() = sp.getString(LIGHT_BG, "white") ?: "white"
        set(v) = sp.edit { putString(LIGHT_BG, v) }

    var lightBgCustom: Int
        get() = sp.getInt(LIGHT_BG_CUSTOM, 0xFFFCF8F0.toInt())
        set(v) = sp.edit { putInt(LIGHT_BG_CUSTOM, v) }

    /** 2.3: the background in dark mode: "grey", "black", "navy", "warm" or "custom" ([darkBgCustom]). */
    var darkBg: String
        get() = sp.getString(DARK_BG, "grey") ?: "grey"
        set(v) = sp.edit { putString(DARK_BG, v) }

    var darkBgCustom: Int
        get() = sp.getInt(DARK_BG_CUSTOM, 0xFF0D1322.toInt())
        set(v) = sp.edit { putInt(DARK_BG_CUSTOM, v) }

    var adLevel: AdLevel
        get() = AdLevel.fromKey(sp.getString(AD_LEVEL, AdLevel.BALANCED.key))
        set(v) = sp.edit { putString(AD_LEVEL, v.key) }


    /** Swipes on full-screen videos change brightness and volume. */
    var videoGestures: Boolean
        get() = sp.getBoolean(VIDEO_GESTURES, false)
        set(v) = sp.edit { putBoolean(VIDEO_GESTURES, v) }

    var hlsToMp4: Boolean
        get() = sp.getBoolean(HLS_TO_MP4, true)
        set(v) = sp.edit { putBoolean(HLS_TO_MP4, v) }

    var confirmDownloads: Boolean
        get() = sp.getBoolean(CONFIRM_DOWNLOADS, true)
        set(v) = sp.edit { putBoolean(CONFIRM_DOWNLOADS, v) }

    /**
     * Let silent videos start by themselves, such as the previews that play in YouTube's feed while
     * scrolling. Off by default: decoding them makes scrolling choppy on older phones.
     */
    var autoplayMuted: Boolean
        get() = sp.getBoolean(AUTOPLAY_MUTED, false)
        set(v) = sp.edit { putBoolean(AUTOPLAY_MUTED, v) }

    /** Show the engine's drawing-speed meter (frames per second and frame times) on pages. */
    var showDrawSpeed: Boolean
        get() = sp.getBoolean(SHOW_DRAW_SPEED, false)
        set(v) = sp.edit { putBoolean(SHOW_DRAW_SPEED, v) }

    /** SearchEngine key: google, duckduckgo, bing or startpage. */
    var searchEngine: String
        get() = sp.getString(SEARCH_ENGINE, "google") ?: "google"
        set(v) = sp.edit { putString(SEARCH_ENGINE, v) }

    /** The user's own search engine (2.6): an address with %s, and its name. */
    var customSearchUrl: String
        get() = sp.getString("search_custom_url", "") ?: ""
        set(v) = sp.edit { putString("search_custom_url", v) }

    var customSearchName: String
        get() = sp.getString("search_custom_name", "") ?: ""
        set(v) = sp.edit { putString("search_custom_name", v) }

    var searchSuggestions: Boolean
        get() = sp.getBoolean(SEARCH_SUGGESTIONS, true)
        set(v) = sp.edit { putBoolean(SEARCH_SUGGESTIONS, v) }

    /** Hide the toolbar while scrolling down a page, show it again when scrolling up. */
    var hideToolbarOnScroll: Boolean
        get() = sp.getBoolean(HIDE_TOOLBAR, true)
        set(v) = sp.edit { putBoolean(HIDE_TOOLBAR, v) }

    /** The address bar at the bottom of the screen, easier to reach with one hand. */
    var toolbarAtBottom: Boolean
        get() = sp.getBoolean(TOOLBAR_BOTTOM, false)
        set(v) = sp.edit { putBoolean(TOOLBAR_BOTTOM, v) }

    var pullToRefresh: Boolean
        get() = sp.getBoolean(PULL_TO_REFRESH, true)
        set(v) = sp.edit { putBoolean(PULL_TO_REFRESH, v) }

    /**
     * How many tabs keep their page loaded in memory; the others reload when opened. 3.2.1: until a
     * number is chosen, as many as the phone's memory suits ([autoLiveTabs]; it was 2 on every phone).
     */
    var maxLiveTabs: Int
        get() = sp.getString(MAX_LIVE_TABS, null)?.toIntOrNull()?.coerceIn(1, MAX_LIVE_TABS_LIMIT) ?: autoLiveTabs
        set(v) = sp.edit { putString(MAX_LIVE_TABS, v.toString()) }

    var currentProfileId: Long
        get() = sp.getLong(CURRENT_PROFILE, 1L)
        set(v) = sp.edit { putLong(CURRENT_PROFILE, v) }

    /** Sites the user removed from the home page shortcuts. */
    var hiddenTiles: Set<String>
        get() = sp.getStringSet(HIDDEN_TILES, emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit { putStringSet(HIDDEN_TILES, v) }

    /** Text size on all sites (1 = as the site designed it). */
    var textScale: Float
        get() = sp.getFloat(TEXT_SCALE, 1f).coerceIn(0.5f, 2f)
        set(v) = sp.edit { putFloat(TEXT_SCALE, v) }

    /** Pinch-zooming allowed even on sites that turn it off. */
    var forceZoom: Boolean
        get() = sp.getBoolean(FORCE_ZOOM, false)
        set(v) = sp.edit { putBoolean(FORCE_ZOOM, v) }

    /**
     * A video or music keeps playing when you switch tabs, go to another app or turn the screen off.
     * Off: it pauses as soon as its page is out of view.
     */
    var keepPlaying: Boolean
        get() = sp.getBoolean(KEEP_PLAYING, true)
        set(v) = sp.edit { putBoolean(KEEP_PLAYING, v) }

    /** 3.0.11: every site gets the dark page (2.6's, for one site), but the sites kept light in their Site settings. */
    var darkPagesAll: Boolean
        get() = sp.getBoolean(DARK_PAGES_ALL, false)
        set(v) = sp.edit { putBoolean(DARK_PAGES_ALL, v) }

    /** Before 2.2: the house button next to the address. Only read to carry it over (ToolbarButtons). */
    val showHomeButton: Boolean
        get() = sp.getBoolean(SHOW_HOME_BUTTON, true)

    /** 3.0.3: the one-time hint that swiping the address bar sideways switches tabs was shown. */
    var hintBarSwipe: Boolean
        get() = sp.getBoolean("hint_bar_swipe", false)
        set(v) = sp.edit { putBoolean("hint_bar_swipe", v) }

    /** 3.2.1: the one-time offer to make Swift the default browser was shown (DefaultBrowser). */
    var defaultBrowserAsked: Boolean
        get() = sp.getBoolean("default_browser_asked", false)
        set(v) = sp.edit { putBoolean("default_browser_asked", v) }

    /** 3.2.1: the one-time hint at a download that Android may stop Swift in the background was shown (KeepRunning). */
    var keepRunningAsked: Boolean
        get() = sp.getBoolean("keep_running_asked", false)
        set(v) = sp.edit { putBoolean("keep_running_asked", v) }

    /** 3.0.4: the tab grid shows its tabs as a compact list instead of picture cards. */
    var tabsAsList: Boolean
        get() = sp.getBoolean("tabs_as_list", false)
        set(v) = sp.edit { putBoolean("tabs_as_list", v) }

    /** 3.0.4: a strip of the open tab's group by the address bar (Settings → Browsing & tabs). */
    var groupStrip: Boolean
        get() = sp.getBoolean("group_strip", true)
        set(v) = sp.edit { putBoolean("group_strip", v) }

    /** A light vibration on long presses, dragging tabs and grouping them. */
    var haptics: Boolean
        get() = sp.getBoolean(HAPTICS, true)
        set(v) = sp.edit { putBoolean(HAPTICS, v) }

    /** Pages always load over a secure connection; an insecure site asks first. */
    var httpsOnly: Boolean
        get() = sp.getBoolean(HTTPS_ONLY, false)
        set(v) = sp.edit { putBoolean(HTTPS_ONLY, v) }

    /**
     * 3.2.1: open incognito tabs ask for the phone's fingerprint or screen lock once Swift has been
     * left (ui.AppLock, LockRules). Off at first, like the two below; none of them goes into a backup,
     * so restoring one can't turn a lock off.
     */
    var lockIncognito: Boolean
        get() = sp.getBoolean("lock_incognito", false)
        set(v) = sp.edit { putBoolean("lock_incognito", v) }

    /** 3.2.1: all of Swift asks for it when it starts, or comes back after more than a minute away. */
    var lockApp: Boolean
        get() = sp.getBoolean("lock_app", false)
        set(v) = sp.edit { putBoolean("lock_app", v) }

    /**
     * 3.0: Safer browsing: web pages run without the engine's JavaScript compilers and WebAssembly,
     * the usual way into an old browser (Engine.saferPrefs). Slower scripts; off at first.
     */
    var saferBrowsing: Boolean
        get() = sp.getBoolean(SAFER_BROWSING, false)
        set(v) = sp.edit { putBoolean(SAFER_BROWSING, v) }

    /** Large downloads wait for Wi-Fi when the phone is on mobile data. */
    var wifiOnlyDownloads: Boolean
        get() = sp.getBoolean(WIFI_ONLY_DOWNLOADS, false)
        set(v) = sp.edit { putBoolean(WIFI_ONLY_DOWNLOADS, v) }

    /** Reader view: "serif" (as before) or "sans". */
    var readerFont: String
        get() = sp.getString(READER_FONT, "serif") ?: "serif"
        set(v) = sp.edit { putString(READER_FONT, v) }

    /** Reader view line spacing: 0 tight, 1 normal, 2 loose. */
    var readerSpacing: Int
        get() = sp.getInt(READER_SPACING, 1)
        set(v) = sp.edit { putInt(READER_SPACING, v) }

    /** 3.0.4: reader view's page colour: "auto" (Swift's light or dark, as before), "light", "sepia" or "dark". */
    var readerTheme: String
        get() = sp.getString(READER_THEME, "auto")?.takeIf { it in READER_THEMES } ?: "auto"
        set(v) = sp.edit { putString(READER_THEME, v) }

    /** Swiping in from the left or right edge of a page goes back or forward. */
    var edgeSwipe: Boolean
        get() = sp.getBoolean(EDGE_SWIPE, true)
        set(v) = sp.edit { putBoolean(EDGE_SWIPE, v) }

    /**
     * 3.2.1: a link another app opens "in a custom tab" shows in a small window of Swift's over that
     * app (LinkActivity, CustomTabActivity). Off: every link from another app opens in the browser.
     */
    var customTabs: Boolean
        get() = sp.getBoolean("custom_tabs", true)
        set(v) = sp.edit { putBoolean("custom_tabs", v) }

    /** Sites that had Lite mode in 1.4, when it was chosen per site. */
    private val liteSites: Set<String>
        get() = sp.getStringSet(LITE_SITES, emptySet())?.toSet() ?: emptySet()

    /**
     * Before 3.0.7: Lite mode on every site (no animations, shadows or blur); whoever used it on a site
     * in 1.4 (when it was per site) had it on. Read once into [liteLevel].
     */
    private val oldLiteMode: Boolean
        get() = if (sp.contains(LITE_MODE)) sp.getBoolean(LITE_MODE, false) else liteSites.isNotEmpty()

    /**
     * 3.0.7: Lite mode's level for all sites (≡ menu → Lite). Until one is chosen, what the old
     * switches said (Lite mode, "Show sites as designed", see LiteLevel.migrated), so a fast phone
     * that never chose stays Off and others Low.
     */
    var liteLevel: LiteLevel
        get() = LiteLevel.fromKey(sp.getString(LITE_LEVEL, null)) ?: LiteLevel.migrated(
            oldLiteMode, if (sp.contains(SITES_AS_DESIGNED)) sp.getBoolean(SITES_AS_DESIGNED, false) else null, autoSitesAsDesigned,
        )
        set(v) = sp.edit { putString(LITE_LEVEL, v.key) }

    /** 3.0.7: the most the cache may hold, in MB (Settings → Storage & data), see CacheBudget. */
    var cacheLimitMb: Int
        get() = CacheBudget.valid(sp.getInt(CACHE_LIMIT, CacheBudget.DEFAULT_MB))
        set(v) = sp.edit { putInt(CACHE_LIMIT, CacheBudget.valid(v)) }

    /** Browsing without Android's status and navigation bars (a swipe from the edge shows them). */
    var fullScreen: Boolean
        get() = sp.getBoolean(FULL_SCREEN, false)
        set(v) = sp.edit { putBoolean(FULL_SCREEN, v) }

    /**
     * Tabs not opened for this many days move to "Inactive tabs" at the end of the tab grid
     * (0 = never).
     */
    var inactiveDays: Int
        get() = sp.getInt(INACTIVE_DAYS, 14)
        set(v) = sp.edit { putInt(INACTIVE_DAYS, v) }

    /**
     * Set at start-up: the phone has plenty of memory and a graphics chip that draws fast. 3.0.7: such
     * a phone starts with Lite mode Off (sites exactly as designed), others with Low.
     */
    var autoSitesAsDesigned = false

    /** 3.2.1: set at start-up: how many tabs stay loaded on this phone until a number is chosen (PhoneSize.defaultLiveTabs). */
    var autoLiveTabs = 2

    /** uBlock Origin's cookie-notice lists hide "Accept cookies" pop-ups (always on in Extreme). */
    var hideCookieNotices: Boolean
        get() = sp.getBoolean(HIDE_COOKIE_NOTICES, false)
        set(v) = sp.edit { putBoolean(HIDE_COOKIE_NOTICES, v) }

    /**
     * 3.2.1: sites may ask to send notifications (SiteNotifications). Off: a site that isn't allowed
     * already is refused without a question; the sites allowed keep theirs.
     */
    var siteNotifications: Boolean
        get() = sp.getBoolean("site_notifications", true)
        set(v) = sp.edit { putBoolean("site_notifications", v) }

    /**
     * 3.2.5: the profiles (by id) whose old Swift passwords were made into a file for Google (Move my
     * passwords to Google): Settings then offers to delete them from Swift.
     */
    var passwordsMoved: Set<String>
        get() = sp.getStringSet("passwords_moved", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit { putStringSet("passwords_moved", v) }

    /** 3.0.11: offer to save addresses sent on sites (AddressesUi); saved ones fill in either way. */
    var offerAddresses: Boolean
        get() = sp.getBoolean("address_offer", true)
        set(v) = sp.edit { putBoolean("address_offer", v) }


    /** New downloads go into Videos, Music, Pictures, Documents or Apps in the download folder (2.9, off at first). */
    var sortDownloads: Boolean
        get() = sp.getBoolean("downloads_by_type", false)
        set(v) = sp.edit { putBoolean("downloads_by_type", v) }

    /** Folder for downloads (a full path); empty: Download/Swift. See Downloads.directory. */
    var downloadFolder: String
        get() = sp.getString(DOWNLOAD_FOLDER, "") ?: ""
        set(v) = sp.edit { putString(DOWNLOAD_FOLDER, v) }

    /** Low battery: Lite mode, one tab loaded, no pictures on mobile data (see engine.Power, 2.3). */
    var batterySaver: Boolean
        get() = sp.getBoolean(BATTERY_SAVER, true)
        set(v) = sp.edit { putBoolean(BATTERY_SAVER, v) }

    /** The battery saver starts below this many percent (15, 20 or 30). */
    var batterySaverLevel: Int
        get() = sp.getInt(BATTERY_SAVER_LEVEL, 20)
        set(v) = sp.edit { putInt(BATTERY_SAVER_LEVEL, v) }

    /** On mobile data, pages load without images (see DataSaver). */
    var dataSaver: Boolean
        get() = sp.getBoolean(DATA_SAVER, false)
        set(v) = sp.edit { putBoolean(DATA_SAVER, v) }

    /** 3.4.0: on Wi-Fi, Swift saves the home page's sites and top news to read offline (SaveAhead). */
    var saveAhead: Boolean
        get() = sp.getBoolean("save_ahead", false)
        set(v) = sp.edit { putBoolean("save_ahead", v) }

    /** 3.4.0: when the news stories saved ahead were last chosen, and which (kept: Android may close Swift before all are saved). */
    var savedNewsAt: Long
        get() = sp.getLong("saved_news_at", 0L)
        set(v) = sp.edit { putLong("saved_news_at", v) }

    var savedNews: List<String>
        get() = sp.getString("saved_news", null)?.split('\n').orEmpty()
        set(v) = sp.edit { putString("saved_news", v.joinToString("\n")) }

    /** 3.4.0: the most blocks dodged in the offline page's game. */
    var gameBest: Int
        get() = sp.getInt("game_best", 0)
        set(v) = sp.edit { putInt("game_best", v) }

    /** Remember where long videos were left off and offer to continue from there. */
    var continueWatching: Boolean
        get() = sp.getBoolean(CONTINUE_WATCHING, true)
        set(v) = sp.edit { putBoolean(CONTINUE_WATCHING, v) }

    /** On full-screen videos: double-tap the sides to skip 10 seconds, hold for double speed. */
    var videoTaps: Boolean
        get() = sp.getBoolean(VIDEO_TAPS, true)
        set(v) = sp.edit { putBoolean(VIDEO_TAPS, v) }

    /** 3.2.8: how many seconds a double tap on a full-screen video skips (it was always 10). */
    var videoSkip: Int
        get() = sp.getInt("video_skip", 10).takeIf { it in VIDEO_SKIPS } ?: 10
        set(v) = sp.edit { putInt("video_skip", v) }

    /** 3.2.8: how fast a full-screen video plays while held, in tenths (20: double speed, as it always was). */
    var videoHoldTenths: Int
        get() = sp.getInt("video_hold_tenths", 20).takeIf { it in VIDEO_HOLDS } ?: 20
        set(v) = sp.edit { putInt("video_hold_tenths", v) }

    /** 3.2.8: the brightness last swiped to on a full-screen video (0..1; below 0: none, the phone's own). */
    var videoBrightness: Float
        get() = sp.getFloat("video_brightness", -1f)
        set(v) = sp.edit { putFloat("video_brightness", v) }

    /** 3.2.1: a video playing on the page carries on in Android's small window when Swift is left (PictureInPicture). */
    var pictureInPicture: Boolean
        get() = sp.getBoolean("picture_in_picture", true)
        set(v) = sp.edit { putBoolean("picture_in_picture", v) }

    /** When Swift last emptied its cache because the phone was almost full. */
    var lastLowSpaceCleanup: Long
        get() = sp.getLong(LAST_LOW_SPACE_CLEANUP, 0L)
        set(v) = sp.edit { putLong(LAST_LOW_SPACE_CLEANUP, v) }

    /** 3.0: when history over a year old was last removed (Db.pruneHistoryIfDue, once a week). */
    var lastHistoryPrune: Long
        get() = sp.getLong(LAST_HISTORY_PRUNE, 0L)
        set(v) = sp.edit { putLong(LAST_HISTORY_PRUNE, v) }

    /** 3.2.5: when Swift last looked at itself (SelfCheck, once a week). */
    var selfCheckAt: Long
        get() = sp.getLong("self_check_at", 0L)
        set(v) = sp.edit { putLong("self_check_at", v) }

    /** 3.2.5: Swift's data at that check (bytes, without the app and the user's downloads). */
    var selfCheckBytes: Long
        get() = sp.getLong("self_check_bytes", 0L)
        set(v) = sp.edit { putLong("self_check_bytes", v) }

    /** 3.2.5: how much Swift grew in a week, still to be said (0: nothing to say). */
    var selfCheckGrew: Long
        get() = sp.getLong("self_check_grew", 0L)
        set(v) = sp.edit { putLong("self_check_grew", v) }

    /** The version whose "What's new" was shown (0 on a new install). */
    var seenVersion: Int
        get() = sp.getInt(SEEN_VERSION, 0)
        set(v) = sp.edit { putInt(SEEN_VERSION, v) }

    /** When Swift last asked GitHub for a newer version. */
    var lastUpdateCheck: Long
        get() = sp.getLong(LAST_UPDATE_CHECK, 0L)
        set(v) = sp.edit { putLong(LAST_UPDATE_CHECK, v) }

    /**
     * 3.0: the files Swift downloaded as its own updates (full paths), so the old ones can be deleted
     * even after they left the downloads list; nothing else of the download folder is touched.
     */
    var updateFiles: Set<String>
        get() = sp.getStringSet(UPDATE_FILES, emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit { putStringSet(UPDATE_FILES, v) }

    companion object {
        const val DARK_MODE = "dark_mode"
        const val THEME_MODE = "theme_mode"
        const val ACCENT = "accent"
        const val ACCENT_CUSTOM = "accent_custom"
        const val LIGHT_BG = "light_bg"
        const val LIGHT_BG_CUSTOM = "light_bg_custom"
        const val DARK_BG = "dark_bg"
        const val DARK_BG_CUSTOM = "dark_bg_custom"
        const val MENU_BUTTONS = "menu_buttons"
        const val MENU_LAYOUT = "menu_layout"
        const val MENU_HIDDEN = "menu_hidden"
        const val TOOLBAR_LAYOUT = "toolbar_layout"
        const val SECURE_DNS = "secure_dns"
        const val NEWS_ENABLED = "news_enabled"
        const val HOME_CONTINUE = "home_continue"
        const val HOME_ORDER = "home_order"
        const val HOME_BACKGROUND = "home_background"
        const val HOME_PICTURE_CLARITY = "home_picture_clarity"
        const val NIGHT_LIGHT = "night_light"
        const val NIGHT_LIGHT_STRENGTH = "night_light_strength"
        const val WELCOME_DONE = "welcome_done"
        const val BAR_SWIPES = "bar_swipes"
        const val SWIPE_HIDE = 1
        const val SWIPE_SHOW = 2
        const val NEWS_COUNTRY = "news_country"
        const val NEWS_TOPICS = "news_topics"
        const val NEWS_TOPIC = "news_topic"
        const val NEWS_FEEDS = "news_feeds"
        const val NEWS_HIDDEN = "news_hidden"
        const val DEFAULT_MENU_BUTTONS = "new_tab,incognito,bookmarks,history,downloads,reader,save"
        const val AD_LEVEL = "ad_level"
        const val VIDEO_GESTURES = "video_gestures"
        const val HLS_TO_MP4 = "hls_to_mp4"
        const val CONFIRM_DOWNLOADS = "confirm_downloads"
        const val AUTOPLAY_MUTED = "autoplay_muted"
        const val SHOW_DRAW_SPEED = "show_draw_speed"
        const val SEARCH_SUGGESTIONS = "search_suggestions"
        const val SEARCH_ENGINE = "search_engine"
        const val HIDE_TOOLBAR = "hide_toolbar_on_scroll"
        const val TOOLBAR_BOTTOM = "toolbar_at_bottom"
        const val PULL_TO_REFRESH = "pull_to_refresh"
        const val SOFTWARE_RENDERING = "software_rendering"
        const val MAX_LIVE_TABS = "max_live_tabs"
        const val MAX_LIVE_TABS_LIMIT = 10
        const val CURRENT_PROFILE = "current_profile"
        const val HIDDEN_TILES = "hidden_tiles"
        const val TEXT_SCALE = "text_scale"
        const val FORCE_ZOOM = "force_zoom"
        const val KEEP_PLAYING = "keep_playing"
        const val DARK_PAGES_ALL = "dark_pages_all"
        const val LAST_LOW_SPACE_CLEANUP = "last_low_space_cleanup"
        const val LAST_HISTORY_PRUNE = "last_history_prune"
        const val SEEN_VERSION = "seen_version"
        const val SHOW_HOME_BUTTON = "show_home_button"
        const val HAPTICS = "haptics"
        const val HTTPS_ONLY = "https_only"
        const val SAFER_BROWSING = "safer_browsing"
        const val WIFI_ONLY_DOWNLOADS = "wifi_only_downloads"
        const val READER_FONT = "reader_font"
        const val READER_SPACING = "reader_spacing"
        const val READER_THEME = "reader_theme"
        val READER_THEMES = listOf("auto", "light", "sepia", "dark")
        const val EDGE_SWIPE = "edge_swipe"
        const val LITE_SITES = "lite_sites"
        const val LITE_MODE = "lite_mode"
        const val FULL_SCREEN = "full_screen"
        const val LAST_UPDATE_CHECK = "last_update_check"
        const val UPDATE_FILES = "update_files"
        const val INACTIVE_DAYS = "inactive_days"
        const val SITES_AS_DESIGNED = "sites_as_designed"
        const val CACHE_LIMIT = "cache_limit_mb"
        const val LITE_LEVEL = "lite_level"
        const val HIDE_COOKIE_NOTICES = "hide_cookie_notices"
        const val CONTINUE_WATCHING = "continue_watching"
        const val VIDEO_TAPS = "video_taps"

        /** 3.2.8: the choices for [videoSkip] (seconds) and [videoHoldTenths]. */
        val VIDEO_SKIPS = listOf(5, 10, 15, 30)
        val VIDEO_HOLDS = listOf(15, 20, 30)
        const val DATA_SAVER = "data_saver"
        const val BATTERY_SAVER = "battery_saver"
        const val BATTERY_SAVER_LEVEL = "battery_saver_level"
        const val DOWNLOAD_FOLDER = "download_folder"
    }
}

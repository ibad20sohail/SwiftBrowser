package com.swiftbrowser.core

/**
 * Which settings a backup carries (3.0): only the user's own choices, each with the kind of value it
 * holds. Before 3.0 a backup took every setting but a few, so the weekly one in Download/Swift (which
 * any app with storage access can read) held the Private folder's PIN check, the files moved into
 * Private, the sites never to save passwords for and what only the phone knows (permissions asked,
 * hints seen, counters). A setting not listed here stays on the phone; a new setting that should
 * travel needs a line here.
 *
 * Plain Kotlin (no Android, no org.json), so the PC's tests can check it: Backup turns JSON into the
 * values given here and back.
 */
object BackupSettings {
    /** The kinds of value, as a backup writes them ("t" next to each value). */
    const val BOOLEAN = "b"
    const val INT = "i"
    const val LONG = "l"
    const val FLOAT = "f"
    const val STRING = "s"
    const val SET = "set"

    /** 3.2.2: the colour choices an update to 3.2.2 lets go of once (SwiftApp.migratePrefs). */
    private val OLD_COLOURS = setOf("accent", "light_bg", "dark_bg", "accent_custom", "light_bg_custom", "dark_bg_custom")

    /**
     * 3.2.2: whether the setting [key] of a backup made by Swift [madeBy] ("3.0.13"; "" when the backup
     * doesn't say) is left out when the backup is put back: the accent and backgrounds chosen in a
     * Swift before 3.2.2, which would bring the grey look back (Google's backup of an old phone does
     * that on a new one), and the colours of its "your own" choices with them: put back alone, one would
     * repaint a choice of "your own" made since. A backup made by 3.2.2 or later holds colours chosen
     * since, and they come back.
     */
    fun staysBehind(key: String, madeBy: String): Boolean = key in OLD_COLOURS && older(madeBy, "3.2.2")

    /**
     * 3.2.5: [key] holds answers kept per site in a backup [madeBy] a Swift before 3.2.5: they are
     * turned into hosts as the phone's own were (PermissionRules.hostsOfOldSites, SiteSettings).
     */
    fun sitesToHosts(key: String, madeBy: String): Boolean = key in PER_HOST && older(madeBy, "3.2.5")

    /**
     * 3.2.5: whether a restored [key] of [sitesToHosts] also goes to the other hosts of its sites
     * (SiteSettings.adoptHosts): from a locked file all of them, from an unlocked one (anyone could
     * have made it) only the Blocks, which can't let a site have anything.
     */
    fun adoptsHosts(key: String, locked: Boolean): Boolean =
        key in PER_HOST && (locked || key == "site_location_block" || key == "site_notifications_block")

    /** 3.2.5: the settings kept per exact host since 3.2.5 (SiteSettings.BY_HOST). */
    private val PER_HOST = setOf(
        "site_autoplay", "site_location_allow", "site_location_block", "site_notifications_allow", "site_notifications_block",
    )

    /** "3.0.13" is older than "3.2.2"; a version that can't be read counts as older. */
    private fun older(version: String, than: String): Boolean {
        val a = version.split('.').map { it.toIntOrNull() ?: 0 }
        val b = than.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x < y
        }
        return false
    }

    /** The user's choices, by their key in Swift's preferences, and the kind each one holds. */
    val KEYS: Map<String, String> = mapOf(
        // Look & screen
        "dark_mode" to BOOLEAN, "theme_mode" to INT, "accent" to STRING, "accent_custom" to INT,
        "light_bg" to STRING, "light_bg_custom" to INT, "dark_bg" to STRING, "dark_bg_custom" to INT,
        "night_light" to INT, "night_light_strength" to INT, "text_scale" to FLOAT, "force_zoom" to BOOLEAN,
        "full_screen" to BOOLEAN, "haptics" to BOOLEAN,
        // The address bar and the menu (3.2.1: the menu's arrangement is no longer used here, its list has
        // Chrome's one order; it still travels, for a backup put back into a Swift that has the menu of tiles)
        "toolbar_at_bottom" to BOOLEAN, "hide_toolbar_on_scroll" to BOOLEAN,
        "bar_swipes" to INT, "toolbar_layout" to STRING, "menu_layout" to STRING, "menu_hidden" to STRING,
        // Before 2.2, read once to carry them over.
        "menu_buttons" to STRING, "show_home_button" to BOOLEAN,
        // Home & news
        "news_enabled" to BOOLEAN, "home_order" to STRING, "home_background" to STRING, "home_picture_clarity" to INT, "news_country" to STRING, "news_topics" to SET,
        "news_feeds" to STRING, "news_hidden" to SET, "home_continue" to BOOLEAN, "hidden_tiles" to SET,
        "news_topic" to STRING,
        // Browsing & tabs
        "search_engine" to STRING, "search_custom_url" to STRING, "search_custom_name" to STRING,
        "search_suggestions" to BOOLEAN, "pull_to_refresh" to BOOLEAN, "edge_swipe" to BOOLEAN,
        // 3.2.1: links from other apps in a small window over them (Custom Tabs).
        "custom_tabs" to BOOLEAN,
        "inactive_days" to INT, "reader_font" to STRING, "reader_spacing" to INT,
        // 3.0.4: reader view's page colour (sepia).
        "reader_theme" to STRING,
        // 3.0.4: the tab grid as a list, and the group's strip by the bar (pinned tabs are tabs, not settings).
        "tabs_as_list" to BOOLEAN, "group_strip" to BOOLEAN,
        "translate_offer" to BOOLEAN, "translate_to" to STRING,
        // Ad blocking
        "ad_level" to STRING, "hide_cookie_notices" to BOOLEAN,
        // Speed & memory
        "lite_mode" to BOOLEAN, "lite_sites" to SET, "sites_as_designed" to BOOLEAN, "max_live_tabs" to STRING,
        // 3.0.7: Lite mode's level (lite_mode and sites_as_designed stay for older backups).
        "lite_level" to STRING,
        "data_saver" to BOOLEAN, "save_ahead" to BOOLEAN, "battery_saver" to BOOLEAN, "battery_saver_level" to INT, "show_draw_speed" to BOOLEAN,
        // Video & downloads
        "keep_playing" to BOOLEAN, "continue_watching" to BOOLEAN, "video_taps" to BOOLEAN, "video_gestures" to BOOLEAN,
        // 3.2.8: how far a double tap skips, and how fast a held video plays.
        "video_skip" to INT, "video_hold_tenths" to INT,
        "autoplay_muted" to BOOLEAN, "hls_to_mp4" to BOOLEAN,
        // 3.2.1: picture-in-picture.
        "picture_in_picture" to BOOLEAN,
        "confirm_downloads" to BOOLEAN, "wifi_only_downloads" to BOOLEAN, "downloads_by_type" to BOOLEAN,
        "download_folder" to STRING,
        // Torrents
        "torrent_at_once" to INT, "torrent_down_kbps" to INT, "torrent_up_kbps" to INT, "torrent_wifi_only" to BOOLEAN,
        "torrent_battery_pause" to BOOLEAN, "torrent_extra_trackers" to BOOLEAN, "torrent_encrypted_only" to BOOLEAN,
        // Privacy & security
        "https_only" to BOOLEAN, "secure_dns" to STRING,
        // 3.2.5: no "passwords_with_google": Google Password Manager is the only one.
        "safer_browsing" to BOOLEAN,
        // Whether Swift offers to save addresses (the addresses themselves travel locked, with the sign-ins).
        "address_offer" to BOOLEAN,
        // Per-site settings (lists of sites; text sizes as "site=size")
        "site_desktop" to SET, "site_autoplay" to SET, "site_location_allow" to SET, "site_location_block" to SET,
        "site_no_lite" to SET, "site_reader" to SET, "site_dark" to SET, "site_text_scale" to SET,
        // 3.0.11: Dark page on every site, and the sites kept light then.
        "dark_pages_all" to BOOLEAN, "site_no_dark" to SET,
        // 3.0.7: sites' own Lite mode levels ("site=level").
        "site_lite_level" to SET,
        // 3.2.8: how fast sites' videos play ("site=speed").
        "site_speed" to SET,
        // 3.2.1: the sites that may and may not send notifications, and whether sites may ask at all.
        "site_notifications_allow" to SET, "site_notifications_block" to SET, "site_notifications" to BOOLEAN,
        // Storage & data
        "quit_clear" to SET,
        // 3.0.7: the cache size.
        "cache_limit_mb" to INT,
    )

    /** Settings of one profile, their key ending in the profile's id ("pinned_tiles_3"), and their kind. */
    val PER_PROFILE: Map<String, String> = mapOf("pinned_tiles_" to STRING)

    /**
     * Never in a backup, even if listed by mistake: the Private folder (its PIN check, tries and
     * files), sign-ins and passwords, the VPN (its locations hold private keys).
     */
    private val NEVER = listOf("files_private_", "login_", "password_", "vpn_")

    /** The kind of value [key] holds when it is a setting backups carry, else null. */
    fun kindOf(key: String): String? {
        if (NEVER.any { key.startsWith(it) }) return null
        KEYS[key]?.let { return it }
        return PER_PROFILE.entries.firstOrNull { (prefix, _) -> profileOf(key, prefix) != null }?.value
    }

    /** The prefix of a per-profile setting ("pinned_tiles_" of "pinned_tiles_3"), or null. */
    fun perProfilePrefix(key: String): String? = PER_PROFILE.keys.firstOrNull { profileOf(key, it) != null }

    /** The profile id at the end of a per-profile [key] with [prefix], or null when it isn't one. */
    fun profileOf(key: String, prefix: String): Long? =
        if (key.startsWith(prefix)) key.substring(prefix.length).takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }?.toLongOrNull() else null

    /**
     * What a backup keeps of [key] holding [value] (as Android's preferences give it): its kind and the
     * value (a set as a sorted list of texts), or null when it stays on the phone or isn't of its kind.
     */
    fun forBackup(key: String, value: Any?): Pair<String, Any>? {
        val kind = kindOf(key) ?: return null
        val v: Any = when (kind) {
            BOOLEAN -> value as? Boolean
            INT -> value as? Int
            LONG -> value as? Long
            FLOAT -> value as? Float
            STRING -> value as? String
            SET -> (value as? Set<*>)?.takeIf { s -> s.all { it is String } }?.map { it as String }?.sorted()
            else -> null
        } ?: return null
        return kind to v
    }

    /**
     * A setting read from a backup: [kind] is what the backup says it is, [value] what it holds (JSON
     * numbers, texts, true/false, or a list for a set). Gives the value to keep, of the kind [key]
     * holds here; null when Swift doesn't restore [key] or the value isn't of its kind (a wrong kind
     * would make reading the setting fail at every start).
     */
    fun fromBackup(key: String, kind: String?, value: Any?): Any? {
        val expected = kindOf(key) ?: return null
        if (kind != expected) return null
        return when (expected) {
            BOOLEAN -> value as? Boolean
            INT -> whole(value)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
            LONG -> whole(value)
            FLOAT -> (value as? Number)?.toDouble()?.takeIf { !it.isNaN() && !it.isInfinite() && kotlin.math.abs(it) <= Float.MAX_VALUE }?.toFloat()
            STRING -> value as? String
            // Only texts; anything else in the list is left out.
            SET -> (value as? List<*>)?.filterIsInstance<String>()?.toSet()
            else -> null
        }
    }

    /** 3.2.5: the ad blocking levels from weakest to strongest (AdLevel's keys). */
    private val AD_LEVELS = listOf("off", "balanced", "high", "extreme")

    /** 3.2.5: [level] blocks less than [than]; a level not known (or none set) counts as Balanced, the default. */
    fun lowerAdLevel(level: String?, than: String?): Boolean = adRank(level) < adRank(than)

    private fun adRank(level: String?): Int = AD_LEVELS.indexOf(level).let { if (it < 0) 1 else it }

    /** 3.2.5: what the guarded settings are on a phone that never changed them (Prefs' defaults). */
    private val GUARDED_DEFAULTS: Map<String, Any> = mapOf(
        "search_custom_url" to "", "search_custom_name" to "", "secure_dns" to "cloudflare",
        "https_only" to false, "safer_browsing" to false, "ad_level" to "balanced",
        "site_location_allow" to emptySet<String>(), "site_notifications_allow" to emptySet<String>(),
    )

    /**
     * 3.2.5: whether [key]'s [value] from an unlocked backup file stays out, the phone keeping [current]
     * (its value now, null when never set). The file lies in the download folder, where any app with
     * storage access can make or change one: it mustn't send searches or the DNS elsewhere, turn off
     * HTTPS-Only or Safer browsing, lower ad blocking, or let a site have the location or send
     * notifications. Only a change counts (a backup with the phone's own values passes). A file locked
     * with the backup password restores them all.
     */
    fun heldBackFromUnlocked(key: String, value: Any?, current: Any?): Boolean {
        val now = current ?: GUARDED_DEFAULTS[key]
        return when (key) {
            "search_custom_url", "search_custom_name", "secure_dns" -> value != now
            "https_only", "safer_browsing" -> value == false && now != false
            "ad_level" -> lowerAdLevel(value as? String, now as? String)
            "site_location_allow", "site_notifications_allow" -> {
                val have = (now as? Set<*>).orEmpty()
                (value as? Set<*>).orEmpty().any { it !in have }
            }
            else -> false
        }
    }

    /** A whole number (JSON gives Integer, Long or Double), or null. */
    private fun whole(value: Any?): Long? = when (value) {
        is Int -> value.toLong()
        is Long -> value
        is Short -> value.toLong()
        is Byte -> value.toLong()
        is Double -> value.takeIf { !it.isNaN() && !it.isInfinite() && it == kotlin.math.floor(it) && kotlin.math.abs(it) <= 9.0E15 }?.toLong()
        is Float -> value.toDouble().takeIf { !it.isNaN() && !it.isInfinite() && it == kotlin.math.floor(it) && kotlin.math.abs(it) <= 9.0E15 }?.toLong()
        else -> null
    }
}

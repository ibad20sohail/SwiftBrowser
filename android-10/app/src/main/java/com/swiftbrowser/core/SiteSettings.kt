package com.swiftbrowser.core

import androidx.core.content.edit
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.adblock.AdBlock

/**
 * What the user chose for one site (by its registrable domain, see UrlUtils.site): desktop
 * version, sound that starts by itself, location, notifications (3.2.1), its own Lite mode level. The ad-blocking level per site is kept by
 * AdBlock; together they make the site settings page. 3.2.5: sound, location and notifications are
 * kept per exact host instead ([BY_HOST], PermissionRules).
 *
 * 3.0.1: what is chosen from an incognito tab (the `incognito` arguments) is kept in memory only and
 * goes when the last incognito tab closes ([onIncognitoEnded]): incognito leaves nothing behind.
 * Incognito tabs start from the saved settings and their own choices count only for them, except
 * Lite mode and Dark page, which one page style serves for every tab (as one uBO does for ad
 * blocking): those count for the site's normal tabs too until incognito ends. A choice made in a
 * normal tab is saved and counts in incognito as well.
 */
object SiteSettings {
    enum class Location(val label: String) { ASK("Ask"), ALLOW("Allow"), BLOCK("Block") }

    /**
     * 3.2.1: whether the site may send notifications (SiteNotifications). Always a saved choice:
     * incognito tabs are refused without asking and choose nothing.
     */
    enum class Notifications(val label: String) { ASK("Ask"), ALLOW("Allow"), BLOCK("Block") }

    private const val DESKTOP = "site_desktop"
    private const val AUTOPLAY = "site_autoplay"
    private const val LOCATION_ALLOW = "site_location_allow"
    private const val LOCATION_BLOCK = "site_location_block"
    private const val NO_LITE = "site_no_lite"
    private const val READER = "site_reader"
    private const val DARK = "site_dark"

    /** 3.0.11: the sites kept light while every site gets the dark page (Prefs.darkPagesAll). */
    private const val NO_DARK = "site_no_dark"

    /** "site=scale" entries: the site's own text size (2.3). */
    private const val TEXT_SCALE = "site_text_scale"

    /** 3.2.8: "site=speed" entries: how fast its videos play, when not at 1× (the menu's Playback speed). */
    private const val SPEED = "site_speed"

    /** 3.0.7: "site=level" entries: the site's own Lite mode level (NO_LITE's sites count as Off). */
    private const val LITE_LEVELS = "site_lite_level"

    /** 3.2.1: the sites that may send notifications, and those that may not (and can't ask again). */
    private const val NOTIFY_ALLOW = "site_notifications_allow"
    private const val NOTIFY_BLOCK = "site_notifications_block"
    private val KEYS = listOf(DESKTOP, AUTOPLAY, LOCATION_ALLOW, LOCATION_BLOCK, NO_LITE, READER, DARK, NO_DARK, NOTIFY_ALLOW, NOTIFY_BLOCK)

    /** The on/off settings (location has three choices). */
    private val SWITCHES = listOf(DESKTOP, AUTOPLAY, READER, DARK, NO_DARK)

    /** Settings the helper's page styles carry for every tab alike (3.0.1; Lite levels too, 3.0.7). */
    private val FOR_ALL_TABS = setOf(DARK, NO_DARK)

    /** What incognito tabs chose (3.0.1), on the main thread. */
    private val incognitoSwitches = SWITCHES.associateWith { IncognitoChoices<Boolean>() }
    private val incognitoLocation = IncognitoChoices<Location>()
    private val incognitoScale = IncognitoChoices<Float>()
    private val incognitoSpeed = IncognitoChoices<Double>()
    private val incognitoLite = IncognitoChoices<LiteLevel>()

    private val sp get() = SwiftApp.prefs.sp

    /**
     * 3.2.5: the answers kept per exact host, not per site (PermissionRules): sound that starts by
     * itself, location and notifications. Their functions here take a host (PermissionRules.hostOf).
     */
    private val BY_HOST = setOf(AUTOPLAY, LOCATION_ALLOW, LOCATION_BLOCK, NOTIFY_ALLOW, NOTIFY_BLOCK)

    @Volatile
    private var byHostChecked = false

    /**
     * 3.2.5: once, the answers kept per site before become their site's own name and its "www."
     * (PermissionRules.hostsOfOldSites), so that nobody is asked again on the pages they used.
     */
    private fun toHostsOnce() {
        if (byHostChecked) return
        byHostChecked = true
        if (sp.getBoolean("site_permissions_by_host", false)) return
        sp.edit {
            for (key in BY_HOST) {
                val old = sp.getStringSet(key, emptySet())?.toSet() ?: emptySet()
                putStringSet(key, PermissionRules.hostsOfOldSites(old))
                keepForAdoption(this, key, old)
            }
            putBoolean("site_permissions_by_host", true)
        }
        L.d("Site settings: answers about location, notifications and sound are kept per host now")
    }

    /**
     * 3.2.5: [sites], answers [key] kept per site (before 3.2.5, or in such a backup), wait for the
     * engine's list ([adoptHosts]): the site's other hosts it holds an answer for keep theirs.
     */
    fun keepForAdoption(edit: android.content.SharedPreferences.Editor, key: String, sites: Set<String>, restored: Boolean = false) {
        // 3.2.5: [restored], from a backup: its answer goes to the site's hosts whatever the engine holds now.
        val name = if (restored) "site_permissions_restored_$key" else "site_permissions_old_$key"
        val have = sp.getStringSet(name, emptySet())?.toSet() ?: emptySet()
        edit.putStringSet(name, have + sites)
        edit.putBoolean("site_permissions_hosts_adopted", false)
    }

    /**
     * 3.2.5: no answers kept per site are waiting for the engine's list ([adoptHosts]): until then
     * what the engine keeps isn't changed (SiteNotifications.keepInStep), so that no Allow it holds
     * for a host is lost before that host has it here too.
     */
    val hostsAdopted: Boolean get() = sp.getBoolean("site_permissions_hosts_adopted", false)

    /**
     * 3.2.5: once after the switch to hosts (or a backup from before it): every host the engine
     * holds an answer for ([held]: its permission, value and host), or an open tab shows ([seen]),
     * whose site had an answer kept, keeps it (web.whatsapp.com's notifications, kept as
     * whatsapp.com before). An Allow from what the engine holds as allowed, a Block from what it
     * holds as blocked; one the host has the other way round already stays. From a restored backup
     * ([keepForAdoption] restored), the backup's answer, whatever the engine holds for the host now.
     */
    fun adoptHosts(held: List<Triple<Int, Int, String>>, seen: Collection<String>) {
        toHostsOnce()
        if (hostsAdopted) return
        fun heldAs(permission: Int, value: Int) = held.filter { it.first == permission && it.second == value }.map { it.third }
        fun heldAny(permission: Int) = held.filter { it.first == permission }.map { it.third }
        val allow = org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
        val deny = org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
        val notify = org.mozilla.geckoview.GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION
        val where = org.mozilla.geckoview.GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION
        val sound = org.mozilla.geckoview.GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE
        // Each kept answer, its kind's permission, the engine's answer it comes from, and the answer the other way round.
        val sources = listOf(
            Triple(NOTIFY_ALLOW, notify to allow, NOTIFY_BLOCK), Triple(NOTIFY_BLOCK, notify to deny, NOTIFY_ALLOW),
            Triple(LOCATION_ALLOW, where to allow, LOCATION_BLOCK), Triple(LOCATION_BLOCK, where to deny, LOCATION_ALLOW),
            Triple(AUTOPLAY, sound to allow, null),
        )
        var added = 0
        sp.edit {
            // What each kept answer is now, as this pass changes it.
            val now = HashMap<String, Set<String>>()
            fun current(key: String) = now.getOrPut(key) { set(key) }
            for ((key, engine, opposite) in sources) {
                val old = sp.getStringSet("site_permissions_old_$key", emptySet())?.toSet() ?: emptySet()
                val restored = sp.getStringSet("site_permissions_restored_$key", emptySet())?.toSet() ?: emptySet()
                val have = current(key)
                val other = opposite?.let { current(it) }.orEmpty()
                // The phone's own: as the engine holds it, never against an answer the host has.
                val own = PermissionRules.adoptedHosts(old, heldAs(engine.first, engine.second) + seen) - have - other
                // A backup's: whatever the engine holds; it takes the host's other answer's place.
                val back = PermissionRules.adoptedHosts(restored, heldAny(engine.first) + seen) - have
                val add = own + back
                if (add.isNotEmpty()) now[key] = have + add
                if (opposite != null && back.isNotEmpty()) now[opposite] = other - back
                added += add.size
                remove("site_permissions_old_$key")
                remove("site_permissions_restored_$key")
            }
            for ((key, hosts) in now) putStringSet(key, hosts)
            putBoolean("site_permissions_hosts_adopted", true)
        }
        if (added > 0) L.d("Site settings: $added more host${if (added == 1) "" else "s"} kept the answer of their site")
    }

    private fun set(key: String): Set<String> {
        if (key in BY_HOST) toHostsOnce()
        return sp.getStringSet(key, emptySet())?.toSet() ?: emptySet()
    }

    private fun isOn(key: String, site: String?, incognito: Boolean): Boolean {
        site ?: return false
        val saved = site in set(key)
        val choices = incognitoSwitches[key] ?: return saved
        return if (incognito || key in FOR_ALL_TABS) choices.get(site, saved) == true else saved
    }

    private fun put(key: String, site: String, on: Boolean, incognito: Boolean = false) {
        if (incognito) {
            incognitoSwitches[key]?.set(site, on)
            return
        }
        incognitoSwitches[key]?.drop(site)
        val s = set(key)
        if ((site in s) == on) return
        sp.edit { putStringSet(key, if (on) s + site else s - site) }
    }

    /** The site always gets its desktop version. */
    fun desktop(site: String?, incognito: Boolean = false): Boolean = isOn(DESKTOP, site, incognito)

    fun setDesktop(site: String, on: Boolean, incognito: Boolean = false) = put(DESKTOP, site, on, incognito)

    /** Videos on the host may start with sound by themselves (blocked everywhere else). 3.2.5: by host. */
    fun autoplay(host: String?, incognito: Boolean = false): Boolean = isOn(AUTOPLAY, host, incognito)

    fun setAutoplay(host: String, on: Boolean, incognito: Boolean = false) {
        put(AUTOPLAY, host, on, incognito)
        // 3.2.5: the engine keeps the answer it was given last; it follows the switch now.
        com.swiftbrowser.engine.SiteNotifications.syncEngine()
    }

    /** 3.2.5: by host ([site] is one, see PermissionRules.hostOf). */
    fun location(site: String?, incognito: Boolean = false): Location {
        site ?: return Location.ASK
        val saved = when (site) {
            in set(LOCATION_ALLOW) -> Location.ALLOW
            in set(LOCATION_BLOCK) -> Location.BLOCK
            else -> Location.ASK
        }
        return if (incognito) incognitoLocation.get(site, saved) ?: Location.ASK else saved
    }

    /**
     * 3.0.7: the sites' own Lite mode levels, saved (never what incognito tabs chose). Sites left out
     * of the old Lite mode (NO_LITE) are Off.
     */
    fun liteLevelsKept(): Map<String, LiteLevel> {
        val out = LinkedHashMap<String, LiteLevel>()
        for (site in set(NO_LITE)) out[site] = LiteLevel.OFF
        for (entry in set(LITE_LEVELS)) {
            val level = LiteLevel.fromKey(entry.substringAfter('=', "")) ?: continue
            out[entry.substringBefore('=')] = level
        }
        return out
    }

    /** The levels in use now: the saved ones with incognito's choices on top (they count for every tab). */
    fun liteLevels(): Map<String, LiteLevel> = incognitoLite.applyTo(liteLevelsKept())

    /** [site]'s own Lite mode level, or null: the one for all sites. */
    fun liteLevel(site: String?): LiteLevel? = site?.let { incognitoLite.get(it, liteLevelsKept()[it]) }

    /** The saved one only (Undo in a normal tab). */
    fun savedLiteLevel(site: String?): LiteLevel? = site?.let { liteLevelsKept()[it] }

    /** 3.0.7: [site]'s own level ([level] null: the one for all sites). From incognito, until it ends. */
    fun setLiteLevel(site: String, level: LiteLevel?, incognito: Boolean = false) {
        if (incognito) {
            incognitoLite.set(site, level)
        } else {
            incognitoLite.drop(site)
            val prefix = "$site="
            val others = set(LITE_LEVELS).filterNot { it.startsWith(prefix) }.toSet()
            sp.edit {
                putStringSet(LITE_LEVELS, if (level == null) others else others + "$prefix${level.key}")
                putStringSet(NO_LITE, set(NO_LITE) - site)
            }
        }
        com.swiftbrowser.media.Helper.sendLook()
    }

    /** The site's articles open in reader view by themselves (2.3). */
    fun autoReader(site: String?, incognito: Boolean = false): Boolean = isOn(READER, site, incognito)

    fun setAutoReader(site: String, on: Boolean, incognito: Boolean = false) = put(READER, site, on, incognito)

    /**
     * Swift turns the site dark (2.6): for sites without a dark mode of their own. 3.0.11: with Dark
     * page on for every site, every site but the ones kept light.
     */
    fun darkPage(site: String?, incognito: Boolean = false): Boolean =
        if (SwiftApp.prefs.darkPagesAll) site != null && !isOn(NO_DARK, site, incognito) else isOn(DARK, site, incognito)

    /** 3.0.11: with Dark page on for every site, turning one site's off keeps it light (and on again: dark like the rest). */
    fun setDarkPage(site: String, on: Boolean, incognito: Boolean = false) {
        if (SwiftApp.prefs.darkPagesAll) put(NO_DARK, site, !on, incognito) else put(DARK, site, on, incognito)
        com.swiftbrowser.media.Helper.sendLook()
    }

    /** The sites turned dark now, with the ones chosen from incognito tabs. */
    fun darkPages(): List<String> = incognitoSwitches.getValue(DARK).sitesOn(set(DARK)).sorted()

    /** The saved ones only: what the helper may write down. */
    fun darkPagesKept(): List<String> = set(DARK).sorted()

    /** 3.0.11: the sites kept light while every site is dark, with incognito's choices; and the saved ones only. */
    fun lightPages(): List<String> = incognitoSwitches.getValue(NO_DARK).sitesOn(set(NO_DARK)).sorted()

    fun lightPagesKept(): List<String> = set(NO_DARK).sorted()

    /** 3.0.11: what Site settings' list says about [site]'s page colour: kept light while every site is dark. */
    fun keptLight(site: String): Boolean = site in set(NO_DARK)

    /** The site's own text size (1 = as designed); null: the size for all sites. */
    fun textScale(site: String?, incognito: Boolean = false): Float? {
        site ?: return null
        val prefix = "$site="
        val saved = set(TEXT_SCALE).firstOrNull { it.startsWith(prefix) }?.substring(prefix.length)?.toFloatOrNull()
        return if (incognito) incognitoScale.get(site, saved) else saved
    }

    fun setTextScale(site: String, scale: Float?, incognito: Boolean = false) {
        if (incognito) {
            incognitoScale.set(site, scale)
            return
        }
        incognitoScale.drop(site)
        val prefix = "$site="
        val others = set(TEXT_SCALE).filterNot { it.startsWith(prefix) }.toSet()
        sp.edit { putStringSet(TEXT_SCALE, if (scale == null) others else others + "$prefix$scale") }
    }

    /** 3.2.8: how fast the site's videos play (1.0: as they are). */
    fun speed(site: String?, incognito: Boolean = false): Double {
        site ?: return 1.0
        val prefix = "$site="
        val saved = set(SPEED).firstOrNull { it.startsWith(prefix) }?.substring(prefix.length)?.toDoubleOrNull()?.takeIf { it in 0.25..4.0 }
        return (if (incognito) incognitoSpeed.get(site, saved) else saved) ?: 1.0
    }

    fun setSpeed(site: String, speed: Double, incognito: Boolean = false) {
        if (incognito) {
            incognitoSpeed.set(site, speed)
            return
        }
        incognitoSpeed.drop(site)
        val prefix = "$site="
        val others = set(SPEED).filterNot { it.startsWith(prefix) }.toSet()
        sp.edit { putStringSet(SPEED, if (speed == 1.0) others else others + "$prefix$speed") }
    }

    fun setLocation(site: String, value: Location, incognito: Boolean = false) {
        if (incognito) {
            incognitoLocation.set(site, value)
        } else {
            incognitoLocation.drop(site)
            put(LOCATION_ALLOW, site, value == Location.ALLOW)
            put(LOCATION_BLOCK, site, value == Location.BLOCK)
        }
        // 3.2.5: the engine keeps what it was told and stops asking: a Block chosen here (or Ask
        // again) has to reach it, or a site allowed once would keep the location.
        com.swiftbrowser.engine.SiteNotifications.syncEngine()
    }

    /** How many sites may use the location without asking (saved), for the security status (3.0.1; 3.2.5: hosts of one site count once). */
    fun locationAllowedCount(): Int = set(LOCATION_ALLOW).map { UrlUtils.siteOfHost(it) }.distinct().size

    /** 3.2.1: whether [site] may send notifications: Ask until the user answers the site's question, or chooses in its Site settings. */
    fun notifications(site: String?): Notifications {
        site ?: return Notifications.ASK
        return when (site) {
            in set(NOTIFY_ALLOW) -> Notifications.ALLOW
            in set(NOTIFY_BLOCK) -> Notifications.BLOCK
            else -> Notifications.ASK
        }
    }

    /**
     * 3.2.1: the engine keeps what a site was told, and pages read their permission from that, so it
     * hears of every change here (SiteNotifications.syncEngine).
     */
    fun setNotifications(site: String, value: Notifications) {
        put(NOTIFY_ALLOW, site, value == Notifications.ALLOW)
        put(NOTIFY_BLOCK, site, value == Notifications.BLOCK)
        L.d("Notifications for $site: ${value.label}")
        com.swiftbrowser.engine.SiteNotifications.syncEngine()
    }

    /** Sites with anything saved, for the list in Settings (never what incognito tabs chose). */
    fun sites(): List<String> =
        (
            // 3.2.5: hosts' own answers under their site, so a site is listed once (not also as www.).
            KEYS.flatMap { key -> set(key).map { if (key in BY_HOST) UrlUtils.siteOfHost(it) else it } } +
                set(TEXT_SCALE).map { it.substringBefore('=') } + set(SPEED).map { it.substringBefore('=') } + set(LITE_LEVELS).map { it.substringBefore('=') } +
                AdBlock.overrides().keys
            ).toSortedSet().toList()

    /** 3.2.5: the hosts of [site] with an answer of their own (sound, location, notifications), in order. */
    fun hostsOf(site: String): List<String> =
        BY_HOST.flatMap { set(it) }.filter { UrlUtils.siteOfHost(it) == site }.distinct().sorted()

    /** 3.2.5: [site] and its hosts with answers of their own: what resetting the site covers. */
    fun keysOf(site: String): List<String> = (listOf(site) + hostsOf(site)).distinct()

    /** Whether [site] has anything set; [incognito]: as incognito tabs see it. */
    fun hasSettings(site: String, incognito: Boolean = false): Boolean =
        if (!incognito) {
            site in sites() || BY_HOST.any { site in set(it) }
        } else {
            SWITCHES.any { isOn(it, site, true) } || location(site, true) != Location.ASK ||
                textScale(site, true) != null || speed(site, true) != 1.0 || AdBlock.overrideFor(site) != null || liteLevel(site) != null
        }

    fun reset(site: String, incognito: Boolean = false) {
        // 3.0.11: either list changes how the page looks (kept light while every site is dark, too).
        val look = isOn(DARK, site, incognito) || isOn(NO_DARK, site, incognito)
        if (incognito) {
            for (key in SWITCHES) put(key, site, false, incognito = true)
            setLocation(site, Location.ASK, incognito = true)
            setTextScale(site, null, incognito = true)
            setSpeed(site, 1.0, incognito = true)
            AdBlock.setOverride(site, null, incognito = true)
            if (liteLevel(site) != null) setLiteLevel(site, null, incognito = true)
        } else {
            // 3.2.1: the engine hears when a notifications choice goes (see setNotifications); 3.2.5:
            // and a location or sound one.
            for (key in KEYS) put(key, site, false)
            com.swiftbrowser.engine.SiteNotifications.syncEngine()
            incognitoLocation.drop(site)
            setTextScale(site, null)
            setSpeed(site, 1.0)
            AdBlock.setOverride(site, null)
            if (liteLevel(site) != null) setLiteLevel(site, null)
        }
        if (look) com.swiftbrowser.media.Helper.sendLook()
    }

    /** What [site] has set, to put back with Undo (2.6; its Lite level, 3.0.7). */
    class Saved(val site: String, val keys: List<String>, val scale: Float?, val level: com.swiftbrowser.adblock.AdLevel?, val lite: LiteLevel? = null, val speed: Double = 1.0)

    /** [incognito]: what incognito tabs see, to put back as incognito choices. */
    fun save(site: String, incognito: Boolean = false): Saved {
        if (!incognito) return Saved(site, KEYS.filter { site in set(it) && it != NO_LITE }, textScale(site), AdBlock.savedOverrideFor(site), savedLiteLevel(site), speed(site))
        val place = when (location(site, true)) {
            Location.ALLOW -> listOf(LOCATION_ALLOW)
            Location.BLOCK -> listOf(LOCATION_BLOCK)
            Location.ASK -> emptyList()
        }
        return Saved(site, SWITCHES.filter { isOn(it, site, true) } + place, textScale(site, true), AdBlock.overrideFor(site), liteLevel(site), speed(site, true))
    }

    fun restore(s: Saved, incognito: Boolean = false) {
        for (key in s.keys) {
            when (key) {
                LOCATION_ALLOW -> setLocation(s.site, Location.ALLOW, incognito)
                LOCATION_BLOCK -> setLocation(s.site, Location.BLOCK, incognito)
                // 3.2.1: never an incognito choice.
                NOTIFY_ALLOW -> if (!incognito) setNotifications(s.site, Notifications.ALLOW)
                NOTIFY_BLOCK -> if (!incognito) setNotifications(s.site, Notifications.BLOCK)
                else -> put(key, s.site, true, incognito)
            }
        }
        setTextScale(s.site, s.scale, incognito)
        setSpeed(s.site, s.speed, incognito)
        AdBlock.setOverride(s.site, s.level, incognito)
        if (s.lite != null) setLiteLevel(s.site, s.lite, incognito)
        com.swiftbrowser.media.Helper.sendLook()
    }

    /** The last incognito tab closed: what was chosen there goes (3.0.1). */
    fun onIncognitoEnded() {
        var look = false
        for ((key, choices) in incognitoSwitches) if (choices.clear() && key in FOR_ALL_TABS) look = true
        if (incognitoLite.clear()) look = true
        incognitoLocation.clear()
        incognitoScale.clear()
        incognitoSpeed.clear()
        AdBlock.onIncognitoEnded()
        if (look) com.swiftbrowser.media.Helper.sendLook()
    }

    /** For a backup: everything above, by kind (saved settings only). */
    fun export(): Map<String, Set<String>> =
        KEYS.associateWith { set(it) }

    fun import(data: Map<String, Set<String>>) {
        sp.edit {
            for ((key, sites) in data) if (key in KEYS) putStringSet(key, set(key) + sites)
        }
        // 3.2.5: what the engine keeps follows what came back.
        com.swiftbrowser.engine.SiteNotifications.syncEngine()
    }
}

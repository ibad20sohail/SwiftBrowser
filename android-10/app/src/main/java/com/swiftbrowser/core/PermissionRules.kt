package com.swiftbrowser.core

import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission

/**
 * 3.2.5: the rules for what sites are allowed or refused and kept (location, notifications, sound
 * that starts by itself). Plain Kotlin, so the PC's tests check them.
 *
 * A kept answer is for one exact host (mail.example.com, www.example.com), not for the whole site as
 * Swift works it out without the public-suffix list (UrlUtils.siteOfHost): that guess could put
 * someone's own site under a shared platform's name, and one answer would then hold for strangers.
 *
 * The engine keeps every answer it is given for ever (GeckoView 160, EXPIRE_NEVER) and asks Swift
 * nothing more about that host, so what it keeps is made to follow Site settings ([locationValue],
 * [autoplayValue]; SiteNotifications.keepInStep).
 */
object PermissionRules {
    /**
     * The host an answer about [source] (a page's address) is kept for or, without one, of [origin]
     * as the engine writes it ("https://example.com", at times with "^userContextId=…" after it).
     * Null when it isn't a website's (a file's, an extension's): those keep nothing.
     */
    fun hostOf(source: String?, origin: String? = null): String? {
        val url = source?.takeIf { it.isNotBlank() } ?: origin?.substringBefore('^') ?: return null
        if (!UrlUtils.isHttp(url)) return null
        return UrlUtils.plainHost(url)
    }

    /**
     * The hosts that answers kept before 3.2.5 for each of [sites] hold for now: the site's own
     * name and its "www." only (example.com: example.com and www.example.com). Its other hosts
     * (mail.example.com) are asked again. An address by number or a name without a dot stays as it is.
     */
    fun hostsOfOldSites(sites: Set<String>): Set<String> {
        val out = LinkedHashSet<String>()
        for (site in sites) {
            val s = site.trim().lowercase(java.util.Locale.ROOT)
            if (s.isEmpty()) continue
            out += s
            val number = s.startsWith("[") || s.all { it.isDigit() || it == '.' }
            if (!number && '.' in s && !s.startsWith("www.")) out += "www.$s"
        }
        return out
    }

    /**
     * The hosts among [known] (those the engine holds an answer for, those open tabs show) whose site
     * is one of [oldSites], whose answer they had before 3.2.5: they keep it (web.whatsapp.com's
     * notifications, kept as whatsapp.com). Hosts of other sites, and pages without a host, get nothing.
     */
    fun adoptedHosts(oldSites: Set<String>, known: Collection<String>): Set<String> {
        if (oldSites.isEmpty()) return emptySet()
        val sites = oldSites.map { it.trim().lowercase(java.util.Locale.ROOT) }.toSet()
        return known.map { it.trim().lowercase(java.util.Locale.ROOT).trimEnd('.') }
            .filter { it.isNotEmpty() && UrlUtils.siteOfHost(it) in sites }
            .toSet()
    }

    /**
     * How a row of Site settings for [site] names the [hosts] its answer is for: nothing when they are
     * the site's own name or its "www." (the site itself), else " on " and their names.
     */
    fun hostsLabel(site: String, hosts: List<String>, onlyGroup: Boolean = true): String =
        // Beside another row ([onlyGroup] false) a row always says whose it is (www.example.com
        // blocked, example.com allowed: two rows named, not two "Location" rows).
        if (onlyGroup && hosts.all { it == site || it == "www.$site" }) "" else " on " + hosts.joinToString(", ")

    /** What the engine is to keep for a host's location: the Allow, the Block, or nothing, so that it asks Swift (which asks you). */
    fun locationValue(choice: SiteSettings.Location): Int = when (choice) {
        SiteSettings.Location.ALLOW -> ContentPermission.VALUE_ALLOW
        SiteSettings.Location.BLOCK -> ContentPermission.VALUE_DENY
        SiteSettings.Location.ASK -> ContentPermission.VALUE_PROMPT
    }

    /** What the engine is to keep for sound that starts by itself on a host: what Swift answers (it never asks). */
    fun autoplayValue(allowed: Boolean): Int = if (allowed) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_DENY
}

package com.swiftbrowser.core

import android.content.Context
import android.net.Uri
import com.swiftbrowser.BuildConfig
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.adblock.AdBlock
import com.swiftbrowser.adblock.AdLevel
import com.swiftbrowser.download.Downloads
import com.swiftbrowser.tabs.TabManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Backup and restore (Settings → Privacy & storage): one JSON file in the download folder with the
 * settings, profiles, bookmarks, history, open tabs and groups, and per-site settings. Restoring adds
 * to what is there (nothing is deleted), the backup's settings replace these, and then Swift restarts.
 * Cookies aren't in it: sign in again after restoring on a new phone. 3.0.8: unless the user chose to
 * add them, locked with the backup password ("locked", BackupLock); and the backup in the Google
 * account (GoogleBackup) holds the same contents, all of it locked. 3.2.5: passwords never go in
 * (Google Password Manager keeps them).
 *
 * 3.0: only the user's own settings go in (BackupSettings), never secrets or what only the phone
 * knows. A backup is read as something that may be broken or made by someone else: every item is
 * checked, the data goes in in one go (all of it or none), and the settings come last.
 */
object Backup {
    private const val HISTORY_LIMIT = 5000

    /** A backup is never bigger than this (5,000 pages of history make about 1 MB). */
    private const val MAX_BYTES = 16 * 1024 * 1024


    class Summary(val profiles: Int, val bookmarks: Int, val tabs: Int, val history: Int, val created: String)

    /**
     * The backup file's format (3.0.1). Backups made before have none and count as 1; a higher one
     * comes from a newer Swift, and is refused rather than half understood. 3.2.5: 2 is a file locked
     * whole with the backup password ([SEALED]); what it holds inside is format 1 as before, and an
     * unlocked file stays format 1, so an older Swift still reads it.
     */
    const val FORMAT = 2

    /** 3.2.5: the format of what a backup holds (an unlocked file, and the inside of a locked one). */
    private const val CONTENTS_FORMAT = 1

    /** 3.2.5: a backup file locked whole: {"app", "format": 2, "created", "sealed": BackupLock's box}. */
    const val SEALED = "sealed"

    /** Whether a backup of [format] can be restored by this Swift. */
    fun readable(format: Int): Boolean = format in 1..FORMAT

    /** Whether [root] was made by a newer Swift (a higher [FORMAT]). */
    fun isNewer(root: JSONObject): Boolean = root.optInt("format", 1) > FORMAT

    /**
     * What a restore added (3.0.1: the message says exactly this; before, a failure with the
     * settings said nothing was changed although the data was in). [settings]: how many settings were
     * taken from the backup, -1 when they couldn't be put in (they stay as they were).
     */
    class Restored(
        val profiles: Int, val bookmarks: Int, val history: Int, val tabs: Int, val siteLevels: Int, val settings: Int,
        /** 3.0.8: the backup's profile ids → this phone's, for its passwords and sign-ins. */
        val profileIds: Map<Long, Long> = emptyMap(),
    ) {
        /** 3.0.8: saved passwords added (3.2.5: an older backup's, to move to Google), and sign-ins to sites put back at the next start. */
        var passwords = 0
        var signIns = 0

        /** 3.0.11: saved addresses added (they travel with the sign-ins). */
        var addresses = 0

        /**
         * 3.2.5: security settings (and sites' lower ad blocking levels) an unlocked backup file had
         * but that weren't put back: anyone could have made or changed that file.
         */
        var heldBack = 0
    }

    /** 3.0.8: backup files also carry the sign-ins and addresses (3.2.5: no passwords), locked with the backup password. */
    const val FILES_LOCKED = "backup_files_locked"

    /**
     * Blocking: writes the backup and returns its file. (3.0.9: only when the user asks; the weekly
     * one Swift made by itself is gone.)
     */
    fun write(ctx: Context): File {
        val root = contents(ctx, history = true)
        val withSecrets = SwiftApp.prefs.sp.getBoolean(FILES_LOCKED, false)
        // 3.2.5: with a backup password set, the whole file is locked with it (as the Google backup
        // is): the download folder is open to other apps, which could read the history and tabs, or
        // plant a backup that turns off HTTPS-Only or points searches somewhere else. The sign-ins and
        // addresses go inside when chosen (passwords never: Google Password Manager keeps them).
        if (BackupLock.key() != null) {
            val secrets = if (withSecrets) BackupSecrets.forFile(ctx) else null
            for (name in SECRET_PARTS) secrets?.opt(name)?.let { root.put(name, it) }
            BackupLock.lockBox(root)?.let { box ->
                val outer = JSONObject().put("app", "Swift").put("format", FORMAT).put("version", BuildConfig.VERSION_NAME)
                    .put("created", root.optLong("created")).put(SEALED, box)
                return saveToDownloads(ctx, "Swift backup", "json", outer.toString())
            }
            // Never written unlocked with the sign-ins inside.
            for (name in SECRET_PARTS) root.remove(name)
            L.w("Backup: the file couldn't be locked; written unlocked without sign-ins and addresses")
        }
        // 3.0.8: the sign-ins and addresses, locked with the backup password, if the user chose so.
        if (withSecrets) {
            BackupLock.lockBox(BackupSecrets.forFile(ctx))?.let { root.put("locked", it) }
                ?: L.w("Backup: sign-ins and addresses left out (the backup password needs setting again)")
        }
        return saveToDownloads(ctx, "Swift backup", "json", root.toString())
    }

    /**
     * Blocking: [text] in a new file "[name] yyyy-MM-dd.[ext]" (" (2)" and on when that's taken) in
     * the download folder. 3.0.11: also for exported bookmarks and passwords.
     */
    fun saveToDownloads(ctx: Context, name: String, ext: String, text: String): File {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
        val dir = Downloads.directory()
        val base = "$name $day"
        var file = File(dir, "$base.$ext")
        var n = 2
        while (file.exists()) file = File(dir, "$base ($n).$ext").also { n++ }
        file.writeText(text)
        // So file managers and other apps see it straight away.
        android.media.MediaScannerConnection.scanFile(ctx.applicationContext, arrayOf(file.path), null, null)
        return file
    }

    /**
     * Blocking: what a backup holds (3.0.8: also the Google backup's, GoogleBackup): the settings,
     * profiles with their bookmarks, [history] if wanted, groups and open tabs, and sites' levels.
     */
    fun contents(ctx: Context, history: Boolean): JSONObject {
        val db = SwiftApp.db
        val root = JSONObject()
            .put("app", "Swift")
            .put("format", CONTENTS_FORMAT)
            .put("version", BuildConfig.VERSION_NAME)
            .put("created", System.currentTimeMillis())

        // 3.0: the user's choices only, each of the kind it should be (BackupSettings).
        val settings = JSONObject()
        for ((key, value) in SwiftApp.prefs.sp.all) {
            val (kind, v) = BackupSettings.forBackup(key, value) ?: continue
            settings.put(key, JSONObject().put("t", kind).put("v", if (v is List<*>) JSONArray(v) else v))
        }
        root.put("settings", settings)

        val profiles = JSONArray()
        val allTabs = db.tabsWithoutState()
        for (p in Profiles.all()) {
            val bookmarks = JSONArray()
            // 3.0: with their folder (2.6 made folders; backups left them out).
            for (b in db.bookmarks(p.id)) {
                bookmarks.put(JSONObject().put("url", b.url).put("title", b.title).put("created", b.created).put("folder", b.folder))
            }
            val visited = JSONArray()
            if (history) {
                for (h in db.history(p.id, null, HISTORY_LIMIT)) {
                    visited.put(JSONObject().put("url", h.url).put("title", h.title).put("last", h.lastVisit).put("visits", h.visits))
                }
            }
            val groups = JSONArray()
            for (g in db.tabGroups().filter { it.profileId == p.id }) groups.put(JSONObject().put("id", g.id).put("name", g.name).put("color", g.color))
            val tabs = JSONArray()
            for (t in allTabs.filter { it.profileId == p.id && !UrlUtils.isBlank(it.url) }) {
                tabs.put(JSONObject().put("url", t.url).put("title", t.title).put("group", t.groupId ?: -1).put("used", t.lastUsed))
            }
            profiles.put(
                JSONObject().put("id", p.id).put("name", p.name).put("color", p.color)
                    .put("bookmarks", bookmarks).put("history", visited).put("groups", groups).put("tabs", tabs),
            )
        }
        root.put("profiles", profiles)

        val levels = JSONObject()
        for ((site, level) in AdBlock.overrides()) levels.put(site, level.key)
        root.put("siteLevels", levels)
        return root
    }

    /** Blocking: backups in the download folders, newest first. */
    fun found(): List<File> {
        val dirs = listOf(
            Downloads.directory(),
            Downloads.defaultDirectory(),
            android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
        ).distinct()
        return dirs.flatMap { dir ->
            dir.listFiles { f -> f.isFile && f.name.startsWith("Swift backup") && f.name.endsWith(".json") }?.toList().orEmpty()
        }.distinctBy { it.canonicalPath }.sortedByDescending { it.lastModified() }
    }

    /**
     * Blocking: reads a backup, or null if [uri] isn't one. 3.0: never more than [MAX_BYTES] (a big
     * file picked by mistake isn't read whole), and only what has the shape of a Swift backup.
     */
    fun read(ctx: Context, uri: Uri): JSONObject? = try {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { Storage.readAtMost(it, MAX_BYTES) }
        bytes?.let { shaped(JSONObject(String(it, Charsets.UTF_8))) }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    /** [root] when it has the shape of a Swift backup (3.2.5: also the inside of a locked file), else null. */
    fun shaped(root: JSONObject): JSONObject? =
        root.takeIf { it.optString("app") == "Swift" && (it.opt("profiles") == null || it.opt("profiles") is JSONArray) }

    /** 3.2.5: the locked box of a backup file locked whole ([SEALED]), or null for an unlocked file. */
    fun sealedBox(root: JSONObject): JSONObject? = root.optJSONObject(SEALED)

    /**
     * 3.2.5: the parts of a locked file's inside that are addresses and sign-ins (BackupSecrets.forFile);
     * "logins", the saved passwords, only in a file made before Swift stopped keeping them.
     */
    private val SECRET_PARTS = listOf("logins", "addresses", "cookies")

    /** 3.2.5: whether the inside of a locked file holds saved passwords, addresses or sign-ins. */
    fun hasSecrets(inside: JSONObject): Boolean = SECRET_PARTS.any { inside.has(it) }

    fun summary(root: JSONObject): Summary {
        val profiles = root.optJSONArray("profiles") ?: JSONArray()
        var count = 0
        var bookmarks = 0
        var tabs = 0
        var history = 0
        for (i in 0 until profiles.length()) {
            // 3.0: an entry that isn't a profile is passed by (it made the summary crash).
            val p = profiles.optJSONObject(i) ?: continue
            count++
            bookmarks += p.optJSONArray("bookmarks")?.length() ?: 0
            tabs += p.optJSONArray("tabs")?.length() ?: 0
            history += p.optJSONArray("history")?.length() ?: 0
        }
        val created = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(root.optLong("created")))
        return Summary(count, bookmarks, tabs, history, created)
    }

    /** A text of [o], at most [max] long; "" when it isn't one. */
    private fun JSONObject.text(name: String, max: Int = 2048): String = (opt(name) as? String)?.take(max).orEmpty()

    /** A web address of [o] Swift keeps (pages only: never javascript: or Swift's own files). */
    private fun JSONObject.webUrl(name: String): String? = text(name, 8192).takeIf { it.isNotBlank() && UrlUtils.isHttp(it) }

    /**
     * Blocking (run on TabManager.io, so it comes after any pending saves): adds the backup's
     * contents. Swift must restart afterwards to load the tabs and settings. 3.0: the data goes in
     * as one transaction (a failure leaves the phone as it was, and 5,000 pages of history take one
     * write instead of 5,000), then the settings. Null when the data couldn't go in (nothing was
     * changed); otherwise what was added (3.0.1).
     */
    fun restore(ctx: Context, root: JSONObject, locked: Boolean = false): Restored? {
        // 3.0.1: a backup from a newer Swift is not half understood.
        if (!readable(root.optInt("format", 1))) return null
        // 3.2.5: an unlocked file may have been made or changed by another app: a site's ad blocking
        // level below the phone's own isn't taken from it.
        val phoneLevel = SwiftApp.prefs.sp.getString(Prefs.AD_LEVEL, null)
        var heldBack = 0
        val db = SwiftApp.db
        val profiles = root.optJSONArray("profiles") ?: JSONArray()
        // The backup's profile ids (backups since 2.6) and the ones they get here.
        val ids = HashMap<Long, Long>()
        var newProfiles = 0
        var bookmarks = 0
        var history = 0
        var tabs = 0
        var siteLevels = 0
        try {
            db.transaction {
                val open = db.tabsWithoutState().map { it.profileId to it.url }.toHashSet()
                for (i in 0 until profiles.length()) {
                    val p = profiles.optJSONObject(i) ?: continue
                    val name = p.text("name", 60).trim().ifBlank { "Restored" }
                    val pid = Profiles.all().firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
                        ?: Profiles.add(name).id.also { newProfiles++ }
                    if (p.has("id")) ids[p.optLong("id")] = pid
                    p.optJSONArray("bookmarks")?.let { arr ->
                        for (j in 0 until arr.length()) {
                            val b = arr.optJSONObject(j) ?: continue
                            val url = b.webUrl("url") ?: continue
                            if (db.importBookmark(pid, url, b.text("title"), b.optLong("created", System.currentTimeMillis()), b.text("folder", 60).trim())) bookmarks++
                        }
                    }
                    p.optJSONArray("history")?.let { arr ->
                        for (j in 0 until minOf(arr.length(), HISTORY_LIMIT)) {
                            val h = arr.optJSONObject(j) ?: continue
                            val url = h.webUrl("url") ?: continue
                            if (db.importHistory(pid, url, h.text("title"), h.optLong("last"), h.optInt("visits", 1).coerceAtLeast(1))) history++
                        }
                    }
                    val groups = HashMap<Long, JSONObject>()
                    p.optJSONArray("groups")?.let { arr ->
                        for (j in 0 until arr.length()) arr.optJSONObject(j)?.let { groups[it.optLong("id")] = it }
                    }
                    // A group is made only for tabs actually added, joining one of the same name if there is one.
                    val groupIds = HashMap<Long, Long>()
                    fun groupFor(id: Long): Long? {
                        val g = groups[id] ?: return null
                        val name = g.text("name", 60)
                        return groupIds.getOrPut(id) {
                            db.tabGroups().firstOrNull { it.profileId == pid && it.name == name }?.id
                                ?: db.insertTabGroup(pid, name, g.optInt("color"))
                        }
                    }
                    p.optJSONArray("tabs")?.let { arr ->
                        for (j in 0 until arr.length()) {
                            val t = arr.optJSONObject(j) ?: continue
                            // Only web pages: another phone's files and Swift's own pages don't exist here.
                            val url = t.webUrl("url") ?: continue
                            if ((pid to url) in open) continue
                            open += pid to url
                            if (db.importTab(pid, url, t.text("title"), groupFor(t.optLong("group", -1)), t.optLong("used", System.currentTimeMillis()))) tabs++
                        }
                    }
                }
                root.optJSONObject("siteLevels")?.let { levels ->
                    for (site in levels.keys()) {
                        if (site.isBlank() || site.length > 253) continue
                        val level = AdLevel.fromKey(levels.optString(site)).key
                        if (!locked && BackupSettings.lowerAdLevel(level, phoneLevel)) {
                            heldBack++
                            continue
                        }
                        db.setSiteLevel(site, level)
                        siteLevels++
                    }
                }
            }
        } catch (e: Exception) {
            L.w("Restoring a backup failed; nothing was changed", e)
            Profiles.refresh()
            return null
        }

        // The settings go in as one edit (all of them or none), after the data. 3.0.1: if they fail,
        // the data stays in and the message says the settings didn't change.
        val settings = try {
            restoreSettings(ctx, root, ids, locked).let { (count, held) ->
                heldBack += held
                count
            }
        } catch (e: Exception) {
            L.w("Restoring a backup's settings failed; they stay as they were", e)
            -1
        }
        L.d("Backup restored: ${profiles.length()} profiles, $bookmarks bookmarks, $history history, $tabs tabs, $settings settings, $heldBack held back")
        return Restored(newProfiles, bookmarks, history, tabs, siteLevels, settings, ids).also { it.heldBack = heldBack }
    }

    /** The message after a restore (3.0.1): exactly what went in. */
    fun restoredText(r: Restored): String {
        fun n(count: Int, one: String, many: String) = "$count ${if (count == 1) one else many}"
        val added = listOfNotNull(
            n(r.profiles, "profile", "profiles").takeIf { r.profiles > 0 },
            n(r.bookmarks, "bookmark", "bookmarks").takeIf { r.bookmarks > 0 },
            n(r.history, "history entry", "history entries").takeIf { r.history > 0 },
            n(r.tabs, "tab", "tabs").takeIf { r.tabs > 0 },
            n(r.siteLevels, "site's ad blocking level", "sites' ad blocking levels").takeIf { r.siteLevels > 0 },
            n(r.addresses, "saved address", "saved addresses").takeIf { r.addresses > 0 },
            n(r.signIns, "sign-in to sites", "sign-ins to sites").takeIf { r.signIns > 0 },
        )
        val data = when (added.size) {
            0 -> "Nothing in it was new for your phone."
            1 -> "Added ${added[0]}."
            else -> "Added ${added.dropLast(1).joinToString(", ")} and ${added.last()}."
        }
        val settings = when {
            r.settings < 0 -> "Its settings couldn't be put in, so yours stay as they were."
            r.settings == 0 -> "It had no settings to restore."
            else -> "${n(r.settings, "setting", "settings")} restored."
        }
        // 3.2.5: what an unlocked file had that wasn't put back (BackupSettings.heldBackFromUnlocked).
        val held = if (r.heldBack > 0) " $HELD_BACK" else ""
        // 3.2.5: an older backup's passwords wait in Swift for Google Password Manager (Swift no longer fills them).
        val passwords = if (r.passwords > 0) {
            " ${n(r.passwords, "saved password is", "saved passwords are")} back too: move them to Google in Settings → Privacy & security → Move my passwords to Google."
        } else {
            ""
        }
        return "$data $settings$held$passwords"
    }

    const val HELD_BACK = "Some security settings weren't restored from an unlocked backup file."

    /**
     * The backup's settings (3.0: last, once the data is in): only those Swift restores, of the kind
     * each one holds. A list setting replaces the phone's (merged, an old backup could add
     * "Saved passwords" to what Quit clears).
     */
    private fun restoreSettings(ctx: Context, root: JSONObject, ids: Map<Long, Long>, locked: Boolean): Pair<Int, Int> {
        val settings = root.optJSONObject("settings") ?: return 0 to 0
        val sp = SwiftApp.prefs.sp
        val now = sp.all
        val edit = sp.edit()
        var count = 0
        var heldBack = 0
        var adopt = false
        val madeBy = root.optString("version")
        for (backupKey in settings.keys()) {
            // 3.2.2: an older Swift's colours stay behind (they made Swift look grey next to the phone's own).
            if (BackupSettings.staysBehind(backupKey, madeBy)) continue
            val o = settings.optJSONObject(backupKey) ?: continue
            val raw = when (val v = o.opt("v")) {
                is JSONArray -> (0 until v.length()).map { v.opt(it) }
                JSONObject.NULL -> null
                else -> v
            }
            var value = BackupSettings.fromBackup(backupKey, o.opt("t") as? String, raw) ?: continue
            // A setting of one profile goes to that profile's id here, or is left out if unknown.
            val prefix = BackupSettings.perProfilePrefix(backupKey)
            val key = if (prefix != null) {
                val here = BackupSettings.profileOf(backupKey, prefix)?.let { ids[it] } ?: continue
                "$prefix$here"
            } else {
                backupKey
            }
            // 3.2.5: answers an older Swift kept per site are per host now (SiteSettings.adoptHosts).
            val oldSites = if (BackupSettings.sitesToHosts(key, madeBy)) (value as? Set<*>)?.filterIsInstance<String>()?.toSet() else null
            if (oldSites != null) value = PermissionRules.hostsOfOldSites(oldSites)
            // 3.2.5: from an unlocked file (anyone could have made it), never a weaker security setting.
            if (!locked && BackupSettings.heldBackFromUnlocked(key, value, now[key])) {
                heldBack++
                continue
            }
            // 3.2.5: the other hosts the engine holds an answer for (or a tab shows) under those sites
            // get the backup's answer too, once the engine's list is read (SiteNotifications.syncEngine).
            // From an unlocked file only a Block (it can't let a site have anything).
            if (oldSites != null && BackupSettings.adoptsHosts(key, locked)) {
                SiteSettings.keepForAdoption(edit, key, oldSites, restored = true)
                adopt = true
            }
            when (key) {
                // Another phone's download folder may not exist here; and never Swift's own data folder.
                Prefs.DOWNLOAD_FOLDER -> {
                    val path = value as String
                    val dir = File(path)
                    if (path.isNotBlank() && (!(dir.isDirectory && dir.canWrite()) || AppFiles.isPrivate(ctx, dir))) continue
                }
                // What Quit clears: only what this version knows ("TABS" is ClearData's open tabs).
                QUIT_CLEAR -> {
                    val known = Clearing.What.entries.map { it.name }.toSet() + "TABS"
                    @Suppress("UNCHECKED_CAST")
                    value = (value as Set<String>).filter { it in known }.toSet()
                }
            }
            when (value) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
                is String -> edit.putString(key, value)
                is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
            count++
        }
        // 3.0.7: a backup from before Lite mode's levels: its Lite mode and "Show sites as designed"
        // choose the level (Prefs.liteLevel), not the one this phone had.
        if (!settings.has(Prefs.LITE_LEVEL) && (settings.has(Prefs.LITE_MODE) || settings.has(Prefs.SITES_AS_DESIGNED))) edit.remove(Prefs.LITE_LEVEL)
        edit.commit()
        // 3.2.5: the engine's hosts are read now; and what it keeps follows what came back.
        if (adopt) com.swiftbrowser.engine.SiteNotifications.syncEngine()
        return count to heldBack
    }

    private const val QUIT_CLEAR = "quit_clear"

    /**
     * Runs [restore] after the app's pending database writes; [done] on the main thread with what
     * was added, or null when nothing was changed.
     */
    fun restoreThen(ctx: Context, root: JSONObject, secrets: JSONObject? = null, locked: Boolean = false, done: (Restored?) -> Unit) {
        val app = ctx.applicationContext
        TabManager.flushSaves()
        TabManager.io.execute {
            val restored = try {
                restore(app, root, locked)
            } catch (e: Exception) {
                L.w("Restoring a backup failed", e)
                null
            }
            // 3.0.8: then the passwords and sign-ins (an opened locked part), into the profiles they have here.
            if (restored != null && secrets != null) {
                try {
                    val (passwords, signIns) = BackupSecrets.restore(app, secrets, restored.profileIds)
                    restored.passwords = passwords
                    restored.signIns = signIns
                } catch (e: Exception) {
                    L.w("Restoring a backup's passwords and sign-ins failed", e)
                }
                // 3.0.11: and the saved addresses that came with them.
                try {
                    secrets.optJSONArray("addresses")?.let { restored.addresses = Addresses.restore(it, restored.profileIds) }
                } catch (e: Exception) {
                    L.w("Restoring a backup's saved addresses failed", e)
                }
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(restored) }
        }
    }
}

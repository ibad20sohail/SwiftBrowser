package com.swiftbrowser.ui

import androidx.core.content.edit
import com.swiftbrowser.SwiftApp

/**
 * 3.2.1: Bookmarks' "New folder" (Chrome's button in the title bar). A folder is only a name its
 * bookmarks carry, so a new one has nowhere to live until a bookmark is moved into it: until then
 * its name waits here (per profile, in Swift's preferences) and the list shows it with nothing in
 * it. With its first bookmark it is a folder like any other and its name stops waiting, so a folder
 * still goes when its last bookmark leaves, as it always did.
 */
object BookmarkFolders {
    /** How long a folder's name can be (as when one is made by moving a bookmark). */
    const val MAX_NAME = 60

    /** A name as typed, made fit to keep. */
    fun clean(name: String): String = name.trim().take(MAX_NAME)

    /** The folders to show, by name: those bookmarks are in ([used]) and the new ones still [waiting]. */
    fun all(used: Collection<String>, waiting: Collection<String>): List<String> =
        (used + waiting).filter { it.isNotEmpty() }.distinct().sortedBy { it.lowercase() }

    /** The names still waiting once the folders [used] have a bookmark in them. */
    fun stillWaiting(waiting: Set<String>, used: Collection<String>): Set<String> = waiting - used.toSet()

    /** [waiting] after the folder [from] was renamed [to] ("" takes it away). */
    fun renamed(waiting: Set<String>, from: String, to: String): Set<String> =
        if (from !in waiting) waiting else (waiting - from).let { if (to.isEmpty()) it else it + to }

    // ------------------------------------------------------------------ kept on the phone

    private fun key(profileId: Long) = "bookmark_folders_new_$profileId"

    /** The new folders of [profileId] that have no bookmark yet. */
    fun waiting(profileId: Long): Set<String> =
        SwiftApp.prefs.sp.getStringSet(key(profileId), null)?.toSet() ?: emptySet()

    private fun keep(profileId: Long, names: Set<String>) {
        SwiftApp.prefs.sp.edit { if (names.isEmpty()) remove(key(profileId)) else putStringSet(key(profileId), names) }
    }

    /** A new folder called [name], with nothing in it yet. */
    fun add(profileId: Long, name: String) = keep(profileId, waiting(profileId) + name)

    /** The folder [from] is called [to] from now on ("": it is removed). Nothing happens for a folder that isn't waiting. */
    fun rename(profileId: Long, from: String, to: String) {
        val had = waiting(profileId)
        val now = renamed(had, from, to)
        if (now != had) keep(profileId, now)
    }

    /** The folders [used] have bookmarks now: they stop waiting. Returns those still waiting. */
    fun settle(profileId: Long, used: Collection<String>): Set<String> {
        val had = waiting(profileId)
        if (had.isEmpty()) return had
        val now = stillWaiting(had, used)
        if (now.size != had.size) keep(profileId, now)
        return now
    }
}

package com.swiftbrowser.offline

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.Background
import com.swiftbrowser.core.Clearing
import com.swiftbrowser.core.L
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 3.4.0: the pages saved to read offline: one HTML file each in Swift's own private folder, and a list
 * of them (index.json). The files are written by [PageSaver]. What goes by itself, and when, is in
 * [SavedRules]; Android's backup doesn't take them.
 */
object SavedPages {
    private const val INDEX = "index.json"
    private val main = Handler(Looper.getMainLooper())

    /** Files are written and deleted here, one after the other. */
    val io = Background.single("saved-pages")

    private val app: Context get() = SwiftApp.instance!!
    val dir: File by lazy { File(app.filesDir, "saved_pages").apply { mkdirs() } }

    @Volatile private var pages: List<SavedPage>? = null

    /** Told on the main thread when the list changed. */
    val listeners = ArrayList<() -> Unit>()

    /** Every profile's, newest first. The list is small: read where it is first asked for. */
    fun all(): List<SavedPage> = pages ?: synchronized(this) { pages ?: read().also { pages = it } }

    fun of(profileId: Long): List<SavedPage> = all().filter { it.profileId == profileId }

    fun find(profileId: Long, url: String?): SavedPage? = SavedRules.find(all(), profileId, url)?.takeIf { file(it).isFile }

    fun file(p: SavedPage) = File(dir, "${p.id}.html")

    fun fileUrl(p: SavedPage): String = Uri.fromFile(file(p)).toString()

    /** Whether [url] is a saved page's file (also one deleted since). */
    fun isSavedUrl(url: String?): Boolean = url != null && url.startsWith("file://") && url.substringBefore('#').startsWith(Uri.fromFile(dir).toString() + "/")

    /** The saved page whose file is at [url]. */
    fun byUrl(url: String?): SavedPage? {
        if (!isSavedUrl(url)) return null
        val id = url!!.substringBefore('#').substringBefore('?').substringAfterLast('/').removeSuffix(".html").toLongOrNull() ?: return null
        return all().firstOrNull { it.id == id }
    }

    fun isSavedFile(path: String): Boolean = all().any { file(it).path == path }

    /** On [io]: a page's file is complete: it joins the list, in place of older copies of the page. */
    fun add(p: SavedPage) {
        val gone = synchronized(this) {
            val before = all()
            val gone = SavedRules.replacedBy(before, p)
            write((listOf(p) + before.filter { it.id !in gone }).sortedByDescending { it.time })
            gone
        }
        deleteFiles(gone)
        changed()
    }

    /** They leave the list now, their files a moment later. */
    fun delete(ids: Set<Long>) {
        if (ids.isEmpty()) return
        io.execute { deleteNow(ids) }
    }

    /** Blocking, off the main thread. */
    fun deleteNow(ids: Set<Long>) {
        val gone = synchronized(this) {
            val before = all()
            val gone = before.filter { it.id in ids }.map { it.id }.toSet()
            if (gone.isNotEmpty()) write(before.filter { it.id !in gone })
            gone
        }
        if (gone.isEmpty()) return
        deleteFiles(gone)
        L.d("Saved pages: ${gone.size} deleted")
        changed()
    }

    /** "Keep": a page Swift saved ahead is the user's own from now on. */
    fun keep(id: Long) {
        io.execute {
            synchronized(this) { write(all().map { if (it.id == id) it.copy(ahead = false) else it }) }
            changed()
        }
    }

    /** What Swift saved ahead goes when it is old, too much, or the phone is nearly full (SavedRules). */
    fun tidy() {
        io.execute {
            try {
                deleteNow(SavedRules.toDelete(all(), System.currentTimeMillis(), free()))
                // Files without a line in the list: a copy that was cut off by Swift closing.
                val known = all().map { file(it).name }.toSet() + INDEX
                val old = System.currentTimeMillis() - 3600_000L
                dir.listFiles()?.filter { it.name !in known && it.lastModified() < old }?.forEach { it.delete() }
            } catch (e: Exception) {
                L.w("Couldn't tidy the saved pages", e)
            }
        }
    }

    /** Save pages ahead was turned off. */
    fun deleteAhead() = io.execute { deleteNow(all().filter { it.ahead }.map { it.id }.toSet()) }

    fun deleteProfile(profileId: Long) = io.execute { deleteNow(of(profileId).map { it.id }.toSet()) }

    /** Those Delete browsing data takes for a time. */
    fun inSpan(profileId: Long, span: Clearing.Span): List<SavedPage> = of(profileId).filter { it.time in span.from..span.to }

    /** The phone's free space, or -1. */
    fun free(): Long = try {
        android.os.StatFs(app.filesDir.path).availableBytes
    } catch (_: Exception) {
        -1L
    }

    private fun changed() = main.post { listeners.toList().forEach { it() } }

    private fun deleteFiles(ids: Set<Long>) = ids.forEach { File(dir, "$it.html").delete() }

    private fun read(): List<SavedPage> = try {
        val f = File(dir, INDEX)
        if (!f.isFile) emptyList() else {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { arr.getJSONObject(it) }.map { o ->
                SavedPage(
                    o.getLong("id"), o.getLong("profile"), o.getString("url"), o.optString("asked").ifEmpty { null },
                    o.optString("title"), o.getLong("time"), o.optLong("size"), o.optBoolean("ahead"),
                )
            }
        }
    } catch (e: Exception) {
        L.w("Couldn't read the list of saved pages", e)
        emptyList()
    }

    /** Written beside the old list and put in its place, so a list half written never is the list. */
    private fun write(list: List<SavedPage>) {
        val arr = JSONArray()
        for (p in list) {
            arr.put(
                JSONObject().put("id", p.id).put("profile", p.profileId).put("url", p.url).put("asked", p.asked.orEmpty())
                    .put("title", p.title).put("time", p.time).put("size", p.size).put("ahead", p.ahead),
            )
        }
        pages = list
        val tmp = File(dir, "$INDEX.new")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(File(dir, INDEX))) L.w("Couldn't write the list of saved pages")
    }
}

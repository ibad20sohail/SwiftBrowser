package com.swiftbrowser.offline

import android.os.Handler
import android.os.Looper
import com.swiftbrowser.core.L
import com.swiftbrowser.core.UrlUtils
import org.json.JSONObject
import org.mozilla.geckoview.WebExtension
import java.io.File
import java.io.IOException
import java.io.OutputStreamWriter
import java.io.Writer

/**
 * 3.4.0: "Save offline": has a page written into one HTML file with its pictures and styles inside. The
 * helper's script does it in the page (assets/extensions/helper/save/capture.js) and sends it in
 * pieces; each is written before the next few are asked for, so a big page never sits in memory whole.
 * Main thread, but for the writing.
 */
object PageSaver {
    enum class Problem {
        /** The page went, stopped answering, or its script couldn't run. */
        STOPPED,

        /** Nothing to read in it (only asked of pages saved ahead). */
        EMPTY,

        /** No room on the phone. */
        SPACE,
    }

    /** [missing] of its [pictures] couldn't be loaded. */
    class Saved(val page: SavedPage, val pictures: Int, val missing: Int)

    private class Job(
        val id: Int, val port: WebExtension.Port, val profileId: Long, val ahead: Boolean, val asked: String?,
        val file: File, val done: (Saved?, Problem?) -> Unit,
    ) {
        /** On the saving thread. */
        var writer: Writer? = null

        /** Pieces and characters that came, on the main thread. */
        var pieces = 0
        var length = 0L
        val timeout = Runnable { fail(this, Problem.STOPPED, "no answer") }
    }

    private val main = Handler(Looper.getMainLooper())
    private val jobs = HashMap<WebExtension.Port, Job>()
    private var nextId = 1

    /** More than any real page (its pictures are held to 32 MB before they are written as text). */
    private const val MAX_LENGTH = 80L * 1024 * 1024
    private const val SILENCE_MS = 40_000L

    /** Whether the page behind [port] is being saved. */
    fun saving(port: WebExtension.Port): Boolean = jobs.containsKey(port)

    /**
     * Saves the page whose top frame answers on [port], for [profileId]. [asked]: the address it was
     * asked for by. [done] runs once, on the main thread.
     */
    fun save(port: WebExtension.Port, profileId: Long, ahead: Boolean, asked: String?, done: (Saved?, Problem?) -> Unit) {
        if (saving(port)) return done(null, Problem.STOPPED)
        val id = nextId++
        val job = Job(id, port, profileId, ahead, asked, File(SavedPages.dir, "new-$id-${System.currentTimeMillis()}.part"), done)
        jobs[port] = job
        try {
            port.postMessage(JSONObject().put("type", "save-page").put("id", id))
        } catch (e: Exception) {
            fail(job, Problem.STOPPED, "the page is gone")
            return
        }
        main.postDelayed(job.timeout, SILENCE_MS)
    }

    /** A page's "save-…" message (Helper): only from the frame a copy was asked of. */
    fun onMessage(port: WebExtension.Port?, msg: JSONObject) {
        val job = jobs[port ?: return] ?: return
        if (msg.optInt("id", -1) != job.id) return
        main.removeCallbacks(job.timeout)
        main.postDelayed(job.timeout, SILENCE_MS)
        when (msg.optString("type")) {
            "save-part" -> part(job, msg.optInt("n", -1), msg.optString("text"))
            "save-end" -> end(job, msg)
            "save-failed" -> fail(job, Problem.STOPPED, msg.optString("error").take(200))
        }
    }

    /** The frame behind [port] is gone. */
    fun onPortGone(port: WebExtension.Port) {
        jobs[port]?.let { fail(it, Problem.STOPPED, "the page went away") }
    }

    fun stop(port: WebExtension.Port) {
        val job = jobs[port] ?: return
        runCatching { port.postMessage(JSONObject().put("type", "save-stop")) }
        fail(job, Problem.STOPPED, "stopped")
    }

    private fun part(job: Job, n: Int, text: String) {
        job.length += text.length
        if (n != job.pieces + 1 || job.length > MAX_LENGTH) return fail(job, Problem.STOPPED, "a piece out of order, or too much")
        job.pieces = n
        SavedPages.io.execute {
            try {
                val w = job.writer ?: OutputStreamWriter(job.file.outputStream().buffered(), Charsets.UTF_8).also { job.writer = it }
                w.write(text)
                main.post {
                    if (jobs[job.port] === job) runCatching { job.port.postMessage(JSONObject().put("type", "save-ack").put("id", job.id).put("n", n)) }
                }
            } catch (e: IOException) {
                main.post { fail(job, Problem.SPACE, e.message) }
            }
        }
    }

    private fun end(job: Job, msg: JSONObject) {
        val url = msg.optString("url")
        val letters = msg.optInt("words")
        when {
            job.pieces == 0 || msg.optInt("parts") != job.pieces || msg.optLong("length") != job.length || !UrlUtils.isHttp(url) ->
                return fail(job, Problem.STOPPED, "pieces are missing")
            job.ahead && letters < SavedRules.AHEAD_LETTERS -> return fail(job, Problem.EMPTY, "too little to read")
        }
        val title = msg.optString("title").trim().take(300)
        val pictures = msg.optInt("pictures")
        val missing = msg.optInt("missing")
        SavedPages.io.execute {
            try {
                job.writer?.close()
                job.writer = null
                val now = System.currentTimeMillis()
                // Its name is the time: one of its own, also for two pages in the same millisecond.
                var id = now
                while (SavedPages.all().any { it.id == id }) id++
                val asked = job.asked?.takeIf { SavedRules.key(it) != SavedRules.key(url) }
                val page = SavedPage(id, job.profileId, url, asked, title, now, job.file.length(), job.ahead)
                if (!job.file.renameTo(SavedPages.file(page))) throw IOException("couldn't name the file")
                SavedPages.add(page)
                main.post {
                    if (finish(job)) {
                        L.d("Page saved${if (job.ahead) " ahead" else ""}: ${UrlUtils.formatBytes(page.size)}, $missing of $pictures pictures missing")
                        job.done(Saved(page, pictures, missing), null)
                    }
                }
            } catch (e: Exception) {
                main.post { fail(job, Problem.SPACE, e.message) }
            }
        }
    }

    private fun finish(job: Job): Boolean {
        main.removeCallbacks(job.timeout)
        if (jobs[job.port] !== job) return false
        jobs.remove(job.port)
        return true
    }

    private fun fail(job: Job, problem: Problem, why: String?) {
        if (!finish(job)) return
        L.d("Page not saved${if (job.ahead) " ahead" else ""}: $why")
        SavedPages.io.execute {
            runCatching { job.writer?.close() }
            job.writer = null
            job.file.delete()
        }
        // The page's script stops writing too.
        runCatching { job.port.postMessage(JSONObject().put("type", "save-stop")) }
        job.done(null, problem)
    }
}

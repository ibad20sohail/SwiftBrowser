package com.swiftbrowser.tabs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import com.swiftbrowser.core.L
import org.mozilla.geckoview.GeckoView
import java.io.File
import java.io.FileOutputStream

/**
 * Small pictures of tabs for the tab switcher. Taken from the screen when the switcher opens, when
 * the app goes to the background and (3.0) when a tab is left for another tab or the home page, no
 * longer after every page load (a full-screen read-back, slow on the phone's graphics chip); kept in
 * memory and, for normal tabs, on disk.
 */
object Thumbnails {
    /** Width of a stored picture in pixels; height follows [ASPECT]. */
    private const val WIDTH = 300
    const val ASPECT = 1.2f

    private lateinit var dir: File
    private val exec = com.swiftbrowser.core.Background.single("thumbnails")
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<Long, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap) = value.byteCount
    }
    private val absent = HashSet<Long>()

    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "thumbs").apply { mkdirs() }
    }

    private fun file(id: Long) = File(dir, "$id.jpg")

    /** Deletes pictures of tabs that no longer exist. */
    fun cleanup(tabIds: Set<Long>) {
        exec.execute {
            dir.listFiles()?.forEach { f ->
                val id = f.nameWithoutExtension.toLongOrNull()
                if (id == null || id !in tabIds) f.delete()
            }
        }
    }

    /** The tab's picture if it is in memory. */
    fun cached(tab: Tab): Bitmap? = cache.get(tab.id)

    /**
     * 3.3.1: the colour the page goes on in under [picture] (a tab's picture is the top of its page,
     * the shape of a card): the one most of its bottom row has (PageZoom.bandColour), [fallback] for
     * a picture that can't be read.
     */
    fun bandColour(picture: Bitmap, fallback: Int): Int {
        if (picture.isRecycled || picture.width <= 0 || picture.height <= 0) return fallback
        val y = picture.height - 1
        val row = IntArray(BAND_SAMPLES) { i -> picture.getPixel(((i + 0.5f) * picture.width / BAND_SAMPLES).toInt().coerceIn(0, picture.width - 1), y) }
        return com.swiftbrowser.ui.PageZoom.bandColour(row, fallback)
    }

    /** 3.3.1: how many pixels of a picture's bottom row tell its colour ([bandColour]). */
    private const val BAND_SAMPLES = 24

    /**
     * Swift went out of sight or Android is short of memory (2.6): the pictures leave memory and load
     * again from disk when the tab switcher shows them. Incognito tabs' pictures are only in memory,
     * so they stay, as does the current tab's (the tab switcher opens from it).
     */
    fun trim() {
        val current = TabManager.current
        val keep = TabManager.tabs.filter { it.incognito || it === current }.mapNotNull { t -> cache.get(t.id)?.let { t.id to it } }
        cache.evictAll()
        for ((id, bmp) in keep) cache.put(id, bmp)
    }

    /** Calls [onLoaded] on the main thread with the tab's picture, or null if there is none. */
    fun load(tab: Tab, onLoaded: (Bitmap?) -> Unit) {
        val id = tab.id
        cache.get(id)?.let {
            onLoaded(it)
            return
        }
        if (tab.incognito || id in absent) {
            onLoaded(null)
            return
        }
        exec.execute {
            val f = file(id)
            val bmp = if (f.exists()) {
                BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 })
            } else {
                null
            }
            main.post {
                if (bmp != null) cache.put(id, bmp) else absent.add(id)
                onLoaded(bmp)
            }
        }
    }

    /**
     * Takes a picture of [tab] as [view] shows it now. [visibleHeight] is how much of the view is on
     * screen (the rest is under the bottom edge while the toolbar is shown). [done] once the picture
     * is ready; [taken] (3.0) as soon as the engine has handed over the pixels, when the view may show
     * another page (shrinking and saving the picture go on meanwhile).
     */
    fun capture(view: GeckoView, tab: Tab, visibleHeight: Int, done: (() -> Unit)? = null, taken: (() -> Unit)? = null) {
        val session = tab.session
        if (session == null || view.session !== session || !session.isOpen || tab.isHome) {
            taken?.invoke()
            done?.invoke()
            return
        }
        view.capturePixels().accept({ full ->
            taken?.invoke()
            if (full == null) {
                done?.invoke()
                return@accept
            }
            exec.execute {
                val thumb = try {
                    shrink(full, visibleHeight)
                } catch (e: Throwable) {
                    L.w("Thumbnail failed", e)
                    null
                } finally {
                    full.recycle()
                }
                // 3.0.3: a picture of one colour (a page playing a video comes out black) shows nothing of
                // the page: the tab keeps the picture it had, or its card shows the site's icon instead.
                if (thumb != null && TabRules.looksBlank(samples(thumb))) {
                    thumb.recycle()
                    main.post { done?.invoke() }
                    return@execute
                }
                if (thumb != null && !tab.incognito) {
                    try {
                        FileOutputStream(file(tab.id)).use { thumb.compress(Bitmap.CompressFormat.JPEG, 75, it) }
                    } catch (e: Exception) {
                        L.w("Saving thumbnail failed", e)
                    }
                }
                main.post {
                    if (thumb != null && TabManager.tabs.contains(tab)) {
                        cache.put(tab.id, thumb)
                        absent.remove(tab.id)
                    }
                    done?.invoke()
                }
            }
        }, { _ ->
            taken?.invoke()
            done?.invoke()
        })
    }

    /** 3.0.3: a grid of the picture's pixels, enough to tell a page from an empty or black screen. */
    private fun samples(b: Bitmap): IntArray {
        val n = 12
        val out = IntArray(n * n)
        for (y in 0 until n) for (x in 0 until n) {
            out[y * n + x] = b.getPixel(((x + 0.5f) * b.width / n).toInt().coerceIn(0, b.width - 1), ((y + 0.5f) * b.height / n).toInt().coerceIn(0, b.height - 1))
        }
        return out
    }

    private fun shrink(full: Bitmap, visibleHeight: Int): Bitmap {
        val srcW = full.width
        val srcH = minOf(full.height, visibleHeight.takeIf { it > 0 } ?: full.height, (srcW * ASPECT).toInt())
        val outH = (WIDTH * srcH.toFloat() / srcW).toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(WIDTH, outH, Bitmap.Config.RGB_565)
        Canvas(out).drawBitmap(full, Rect(0, 0, srcW, srcH), Rect(0, 0, WIDTH, outH), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    fun remove(tab: Tab) {
        cache.remove(tab.id)
        absent.remove(tab.id)
        if (!tab.incognito) exec.execute { file(tab.id).delete() }
    }

    /** A closed tab came back as [to]: it keeps [from]'s picture. */
    fun move(from: Tab, to: Tab) {
        cache.remove(from.id)?.let { cache.put(to.id, it) }
        absent.remove(from.id)
        if (!from.incognito) exec.execute { file(from.id).renameTo(file(to.id)) }
    }
}

package com.swiftbrowser.download

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import com.swiftbrowser.core.Background
import java.io.File
import java.util.Collections
import kotlin.math.max
import kotlin.math.min

/**
 * A frame of each finished video download for its row in Downloads (3.0.3): made two at a time off
 * the main thread, skipped for rows scrolled away before their turn, and a few hundred kept in memory.
 */
object VideoFrames {
    private val pool = Background.pool("video-frames", 2)
    private val main = Handler(Looper.getMainLooper())
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 48).toInt().coerceIn(2 * 1024 * 1024, 8 * 1024 * 1024)) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Videos known to have no frame (not tried again this time). */
    private val none: MutableSet<String> = Collections.synchronizedSet(HashSet())

    /** A frame asked for by a row: cancelled when the row shows another download or scrolls away. */
    class Request internal constructor() {
        @Volatile
        var cancelled = false

        fun cancel() {
            cancelled = true
        }
    }

    /**
     * [onLoaded] runs on the main thread with [file]'s frame ([size] px square), straight away when
     * it is in memory. Returns the request to cancel, or null when there is nothing to wait for.
     * [onNone] (main thread) when there turned out to be no frame, so a loading pulse can end.
     */
    fun load(ctx: Context, file: File, time: Long, size: Int, onNone: (() -> Unit)? = null, onLoaded: (Bitmap) -> Unit): Request? {
        val key = "$size:${file.path}:$time"
        memory.get(key)?.let {
            onLoaded(it)
            return null
        }
        if (key in none) return null
        val r = Request()
        pool.execute {
            if (r.cancelled) return@execute
            val bmp = try {
                frame(file)?.let { square(it, size) }
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
            if (bmp == null) {
                none += key
                if (onNone != null) main.post { if (!r.cancelled) onNone() }
                return@execute
            }
            main.post {
                memory.put(key, bmp)
                if (!r.cancelled) onLoaded(bmp)
            }
        }
        return r
    }

    /** Swift left the screen or memory is short: the frames go (they are made again when needed). */
    fun trim() {
        memory.evictAll()
    }

    /** The frame Android's own small pictures show: the video's cover picture if it has one, else its middle frame. */
    private fun frame(file: File): Bitmap? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            r.embeddedPicture?.let { raw ->
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(raw, 0, raw.size, o)
                val sample = max(o.outWidth / MINI_WIDE, o.outHeight / MINI_HIGH)
                val opts = BitmapFactory.Options().apply { if (sample > 1) inSampleSize = sample }
                BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)?.let { return it }
            }
            val length = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val at = length * 1000 / 2
            return if (w in 1 until MINI_WIDE && h in 1 until MINI_HIGH) {
                r.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } else {
                r.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, MINI_WIDE, MINI_HIGH)
            }
        } catch (_: RuntimeException) {
            // A video Android can't read.
            return null
        } finally {
            try {
                r.release()
            } catch (_: Exception) {
            }
        }
    }

    /** Android's own small size for a video's picture (ThumbnailUtils' MINI_KIND). */
    private const val MINI_WIDE = 512
    private const val MINI_HIGH = 384

    /** The middle square of [src], [size] px. */
    private fun square(src: Bitmap, size: Int): Bitmap {
        val side = min(src.width, src.height)
        if (side <= 0) return src
        val m = Matrix()
        val s = size.toFloat() / side
        if (s < 1f) m.setScale(s, s)
        val out = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side, m, true)
        if (out !== src) src.recycle()
        return out
    }
}

package com.swiftbrowser.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import com.swiftbrowser.tabs.Tab
import com.swiftbrowser.tabs.TabManager
import com.swiftbrowser.tabs.Thumbnails

/**
 * 3.2.5: while the open tab's page waits for the ad blocker as Swift starts, its area shows the tab's
 * picture from last time (the one the tab switcher shows) on Swift's colour, instead of the colour
 * alone, until the page is drawn. The picture is read from disk as Swift starts ([preload]), so it is
 * there for the first frame: no colour first, then the picture.
 */
object StartPicture {
    /** As Swift starts (after its tabs are read): the picture of the tab it opens on, into memory. */
    fun preload() {
        val tab = TabManager.tabToOpen() ?: return
        if (tab.incognito || tab.showsHome) return
        Thumbnails.load(tab) {}
    }

    /**
     * [cover] shows [tab]'s picture on [colour] ([background]). Not in memory yet (read from disk as Swift
     * started, still on its way): it comes in when read, if [stillWanted] then.
     */
    fun show(cover: android.view.View, tab: Tab, colour: Int, stillWanted: () -> Boolean) {
        cover.background = background(tab, colour)
        if (tab.incognito || Thumbnails.cached(tab) != null) return
        Thumbnails.load(tab) { picture -> if (picture != null && stillWanted()) cover.background = background(tab, colour) }
    }

    /** [tab]'s picture at the top of [colour], or the colour alone when it has none in memory (incognito tabs never). */
    fun background(tab: Tab, colour: Int): Drawable {
        val picture = if (tab.incognito) null else Thumbnails.cached(tab)
        return if (picture == null || picture.isRecycled) ColorDrawable(colour) else OnColour(picture, colour)
    }

    /**
     * [picture] as the tab switcher's peek shows it (fit to the area, from its top left: across the
     * width on a phone held upright), on [colour].
     */
    private class OnColour(private val picture: Bitmap, colour: Int) : Drawable() {
        // 3.3.1: under the picture (it is the top of the page, a card's shape) the page goes on in the
        // colour of the picture's bottom edge, as a woken tab's does (TabSwipe): Swift's own colour
        // (black in a dark look) showed there under a white page until the page came: a flash.
        private val fill = Paint().apply { color = Thumbnails.bandColour(picture, colour) }
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val box = RectF()

        override fun draw(canvas: Canvas) {
            val b = bounds
            canvas.drawRect(b, fill)
            if (picture.isRecycled || picture.width <= 0 || picture.height <= 0) return
            val scale = minOf(b.width().toFloat() / picture.width, b.height().toFloat() / picture.height)
            box.set(b.left.toFloat(), b.top.toFloat(), b.left + picture.width * scale, b.top + picture.height * scale)
            canvas.drawBitmap(picture, null, box, paint)
        }

        override fun setAlpha(alpha: Int) {
            fill.alpha = alpha
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }
}

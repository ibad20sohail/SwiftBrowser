package com.swiftbrowser.ui

import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import com.swiftbrowser.core.L
import com.swiftbrowser.tabs.Tab
import com.swiftbrowser.tabs.Thumbnails
import kotlin.math.abs

/**
 * Swiping sideways on the toolbar switches to the next or previous tab, as in Chrome. The other
 * tab's picture (from the tab grid) slides in over the page with the finger: the page itself is
 * drawn by the engine in a separate surface, which can't be moved along cheaply. The picture stays
 * until the other tab's page has been drawn.
 */
class TabSwipe(
    private val host: Host,
    private val peek: View,
    private val peekImage: ImageView,
    private val peekTitle: TextView,
) {
    interface Host {
        /** Whether a swipe may start at this point of the screen (raw coordinates). */
        fun canSwipeTabs(rawX: Float, rawY: Float): Boolean

        /** The tab after or before the current one, in the tab grid's order. */
        fun neighbourTab(next: Boolean): Tab?

        fun switchToTab(tab: Tab)

        /** The colour behind a tab's picture. */
        fun backgroundOf(tab: Tab): Int

        /** 3.3.0: [then] once what [tab]'s page drew last is on the screen (the engine says it drew before it is). */
        fun whenOnScreen(tab: Tab, then: () -> Unit)
    }

    enum class Result {
        /** Not a tab swipe: the touch goes to the screen as usual. */
        PASS,

        /** A tab swipe starts with this event: the views under the finger must let go of the touch. */
        STARTED,
        CONSUMED,
    }

    private val config = ViewConfiguration.get(peek.context)
    private val slop = config.scaledTouchSlop
    private val flingVelocity = config.scaledMinimumFlingVelocity * 8f
    private var tracking = false
    private var dragging = false
    private var startX = 0f
    private var startY = 0f
    private var velocity: VelocityTracker? = null

    /** The tab whose picture is shown, and on which side it comes in from. */
    private var target: Tab? = null
    private var fromRight = false
    private val pictures = HashMap<Long, Bitmap?>()

    /** Switched to this tab; its picture stays until the page has been drawn. */
    private var switching: Tab? = null

    /** The tab had been put to sleep and loads its page again: wait until some of it is drawn. */
    private var needContent = false
    private val stopWaiting = Runnable {
        L.d("A woken tab's picture waited its longest")
        fadeOut()
    }

    /** 3.3.0: the waited-for page has drawn some of its content. */
    private var painted = false

    /** 3.3.0: its last picture is being let go of (asked of the screen once). */
    private var letting = false

    private val width: Float get() = (peek.parent as View).width.toFloat()

    fun onTouchEvent(ev: MotionEvent): Result {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = false
                tracking = switching == null && host.canSwipeTabs(ev.rawX, ev.rawY)
                if (tracking) {
                    startX = ev.rawX
                    startY = ev.rawY
                    velocity?.recycle()
                    velocity = VelocityTracker.obtain().also { it.addMovement(ev) }
                    loadPictures()
                }
                return Result.PASS
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return Result.PASS
                velocity?.addMovement(ev)
                val dx = ev.rawX - startX
                val dy = ev.rawY - startY
                if (dragging) {
                    move(dx)
                    return Result.CONSUMED
                }
                if (abs(dy) > slop && abs(dy) > abs(dx)) {
                    // Up or down: not a tab swipe.
                    stopTracking()
                    return Result.PASS
                }
                if (abs(dx) <= slop || abs(dx) < abs(dy) * 1.5f) return Result.PASS
                dragging = true
                // Count from where the swipe was recognised, so the picture doesn't jump in.
                startX += if (dx > 0) slop else -slop
                move(ev.rawX - startX)
                return Result.STARTED
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (dragging) return Result.CONSUMED
                stopTracking()
                return Result.PASS
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!tracking) return Result.PASS
                val wasDragging = dragging
                val v = velocity
                var vx = 0f
                if (v != null) {
                    v.addMovement(ev)
                    v.computeCurrentVelocity(1000)
                    vx = v.xVelocity
                }
                stopTracking()
                if (!wasDragging) return Result.PASS
                release(ev.rawX - startX, vx, ev.actionMasked == MotionEvent.ACTION_CANCEL)
                return Result.CONSUMED
            }
        }
        return if (dragging) Result.CONSUMED else Result.PASS
    }

    /**
     * [tab] was asleep and loads its page again: show its last picture meanwhile, as if it had
     * stayed open, until some of the page is drawn.
     */
    fun coverUntilDrawn(tab: Tab) {
        if (switching != null || tracking) {
            L.d("Tab ${tab.id}: no picture while its page loads again (another switch under way)")
            return
        }
        peek.animate().cancel()
        pictures.clear()
        switching = tab
        needContent = true
        painted = false
        letting = false
        target = tab
        Thumbnails.load(tab) { bmp ->
            if (switching !== tab) return@load
            if (bmp == null) {
                // Nothing to show: no cover at all is better than a plain one.
                L.d("Tab ${tab.id}: no picture to show while its page loads again")
                reset()
                switching = null
                return@load
            }
            pictures[tab.id] = bmp
            L.d("Tab ${tab.id}: its picture shows while its page loads again")
            showPicture(tab)
            peek.translationX = 0f
            peek.alpha = 1f
            peek.visibility = View.VISIBLE
        }
        peek.postDelayed(stopWaiting, WOKEN_MAX_MS)
    }

    /**
     * 3.0.9: [tab] is on screen now. The picture shown while another tab's page loads goes at once:
     * after closing a tab, the woken tab's stayed up to 3 seconds over a new tab opened meanwhile.
     */
    fun onTabShown(tab: Tab) {
        val waiting = switching ?: return
        if (waiting === tab) return
        peek.removeCallbacks(stopWaiting)
        switching = null
        peek.animate().cancel()
        reset()
    }

    /**
     * The engine has drawn [tab]'s page: its picture can go. 3.3.0: a page loaded again (woken)
     * keeps its picture until it has loaded (then it is back where it was scrolled to) and that is
     * on the screen: the picture went at its first paint, a dark empty page showed until the page
     * reached the screen, then its top, then the jump to where it was: the flash between tabs.
     */
    fun onPageDrawn(tab: Tab, contentful: Boolean) {
        if (switching !== tab || !(contentful || !needContent)) return
        painted = true
        L.d("Tab ${tab.id}: its page drew (loading: ${tab.loading})")
        if (needContent) letGo(tab) else fadeOut()
    }

    /** 3.3.0: the screen was touched while a woken tab's picture waits: the page under it is shown now. */
    fun onTouched() {
        if (switching != null && needContent && !tracking) {
            L.d("A woken tab's picture went for a touch")
            fadeOut()
        }
    }

    /** 3.3.0: [tab]'s page changed (it finished loading, say). */
    fun onTabUpdated(tab: Tab) {
        if (switching === tab && painted) letGo(tab)
    }

    private fun letGo(tab: Tab) {
        if (letting || tab.loading) return
        letting = true
        // The engine puts the page back where it was scrolled just after it has loaded: that first
        // (or a moment, for a page that was at its top).
        if (tab.pageY > 0f) {
            scrolledBack(tab)
            return
        }
        awaitingScroll = tab
        peek.postDelayed(scrollWaited, SCROLL_WAIT_MS)
    }

    /** 3.3.0: the woken tab whose page is waited for to be scrolled back to where it was. */
    private var awaitingScroll: Tab? = null
    private val scrollWaited = Runnable { awaitingScroll?.let { scrolledBack(it) } }

    /** 3.3.0: [tab]'s page scrolled (the engine putting it back where it was, after loading). */
    fun onPageScrolled(tab: Tab) {
        if (awaitingScroll === tab && tab.pageY > 0f) scrolledBack(tab)
    }

    private fun scrolledBack(tab: Tab) {
        L.d("Tab ${tab.id}: its page is back where it was (${tab.pageY.toInt()}), its picture goes")
        awaitingScroll = null
        peek.removeCallbacks(scrollWaited)
        host.whenOnScreen(tab) { if (switching === tab) fadeOut() }
    }

    private fun stopTracking() {
        tracking = false
        dragging = false
        velocity?.recycle()
        velocity = null
    }

    /** Pictures of both neighbours, so whichever way the finger goes, one is ready. */
    private fun loadPictures() {
        pictures.clear()
        for (next in booleanArrayOf(true, false)) {
            val tab = host.neighbourTab(next) ?: continue
            Thumbnails.load(tab) { bmp ->
                pictures[tab.id] = bmp
                if (target === tab) showPicture(tab)
            }
        }
    }

    private fun showPicture(tab: Tab) {
        val bmp = pictures[tab.id]
        // 3.3.1: under the picture (it is a card's shape, the top of the page), the page goes on in the
        // colour of the picture's bottom edge, as the tab grid's picture does: Swift's own background
        // (black in a dark look) showed there under a white page, then the page: a flash.
        peek.setBackgroundColor(if (bmp == null) host.backgroundOf(tab) else Thumbnails.bandColour(bmp, host.backgroundOf(tab)))
        peekImage.setImageBitmap(bmp)
        peekTitle.text = tab.displayTitle
        peekTitle.visibility = if (bmp == null) View.VISIBLE else View.GONE
    }


    /** Swiping left brings in the next tab from the right; swiping right, the previous one. */
    private fun move(dx: Float) {
        val next = dx < 0
        val tab = host.neighbourTab(next)
        if (tab !== target || next != fromRight) {
            target = tab
            fromRight = next
            if (tab != null) showPicture(tab)
        }
        if (tab == null) {
            peek.visibility = View.GONE
            return
        }
        val w = width
        peek.animate().cancel()
        peek.alpha = 1f
        peek.translationX = if (next) w + dx.coerceAtLeast(-w) else -w + dx.coerceAtMost(w)
        peek.visibility = View.VISIBLE
    }

    private fun release(dx: Float, vx: Float, cancelled: Boolean) {
        val tab = target
        if (tab == null) {
            reset()
            return
        }
        val w = width
        val towards = if (fromRight) -1f else 1f
        val flung = vx * towards > flingVelocity
        val switch = !cancelled && (dx * towards > w * 0.3f || (flung && dx * towards > slop))
        if (switch) {
            // 3.0.3: felt as the other tab is taken.
            Haptics.tick(peek)
            val remaining = abs(peek.translationX) / w
            peek.animate().translationX(0f)
                .setDuration((60 + 160 * remaining).toLong())
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    switching = tab
                    needContent = tab.session == null
                    painted = false
                    letting = false
                    host.switchToTab(tab)
                    // The home page is drawn by the app straight away; a page is drawn by the
                    // engine, which says so (onPageDrawn). Don't wait for it for ever.
                    if (tab.isHome) fadeOut() else peek.postDelayed(stopWaiting, if (needContent) WOKEN_MAX_MS else 1500)
                }
                .start()
        } else {
            peek.animate().translationX(if (fromRight) w else -w)
                .setDuration(150)
                .withEndAction { reset() }
                .start()
        }
    }

    private fun fadeOut() {
        peek.removeCallbacks(stopWaiting)
        peek.removeCallbacks(scrollWaited)
        awaitingScroll = null
        switching = null
        letting = false
        peek.animate().alpha(0f).setDuration(150).withEndAction { reset() }.start()
    }

    private companion object {
        /** 3.3.0: the most a woken tab's picture waits for its page (it was 3 s, for its first paint only). 3.3.1: 15 s (5 s was less than pages took on the Redmi; a touch shows the page at once). */
        const val WOKEN_MAX_MS = 15_000L

        /** 3.3.0: how long after its load a woken page that is at its top is given to be scrolled back (the engine mostly does it once the page is uncovered). */
        const val SCROLL_WAIT_MS = 300L

    }

    private fun reset() {
        peek.visibility = View.GONE
        peek.alpha = 1f
        peek.translationX = 0f
        peekImage.setImageDrawable(null)
        target = null
    }
}

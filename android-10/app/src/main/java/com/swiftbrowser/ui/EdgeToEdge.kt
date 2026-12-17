package com.swiftbrowser.ui

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.swiftbrowser.R
import java.util.WeakHashMap

/**
 * Swift for Android 10 (targetSdk 36): every screen is laid out behind Android's status and
 * navigation bars, as Android 15 and later insist on. Each screen's content gets back the room the
 * bars, the screen's cut-outs and the keyboard take, as padding, so it sits where it always did (the
 * keyboard's room as adjustResize gave it), on every Android version alike; and Swift paints that
 * room in the bars' colours itself ([statusColour], [navColour]): Android no longer paints them.
 *
 * Installed once per screen ([install], from [Looks.apply], before its views are made). The padding
 * goes on the window's outer content frame, which stays the parent of what setContentView brings.
 */
object EdgeToEdge {
    /**
     * A screen's bands, kept on its window's decor view (not in a map by screen: a map's value that
     * holds the screen's views keeps every closed screen in memory).
     */
    private class State {
        val bands = Bands()

        /** 3.2.8: see [overCutout]. */
        var overCutout = false
    }

    private fun state(a: Activity): State? = a.window?.peekDecorView()?.getTag(R.id.edge_to_edge) as? State

    /** Colours asked for before the screen was installed (Looks paints the bottom bar early). */
    private val pendingStatus = WeakHashMap<Activity, Int>()
    private val pendingNav = WeakHashMap<Activity, Int>()

    fun install(a: Activity) {
        if (state(a) != null) return
        val w = a.window
        WindowCompat.setDecorFitsSystemWindows(w, false)
        @Suppress("DEPRECATION")
        run {
            w.statusBarColor = Color.TRANSPARENT
            w.navigationBarColor = Color.TRANSPARENT
        }
        // Swift paints the bars' room: no scrim of Android's own over it.
        w.isNavigationBarContrastEnforced = false
        w.isStatusBarContrastEnforced = false
        val frame = w.decorView.findViewById<ViewGroup>(android.R.id.content) ?: return
        val s = State()
        w.decorView.setTag(R.id.edge_to_edge, s)
        pendingStatus.remove(a)?.let { s.bands.status = it }
        pendingNav.remove(a)?.let { s.bands.nav = it }
        frame.background = s.bands
        ViewCompat.setOnApplyWindowInsetsListener(frame) { v, insets ->
            val shown = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val bars = if (s.overCutout) shown else insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottom = maxOf(bars.bottom, ime.bottom)
            if (v.paddingLeft != bars.left || v.paddingTop != bars.top || v.paddingRight != bars.right || v.paddingBottom != bottom) {
                v.setPadding(bars.left, bars.top, bars.right, bottom)
            }
            s.bands.set(bars.left, bars.top, bars.right, bottom)
            // A side with only a cut-out there (the bars hidden: full screen, a video) is black, as
            // Android kept it before Android 15, not in the page's colour around the camera.
            s.bands.cutOnly(shown.left == 0, shown.top == 0, shown.right == 0, shown.bottom == 0 && ime.bottom == 0)
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(frame)
    }

    /**
     * 3.2.8: a page in full screen ([on]) has the whole screen, the strip beside the camera too: a
     * video turned sideways sat off the middle by half of it. Off again, the strip is kept free.
     */
    fun overCutout(a: Activity, on: Boolean) {
        val s = state(a) ?: return
        if (s.overCutout == on) return
        s.overCutout = on
        a.window.attributes = a.window.attributes.apply {
            layoutInDisplayCutoutMode = if (on) {
                android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            } else {
                android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            }
        }
        a.window.decorView.findViewById<ViewGroup>(android.R.id.content)?.let { ViewCompat.requestApplyInsets(it) }
    }

    /** The status bar's room in [colour] (it was Window.statusBarColor). */
    fun statusColour(a: Activity, colour: Int) {
        val s = state(a)
        if (s == null) {
            pendingStatus[a] = colour
            return
        }
        s.bands.status = colour
    }

    /** Android's bottom bar's room (and a side one, turned) in [colour] (it was Window.navigationBarColor). */
    fun navColour(a: Activity, colour: Int) {
        val s = state(a)
        if (s == null) {
            pendingNav[a] = colour
            return
        }
        s.bands.nav = colour
    }

    /** 3.2.1: the colour [a]'s bottom bar's room is painted in now (null: not a screen of Swift's own making). */
    fun navColour(a: Activity): Int? = state(a)?.bands?.nav

    /** Paints the bars' room around a screen: the status bar's at the top, Android's bottom (or side) bar's elsewhere. */
    private class Bands : Drawable() {
        private val paint = Paint()
        private var left = 0
        private var top = 0
        private var right = 0
        private var bottom = 0

        var status = Color.TRANSPARENT
            set(v) {
                if (field != v) {
                    field = v
                    invalidateSelf()
                }
            }
        var nav = Color.TRANSPARENT
            set(v) {
                if (field != v) {
                    field = v
                    invalidateSelf()
                }
            }

        /** The sides where only a cut-out is (no bar shown): painted black. */
        private var cut = 0

        fun set(l: Int, t: Int, r: Int, b: Int) {
            if (l == left && t == top && r == right && b == bottom) return
            left = l
            top = t
            right = r
            bottom = b
            invalidateSelf()
        }

        fun cutOnly(l: Boolean, t: Boolean, r: Boolean, b: Boolean) {
            val v = (if (l) 1 else 0) or (if (t) 2 else 0) or (if (r) 4 else 0) or (if (b) 8 else 0)
            if (v == cut) return
            cut = v
            invalidateSelf()
        }

        private fun colour(side: Int, c: Int) = if (cut and side != 0) Color.BLACK else c

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            if (top > 0) {
                paint.color = colour(2, status)
                canvas.drawRect(0f, 0f, w, top.toFloat(), paint)
            }
            if (bottom > 0) {
                paint.color = colour(8, nav)
                canvas.drawRect(0f, h - bottom, w, h, paint)
            }
            if (left > 0) {
                paint.color = colour(1, nav)
                canvas.drawRect(0f, top.toFloat(), left.toFloat(), h - bottom, paint)
            }
            if (right > 0) {
                paint.color = colour(4, nav)
                canvas.drawRect(w - right, top.toFloat(), w, h - bottom, paint)
            }
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}

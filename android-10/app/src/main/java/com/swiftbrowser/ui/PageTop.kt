package com.swiftbrowser.ui

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import com.swiftbrowser.R

/**
 * 3.2.5: "Back to the top" over a long web page: a small round button with an up arrow near the
 * bottom corner (over the address bar when that is at the bottom), once the page has been scrolled far
 * down and then a little back up (PageTopRules). A tap takes the page smoothly to its top. It goes
 * when the page is scrolled down or is near its top, after a while without scrolling, and whenever
 * it [allowed] it not (full screen, the new tab page, typing in the address bar, the tabs).
 * It looks as the new tab page's own button back to the top (HomeView).
 */
internal class PageTop(
    frame: FrameLayout,
    /** Whether it may show now. */
    private val allowed: () -> Boolean,
    /** How much of the address bar shows at the screen's bottom (pixels); 0 with the bar at the top. */
    private val barRoom: () -> Float,
    /** The page on screen. */
    private val session: () -> org.mozilla.geckoview.GeckoSession?,
) {
    /** Takes the page smoothly to its top, as the engine scrolls it (at most a moment). */
    private fun toTop() {
        try {
            session()?.panZoomController?.scrollTo(
                org.mozilla.geckoview.ScreenLength.zero(), org.mozilla.geckoview.ScreenLength.top(),
                org.mozilla.geckoview.PanZoomController.SCROLL_BEHAVIOR_SMOOTH,
            )
        } catch (e: Exception) {
            com.swiftbrowser.core.L.w("PageTop: couldn't scroll to the top", e)
        }
    }

    private val rules = PageTopRules()
    private val idle = Runnable { hide() }

    private val button = ImageView(frame.context).apply {
        setImageDrawable(Ui.icon(context, R.drawable.ic_up, Ui.accent(context)))
        setBackgroundResource(R.drawable.bg_ptr)
        Palette.paint(this)
        elevation = Ui.dpf(context, 4f)
        scaleType = ImageView.ScaleType.CENTER
        visibility = View.GONE
        contentDescription = "Back to the top"
        setOnClickListener {
            Haptics.tick(this)
            rules.sent()
            removeCallbacks(idle)
            Motion.pop(this, false)
            toTop()
        }
        Ui.pressable(this, Motion.PRESS_ICON)
    }

    init {
        frame.addView(button, FrameLayout.LayoutParams(Ui.dp(frame.context, 40), Ui.dp(frame.context, 40), Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = Ui.dp(frame.context, 16)
            bottomMargin = Ui.dp(frame.context, 20)
        })
    }

    /** The page on screen is now [y] screen pixels down, on a page box [screen] pixels tall; [byUser]: the user moved it. */
    fun scrolled(y: Float, screen: Float, byUser: Boolean) {
        val ruled = rules.scrolled(y, screen, byUser)
        val show = ruled && allowed()
        if (show) {
            button.translationY = -barRoom()
            button.removeCallbacks(idle)
            button.postDelayed(idle, PageTopRules.IDLE_MS)
        }
        Motion.pop(button, show)
    }

    /** Put away (typing, full screen, a while without scrolling); it comes back as the page is scrolled up again. */
    fun hide() {
        rules.hide()
        button.removeCallbacks(idle)
        Motion.pop(button, false)
    }

    /** A new page or another tab. */
    fun reset() {
        rules.reset()
        button.removeCallbacks(idle)
        Motion.pop(button, false)
    }

    /** Keeps clear of the address bar at the bottom as it slides in and out. */
    fun place() {
        if (button.visibility != View.VISIBLE) return
        button.translationY = -barRoom()
    }
}

package com.swiftbrowser.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.swiftbrowser.R
import kotlin.math.abs

/**
 * Short messages at the bottom of the screen (1.9), in place of Android's Snackbar and Toast: a
 * rounded pill in Swift's colours that rises in, can be swiped away sideways, and goes by itself.
 * When it offers an action (Undo), a thin line along its bottom shows how long that is possible.
 * One message at a time: a new one takes the place of the old.
 */
object Messages {
    private const val SHORT_MS = 2600L
    private const val ACTION_MS = 5000L
    private const val LONG_MS = 8000L

    /** The main thread's (a pill's own View.getHandler() is null once its screen is gone). */
    private val mainHandler = Handler(Looper.getMainLooper())
    private var current: Pill? = null

    /**
     * 3.0.12: Android 13 and later show their own "Copied" whenever something goes on the clipboard,
     * so Swift's would be a second one: Swift says it only on older Androids.
     */
    val saysCopied: Boolean get() = android.os.Build.VERSION.SDK_INT < 33

    /** 3.0.12: a message waiting for the next screen (see [later]). */
    private class Waiting(
        val text: CharSequence,
        val action: String?,
        val at: Long,
        val onDismiss: (() -> Unit)?,
        val onAction: ((Activity) -> Unit)?,
    )

    private var waiting: Waiting? = null

    /**
     * 3.0.12: a message for the screen that comes up next, for a screen that closes itself (a
     * playlist deleted from its own screen offers its Undo where you land). [onAction] gets that screen.
     * Not shown if no screen comes up within a few seconds ([onDismiss] then runs).
     */
    fun later(text: CharSequence, action: String? = null, onDismiss: (() -> Unit)? = null, onAction: ((Activity) -> Unit)? = null) {
        waiting = Waiting(text, action, android.os.SystemClock.uptimeMillis(), onDismiss, onAction)
    }

    /** Called as each of Swift's screens comes up (SwiftApp): a [later] message shows there. */
    fun showWaiting(activity: Activity) {
        val w = waiting ?: return
        waiting = null
        if (android.os.SystemClock.uptimeMillis() - w.at > LATER_MS) {
            w.onDismiss?.invoke()
            return
        }
        val act = w.onAction
        show(activity, w.text, w.action, onDismiss = w.onDismiss, onAction = act?.let { f -> { f(activity) } })
    }

    private const val LATER_MS = 3000L

    /** 3.2.8: the screen with a video in full screen: nothing covers it (see [setQuiet]). */
    private var quiet: java.lang.ref.WeakReference<Activity>? = null

    /** 3.2.8: how old a message without a button may be to still be worth showing after the video. */
    private const val STALE_MS = 30_000L

    /**
     * 3.2.8: a video has [activity]'s whole screen ([on]), or no longer: no message covers it. One on
     * its way goes, one that stays (an update downloading) is hidden, and what comes meanwhile waits
     * until the video leaves full screen; only news that is old by then is dropped. [bottomOffset]:
     * as in [show], for the message that shows then.
     */
    fun setQuiet(activity: Activity, on: Boolean, bottomOffset: Int = 0) {
        val pill = current?.takeIf { it.context === activity }
        if (on) {
            quiet = java.lang.ref.WeakReference(activity)
            if (pill != null && !pill.held) if (pill.stays) pill.hold() else pill.dismiss(quick = true)
        } else if (quiet?.get() === activity) {
            quiet = null
            if (pill != null && pill.held) pill.release(Ui.dp(activity, Ui.MARGIN) + bottomOffset)
        }
    }

    /** A message that stays until it is dismissed, and can change its text and progress. */
    class Handle internal constructor(private val pill: Pill) {
        fun setText(text: CharSequence) {
            pill.text.text = text
        }

        /** 0..1 fills the line at the bottom; null hides it. */
        fun setProgress(fraction: Float?) = pill.setProgress(fraction)
        fun dismiss() = pill.dismiss()
        val isShowing: Boolean get() = pill.parent != null && !pill.leaving
    }

    /**
     * Shows [text] at the bottom of [activity]. [action] (such as "Undo") runs [onAction] when tapped.
     * [bottomOffset] lifts it above a bar at the bottom of the screen (px). [onDismiss] (3.0) runs
     * once when the message is gone, however it went (after its action too, or at once when it can't
     * be shown): what waits for an Undo is done then, not after a fixed time. [urgent] (3.2.8): also
     * over a video in full screen (its page stopped answering).
     */
    fun show(
        activity: Activity,
        text: CharSequence,
        action: String? = null,
        icon: Int? = null,
        long: Boolean = false,
        bottomOffset: Int = 0,
        onDismiss: (() -> Unit)? = null,
        urgent: Boolean = false,
        onAction: (() -> Unit)? = null,
    ) {
        // Long texts stay longer (2.6): about as long as they take to read.
        val reading = 1500L + text.length * 45L
        val base = when {
            long -> LONG_MS
            action != null -> maxOf(ACTION_MS, reading).coerceAtMost(LONG_MS)
            else -> maxOf(SHORT_MS, reading).coerceAtMost(LONG_MS)
        }
        // Swift for Android 10: longer when the phone asks for more "Time to take action" (Accessibility).
        val am = activity.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        val flags = android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT or
            (if (icon != null) android.view.accessibility.AccessibilityManager.FLAG_CONTENT_ICONS else 0) or
            (if (action != null) android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS else 0)
        val duration = am?.getRecommendedTimeoutMillis(base.toInt(), flags)?.toLong()?.coerceAtLeast(base) ?: base
        if (present(activity, text, action, icon, duration, bottomOffset, onAction, onDismiss, urgent) == null) onDismiss?.invoke()
    }

    /** A message that stays (an update downloading): change it through the handle, dismiss when done. */
    fun sticky(activity: Activity, text: CharSequence, action: String? = null, bottomOffset: Int = 0, onAction: (() -> Unit)? = null): Handle? =
        present(activity, text, action, null, 0L, bottomOffset, onAction)?.let { Handle(it) }

    /** Takes away the message on screen, if any. */
    fun dismiss() {
        current?.dismiss()
    }

    private fun present(
        activity: Activity,
        text: CharSequence,
        action: String?,
        icon: Int?,
        duration: Long,
        bottomOffset: Int,
        onAction: (() -> Unit)?,
        onDismiss: (() -> Unit)? = null,
        urgent: Boolean = false,
    ): Pill? {
        // 3.2.1: nor over the video in picture-in-picture's small window.
        if (activity.isFinishing || PictureInPicture.showsPageOnly(activity)) return null
        val host = activity.findViewById<FrameLayout>(android.R.id.content) ?: return null
        current?.let { old ->
            if (old.context === activity && !old.held) old.dismiss(quick = true) else old.removeNow()
        }
        val pill = Pill(activity, text, action, icon, duration, onAction, onDismiss)
        current = pill
        val m = Ui.dp(activity, Ui.MARGIN)
        host.addView(pill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
            setMargins(m, 0, m, m + bottomOffset)
        })
        if (!urgent && quiet?.get() === activity) {
            pill.hold()
            return pill
        }
        pill.enter()
        pill.announceForAccessibility(text)
        return pill
    }

    /**
     * 3.0.3: a screen that is black whatever the mode (the picture viewer, the player over a video)
     * says so, and its messages take the dark colours there.
     */
    interface DarkScreen {
        val darkMessages: Boolean
    }

    /**
     * 3.0.3: the message's colours from Swift's own (the mode's, your chosen ones included). 3.2.3: in
     * reversed colours, as Chrome's snackbars (Material 3's inverse surface): a dark message in the
     * light look and a light one in the dark look, the action in the other look's accent. It was the
     * page's own surface, grey on grey, easy to miss.
     */
    private class Colours(val bg: Int, val fg: Int, val accent: Int)

    private fun colours(ctx: Context): Colours {
        val night = Palette.isNight(ctx) || (ctx as? DarkScreen)?.darkMessages == true
        return Colours(
            Palette.colorFor(ctx, night, R.color.message_bg),
            Palette.colorFor(ctx, night, R.color.message_text),
            Palette.colorFor(ctx, night, R.color.message_action),
        )
    }

    @SuppressLint("ViewConstructor")
    internal class Pill(
        ctx: Context,
        message: CharSequence,
        action: String?,
        icon: Int?,
        private val duration: Long,
        onAction: (() -> Unit)?,
        private var onDismiss: (() -> Unit)?,
    ) : FrameLayout(ctx) {
        val text: TextView
        private val line: View
        var leaving = false
            private set
        private val timeout = Runnable { dismiss() }
        private var downX = 0f
        private var dragging = false
        private var timeLeft = duration
        private var startedAt = 0L

        /** 3.2.8: it stays until it is taken away (no time limit). */
        val stays: Boolean get() = duration <= 0

        /** 3.2.8: out of sight while a video has the whole screen (see [setQuiet]), and since when. */
        var held = false
            private set
        private var heldAt = 0L
        private val hasAction = action != null

        init {
            val c = colours(ctx)
            val fg = c.fg
            val accent = c.accent
            background = Ui.shape(ctx, c.bg, Ui.R_MEDIUM)
            elevation = Ui.dpf(ctx, 6f)
            clipToOutline = true
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = Ui.dp(ctx, 52)
                setPadding(Ui.dp(ctx, if (icon != null) 14 else 18), Ui.dp(ctx, 8), Ui.dp(ctx, if (action != null) 6 else 18), Ui.dp(ctx, 8))
            }
            if (icon != null) {
                row.addView(ImageView(ctx).apply {
                    setImageDrawable(Ui.icon(ctx, icon, fg))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(Ui.dp(ctx, 20), Ui.dp(ctx, 20)).apply { marginEnd = Ui.dp(ctx, 12) })
            }
            // 3.2.4: twice the lines with large text, so a message isn't cut short (LargeText).
            text = Ui.text(ctx, Ui.Type.BODY, message, fg, lines = LargeText.lines(ctx, 3))
            row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (action != null) {
                // 3.0: 48 dp to tap (it was 40), reaching into the pill's own padding so the pill keeps
                // its height; the touch highlight is drawn 40 dp high as before.
                val reach = Ui.dp(ctx, 4)
                row.addView(TextView(ctx).apply {
                    this.text = action
                    Ui.style(this, Ui.Type.LABEL, accent)
                    gravity = Gravity.CENTER
                    minWidth = Ui.dp(ctx, 64)
                    minHeight = Ui.dp(ctx, 48)
                    setPadding(Ui.dp(ctx, 14), 0, Ui.dp(ctx, 14), 0)
                    background = android.graphics.drawable.InsetDrawable(Ui.ripple(ctx, null, 20), 0, reach, 0, reach)
                    setOnClickListener {
                        onAction?.invoke()
                        dismiss()
                    }
                    // 3.0.3: springs when pressed.
                    Ui.pressable(this, Motion.PRESS_BUTTON)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = Ui.dp(ctx, 4)
                    topMargin = -reach
                    bottomMargin = -reach
                })
            }
            addView(row)
            line = View(ctx).apply {
                setBackgroundColor(accent)
                pivotX = 0f
                visibility = if (action != null && duration > 0) View.VISIBLE else View.GONE
            }
            // 3.2.3: 2 dp (it was 3): a quiet timer, not a bar.
            addView(line, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 2), Gravity.BOTTOM))
        }

        fun setProgress(fraction: Float?) {
            if (fraction == null) {
                line.visibility = View.GONE
                return
            }
            line.visibility = View.VISIBLE
            line.animate().cancel()
            line.scaleX = fraction.coerceIn(0f, 1f)
        }

        fun enter() {
            alpha = 0f
            translationY = Ui.dpf(context, 40f)
            scaleX = 0.96f
            scaleY = 0.96f
            // 3.0.4: it rises on a spring, settling with a touch of bounce.
            animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(Motion.NORMAL).setInterpolator(Motion.enter).start()
            Motion.spring(this, androidx.dynamicanimation.animation.SpringAnimation.TRANSLATION_Y, 0f, stiffness = 500f, bounce = true)
            startTimer(duration)
        }

        /** 3.2.8: not seen, its time standing still, until [release]. */
        fun hold() {
            held = true
            heldAt = android.os.SystemClock.uptimeMillis()
            mainHandler.removeCallbacks(timeout)
            line.animate().cancel()
            visibility = View.GONE
        }

        /** 3.2.8: the video left full screen: it comes up now, with its whole time, [bottom] above the edge. */
        fun release(bottom: Int) {
            held = false
            if (!stays && !hasAction && android.os.SystemClock.uptimeMillis() - heldAt > STALE_MS) {
                removeNow()
                return
            }
            (layoutParams as? MarginLayoutParams)?.let {
                it.bottomMargin = bottom
                layoutParams = it
            }
            visibility = View.VISIBLE
            enter()
            announceForAccessibility(text.text)
        }

        private fun startTimer(ms: Long) {
            if (duration <= 0) return
            timeLeft = ms
            startedAt = System.currentTimeMillis()
            mainHandler.removeCallbacks(timeout)
            mainHandler.postDelayed(timeout, ms)
            if (line.visibility == View.VISIBLE) {
                line.animate().scaleX(0f).setDuration(ms).setInterpolator(null).start()
            }
        }

        private fun pauseTimer() {
            if (duration <= 0) return
            mainHandler.removeCallbacks(timeout)
            line.animate().cancel()
            timeLeft = (timeLeft - (System.currentTimeMillis() - startedAt)).coerceAtLeast(1200)
        }

        fun dismiss(quick: Boolean = false, toSide: Float = 0f) {
            if (leaving) return
            leaving = true
            mainHandler.removeCallbacks(timeout)
            if (current === this) current = null
            gone()
            Motion.stopSprings(this)
            val a = animate().alpha(0f).setDuration(if (quick) 120 else Motion.NORMAL).setInterpolator(Motion.exit)
            if (toSide != 0f) a.translationX(toSide) else a.translationY(Ui.dpf(context, if (quick) 12f else 24f))
            a.withEndAction { removeNow() }.start()
        }

        fun removeNow() {
            mainHandler.removeCallbacks(timeout)
            if (current === this) current = null
            gone()
            (parent as? ViewGroup)?.removeView(this)
        }

        /** The message is going: what waited for it is told, once. */
        private fun gone() {
            val f = onDismiss ?: return
            onDismiss = null
            f()
        }

        override fun onDetachedFromWindow() {
            // 3.0: its screen closed (or was made again) with it on: nothing keeps that screen in
            // memory any more (a message that stays never timed out), and an Undo can't come now.
            mainHandler.removeCallbacks(timeout)
            if (current === this) current = null
            gone()
            super.onDetachedFromWindow()
        }

        // Swiping sideways takes it away; holding it keeps it on screen.
        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    dragging = false
                    pauseTimer()
                }
                MotionEvent.ACTION_MOVE -> if (abs(ev.rawX - downX) > Ui.dp(context, 8)) {
                    dragging = true
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!dragging) startTimer(timeLeft)
            }
            return false
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    pauseTimer()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    translationX = dx
                    alpha = (1f - abs(dx) / width).coerceIn(0.2f, 1f)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dx = ev.rawX - downX
                    if (abs(dx) > width * 0.3f) {
                        dismiss(toSide = if (dx > 0) width.toFloat() else -width.toFloat())
                    } else {
                        animate().translationX(0f).alpha(1f).setDuration(Motion.SHORT).setInterpolator(Motion.standard).start()
                        startTimer(timeLeft)
                    }
                    dragging = false
                }
            }
            return true
        }
    }
}

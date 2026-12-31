package com.swiftbrowser.ui

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.ViewCompat
import android.widget.Switch
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp

/**
 * 3.2.1: Material 3's switch in numbers (dp), as Chrome 158 draws it: the track, the thumb when off,
 * on and pressed, and how far the thumb travels. Plain numbers, so they are tested on the PC
 * (SwitchShapeTest); [SlimSwitch] draws from them.
 */
internal object SwitchShape {
    /** The track, fully round, and its place in a row. */
    const val WIDTH = 52f
    const val HEIGHT = 32f

    /** The border of the track while off. */
    const val OUTLINE = 2f

    /** The thumb: small while off, bigger while on, bigger still while the row is pressed. */
    const val THUMB_OFF = 16f
    const val THUMB_ON = 24f
    const val THUMB_PRESSED = 28f

    /**
     * Chrome draws the switch at four fifths of Material's size, in the middle of a place of the full
     * size: measured on the phone, its track is 41.6 x 25.6 dp, 21 dp from the card's edge (16 dp
     * and a tenth of 52), its thumb 12.8 dp off and 19.2 dp on. 1 would be Material's own size.
     */
    const val SCALE = 0.8f

    /** How big the thumb is, [position] of the way from off (0) to on (1), [press] of the way to pressed. */
    fun thumb(position: Float, press: Float): Float {
        val rest = THUMB_OFF + (THUMB_ON - THUMB_OFF) * position
        return rest + (THUMB_PRESSED - rest) * press
    }

    /** Where the thumb's middle is from the track's start: half the track's height from either end. */
    fun thumbCentre(position: Float): Float = HEIGHT / 2f + (WIDTH - HEIGHT) * position
}

/**
 * Swift's on/off switch. 3.2.1: Material 3's, as Chrome has it ([SwitchShape]): a round track with
 * a border and a small grey thumb while off, the accent with a bigger thumb while on; the thumb
 * slides and grows when it changes, and grows a little more while its row is pressed. The row it
 * sits in handles taps; this only draws. Its place is always Material's 52 x 32 dp.
 */
class SlimSwitch(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val trackOff = Palette.color(context, R.color.surface_alt)

    // 3.2.1: the border and the thumb while off: Material's "outline", as in Chrome, in both looks.
    // Swift's own outline colour is that only in the dark look; in the light one it is the fainter
    // grey of hairlines, in which an off switch could hardly be seen.
    private val inkOff = Palette.color(context, R.color.m3_outline)
    private val trackOn = Palette.color(context, Looks.accent.primary)
    private val thumbOn = Palette.color(context, Looks.accent.onPrimary)
    private var position = 0f
    private var animator: ValueAnimator? = null

    /** 3.2.1: 0 at rest, 1 while the row is pressed (the thumb grows). */
    private var press = 0f
    private var rowPressed = false
    private var pressAnimator: ValueAnimator? = null

    var isChecked = false
        private set

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // 3.2.1: the row takes the touch; its pressed state comes here too, for the thumb.
        isDuplicateParentStateEnabled = true
    }

    /** 3.2.1: Material's 52 x 32 dp whatever its place says (screens made before give it 46 dp). */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(atLeast(SwitchShape.WIDTH, widthMeasureSpec), atLeast(SwitchShape.HEIGHT, heightMeasureSpec))
    }

    private fun atLeast(dp: Float, spec: Int): Int {
        val wanted = (dp * density + 0.5f).toInt()
        return if (MeasureSpec.getMode(spec) == MeasureSpec.EXACTLY) maxOf(wanted, MeasureSpec.getSize(spec)) else wanted
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        val now = drawableState.contains(android.R.attr.state_pressed)
        if (now == rowPressed) return
        rowPressed = now
        pressAnimator?.cancel()
        pressAnimator = ValueAnimator.ofFloat(press, if (now) 1f else 0f).apply {
            duration = if (now) Motion.PRESS_DOWN else Motion.PRESS_UP
            interpolator = Motion.standard
            addUpdateListener {
                press = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        // Left the screen on its way: it is simply where it was going.
        animator?.takeIf { it.isRunning }?.end()
        animator = null
        pressAnimator?.takeIf { it.isRunning }?.end()
        pressAnimator = null
        super.onDetachedFromWindow()
    }

    fun setChecked(on: Boolean, animate: Boolean) {
        // 3.0.3: already sliding there (a row refreshes itself right after a tap): the slide goes on.
        // Before, the refresh cancelled it and the thumb jumped, so Settings' switches never slid.
        if (on == isChecked && animator != null) return
        if (on == isChecked && animator == null) {
            position = if (on) 1f else 0f
            invalidate()
            return
        }
        isChecked = on
        animator?.cancel()
        animator = null
        val target = if (on) 1f else 0f
        if (!animate) {
            position = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(position, target).apply {
            duration = Motion.SHORT
            interpolator = Motion.standard
            addUpdateListener {
                position = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        // One dp of Material's switch, as drawn here (see SwitchShape.SCALE).
        val unit = density * SwitchShape.SCALE
        val w = SwitchShape.WIDTH * unit
        val h = SwitchShape.HEIGHT * unit
        val left = (width - w) / 2f
        val top = (height - h) / 2f
        rect.set(left, top, left + w, top + h)
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.blendARGB(trackOff, trackOn, position)
        canvas.drawRoundRect(rect, h / 2, h / 2, paint)
        if (position < 1f) {
            // The border, inside the track's edge; it goes as the track fills with the accent.
            val stroke = SwitchShape.OUTLINE * unit
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = stroke
            paint.color = ColorUtils.setAlphaComponent(inkOff, ((1f - position) * 255).toInt())
            rect.inset(stroke / 2, stroke / 2)
            canvas.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.blendARGB(inkOff, thumbOn, position)
        // On is at the end of the row: on the left where text runs right to left.
        val along = SwitchShape.thumbCentre(position) * unit
        val cx = if (layoutDirection == LAYOUT_DIRECTION_RTL) left + w - along else left + along
        canvas.drawCircle(cx, top + h / 2, SwitchShape.thumb(position, press) * unit / 2, paint)
    }
}

/** Describes a settings row holding a [SlimSwitch] as a switch to screen readers. */
class SwitchRowAccessibility(private val switch: SlimSwitch) : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.className = Switch::class.java.name
        info.isCheckable = true
        info.isChecked = switch.isChecked
    }
}

/** Full screen (Settings → Look & screen): the phone's bars are hidden on every Swift screen. */
object SystemBars {
    /**
     * The keyboard (and on Android 7 some dialogs) brings the bars back for good; they go again a
     * moment after it has gone, as long as [wanted] says so. 3.0.1: about a second after (it was 2.5,
     * long enough to look like full screen had been lost); never while the keyboard is up.
     */
    fun keepHidden(a: Activity, wanted: () -> Boolean = { true }) {
        val decor = a.window.decorView
        // 3.0.3: hidden at once, as the screen is made (every screen calls this in onCreate). Before,
        // only once its window had focus, after Android had shown it with the bars, so they showed
        // for a moment as Settings or Files opened.
        if (SwiftApp.prefs.fullScreen && wanted()) apply(a)
        val check = object : Runnable {
            /** The keyboard was up at the last look. */
            private var typing = false

            override fun run() {
                if (!SwiftApp.prefs.fullScreen || a.isFinishing || !a.hasWindowFocus() || !wanted()) return
                if (ViewCompat.getRootWindowInsets(decor)?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
                    // 3.0.12: looked at often while typing, so the bars go as soon as the keyboard has
                    // (they stayed up to 2 s after it, then the screen moved).
                    typing = true
                    decor.postDelayed(this, TYPING_RECHECK_MS)
                    return
                }
                if (typing) {
                    // The keyboard has just gone: a moment for it to slide away first.
                    typing = false
                    decor.postDelayed(this, KEYBOARD_GONE_MS)
                    return
                }
                apply(a)
            }
        }
        @Suppress("DEPRECATION")
        decor.setOnSystemUiVisibilityChangeListener { visibility ->
            if (SwiftApp.prefs.fullScreen && visibility and View.SYSTEM_UI_FLAG_FULLSCREEN == 0) {
                decor.removeCallbacks(check)
                decor.postDelayed(check, RECHECK_MS)
            }
        }
        glide(a, wanted)
    }

    /**
     * 3.0.11: when the bars come back in full screen (the keyboard, a dialog) the screen makes room
     * under the status bar, and when they go it takes that room again: before, it jumped there in one
     * frame. Now it is drawn where it was and glides to its new place. Only where it is drawn moves
     * (nothing is laid out again on the way), so a page under it costs nothing more. Not for a turn of
     * the phone (the width changes), nor with [allowed] false (a full-screen video has its own fade).
     */
    private fun glide(a: Activity, allowed: () -> Boolean) {
        val content = a.findViewById<View>(android.R.id.content) ?: return
        val at = IntArray(2)
        var lastTop = Int.MIN_VALUE
        var lastWidth = 0
        // Its own animator: the screen's other motion (a fade of its colours) is left alone.
        var slide: android.animation.ValueAnimator? = null
        content.viewTreeObserver.addOnPreDrawListener {
            content.getLocationOnScreen(at)
            // Its place as laid out, without a glide on the way there.
            val top = at[1] - Math.round(content.translationY)
            val moved = top - lastTop
            if (lastTop != Int.MIN_VALUE && moved != 0 && content.width == lastWidth && Math.abs(moved) <= Ui.dp(a, GLIDE_MAX_DP) &&
                SwiftApp.prefs.fullScreen && allowed() && Motion.enabled(a)
            ) {
                slide?.cancel()
                val from = content.translationY - moved
                content.translationY = from
                slide = android.animation.ValueAnimator.ofFloat(from, 0f).apply {
                    duration = Motion.NORMAL
                    interpolator = Motion.standard
                    addUpdateListener { content.translationY = it.animatedValue as Float }
                    start()
                }
            }
            lastTop = top
            lastWidth = content.width
            true
        }
    }

    /** How soon the bars go again once nothing needs them (a dialog brought them back, say). */
    private const val RECHECK_MS = 900L

    /** 3.0.12: how often the keyboard is looked at while it is up, and how long after it went the bars go. */
    private const val TYPING_RECHECK_MS = 150L
    private const val KEYBOARD_GONE_MS = 200L

    /** 3.0.11: the most the screen glides when the bars come or go (the status bar's height and some); more is something else. */
    private const val GLIDE_MAX_DP = 80

    fun apply(a: Activity) {
        val c = WindowCompat.getInsetsController(a.window, a.window.decorView)
        if (SwiftApp.prefs.fullScreen) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/**
 * Pop-ups that keep full screen. On Android 7 every new window (a dialog, a menu, a bottom sheet)
 * brings the status and navigation bars back while it is open, unless it is shown without focus,
 * given the screen's full-screen flags, and only then focused.
 */
object Immersive {
    @Suppress("DEPRECATION")
    fun show(d: android.app.Dialog) {
        val window = d.window
        val activity = activityOf(d.context)
        val flags = activity?.window?.decorView?.systemUiVisibility ?: 0
        // 3.2.1: while it is open over the browser, leaving Swift doesn't take a video into the small window.
        PictureInPicture.watch(d, activity)
        // A dialog with a text field takes its keyboard with it (otherwise it stays up over the page).
        window?.decorView?.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}

            override fun onViewDetachedFromWindow(v: View) {
                if (!hasTextField(v)) return
                // The screen behind takes the keyboard over once it has the focus back; close it then.
                val decor = activity?.window?.decorView ?: return
                val imm = v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                decor.viewTreeObserver.addOnWindowFocusChangeListener(object : android.view.ViewTreeObserver.OnWindowFocusChangeListener {
                    override fun onWindowFocusChanged(hasFocus: Boolean) {
                        if (!hasFocus) return
                        decor.viewTreeObserver.removeOnWindowFocusChangeListener(this)
                        decor.post { imm.hideSoftInputFromWindow(decor.windowToken, 0) }
                    }
                })
            }
        })
        // 3.2.6: Android 11 and newer don't keep the old flag when the bars are hidden the new way
        // (FullScreen.apply), so every sheet brought the status bar back there: ask the screen itself too.
        val barsHidden = flags and View.SYSTEM_UI_FLAG_FULLSCREEN != 0 ||
            activity?.window?.decorView?.let { ViewCompat.getRootWindowInsets(it) }?.isVisible(WindowInsetsCompat.Type.statusBars()) == false
        if (window == null || !barsHidden) {
            d.show()
            paintColors(d)
            // 3.2.1: one that opens over a locked screen waits under the lock's cover (AppLock).
            AppLock.onDialog(activity, d)
            return
        }
        window.setFlags(
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        )
        d.show()
        // A sheet reaches down to the screen's edge, where the hidden navigation bar would be.
        val sheet = d is com.google.android.material.bottomsheet.BottomSheetDialog
        if (sheet) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        val layout = if (sheet) View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN else 0
        window.decorView.systemUiVisibility = flags or layout or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        // ... and the new way, as the screen behind hides them.
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        paintColors(d)
        AppLock.onDialog(activity, d)
    }

    /** The chosen colours (2.3): a sheet's background, a dialog's buttons and list ticks. */
    private fun paintColors(d: android.app.Dialog) {
        if (d is com.google.android.material.bottomsheet.BottomSheetDialog) Palette.paintSheet(d)
        Palette.paintDialog(d)
    }

    private fun hasTextField(v: View): Boolean = v is android.widget.EditText ||
        (v is android.view.ViewGroup && (0 until v.childCount).any { hasTextField(v.getChildAt(it)) })

    private fun activityOf(ctx: Context): Activity? {
        var c: Context? = ctx
        while (c is android.content.ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }
}

fun android.app.Dialog.showImmersive() = Immersive.show(this)

fun com.google.android.material.dialog.MaterialAlertDialogBuilder.showImmersive(): androidx.appcompat.app.AlertDialog =
    setBackground(Palette.dialogBackground(context)).create().also { Immersive.show(it) }

/** Fills its box with the picture's top part (a page's top), cut to width, instead of its middle. */
class TopCropImageView @JvmOverloads constructor(
    context: Context, attrs: android.util.AttributeSet? = null,
) : android.widget.ImageView(context, attrs) {
    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setFrame(l: Int, t: Int, r: Int, b: Int): Boolean {
        val changed = super.setFrame(l, t, r, b)
        fit()
        return changed
    }

    override fun setImageDrawable(drawable: android.graphics.drawable.Drawable?) {
        super.setImageDrawable(drawable)
        fit()
    }

    private fun fit() {
        val d = drawable ?: return
        val w = width - paddingLeft - paddingRight
        val dw = d.intrinsicWidth
        if (w <= 0 || dw <= 0) return
        val h = height - paddingTop - paddingBottom
        val scale = maxOf(w.toFloat() / dw, if (d.intrinsicHeight > 0) h.toFloat() / d.intrinsicHeight else 0f)
        imageMatrix = android.graphics.Matrix().apply {
            setScale(scale, scale)
            postTranslate((w - dw * scale) / 2f, 0f)
        }
    }
}

/**
 * 3.0.12: predictive back (Android 14 and later show where a back swipe leads while the finger
 * moves: the screen below, or the home screen). Android can only show that when no Back of Swift's
 * own is waiting, so a screen's own Back ([callback]) is on only while [hasOwn] says it has something
 * of its own to close or step back through; otherwise Android leaves the screen itself, with that
 * preview. Looked at before each frame (a few cheap checks), so it is right whenever the screen
 * changes. Below Android 13 nothing changes: the callback stays on, as it always was.
 */
object PredictiveBack {
    fun follow(a: Activity, callback: androidx.activity.OnBackPressedCallback, hasOwn: () -> Boolean) {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        a.window.decorView.viewTreeObserver.addOnPreDrawListener {
            val own = hasOwn()
            if (callback.isEnabled != own) callback.isEnabled = own
            true
        }
    }
}

/**
 * 3.0.12: what sits at the bottom of a screen rides with the keyboard instead of jumping. When [root]
 * gets shorter or taller (the keyboard opening or closing, Android's bars coming back in full screen),
 * [shift] is given how far its bottom moved, eased back to 0 over the next moments, to add to the
 * place of whatever is at the bottom (the address bar, the find bar): it is drawn where it was and
 * glides to where it now belongs. Only where it is drawn changes (nothing is laid out again). Not for a
 * turn of the phone (the width changes) nor with Android's animations off. SystemBars.glide does the
 * same for the top of the screen.
 */
class BottomGlide(private val root: View, private val shift: (Float) -> Unit) {
    private var lastHeight = 0
    private var lastWidth = 0
    private var slide: ValueAnimator? = null

    /** How far from its place the bottom is drawn now (0 when settled). */
    var offset = 0f
        private set

    init {
        root.viewTreeObserver.addOnPreDrawListener {
            val h = root.height
            val w = root.width
            val moved = h - lastHeight
            if (lastHeight != 0 && moved != 0 && w == lastWidth && Motion.enabled(root.context)) {
                slide?.cancel()
                // Taller (the keyboard went): the bottom moved down, so it is drawn that much higher.
                val from = offset - moved
                set(from)
                slide = ValueAnimator.ofFloat(from, 0f).apply {
                    duration = Motion.NORMAL
                    interpolator = Motion.standard
                    addUpdateListener { set(it.animatedValue as Float) }
                    start()
                }
            }
            lastHeight = h
            lastWidth = w
            true
        }
    }

    private fun set(y: Float) {
        offset = y
        shift(y)
    }
}

/** The light vibration (Settings → Look & screen → Light vibration), whatever the phone's touch-vibration setting. */
/**
 * 3.0.3: a thin ring around a toolbar button (the menu's) while downloads run: filled as far as they
 * have come, or a short arc that moves on at each update when their size isn't known. Drawn as a
 * foreground, so the button stays as it is; nothing is drawn once [fraction] is null.
 */
class ProgressRing(ctx: Context) : android.graphics.drawable.Drawable() {
    // 3.4.0: slimmer (it was 2.5).
    private val stroke = 1.75f * ctx.resources.displayMetrics.density
    private val inset = 5f * ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
    }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
    }
    private val box = RectF()

    /** 0..1 as far as known, -1 for "running, size unknown", null for nothing running. */
    var fraction: Float? = null
        set(v) {
            if (v == -1f) spin = (spin + 40f) % 360f
            if (field == v && v != -1f) return
            val old = field
            field = v
            slide?.cancel()
            slide = null
            // From one known amount to another it slides, instead of jumping at each update.
            if (v != null && v >= 0f && old != null && old >= 0f) {
                slide = ValueAnimator.ofFloat(drawn, v).apply {
                    duration = Motion.SHORT
                    interpolator = Motion.standard
                    addUpdateListener {
                        drawn = it.animatedValue as Float
                        invalidateSelf()
                    }
                    start()
                }
            } else {
                drawn = v ?: 0f
                invalidateSelf()
            }
        }
    private var spin = 0f
    private var drawn = 0f
    private var slide: ValueAnimator? = null

    fun setColour(colour: Int) {
        paint.color = colour
        track.color = ColorUtils.setAlphaComponent(colour, 56)
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val f = fraction ?: return
        val b = bounds
        val side = minOf(b.width(), b.height()) - 2 * inset
        if (side <= 0) return
        box.set(b.exactCenterX() - side / 2, b.exactCenterY() - side / 2, b.exactCenterX() + side / 2, b.exactCenterY() + side / 2)
        canvas.drawOval(box, track)
        if (f < 0f) canvas.drawArc(box, spin - 90f, 70f, false, paint)
        else canvas.drawArc(box, -90f, 360f * drawn.coerceIn(0.02f, 1f), false, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}

/**
 * 3.0.12: the one look of Swift's progress bars (the page's loading line, downloads, Files' jobs, the
 * player's level): a rounded bar, a small gap, then the rest of the way as a faint rounded track, as in
 * Material's current bars and Chrome's loading line. Drawn from the bar's level in the bar's own tint
 * (progressTintList), so a site's colours, incognito or a paused download's grey still apply; the
 * bar's progressBackgroundTintList, when set, colours the track. Give a bar this look with [apply].
 */
class ProgressLine private constructor(ctx: Context) : android.graphics.drawable.Drawable() {
    private val gap = 4f * ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val fallback = Ui.accent(ctx)
    private var tint: android.content.res.ColorStateList? = null
    private var trackTint: android.content.res.ColorStateList? = null
    private var alpha = 255

    override fun onLevelChange(level: Int): Boolean {
        invalidateSelf()
        return true
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val h = b.height().toFloat()
        val r = h / 2f
        val f = (level / 10000f).coerceIn(0f, 1f)
        val colour = tint?.getColorForState(state, tint!!.defaultColor) ?: fallback
        val track = trackTint?.let { it.getColorForState(state, it.defaultColor) } ?: ColorUtils.setAlphaComponent(colour, 64)
        val save = canvas.save()
        if (layoutDirection == View.LAYOUT_DIRECTION_RTL) canvas.scale(-1f, 1f, b.exactCenterX(), b.exactCenterY())
        // A sliver of a start still shows as a dot, never as a squashed oval.
        val end = if (f > 0f) b.left + maxOf(b.width() * f, h) else b.left.toFloat()
        if (f < 1f) {
            val from = if (f > 0f) end + gap else b.left.toFloat()
            if (from < b.right) {
                paint.color = track
                paint.alpha = Color.alpha(track) * alpha / 255
                box.set(from, b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
                canvas.drawRoundRect(box, r, r, paint)
            }
        }
        if (f > 0f) {
            paint.color = colour
            paint.alpha = Color.alpha(colour) * alpha / 255
            box.set(b.left.toFloat(), b.top.toFloat(), minOf(end, b.right.toFloat()), b.bottom.toFloat())
            canvas.drawRoundRect(box, r, r, paint)
        }
        canvas.restoreToCount(save)
    }

    override fun setTintList(tint: android.content.res.ColorStateList?) {
        this.tint = tint
        invalidateSelf()
    }

    override fun isStateful() = tint?.isStateful == true || trackTint?.isStateful == true

    override fun onStateChange(state: IntArray): Boolean {
        invalidateSelf()
        return isStateful
    }

    override fun setAlpha(alpha: Int) {
        this.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT

    /** The track layer: draws nothing, passes the bar's background tint on to the line. */
    private class TrackTint(private val line: ProgressLine) : android.graphics.drawable.Drawable() {
        override fun setTintList(tint: android.content.res.ColorStateList?) {
            line.trackTint = tint
            line.invalidateSelf()
        }

        override fun draw(canvas: Canvas) = Unit
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit

        @Suppress("OVERRIDE_DEPRECATION")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSPARENT
    }

    companion object {
        /**
         * Gives [bar] this look. Its three layers carry ProgressBar's ids, so the bar sets the line's
         * level and its tints (a missing secondary layer would make the bar reset the line's level).
         */
        fun apply(bar: android.widget.ProgressBar) {
            val line = ProgressLine(bar.context)
            val layers = android.graphics.drawable.LayerDrawable(
                arrayOf(TrackTint(line), android.graphics.drawable.ColorDrawable(Color.TRANSPARENT), line),
            )
            layers.setId(0, android.R.id.background)
            layers.setId(1, android.R.id.secondaryProgress)
            layers.setId(2, android.R.id.progress)
            bar.progressDrawable = layers
        }
    }
}

object Haptics {
    fun hold(v: View) = buzz(v, android.view.HapticFeedbackConstants.LONG_PRESS)

    fun tick(v: View) = buzz(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY)

    /**
     * 3.2.4: a switch, a chip or a tick box the user has just turned [on] or off: the phone's own feel
     * for that. Only for the user's own taps, never when the code sets a state.
     */
    fun toggle(v: View, on: Boolean) = buzz(v, toggleKind(on, android.os.Build.VERSION.SDK_INT))

    /**
     * 3.2.4: Android 14's own toggle feels; before, a light tick for off and a firmer tap for on, as
     * those two differ on Android 14.
     */
    internal fun toggleKind(on: Boolean, sdk: Int): Int = when {
        sdk >= 34 -> if (on) android.view.HapticFeedbackConstants.TOGGLE_ON else android.view.HapticFeedbackConstants.TOGGLE_OFF
        on -> android.view.HapticFeedbackConstants.KEYBOARD_TAP
        else -> android.view.HapticFeedbackConstants.CLOCK_TICK
    }

    private fun buzz(v: View, kind: Int) {
        if (!SwiftApp.prefs.haptics) return
        @Suppress("DEPRECATION")
        v.performHapticFeedback(kind, android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
    }
}

package com.swiftbrowser.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.UpdateAppearance
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.swiftbrowser.R
import kotlin.math.roundToInt

/*
 * 3.2.1: the address bar as Chrome has it. On a page: buttons, then the address in a round pill
 * between them, then more buttons. While an address is typed: the pill grown into a box nearly as
 * wide as the screen, and the buttons gone. [BarMaths] says where the pill is at each step of the way
 * (plain numbers, tested on the PC), [BarLayout] lays the bar out with it and moves between the two,
 * [BarButtons] is one of its two groups of buttons, [BarMotion] how it moves, [TabCountMark] the tabs
 * button's square with its number and [InkSpan] the softer colour of the rest of an address.
 */

/** 3.2.1: where the address pill is in the bar and what shape it has, on a page, while typing and on the way between. */
internal object BarMaths {
    /** On a page: the pill, 40 dp tall and fully round, between the buttons. */
    const val PILL_HEIGHT = 40

    /** While typing: the box, 48 dp tall with corners of 16 dp, 8 dp from the bar's sides. */
    const val BOX_HEIGHT = 48
    const val BOX_SIDE = 8
    const val BOX_RADIUS = Ui.R_MEDIUM

    /**
     * The room on each side of the status icon's 24 dp place: 4 dp in the pill (the icon 4 dp in, the
     * address 32 dp in); 16 dp in the box (the icon in the middle of its first 56 dp, the text 56 dp in).
     */
    const val PILL_ICON_GAP = 4
    const val BOX_ICON_GAP = 16

    /** The room after the address before the pill's round end; the box ends with its buttons instead. */
    const val PILL_TEXT_END = 8

    /** How far the buttons move aside while they fade (dp). */
    const val BUTTONS_SLIDE = 10

    /** The pill's place in the bar (pixels) and the radius of its corners. */
    class Pill(val left: Int, val top: Int, val right: Int, val bottom: Int, val radius: Float)

    /**
     * The pill in a bar [width] by [height] pixels whose buttons take [leftButtons] and [rightButtons]
     * pixels, [shape] of the way (0 to 1) from the pill to the box. A side without buttons keeps the
     * box's distance from the bar's edge.
     */
    fun pill(width: Int, height: Int, leftButtons: Int, rightButtons: Int, shape: Float, density: Float): Pill {
        val f = shape.coerceIn(0f, 1f)
        val side = BOX_SIDE * density
        val left = between(maxOf(leftButtons.toFloat(), side), side, f)
        val right = width - between(maxOf(rightButtons.toFloat(), side), side, f)
        val tall = between(PILL_HEIGHT * density, BOX_HEIGHT * density, f)
        val top = (height - tall) / 2f
        val radius = between(PILL_HEIGHT * density / 2f, BOX_RADIUS * density, f)
        val l = left.roundToInt()
        return Pill(l, top.roundToInt(), maxOf(right.roundToInt(), l), (top + tall).roundToInt(), radius)
    }

    /** A size (dp) [shape] of the way from the pill's [pill] to the box's [box], in pixels. */
    fun px(pill: Int, box: Int, shape: Float, density: Float): Int = between(pill * density, box * density, shape.coerceIn(0f, 1f)).roundToInt()

    fun between(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

/** 3.2.1: how the address bar moves between a page and typing, as Chrome's does. */
object BarMotion {
    /** The pill growing into the box, the buttons fading and the suggestions coming in, and all of it back. */
    const val FOCUS_MS = 225L

    /** Quick at first, settling into place. */
    val focus: TimeInterpolator get() = Motion.page
}

/**
 * 3.2.1: the address bar. Its three parts, in this order in the layout file: the buttons before the
 * address ([leftButtons], R.id.bar_left), the pill (R.id.url_box) and the buttons after it
 * ([rightButtons], R.id.bar_right). The pill takes the room the buttons leave; with [setTyping] it
 * grows into the box over them while they fade and move aside, and goes back. Only the bar itself
 * is laid out while it moves.
 */
class BarLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ViewGroup(context, attrs) {
    lateinit var leftButtons: BarButtons
        private set
    lateinit var rightButtons: BarButtons
        private set
    private lateinit var pill: View
    private lateinit var icon: View
    private lateinit var edit: TextView

    /** The pill's own shape: its colour is the bar's ([setPillColour]), its corners follow [shape]. */
    private val pillShape = GradientDrawable()
    private val density = resources.displayMetrics.density

    /** How far the buttons have gone: 0 on a page, 1 while typing. */
    private var focus = 0f

    /** How far the pill has grown into the box: with [focus], or there at once when it wasn't seen growing. */
    private var shape = 0f
    private var animator: ValueAnimator? = null

    init {
        // The pill is drawn (and touched) above the buttons it grows over.
        isChildrenDrawingOrderEnabled = true
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        leftButtons = findViewById(R.id.bar_left)
        rightButtons = findViewById(R.id.bar_right)
        pill = findViewById(R.id.url_box)
        icon = findViewById(R.id.url_icon)
        edit = findViewById(R.id.url_edit)
        pill.background = pillShape
        shapePill()
    }

    fun setPillColour(colour: Int) = pillShape.setColor(colour)

    /**
     * The bar on a page, or ([on]) for typing an address. [animate]: it moves there in [BarMotion.FOCUS_MS],
     * from wherever it is. [morph] false: the pill isn't seen changing (it is hidden over the new tab
     * page, or comes sliding from that page's own search box), so only the buttons move.
     */
    fun setTyping(on: Boolean, animate: Boolean, morph: Boolean = true) {
        val to = if (on) 1f else 0f
        animator?.cancel()
        animator = null
        if (!morph) setShape(to)
        if (focus == to && shape == to) return
        if (!animate || !isLaidOut || !Motion.enabled(context)) {
            show(to, to)
            return
        }
        val fromFocus = focus
        val fromShape = shape
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = BarMotion.FOCUS_MS
            interpolator = BarMotion.focus
            addUpdateListener { show(BarMaths.between(fromFocus, to, it.animatedFraction), BarMaths.between(fromShape, to, it.animatedFraction)) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animator === animation) animator = null
                }
            })
            start()
        }
    }

    private fun show(focus: Float, shape: Float) {
        this.focus = focus
        setShape(shape)
        // Leading buttons move towards their edge of the screen, the others towards theirs.
        val slide = BarMaths.BUTTONS_SLIDE * density * focus * if (layoutDirection == LAYOUT_DIRECTION_RTL) -1f else 1f
        leftButtons.fade(focus, -slide)
        rightButtons.fade(focus, slide)
    }

    private fun setShape(to: Float) {
        if (shape == to) return
        shape = to
        shapePill()
    }

    /** The pill's corners and what is in it, for [shape]; then where it is, at the next layout. */
    private fun shapePill() {
        pillShape.cornerRadius = BarMaths.between(BarMaths.PILL_HEIGHT * density / 2f, BarMaths.BOX_RADIUS * density, shape)
        val gap = BarMaths.px(BarMaths.PILL_ICON_GAP, BarMaths.BOX_ICON_GAP, shape, density)
        (icon.layoutParams as? MarginLayoutParams)?.let { lp ->
            if (lp.marginStart != gap || lp.marginEnd != gap) {
                lp.marginStart = gap
                lp.marginEnd = gap
                icon.layoutParams = lp
            }
        }
        val end = BarMaths.px(BarMaths.PILL_TEXT_END, 0, shape, density)
        if (edit.paddingEnd != end) edit.setPaddingRelative(edit.paddingStart, edit.paddingTop, end, edit.paddingBottom)
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val tall = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        leftButtons.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), tall)
        rightButtons.measure(MeasureSpec.makeMeasureSpec((width - leftButtons.measuredWidth).coerceAtLeast(0), MeasureSpec.AT_MOST), tall)
        val p = BarMaths.pill(width, height, leftButtons.measuredWidth, rightButtons.measuredWidth, shape, density)
        pill.measure(
            MeasureSpec.makeMeasureSpec(p.right - p.left, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(p.bottom - p.top, MeasureSpec.EXACTLY),
        )
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l
        val height = b - t
        val p = BarMaths.pill(width, height, leftButtons.measuredWidth, rightButtons.measuredWidth, shape, density)
        place(leftButtons, 0, 0, leftButtons.measuredWidth, height, width)
        place(rightButtons, width - rightButtons.measuredWidth, 0, width, height, width)
        place(pill, p.left, p.top, p.right, p.bottom, width)
    }

    /** [v] at its place, counted from the bar's leading edge: mirrored where text runs right to left. */
    private fun place(v: View, left: Int, top: Int, right: Int, bottom: Int, width: Int) {
        if (layoutDirection == LAYOUT_DIRECTION_RTL) v.layout(width - right, top, width - left, bottom) else v.layout(left, top, right, bottom)
    }

    /** The buttons first, the pill over them: whatever their order in the layout file. */
    override fun getChildDrawingOrder(childCount: Int, drawingPosition: Int): Int {
        val at = if (::pill.isInitialized) indexOfChild(pill) else -1
        return when {
            at < 0 -> drawingPosition
            drawingPosition == childCount - 1 -> at
            drawingPosition >= at -> drawingPosition + 1
            else -> drawingPosition
        }
    }

    /** A touch on the bar beside its buttons and its box is the bar's: it doesn't reach the page under a bar at the bottom. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = true

    override fun generateLayoutParams(attrs: AttributeSet?): LayoutParams = MarginLayoutParams(context, attrs)

    override fun onDetachedFromWindow() {
        animator?.end()
        super.onDetachedFromWindow()
    }
}

/**
 * 3.2.1: the address bar's buttons on one side of the address, in a row. As an address starts being
 * typed they fade and move aside ([fade]); from that moment they take no touches, and once gone they
 * are out of the way of the box that has grown over them.
 */
class BarButtons @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private var fading = false

    /** [focus] of the way gone (0: there, 1: gone), [slide] pixels aside. */
    fun fade(focus: Float, slide: Float) {
        fading = focus > 0f
        alpha = (1f - focus).coerceIn(0f, 1f)
        translationX = slide
        val wanted = if (focus >= 1f) View.INVISIBLE else View.VISIBLE
        if (visibility != wanted) visibility = wanted
    }

    /** While they fade, a touch goes past them to what is under them. */
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = fading || super.onInterceptTouchEvent(ev)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = if (fading) false else super.onTouchEvent(event)

    // Buttons side by side: fading the row needs no picture of it first.
    override fun hasOverlappingRendering() = false
}

/** 3.2.1: the tabs button's mark as Chrome draws it: a rounded square outline with the number of tabs in it. */
object TabCountMark {
    /** The square's side (dp), the width of its line and the radius of the line's corners. */
    const val SIZE_DP = 18
    private const val LINE_DP = 2f
    private const val RADIUS_DP = 3.5f

    /**
     * The number's size (dp): it is part of the icon, so, as in Chrome, it doesn't grow with the
     * phone's font size (it would leave the square); two figures are smaller to fit.
     */
    private const val ONE_FIGURE_DP = 12f
    private const val TWO_FIGURES_DP = 10f

    /** The square's outline in [colour]. */
    fun outline(ctx: Context, colour: Int): GradientDrawable = GradientDrawable().apply {
        cornerRadius = Ui.dpf(ctx, RADIUS_DP)
        setStroke(Ui.dpf(ctx, LINE_DP).roundToInt().coerceAtLeast(1), colour)
    }

    /** The same outline in a new [colour]. */
    fun recolour(ctx: Context, outline: GradientDrawable, colour: Int) = outline.setStroke(Ui.dpf(ctx, LINE_DP).roundToInt().coerceAtLeast(1), colour)

    /** What the square says for [tabs] open tabs: past 99 a smile, as in Chrome. */
    fun text(tabs: Int): String = if (tabs > 99) ":D" else tabs.toString()

    /** [tv], the square's text, shows [tabs]. */
    fun show(tv: TextView, tabs: Int) {
        tv.text = text(tabs)
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, if (tabs > 9) TWO_FIGURES_DP else ONE_FIGURE_DP)
    }
}

/**
 * 3.2.1: a colour for part of a text that can change while the text stays (the rest of an address
 * after the site, as the bar's colours change): set [colour], then put the span on its text again
 * so the text is drawn anew.
 */
class InkSpan(var colour: Int) : CharacterStyle(), UpdateAppearance {
    override fun updateDrawState(tp: TextPaint) {
        tp.color = colour
    }
}

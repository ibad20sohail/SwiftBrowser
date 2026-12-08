package com.swiftbrowser.ui

import android.app.Activity
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.swiftbrowser.R
import com.swiftbrowser.core.Favicons
import com.swiftbrowser.core.UrlUtils
import java.lang.ref.WeakReference

/**
 * 3.2.1: a menu as Chrome has it: a rounded panel that grows out of the button that opened it (the
 * three dots), over the screen, with no dimming behind. Optionally a row of round buttons across its
 * top (back, forward, bookmark, download, refresh), then rows of an icon and a text, some with a
 * tick box, with hairlines between groups. It scrolls when it is taller than the screen.
 *
 * It is a view over the screen's own content (not a window of its own): it follows Swift's look and
 * full-screen mode by itself, and Back closes it. One menu shows at a time.
 */
object ChromeMenu {
    /** What a menu is made of: [Item]s and [Divider]s. */
    sealed class Entry

    /**
     * A row: [icon], [label], and with [checked] not null a tick box at its end. A row that isn't
     * [enabled] is dimmed and does nothing. 3.2.3: a row that [toggles] (one with a tick box) stays
     * open when tapped: its box flips at once and [onClick] runs behind the menu, as Chrome's
     * Desktop site does. Every other row closes the menu first.
     */
    class Item(
        val icon: Int,
        val label: CharSequence,
        val enabled: Boolean = true,
        val checked: Boolean? = null,
        val toggles: Boolean = false,
        /** 3.2.4: the row's tick box only shows a state and the row opens a sheet (Sleep timer): no switch's tick is felt. */
        val opensSheet: Boolean = false,
        /** 3.2.4: a page's address: its site's icon shows in place of [icon] when Swift has one. */
        val page: String? = null,
        val onClick: () -> Unit,
    ) : Entry()

    /** A hairline between two groups of rows. */
    object Divider : Entry()

    /**
     * One of the round buttons across the top; [active]: in the accent (a page that is bookmarked).
     * 3.2.4: [onLongClick], when given, runs when an enabled button is held (Back and Forward list
     * the tab's pages), after the menu has closed.
     */
    class TopButton(
        val icon: Int,
        val label: String,
        val enabled: Boolean = true,
        val active: Boolean = false,
        val onLongClick: (() -> Unit)? = null,
        val onClick: () -> Unit,
    )

    /** The colours of a menu: Swift's look, or incognito's dark grey ([incognito]). */
    class Look(val panel: Int, val button: Int, val text: Int, val icon: Int, val divider: Int, val accent: Int, val onAccent: Int)

    fun look(a: Activity) = Look(
        Ui.color(a, R.color.sheet_bg), Ui.color(a, R.color.menu_button_bg), Ui.text(a), Ui.textSecondary(a),
        Ui.color(a, R.color.divider), Ui.accent(a), Ui.onAccent(a),
    )

    /** Incognito's menu: dark grey in the light look too, as its toolbar is. */
    fun incognito(a: Activity) = Look(
        0xFF37393B.toInt(), Ui.color(a, R.color.incognito_bg), Ui.color(a, R.color.incognito_text), Ui.color(a, R.color.incognito_hint),
        0xFF444746.toInt(), 0xFFA8C7FA.toInt(), 0xFF062E6F.toInt(),
    )

    /** Chrome's sizes (dp). */
    const val WIDTH = 256
    private const val EDGE = 6

    /** 3.2.3: a row 44 dp tall (it was 48): the rows a little closer; the round buttons' row keeps 48. */
    private const val ROW = 44
    private const val BUTTON_ROW = 48
    private const val ICON = 24
    private const val INSET = 16
    private const val TEXT_GAP = 12
    private const val TOP_PAD = 8
    private const val CIRCLE = 40

    /** 3.2.3: the room each side of a hairline, a little less with the closer rows (it was 5). */
    private const val DIVIDER_PAD = 4
    private const val BOX = 18

    /** Opening: grows from half its size at the button, fading in; closing: fades out. */
    private const val OPEN_MS = 200L
    private const val CLOSE_MS = 150L
    private const val FROM_SCALE = 0.5f

    private var current: WeakReference<Shown>? = null

    val isShowing: Boolean get() = current?.get()?.open == true

    /** Closes the menu on show, if any. */
    fun dismiss(animate: Boolean = true) {
        current?.get()?.close(animate)
    }

    /**
     * Shows a menu growing out of [anchor], at the side of the screen [anchor] is on. For a button in
     * a top or bottom bar, in that corner of the screen. 3.2.2: for anything further down a screen
     * (the three dots of a row, a tab's card), over it, as Chrome's is: see [MenuPlace].
     */
    fun show(a: Activity, anchor: View, entries: List<Entry>, top: List<TopButton> = emptyList(), look: Look = look(a)) {
        dismiss(animate = false)
        val host = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        Shown(a, host, anchor, entries, top, look).also {
            current = WeakReference(it)
            it.show()
        }
    }

    private class Shown(
        private val a: Activity,
        private val host: ViewGroup,
        private val anchor: View,
        private val entries: List<Entry>,
        private val buttons: List<TopButton>,
        private val look: Look,
    ) {
        var open = false
        private lateinit var layer: FrameLayout
        private lateinit var panel: FrameLayout
        private var fromBottom = false

        /** The button is in the left half of the screen (a bar arranged that way): the panel opens at that side. */
        private var fromStart = false
        private var back: OnBackPressedCallback? = null

        /** 3.2.2: the screen under the menu, which says nothing to a screen reader while the menu is open. */
        private val under = Underneath()

        /**
         * 3.2.2: where [anchor] rests in the window: its place among its neighbours, without what is
         * moving it just now (a press that shrinks it, a held card settling back).
         */
        private fun anchorSpot(): IntArray {
            val spot = IntArray(2)
            val box = anchor.parent as? View
            if (box == null) {
                anchor.getLocationInWindow(spot)
            } else {
                box.getLocationInWindow(spot)
                spot[0] += anchor.left - box.scrollX
                spot[1] += anchor.top - box.scrollY
            }
            return spot
        }

        fun show() {
            val insets = ViewCompat.getRootWindowInsets(host)?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val spot = anchorSpot()
            fromStart = spot[0] + anchor.width / 2 < host.width / 2
            // Everything outside the panel closes it; nothing behind is dimmed.
            layer = FrameLayout(a).apply {
                isClickable = true
                contentDescription = "Close the menu"
                setOnClickListener { close(true) }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            panel = FrameLayout(a).apply {
                background = Ui.shape(a, look.panel, Ui.R_XLARGE)
                elevation = Ui.dpf(a, 3f)
                // Rows and their touch ripples keep inside the rounded corners.
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(v: View, o: Outline) {
                        o.setRoundRect(0, 0, v.width, v.height, Ui.dpf(a, Ui.R_XLARGE.toFloat()))
                    }
                }
                isClickable = true
                accessibilityPaneTitle = "Menu"
                addView(content())
            }
            val edge = Ui.dp(a, EDGE)
            // Clear of Android's bars: only by what the screen's content doesn't keep clear of them
            // already (Swift's screens pad themselves for the bars; the room was counted twice).
            val at = IntArray(2).also { host.getLocationInWindow(it) }
            val root = host.rootView
            val clearTop = at[1] + host.paddingTop
            val clearLeft = at[0] + host.paddingLeft
            val clearBottom = root.height - (at[1] + host.height - host.paddingBottom)
            val clearRight = root.width - (at[0] + host.width - host.paddingRight)
            val androidTop = ((insets?.top ?: 0) - clearTop).coerceAtLeast(0)
            val androidBottom = ((insets?.bottom ?: 0) - clearBottom).coerceAtLeast(0)
            // 3.2.2: in a bar's corner or over what it was opened from (MenuPlace), which takes the
            // panel's height: it is measured here as the layer will measure it, no taller than the room.
            val roomTop = clearTop + androidTop
            val roomBottom = root.height - clearBottom - androidBottom
            panel.measure(
                View.MeasureSpec.makeMeasureSpec(Ui.dp(a, WIDTH), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec((roomBottom - roomTop - 2 * edge).coerceAtLeast(0), View.MeasureSpec.AT_MOST),
            )
            val place = MenuPlace.place(spot[1], spot[1] + anchor.height, roomTop, roomBottom, panel.measuredHeight, edge, Ui.dp(a, Ui.BAR_HEIGHT))
            fromBottom = place.fromBottom
            layer.addView(
                panel,
                FrameLayout.LayoutParams(
                    Ui.dp(a, WIDTH), ViewGroup.LayoutParams.WRAP_CONTENT,
                    (if (place.corner && fromBottom) Gravity.BOTTOM else Gravity.TOP) or (if (fromStart) Gravity.LEFT else Gravity.RIGHT),
                ).apply {
                    // Over what it was opened from, its top is so far down the layer (which starts at clearTop).
                    topMargin = if (place.corner) androidTop + edge else place.top - clearTop
                    bottomMargin = androidBottom + edge
                    leftMargin = ((insets?.left ?: 0) - clearLeft).coerceAtLeast(0) + edge
                    rightMargin = ((insets?.right ?: 0) - clearRight).coerceAtLeast(0) + edge
                },
            )
            host.addView(layer, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            open = true
            // 3.2.2: a screen reader finds the menu alone, not the screen behind it.
            under.hide((0 until host.childCount).map { host.getChildAt(it) }.filter { it !== layer })
            // Its screen went away with the menu open (closed, or made again in a new look): it is not showing any more.
            layer.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}

                override fun onViewDetachedFromWindow(v: View) {
                    open = false
                    back?.remove()
                    back = null
                    under.restore()
                }
            })
            // 3.2.2: the screen was turned (or its window resized) under a menu placed over something:
            // that is somewhere else now, so the menu goes. A bar's menu keeps to its corner by itself.
            if (!place.corner) {
                layer.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
                    if (oldRight > oldLeft && right - left != oldRight - oldLeft) layer.post { close(false) }
                }
            }
            (a as? ComponentActivity)?.let { owner ->
                back = object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() = close(true)
                }.also { owner.onBackPressedDispatcher.addCallback(owner, it) }
            }
            if (!Motion.enabled(a)) return
            panel.alpha = 0f
            panel.scaleX = FROM_SCALE
            panel.scaleY = FROM_SCALE
            // From the button: the corner of the panel nearest to it, once the panel has its size.
            panel.post {
                panel.pivotX = if (fromStart) 0f else panel.width.toFloat()
                panel.pivotY = if (fromBottom) panel.height.toFloat() else 0f
                Motion.anim(panel, OPEN_MS, Motion.enter).alpha(1f).scaleX(1f).scaleY(1f).withLayer().start()
                staggerRows()
            }
        }

        /** 3.2.5: the menu's rows, one under another (the round buttons' row first when there is one). */
        private var column: LinearLayout? = null

        /**
         * 3.2.5: as the panel grows, the rows in sight come in one after another, each fading in and
         * rising a little (MenuStagger), the round buttons first, together; a hairline with the row
         * under it. Rows further down, out of sight, are simply there.
         */
        private fun staggerRows() {
            val col = column ?: return
            val parts = (0 until col.childCount).map { col.getChildAt(it) }
                .filter { it.visibility == View.VISIBLE && it.width > 1 && it.height > 0 && it.top < panel.height }
            val rows = parts.count { it is ViewGroup }
            val rise = Ui.dpf(a, MenuStagger.RISE_DP.toFloat())
            var n = 0
            for (part in parts) {
                val delay = MenuStagger.delay(n, rows)
                if (part is ViewGroup) n++
                // A dimmed row comes in to its own dimness.
                val to = part.alpha
                part.alpha = 0f
                part.translationY = rise
                Motion.anim(part, MenuStagger.ROW_MS, Motion.enter, delay).alpha(to).translationY(0f).start()
            }
        }

        fun close(animate: Boolean) {
            if (!open) return
            open = false
            back?.remove()
            back = null
            layer.isClickable = false
            // 3.2.2: the screen behind is a screen reader's again as soon as the menu starts to go.
            under.restore()
            val gone = Runnable { (layer.parent as? ViewGroup)?.removeView(layer) }
            if (animate && Motion.enabled(a)) {
                Motion.anim(panel, CLOSE_MS, Motion.exit).alpha(0f).withLayer().withEndAction(gone).start()
            } else {
                panel.animate().cancel()
                gone.run()
            }
        }

        /** A choice was made: the menu goes, then [action] (so what it opens comes over a screen without the menu). */
        private fun pick(action: () -> Unit) {
            close(true)
            host.post(action)
        }

        private fun content(): View = ScrollView(a).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            Palette.glow(this)
            addView(LinearLayout(a).apply {
                column = this
                orientation = LinearLayout.VERTICAL
                if (buttons.isNotEmpty()) addView(topRow()) else setPadding(0, Ui.dp(a, TOP_PAD), 0, 0)
                for (e in entries) {
                    when (e) {
                        // 3.2.4: at least ROW tall, taller with large text (LargeText).
                        is Item -> addView(row(e), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                        Divider -> addView(divider())
                    }
                }
                // The same room under the last row as above the first.
                addView(View(a), LinearLayout.LayoutParams(1, Ui.dp(a, TOP_PAD)))
            })
        }

        private fun topRow(): View = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(Ui.dp(a, TOP_PAD), Ui.dp(a, TOP_PAD), Ui.dp(a, TOP_PAD), Ui.dp(a, TOP_PAD))
            for (b in buttons) {
                val cell = FrameLayout(a)
                val circle = ImageView(a).apply {
                    // A button with nothing to do: a paler circle and a dimmed icon, as Chrome has it.
                    val fill = if (b.enabled) look.button else Tones.mix(look.panel, look.text, 0.12)
                    background = Ui.ripple(a, Ui.circle(fill), CIRCLE / 2)
                    setImageDrawable(Ui.icon(a, b.icon, if (b.active) look.accent else look.text))
                    scaleType = ImageView.ScaleType.CENTER
                    imageAlpha = if (b.enabled) 255 else (255 * Ui.DISABLED_ALPHA).toInt()
                    contentDescription = b.label
                    isEnabled = b.enabled
                    if (b.enabled) {
                        setOnClickListener { pick(b.onClick) }
                        b.onLongClick?.let { held ->
                            setOnLongClickListener { v ->
                                if (!open) return@setOnLongClickListener false
                                Haptics.hold(v)
                                pick(held)
                                true
                            }
                        }
                        // 3.2.5: and its circle turns a little square as it is pressed, springing back.
                        Ui.pressable(this, Motion.PRESS_ICON)
                    }
                }
                cell.addView(circle, FrameLayout.LayoutParams(Ui.dp(a, CIRCLE), Ui.dp(a, CIRCLE), Gravity.CENTER))
                addView(cell, LinearLayout.LayoutParams(0, Ui.dp(a, BUTTON_ROW), 1f))
            }
        }

        private fun row(item: Item): View = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(a, ROW)
            setPaddingRelative(Ui.dp(a, INSET), 0, 0, 0)
            background = Ui.ripple(a, null, 0)
            alpha = if (item.enabled) 1f else Ui.DISABLED_ALPHA
            isEnabled = item.enabled
            addView(ImageView(a).apply {
                setImageDrawable(Ui.icon(a, item.icon, look.icon))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                item.page?.let { siteIcon(this, it) }
            }, LinearLayout.LayoutParams(Ui.dp(a, ICON), Ui.dp(a, ICON)))
            // 3.2.4: two lines with large text, kept off the row's edges (the room is within ROW at the usual size).
            val words = Ui.text(a, Ui.Type.BODY, item.label, look.text, lines = LargeText.lines(a, 1)).apply { setPadding(0, Ui.dp(a, Ui.XS), 0, Ui.dp(a, Ui.XS)) }
            addView(words, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(a, TEXT_GAP)
                marginEnd = Ui.dp(a, if (item.checked == null) INSET else 0)
            })
            val box = item.checked?.let { on ->
                tickBox(on).also { box ->
                    addView(FrameLayout(a).apply {
                        addView(box, FrameLayout.LayoutParams(Ui.dp(a, BOX), Ui.dp(a, BOX), Gravity.CENTER))
                    }, LinearLayout.LayoutParams(Ui.dp(a, ROW), Ui.dp(a, ROW)))
                    contentDescription = "${item.label}, ${if (on) "on" else "off"}"
                }
            }
            if (!item.enabled) return@apply
            val start = item.checked
            if (item.toggles && start != null && box != null) {
                // 3.2.3: flipped in place, the menu stays (the row says its new state to a screen reader too).
                var on: Boolean = start
                setOnClickListener {
                    if (!open) return@setOnClickListener
                    on = !on
                    paintTick(box, on)
                    Haptics.toggle(this, on)
                    contentDescription = "${item.label}, ${if (on) "on" else "off"}"
                    ViewCompat.setStateDescription(this, if (on) "On" else "Off")
                    item.onClick()
                }
            } else {
                setOnClickListener {
                    // 3.2.4: a tick box row flips its setting as the menu goes: felt as a switch is.
                    if (start != null && !item.opensSheet && open) Haptics.toggle(this, !start)
                    pick(item.onClick)
                }
            }
        }

        /**
         * 3.2.4: the site's icon of [url] over the row's own, if Swift has one (a moment later when it
         * is read from storage); a little dimmer in the dark look, as site icons are everywhere.
         */
        private fun siteIcon(v: ImageView, url: String) {
            if (!UrlUtils.isHttp(url)) return
            Favicons.load(url) { bmp ->
                if (bmp == null) return@load
                v.setImageBitmap(bmp)
                SoftPictures.apply(v)
            }
        }

        /** Chrome's tick box: an outlined square, filled with the accent and ticked when on. */
        private fun tickBox(on: Boolean): ImageView = ImageView(a).apply {
            paintTick(this, on)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        private fun paintTick(box: ImageView, on: Boolean) {
            box.background = GradientDrawable().apply {
                cornerRadius = Ui.dpf(a, 2f)
                if (on) setColor(look.accent) else setStroke(Ui.dp(a, 2), look.icon)
            }
            box.setImageDrawable(if (on) Ui.icon(a, R.drawable.ic_check, look.onAccent) else null)
        }

        private fun divider(): View = View(a).apply {
            setBackgroundColor(look.divider)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 1)).apply {
                marginStart = Ui.dp(a, INSET)
                marginEnd = Ui.dp(a, INSET)
                topMargin = Ui.dp(a, DIVIDER_PAD)
                bottomMargin = Ui.dp(a, DIVIDER_PAD)
            }
        }
    }
}

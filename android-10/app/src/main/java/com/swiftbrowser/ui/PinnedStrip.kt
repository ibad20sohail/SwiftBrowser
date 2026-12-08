package com.swiftbrowser.ui

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.swiftbrowser.R
import com.swiftbrowser.core.Favicons
import com.swiftbrowser.tabs.Tab

/**
 * 3.2.4: the pinned tabs as Chrome 144 docks them in its tab switcher: a row of small rounded chips
 * (the site's icon and a short title) under the grid's search box, which stays where it is while the
 * cards scroll, so they are always in reach. The open tab's chip is filled with the accent, as its
 * card would be. It scrolls sideways when they don't all fit. Tapping a chip opens its tab; holding
 * it opens the tab's menu (TabMenu), as holding its card did.
 */
class PinnedStrip(context: Context) : HorizontalScrollView(context) {

    interface Listener {
        fun onTabChosen(tab: Tab)
        fun onTabHeld(chip: View, tab: Tab)
    }

    var listener: Listener? = null

    /** The grid's colours for the pane shown: [chip] an unchosen chip's, the open tab's in [accent]; [ripple] null: the look's own. */
    class Colours(val chip: Int, val text: Int, val soft: Int, val accent: Int, val onAccent: Int, val ripple: Int?, val dim: Boolean)

    private val chips = LinearLayout(context)

    /** What the strip shows now: the grid refreshes often, and a strip with nothing new is left alone. */
    private var shown = 0L

    /** A chip's tab and the address its icon is for. */
    private class Chip(val tab: Tab, val url: String)

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        Ui.fadeEdges(this)
        chips.orientation = LinearLayout.HORIZONTAL
        chips.gravity = Gravity.CENTER_VERTICAL
        // Lined up with the cards' own edges (8 dp of the grid's padding and 8 of their cell).
        chips.setPadding(Ui.dp(context, Ui.MARGIN - GAP / 2), 0, Ui.dp(context, Ui.MARGIN - GAP / 2), 0)
        addView(chips, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        contentDescription = "Pinned tabs"
    }

    /** Shows [tabs], [current] the open tab, in [c]; nothing is touched when nothing changed. */
    fun show(tabs: List<Tab>, current: Tab?, c: Colours) {
        var key = (current?.id ?: -1L) * 31 + c.chip * 17L + c.accent + c.text * 13L + (if (c.dim) 1 else 0)
        for (t in tabs) key = (key * 31 + t.id) * 31 + t.displayTitle.hashCode() * 17L + t.url.hashCode()
        key = key * 31 + tabs.size
        if (key == shown) return
        val first = shown == 0L
        shown = key
        while (chips.childCount < tabs.size) {
            chips.addView(chip(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(context, HEIGHT)).apply {
                marginStart = Ui.dp(context, GAP / 2)
                marginEnd = Ui.dp(context, GAP / 2)
            })
        }
        while (chips.childCount > tabs.size) chips.removeViewAt(chips.childCount - 1)
        tabs.forEachIndexed { i, t -> bind(chips.getChildAt(i) as TextView, t, t === current, c) }
        reveal(tabs.indexOf(current), smooth = !first && isShown)
    }

    private fun chip(): TextView = TextView(context).apply {
        Ui.size(this, Ui.Type.LABEL)
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        maxWidth = Ui.dp(context, MAX_WIDTH)
        gravity = Gravity.CENTER_VERTICAL
        compoundDrawablePadding = Ui.dp(context, 8)
        setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 14), 0)
        Ui.pressable(this, Motion.PRESS_BUTTON)
        setOnClickListener { v -> (v.tag as? Chip)?.let { listener?.onTabChosen(it.tab) } }
        setOnLongClickListener { v ->
            val chip = v.tag as? Chip ?: return@setOnLongClickListener false
            Haptics.hold(v)
            listener?.onTabHeld(v, chip.tab)
            true
        }
    }

    private fun bind(v: TextView, tab: Tab, open: Boolean, c: Colours) {
        val title = tab.displayTitle
        if (v.text.toString() != title) v.text = title
        v.contentDescription = if (open) "$title, pinned, the open tab" else "$title, pinned"
        v.setTextColor(if (open) c.onAccent else c.text)
        v.background = Ui.shape(context, if (open) c.accent else c.chip, RADIUS)
        v.foreground = Ui.ripple(context, null, RADIUS, c.ripple)
        v.tag = Chip(tab, tab.url)
        setIcon(v, tab, if (open) c.onAccent else c.soft, c.dim)
    }

    /** The site's icon: Swift's logo for a new tab, or a globe until the icon comes (or if there is none). */
    private fun setIcon(v: TextView, tab: Tab, tint: Int, dim: Boolean) {
        val size = Ui.dp(context, ICON)
        val first: Drawable? = when {
            tab.isBlank && tab.incognito -> Ui.icon(context, R.drawable.ic_incognito, tint)
            tab.isBlank -> Ui.logo(context)
            else -> Ui.icon(context, R.drawable.ic_globe, tint)
        }
        first?.setBounds(0, 0, size, size)
        v.setCompoundDrawablesRelative(first, null, null, null)
        if (tab.isBlank) return
        val url = tab.url
        Favicons.load(url) { bmp ->
            val chip = v.tag as? Chip
            if (bmp == null || chip?.tab !== tab || chip.url != url) return@load
            val icon = BitmapDrawable(resources, bmp).apply {
                setBounds(0, 0, size, size)
                // A little dimmer in the dark look, as tabs' icons are in the grid (SoftPictures).
                alpha = if (dim) SoftPictures.DIMMED else 255
            }
            v.setCompoundDrawablesRelative(icon, null, null, null)
        }
    }

    /** The open tab's chip comes into sight if it isn't. */
    private fun reveal(index: Int, smooth: Boolean) {
        if (index < 0) return
        post {
            val c = chips.getChildAt(index) ?: return@post
            val margin = Ui.dp(context, Ui.MARGIN)
            val left = c.left - margin
            val right = c.right + margin - width
            val target = when {
                left < scrollX -> left
                right > scrollX -> right
                else -> return@post
            }
            if (smooth) smoothScrollTo(target, 0) else scrollTo(target, 0)
        }
    }

    companion object {
        /** A chip's height and its corners (dp), the room between two, its icon and its widest. */
        const val HEIGHT = 40
        const val RADIUS = Ui.R_SMALL
        const val GAP = 8
        const val ICON = 18
        const val MAX_WIDTH = 160
    }
}

package com.swiftbrowser.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.Favicons
import com.swiftbrowser.core.Profiles
import com.swiftbrowser.core.TopSites
import com.swiftbrowser.tabs.TabManager
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 3.2.1: the home page's shortcuts as Chrome's tiles card: one rounded card holding one row that
 * scrolls sideways, each shortcut a round holder with the site's icon and its name under it, and
 * "Add" at the row's end. Everything shortcuts could do stays: a tap opens one; holding one lifts it
 * to be dragged along the row to another place (the others make way, and the row scrolls along at
 * its ends); letting go without moving opens its menu (edit, move to the start, remove).
 */
@SuppressLint("ViewConstructor")
class ShortcutsCard(context: Context, private val host: Host) : FrameLayout(context) {

    /** What the page does with a shortcut (HomeView passes these on to the browser's screen). */
    interface Host {
        fun onTileClicked(url: String)
        fun onTileLongClicked(tile: TopSites.Tile, anchor: View)
        fun onAddTile()
    }

    // The row's side padding is the row's own, so the fade at an end reaches the card's edge (Ui.fadeEdges).
    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(TileRow.EDGE), 0, dp(TileRow.EDGE), 0)
    }
    private val scroller = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(row)
        // The shortcuts fade out at the end where more of them wait: a short fade, over the part of
        // the next shortcut that shows there (Chrome cuts it off hard), not over the last whole one's name.
        Ui.fadeEdges(this, FADE_DP)
    }

    /** The shortcuts shown, in order, and their cells (without the Add button). */
    private var shown: List<TopSites.Tile> = emptyList()
    private val cells = ArrayList<Cell>()

    /** The next shortcuts shown come in with a short fade (after one was added, moved or removed). */
    private var animateNext = false
    private var generation = 0

    /** What the shortcuts shown were worked out for, and when (2.6). */
    private var loadedFor = ""
    private var loadedAt = 0L

    // Dragging a shortcut to another place (2.7: the others make way while it is held).
    private var dragged: Cell? = null
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var dragStartScroll = 0
    private var dragMoved = false

    /** Where the held shortcut was, and the place it would go now (in [cells]). */
    private var dragFrom = -1
    private var dragTo = -1
    private var lastRawX = 0f
    private var lastRawY = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val spot = IntArray(2)

    private val iconListener: (String) -> Unit = { key ->
        cells.filter { Favicons.key(it.tile?.url) == key }.forEach { bindIcon(it) }
    }

    /** While a shortcut is held near an end of the row, the row scrolls along under it, a little each frame. */
    private val edgeScroll = object : Runnable {
        override fun run() {
            if (dragged == null) return
            if (dragMoved) {
                scroller.getLocationOnScreen(spot)
                val step = TileRow.edgeStep(lastRawX - spot[0], scroller.width, dpf(EDGE_ZONE_DP), dpf(EDGE_STEP_DP))
                if (step != 0 && scroller.canScrollHorizontally(step)) {
                    scroller.scrollBy(step, 0)
                    follow()
                }
            }
            scroller.postOnAnimation(this)
        }
    }

    init {
        background = Ui.shape(context, Ui.color(context, R.color.home_card_bg), Ui.R_LARGE)
        // The row scrolls out of sight inside the card's rounded ends.
        clipToOutline = true
        minimumHeight = dp(TileRow.CARD_HEIGHT)
        addView(scroller, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        Favicons.addListener(iconListener)
    }

    override fun onDetachedFromWindow() {
        Favicons.removeListener(iconListener)
        dropDrag()
        super.onDetachedFromWindow()
    }

    /** Shows the profile's shortcuts; [force]: also when they were worked out a moment ago. */
    fun load(force: Boolean = false) {
        val profileId = Profiles.currentId
        val hidden = SwiftApp.prefs.hiddenTiles
        // Shown again within half a minute (back from a page, a new tab): the same shortcuts, without
        // reading the history again (2.6).
        val key = "$profileId|${hidden.sorted()}|${TopSites.historyChanged}"
        val now = SystemClock.elapsedRealtime()
        if (!force && key == loadedFor && now - loadedAt < 30_000 && row.childCount > 0) return
        loadedFor = key
        loadedAt = now
        // 3.3.0: an empty card isn't shown while its first shortcuts are read: it fades in with them (it
        // showed empty, then filled: a flash on the first new tab).
        if (row.childCount == 0) alpha = 0f
        val gen = ++generation
        TabManager.io.execute {
            val tiles = try {
                TopSites.load(SwiftApp.db, profileId, hidden)
            } catch (e: Exception) {
                // 3.3.0: the card (and its Add) still shows.
                com.swiftbrowser.core.L.w("Couldn't read the shortcuts", e)
                emptyList()
            }
            post { if (gen == generation) bind(tiles) }
        }
    }

    /** Loads the shortcuts again after one was added, changed or removed: what changed fades, the rest glide over. */
    fun refresh() {
        animateNext = true
        load(force = true)
    }

    private fun bind(tiles: List<TopSites.Tile>) {
        // The same shortcuts as on screen: nothing to build again (2.6).
        if (tiles == shown && row.childCount > 0 && !animateNext) return
        dropDrag()
        // Where they stand now: after a change only the new one fades in and the others glide over.
        val before = if (animateNext && isShown) places() else null
        val grew = tiles.size > cells.size
        if (before != null) fadeAwayRemoved(tiles)
        shown = tiles
        row.removeAllViews()
        cells.clear()
        // 3.2.3: shortcuts with the same name show their sites instead (TileNames).
        val names = TileNames.shown(tiles)
        for ((i, t) in tiles.withIndex()) {
            val c = shortcutCell(t, names[i])
            cells += c
            row.addView(c)
            bindIcon(c)
        }
        // "Add" is always the row's last (2.9: no Documents tile any more).
        row.addView(addCell(full = tiles.size >= TopSites.MAX))
        if (alpha < 1f) animate().alpha(1f).setDuration(Motion.SHORT).start()
        if (animateNext) {
            animateNext = false
            if (before != null) settle(before, grew)
        }
    }

    /** One place in the row: a shortcut ([tile]), or the Add button (no tile). */
    private inner class Cell(ctx: Context, var tile: TopSites.Tile?) : LinearLayout(ctx) {
        /** The site's letter in a circle of its colour, filling the holder: for a site that has no icon. */
        val letter = ImageView(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }

        /** The site's icon (or the plus of "Add") in the middle of the holder. */
        val icon = ImageView(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        val label: TextView = Ui.text(context, Ui.Type.CAPTION, null, lines = 1).apply {
            gravity = Gravity.CENTER
            maxWidth = dp(TileRow.LABEL_WIDTH)
        }

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            // As tall as the card at least; a very large font makes the card taller rather than cutting the name.
            minimumHeight = dp(TileRow.CARD_HEIGHT)
            setPadding(0, dp(TileRow.HOLDER_TOP), 0, dp(Ui.S))
            val holder = FrameLayout(context).apply {
                background = Ui.circle(Ui.color(context, R.color.tile_bg))
                // The touch ripple on the round holder; the whole cell takes the tap.
                foreground = Ui.ripple(context, null, TileRow.HOLDER / 2)
                addView(letter, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                addView(icon, FrameLayout.LayoutParams(dp(TileRow.ICON), dp(TileRow.ICON), Gravity.CENTER))
            }
            addView(holder, LayoutParams(dp(TileRow.HOLDER), dp(TileRow.HOLDER)))
            addView(label, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(TileRow.LABEL_ABOVE)
            })
            layoutParams = LayoutParams(dp(TileRow.PITCH), ViewGroup.LayoutParams.WRAP_CONTENT)
            Ui.pressable(this, Motion.PRESS_ICON, morph = false)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun shortcutCell(t: TopSites.Tile, name: String): Cell = Cell(context, t).also { c ->
        c.label.text = name
        // 3.0.1: a site without an icon has its letter in a circle of its colour. 3.2.1: the circle
        // fills the round holder, and shows once it is known that no icon is kept for the site
        // (bindIcon): an icon read a moment later doesn't flash from a coloured circle to itself.
        // 3.2.3: a pale circle of the site's colour with the letter in its strong colour, as Chrome's letter tiles.
        c.letter.setImageDrawable(Ui.monogram(context, t.label, t.key, TileRow.HOLDER, soft = true))
        c.letter.visibility = View.INVISIBLE
        c.icon.visibility = View.INVISIBLE
        // 3.0.5: a little dimmer in the dark look.
        SoftPictures.apply(c.icon)
        // The shortcut as it is now: a move makes it the user's own (its cell keeps up, see move).
        c.setOnClickListener { c.tile?.let { host.onTileClicked(it.url) } }
        // Held: it can be dragged to another place; let go without moving and its menu opens.
        c.setOnLongClickListener {
            Haptics.hold(c)
            startDrag(c)
            true
        }
        c.setOnTouchListener { _, ev -> dragTouch(c, ev) }
        // Swift for Android 10: TalkBack's "long press" (an action, no finger to let go) opens its
        // menu at once; it started a drag that never ended.
        ViewCompat.replaceAccessibilityAction(c, AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK, "Shortcut options") { view, _ ->
            c.tile?.let { host.onTileLongClicked(it, view) }
            true
        }
    }

    /**
     * The Add button, the row's last cell. 3.2.1: it stays when every place is taken ([full]) and
     * says why nothing can be added (the note that stood under the shortcuts has no room in the card).
     */
    private fun addCell(full: Boolean): Cell = Cell(context, null).also { c ->
        c.label.text = "Add"
        c.letter.visibility = View.GONE
        // 3.0.5: a real add icon in the secondary colour, the size of the other shortcuts' icons.
        c.icon.setImageDrawable(Ui.icon(context, R.drawable.ic_add, Ui.textSecondary(context)))
        c.contentDescription = "Add a shortcut"
        c.setOnClickListener {
            if (full) HomeActions.say(context, "You can have up to ${TopSites.MAX} shortcuts. Hold one to remove it.") else host.onAddTile()
        }
    }

    private fun bindIcon(c: Cell) {
        val tile = c.tile ?: return
        Favicons.load(tile.url) { bmp ->
            if (c !in cells || c.tile?.url != tile.url) return@load
            // The site's icon in the holder's middle, or (none kept for it) its letter filling the holder.
            if (bmp != null) c.icon.setImageBitmap(bmp)
            c.icon.visibility = if (bmp != null) View.VISIBLE else View.INVISIBLE
            c.letter.visibility = if (bmp != null) View.INVISIBLE else View.VISIBLE
        }
    }

    /** What a cell is known by from one set of shortcuts to the next: its address (the Add button has none). */
    private fun placeKey(c: Cell) = c.tile?.url ?: ADD_CELL

    /** Each cell's place along the row, as laid out now. */
    private fun places(): Map<String, Int> =
        (0 until row.childCount).mapNotNull { row.getChildAt(it) as? Cell }.associate { placeKey(it) to it.left }

    /** Shortcuts no longer among [kept] fade where they stand, in the row's overlay, while the row is built again under them. */
    private fun fadeAwayRemoved(kept: List<TopSites.Tile>) {
        val urls = kept.mapTo(HashSet()) { it.url }
        for (c in cells.filter { placeKey(it) !in urls }) {
            row.overlay.add(c)
            Motion.anim(c, Motion.PAGE_OUT_MS, Motion.exit).alpha(0f).withEndAction { row.overlay.remove(c) }.start()
        }
    }

    /**
     * After a shortcut was added, changed or removed: a new cell fades in and the others glide from
     * where they stood ([before]). Laid out once first, so nothing is measured while they move.
     * 3.2.1: the row shows only some of the shortcuts at a time, so it scrolls, if need be, to the
     * one that was added ([grew]: there are more of them now; a most visited site taking a removed
     * one's place at the row's end isn't followed), or else to the one that went the furthest
     * (moved to the start).
     */
    private fun settle(before: Map<String, Int>, grew: Boolean) {
        val observer = row.viewTreeObserver
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                (if (observer.isAlive) observer else row.viewTreeObserver).removeOnPreDrawListener(this)
                var added: Cell? = null
                var moved: Cell? = null
                var movedBy = 0f
                for (i in 0 until row.childCount) {
                    val c = row.getChildAt(i) as? Cell ?: continue
                    val old = before[placeKey(c)]
                    if (old == null) {
                        c.alpha = 0f
                        Motion.anim(c, Motion.SHORT, Motion.enter).alpha(1f).start()
                        if (added == null && c.tile != null) added = c
                        continue
                    }
                    val dx = (old - c.left).toFloat()
                    if (dx == 0f) continue
                    c.translationX = dx
                    Motion.anim(c, Motion.SHORT).translationX(0f).start()
                    if (c.tile != null && kotlin.math.abs(dx) > movedBy) {
                        moved = c
                        movedBy = kotlin.math.abs(dx)
                    }
                }
                (added.takeIf { grew } ?: moved)?.let { bringIntoSight(it) }
                return true
            }
        })
    }

    /** Scrolls the row, if need be, until [c] is in sight. */
    private fun bringIntoSight(c: Cell) {
        val from = scroller.scrollX
        if (c.left >= from && c.right <= from + scroller.width) return
        scroller.smoothScrollTo((c.left - dp(TileRow.EDGE)).coerceAtLeast(0), 0)
    }

    /** One place along the row in px: towards the row's end, which is the left in a right-to-left layout. */
    private fun pitch(): Float = dp(TileRow.PITCH) * (if (layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f)

    private fun startDrag(c: Cell) {
        dragged = c
        dragMoved = false
        dragStartX = lastRawX
        dragStartY = lastRawY
        dragStartScroll = scroller.scrollX
        dragFrom = cells.indexOf(c)
        dragTo = dragFrom
        // Neither the row nor the home page scrolls under the finger while a shortcut is held.
        c.parent?.requestDisallowInterceptTouchEvent(true)
        // No touch highlight trailing behind it, and the press effect doesn't undo the lift.
        c.stateListAnimator = null
        c.isPressed = false
        c.jumpDrawablesToCurrentState()
        Motion.anim(c, Motion.PRESS_DOWN).scaleX(LIFT).scaleY(LIFT).start()
        // Drawn above the shortcuts it passes.
        c.translationZ = dpf(LIFT_Z_DP)
        scroller.removeCallbacks(edgeScroll)
        scroller.postOnAnimation(edgeScroll)
    }

    private fun dragTouch(c: Cell, ev: MotionEvent): Boolean {
        lastRawX = ev.rawX
        lastRawY = ev.rawY
        if (dragged !== c) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (!dragMoved && hypot(ev.rawX - dragStartX, ev.rawY - dragStartY) > touchSlop) dragMoved = true
                if (dragMoved) follow()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val up = ev.actionMasked == MotionEvent.ACTION_UP
                val tile = c.tile
                if (!dragMoved && up && tile != null) {
                    endDrag(c, dragFrom)
                    host.onTileLongClicked(tile, c)
                } else {
                    // Cancelled: everything goes back; let go: it settles into the place made for it.
                    endDrag(c, if (up) dragTo else dragFrom)
                }
            }
        }
        return true
    }

    /**
     * The held shortcut under the finger, along its row only (as Chrome moves its tiles), and the
     * shortcuts between its own place and the one it is over out of its way.
     */
    private fun follow() {
        val c = dragged ?: return
        if (dragFrom !in cells.indices) return
        val pitch = pitch()
        // Where the finger went, and how far the row has scrolled under it meanwhile.
        val wanted = lastRawX - dragStartX + (scroller.scrollX - dragStartScroll)
        // No further than the row's first and last places.
        val toFirst = -dragFrom * pitch
        val toLast = (cells.size - 1 - dragFrom) * pitch
        c.translationX = wanted.coerceIn(minOf(toFirst, toLast), maxOf(toFirst, toLast))
        val to = TileRow.placeAt(dragFrom, c.translationX, pitch, cells.size)
        if (to == dragTo) return
        dragTo = to
        Haptics.tick(row)
        for ((i, other) in cells.withIndex()) {
            if (i == dragFrom) continue
            Motion.anim(other, Motion.SHORT).translationX((TileRow.placeOf(i, dragFrom, to) - i) * pitch).start()
        }
    }

    /** The held shortcut settles into place [to] (its own, when nothing moved), and the order is kept. */
    private fun endDrag(c: Cell, to: Int) {
        dragged = null
        scroller.removeCallbacks(edgeScroll)
        c.isPressed = false
        val from = dragFrom
        val list = shown
        val moved = from in cells.indices && to in cells.indices && to != from
        if (!moved) for ((i, other) in cells.withIndex()) if (i != from) Motion.anim(other, Motion.SHORT).translationX(0f).start()
        Motion.anim(c, Motion.SHORT).translationX(if (moved) (to - from) * pitch() else 0f).scaleX(1f).scaleY(1f).withEndAction {
            c.translationZ = 0f
            Ui.pressable(c, Motion.PRESS_ICON, morph = false)
            // Not when the shortcuts were loaded again meanwhile, or another one is held already.
            if (moved && dragged == null && shown === list) move(from, to)
        }.start()
    }

    /** The shortcuts are built again or the page is going: a shortcut still held is let go where it is. */
    private fun dropDrag() {
        val c = dragged ?: return
        dragged = null
        scroller.removeCallbacks(edgeScroll)
        c.animate().cancel()
        c.translationZ = 0f
        c.scaleX = 1f
        c.scaleY = 1f
        for (other in cells) other.translationX = 0f
    }

    /**
     * The shortcut at [from] goes to [to] (TileRow.afterMove: it and the shortcuts before it become
     * your own, so they stay where they are). The cells already stand there: they are put in the row
     * in their new order as they are, without building them again.
     */
    private fun move(from: Int, to: Int) {
        if (from !in shown.indices || to !in shown.indices || cells.size != shown.size) return
        val pid = Profiles.currentId
        val order = TileRow.afterMove(shown, TopSites.pinned(pid).mapTo(HashSet()) { it.key }, from, to)
        TopSites.setPinned(pid, order.filter { it.pinned })
        // What the home page loads next time: the same, so it isn't built again.
        shown = order
        cells.add(to, cells.removeAt(from))
        val others = (0 until row.childCount).map { row.getChildAt(it) }.filter { it !in cells }
        row.removeAllViews()
        for (v in cells + others) {
            v.translationX = 0f
            row.addView(v)
        }
        cells.forEachIndexed { i, cell -> cell.tile = order[i] }
    }

    private fun dp(v: Int) = Ui.dp(context, v)

    private fun dpf(v: Int) = Ui.dpf(context, v.toFloat())

    private companion object {
        /** The Add button's place among the shortcuts' addresses. */
        const val ADD_CELL = "+"

        /** How long the fade at the row's ends is (dp): the room between the last whole shortcut's name and the card's edge. */
        const val FADE_DP = 12

        /** A held shortcut: this much bigger, this far above the others (dp). */
        const val LIFT = 1.12f
        const val LIFT_Z_DP = 6

        /** How near an end of the row (dp) a held shortcut makes the row scroll, and how far in one frame at most (dp). */
        const val EDGE_ZONE_DP = 40
        const val EDGE_STEP_DP = 6
    }
}

/**
 * 3.2.1: the shortcuts row in Chrome's numbers (dp, measured on Chrome 158 on a 360 dp wide phone)
 * and the rules of moving a shortcut along it. Plain Kotlin, so they are tested on the PC (TileRowTest).
 */
internal object TileRow {
    /** The card is this tall, and the first shortcut's room starts this far inside it. */
    const val CARD_HEIGHT = 109
    const val EDGE = 14

    /** From one shortcut to the next. Chrome's tiles are 80 dp wide and overlap by 4, 12 dp inside the card: the same places. */
    const val PITCH = 76

    /** The round holder, how far under the card's top it starts, and the site's icon in its middle. */
    const val HOLDER = 48
    const val HOLDER_TOP = 18
    const val ICON = 24

    /** A shortcut's name: this wide at most, this far under the holder. */
    const val LABEL_WIDTH = 72
    const val LABEL_ABOVE = 10

    /**
     * The place the held shortcut would go: it started at [from] and has moved [shift] px along the
     * row, whose places are [pitch] px apart (negative when the row runs right to left). Half-way
     * into the next place is far enough.
     */
    fun placeAt(from: Int, shift: Float, pitch: Float, count: Int): Int {
        if (count <= 0 || pitch == 0f) return from
        return (from + (shift / pitch).roundToInt()).coerceIn(0, count - 1)
    }

    /** Where the shortcut at [i] stands while the one from [from] is held over [to]: those between the two make way by one place. */
    fun placeOf(i: Int, from: Int, to: Int): Int = when {
        i == from -> to
        from < to && i in from + 1..to -> i - 1
        from > to && i in to until from -> i + 1
        else -> i
    }

    /**
     * How far the row scrolls in one frame (px, negative towards its left) with the finger [x] px
     * into a row [width] px wide on screen: nothing in the middle; within [zone] px of an end, faster
     * the nearer the end, [most] at it and past it.
     */
    fun edgeStep(x: Float, width: Int, zone: Float, most: Float): Int {
        if (width <= 0 || zone <= 0f) return 0
        val into = when {
            x < zone -> (x - zone) / zone
            x > width - zone -> (x - (width - zone)) / zone
            else -> return 0
        }
        val step = into.coerceIn(-1f, 1f) * most
        // Always a whole pixel at least: a slow crawl still moves.
        return if (step < 0f) kotlin.math.floor(step).toInt() else kotlin.math.ceil(step).toInt()
    }

    /**
     * The shortcuts after the one at [from] of [shown] was put at [to]. It and the shortcuts before
     * it become the user's own (pinned), with those that were already ([pinned]: their keys), so they
     * stay where they are; most visited sites after them still change by themselves.
     */
    fun afterMove(shown: List<TopSites.Tile>, pinned: Set<String>, from: Int, to: Int): List<TopSites.Tile> {
        if (from !in shown.indices || to !in shown.indices) return shown
        val order = shown.toMutableList()
        val moved = order.removeAt(from)
        order.add(to, moved)
        val keep = pinned + moved.key + order.take(to + 1).map { it.key }
        return order.map { if (it.key in keep && !it.pinned) it.copy(pinned = true) else it }
    }
}

/**
 * 3.2.3: what each shortcut is called under its icon. Two or more with the same name ("Google" for
 * google.com and gds.google.com) can't be told apart, so those show their sites instead: the one at
 * the plainest address (fewest parts) keeps the name, the others show their own address
 * ("gds.google.com", cut off at the end if long). Two of the same site show the page too
 * ("google.com/maps"). Plain rules, tested on the PC (TileNamesTest).
 */
internal object TileNames {
    fun shown(tiles: List<TopSites.Tile>): List<String> {
        val names = tiles.map { it.label }.toMutableList()
        val same = tiles.indices.groupBy { tiles[it].label.trim().lowercase(java.util.Locale.ROOT) }.values.filter { it.size > 1 }
        for (group in same) {
            val sites = group.associateWith { site(tiles[it]) }
            val shared = sites.values.groupingBy { it }.eachCount()
            val fewest = group.minOf { parts(sites.getValue(it)) }
            val plain = group.filter { parts(sites.getValue(it)) == fewest }.singleOrNull()
            for (i in group) {
                val site = sites.getValue(i)
                if (shared.getValue(site) > 1) {
                    names[i] = page(tiles[i].url)
                } else if (i != plain) {
                    names[i] = site
                }
            }
        }
        return names
    }

    /** The shortcut's site: its key ("google.com", without www. or m.), or the address's host. */
    private fun site(t: TopSites.Tile): String = t.key.ifBlank { page(t.url).substringBefore('/') }

    private fun parts(site: String) = site.count { it == '.' }

    /** The address without its scheme, "www." or the "/" at its end: "google.com/maps". */
    fun page(url: String): String = url.substringAfter("://").removePrefix("www.").trimEnd('/')
}

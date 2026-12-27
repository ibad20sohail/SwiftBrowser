package com.swiftbrowser.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.TooltipCompat
import androidx.core.content.ContextCompat
import androidx.core.view.doOnNextLayout
import androidx.core.view.doOnPreDraw
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.Favicons
import com.swiftbrowser.core.L
import com.swiftbrowser.media.Helper
import com.swiftbrowser.tabs.Tab
import com.swiftbrowser.tabs.TabGroup
import com.swiftbrowser.tabs.TabManager
import com.swiftbrowser.tabs.TabRules
import com.swiftbrowser.tabs.Thumbnails
import com.swiftbrowser.ui.SwitcherPanes.Mode
import com.swiftbrowser.ui.SwitcherPanes.Pane
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Full-screen grid of tabs, like Chrome's tab switcher.
 *  - Hold a tab and drag it to move it; hold it over another tab for a moment and let go to group them.
 *  - A group is one card with pictures of its tabs; tapping it shows the group's tabs.
 *  - Tabs not opened for a while are gathered under "Inactive tabs".
 *  - 3.0.4: pinned tabs come first; a tab playing sound has a speaker to mute it; the tabs can be
 *    a compact list instead of picture cards (remembered).
 *  - 3.2.1: made as Chrome 158's. A bar with New tab, the switch between its panes (incognito tabs
 *    while there are any, tabs, tab groups) and a menu; under it the search box, always there; cards
 *    in Chrome's shape, the open tab's in the accent. It comes over the page as Chrome's does: a
 *    picture of the page shrinks into its card while the rest fades in, and grows back out of the
 *    card of the tab chosen (see [PageZoom]).
 *  - 3.2.4: pinned tabs are a strip of small chips above the cards that stays while they scroll
 *    (PinnedStrip), as in Chrome 144, not the first cards.
 * Nothing here runs while a page is shown, so it costs browsing no speed.
 */
class TabSwitcherView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    interface Listener {
        fun onTabChosen(tab: Tab)

        /** 3.2.1: a new tab is asked for: the screen opens it, then has the grid leave with [closeForNewTab]. */
        fun onNewTab(incognito: Boolean)

        /** As [onNewTab], for a new tab in [group]. */
        fun onNewTabInGroup(group: TabGroup)
        fun onSwitcherClosed()

        /** Swift for Android 10: the grid covers the whole screen now (true), or is about to stop covering it. */
        fun onSwitcherCovers(covers: Boolean) {}

        /**
         * 3.2.1: the grid is [share] of the way over the screen (0: gone, 1: all of it) and its colour
         * is [colour]: the rooms of the status bar and of Android's bottom bar go to that colour with
         * it, and back to the address bar's as it leaves.
         */
        fun onSwitcherBars(colour: Int, share: Float) {}
    }

    var listener: Listener? = null

    /** 3.2.1: which of the grid's panes shows (the switch in the bar). */
    private var pane = Pane.TABS

    /** The incognito tabs are the ones shown. */
    // 3.2.1: read by AppLock too (locked incognito tabs cover the grid while their side shows).
    val showingIncognito: Boolean get() = pane == Pane.INCOGNITO

    val isOpen: Boolean get() = visibility == View.VISIBLE && !closing

    private var mode = Mode.PANE
    private var openGroup: TabGroup? = null
    private var query = ""

    private var closing = false

    /** The bar and what is under it, one above the other (the other way round with the address bar at the bottom). */
    private val column: LinearLayout

    /** Everything but the bars: the search box and the cards, on the grid's colour. */
    private val body: LinearLayout

    /** The cards and what shows instead when there are none. */
    private val gridBox: View
    private val grid: RecyclerView
    private val empty: View
    private val header: View
    private val subheader: View
    private val subBack: ImageButton
    private val subDot: View
    private val subTitle: TextView
    private val subAdd: ImageButton
    private val subMore: ImageButton
    private val subAction: TextView
    private val newTab: ImageButton
    private val menuButton: ImageButton

    /** 3.2.1: the switch between the panes: a card holding a button for each. */
    private val toggle: View
    private val toggleIncognito: ImageView
    private val toggleNormal: View
    private val toggleGroups: ImageView
    private val normalCount: TextView

    /** 3.2.1: the search box, always under the bar: tapping it starts a search of the pane's tabs. */
    private val searchRow: View
    private val searchBox: View
    private val search: EditText
    private val searchBack: ImageButton
    private val searchClear: ImageButton

    /**
     * 3.2.4: the pinned tabs, docked in a strip of their own above the cards (under the search box)
     * that stays while the cards scroll, as Chrome 144 has them; they aren't cards then. Only while
     * a pane of tabs shows and one of its tabs is pinned (see [SwitcherPanes.pinnedStrip]).
     */
    private val pinnedStrip = PinnedStrip(context)

    /** 3.0.4: picture cards or a compact list ([asList], as last chosen; 3.2.1: in the menu). */
    private var asList = SwiftApp.prefs.tabsAsList
    private val adapter = GridAdapter()

    /** How cards come and go; off for the one refresh a page move replaces it ([skipListMotion]). */
    private val listMotion = CardMotion()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    // Dragging a card.
    private var dragging = false
    private var moved = false
    private var maxDrag = 0f
    private var refreshPending = false
    private var mergeCandidate: RecyclerView.ViewHolder? = null
    private var mergeHolder: RecyclerView.ViewHolder? = null
    private var draggedHolder: RecyclerView.ViewHolder? = null
    private val mergeCheck = Runnable { mergeCandidate?.let { if (dragging) setMergeTarget(it) } }

    /**
     * 3.2.1: the grid's colours: Swift's own, or on the incognito pane incognito's dark grey (in the
     * light look too). [switchCard] and [chosen] are the pane switch's card and its chosen button,
     * [box] the search box, [card] a card and [picture] the place of its picture; [ripple] the touch
     * highlight's colour where the look's own wouldn't show (null: the look's own).
     */
    private class Look(
        val page: Int, val switchCard: Int, val chosen: Int, val box: Int, val card: Int, val picture: Int,
        val text: Int, val soft: Int, val accent: Int, val onAccent: Int, val ripple: Int?,
    )

    private var look = lookFor(pane)

    /**
     * 3.2.1: the picture that moves between a page and its card as the grid opens and closes, or a
     * blank page growing from the New tab button: over everything else, drawn where it is told.
     */
    private val mover = TabPicture(context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        // Out of sight, not gone: it keeps its size, so it can draw in the very frame it is needed.
        visibility = View.INVISIBLE
        // It draws only where it is told, from the first.
        place(PageZoom.Spot(0f, 0f, 0f, 0f))
    }

    init {
        LayoutInflater.from(context).inflate(R.layout.view_tab_switcher, this, true)
        isClickable = true
        isFocusable = true
        column = findViewById(R.id.switcher_column)
        body = findViewById(R.id.switcher_body)
        gridBox = findViewById(R.id.switcher_grid_box)
        grid = findViewById(R.id.switcher_grid)
        empty = findViewById(R.id.switcher_empty)
        header = findViewById(R.id.switcher_header)
        subheader = findViewById(R.id.switcher_subheader)
        subBack = findViewById(R.id.sub_back)
        subDot = findViewById(R.id.sub_dot)
        subTitle = findViewById(R.id.sub_title)
        subAdd = findViewById(R.id.sub_add)
        subMore = findViewById(R.id.sub_more)
        subAction = findViewById(R.id.sub_action)
        newTab = findViewById(R.id.switcher_new)
        menuButton = findViewById(R.id.switcher_menu)
        toggle = findViewById(R.id.switcher_toggle)
        toggleIncognito = findViewById(R.id.toggle_incognito)
        toggleNormal = findViewById(R.id.toggle_normal)
        toggleGroups = findViewById(R.id.toggle_groups)
        normalCount = findViewById(R.id.toggle_normal_count)
        searchRow = findViewById(R.id.switcher_search_row)
        searchBox = findViewById(R.id.search_box)
        search = findViewById(R.id.switcher_search)
        searchBack = findViewById(R.id.search_back)
        searchClear = findViewById(R.id.search_clear)
        addView(mover, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // 3.2.4: the pinned tabs' strip, over the cards' place at its search box's side (see placePinned).
        pinnedStrip.visibility = View.GONE
        (gridBox as ViewGroup).addView(pinnedStrip, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP))
        pinnedStrip.listener = object : PinnedStrip.Listener {
            override fun onTabChosen(tab: Tab) {
                if (!busy()) listener?.onTabChosen(tab)
            }

            override fun onTabHeld(chip: View, tab: Tab) {
                val a = context as? MainActivity ?: return
                if (busy() || !isOpen) return
                TabMenu.showAt(a, chip, tab) {}
            }
        }

        // The kit's text styles (their colours come with the pane's look, see applyPage).
        Ui.size(normalCount, Ui.Type.SMALL)
        Ui.size(search, Ui.Type.BODY)
        Ui.size(subTitle, Ui.Type.TITLE)
        Ui.size(subAction, Ui.Type.LABEL)
        Ui.size(findViewById(R.id.switcher_empty_title), Ui.Type.TITLE)
        Ui.size(findViewById(R.id.switcher_empty_text), Ui.Type.BODY_SECONDARY)

        val layout = GridLayoutManager(context, SwitcherPanes.columns(rows = false, gridWidthDp()))
        layout.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int) = if (adapter.items.getOrNull(position) is Item.Banner) layout.spanCount else 1
        }
        grid.layoutManager = layout
        grid.adapter = adapter
        // 3.0: a card that changed is redrawn in place, without the cross-fade of a new copy over it.
        grid.itemAnimator = listMotion
        ItemTouchHelper(DragAndSwipe()).attachToRecyclerView(grid)
        grid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING && mode == Mode.SEARCH) hideKeyboard()
            }
        })

        // 3.0.3: a press springs, as the toolbar's buttons do.
        Ui.pressable(newTab, Motion.PRESS_BUTTON)
        newTab.setOnClickListener { askNewTab(newTab, showingIncognito) }
        menuButton.setOnClickListener { showMenu() }
        toggleIncognito.setOnClickListener { setPane(Pane.INCOGNITO) }
        toggleNormal.setOnClickListener { setPane(Pane.TABS) }
        toggleGroups.setOnClickListener { setPane(Pane.GROUPS) }
        // 3.0.3: they spring when pressed, and holding the icon-only ones shows their names.
        for (v in listOf(toggleIncognito, toggleNormal, toggleGroups, menuButton, searchBack, searchClear)) {
            Ui.pressable(v, Motion.PRESS_ICON, morph = false)
        }
        for (v in listOf<View>(newTab, menuButton, toggleIncognito, toggleNormal, toggleGroups)) {
            v.contentDescription?.let { TooltipCompat.setTooltipText(v, it) }
        }
        // Swift for Android 10: a finger-sized place for the bar's 40 dp button.
        Ui.touchArea(newTab, header as ViewGroup)

        // 3.2.1: the search box is the way in to a search. It takes the keyboard only once tapped:
        // until then it can't have the focus, so nothing else gives it (and the keyboard) by accident.
        search.setOnClickListener { if (mode != Mode.SEARCH) setMode(Mode.SEARCH) }
        // Held, it starts a search too (not Android's own menu for a field it can't type in yet).
        search.setOnLongClickListener {
            if (mode == Mode.SEARCH) return@setOnLongClickListener false
            setMode(Mode.SEARCH)
            true
        }
        searchBack.setOnClickListener { back() }
        searchClear.setOnClickListener { search.setText("") }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val text = s?.toString().orEmpty()
                Motion.pop(searchClear, text.isNotEmpty())
                if (mode != Mode.SEARCH || text == query) return
                query = text
                refresh()
            }
        })
        search.setOnEditorActionListener { _, _, _ ->
            hideKeyboard()
            true
        }

        findViewById<View>(R.id.switcher_empty_new).setOnClickListener { v ->
            when {
                mode == Mode.SEARCH -> back()
                pane == Pane.GROUPS -> newTabGroup()
                else -> askNewTab(v, showingIncognito)
            }
        }
        for (v in listOf(subBack, subAdd, subMore, subAction)) Ui.pressable(v, Motion.PRESS_ICON, morph = false)
        subBack.setOnClickListener { back() }
        subTitle.setOnClickListener { openGroup?.let { renameGroup(it) } }
        subAdd.setOnClickListener { openGroup?.let { askNewTabIn(it) } }
        subMore.setOnClickListener { openGroup?.let { groupOptions(it) } }
        subAction.setOnClickListener { if (mode == Mode.INACTIVE) closeInactive() }
    }

    // ------------------------------------------------------------------ 3.2.1: coming over the page and leaving it

    /** What the grid waits for before it opens: the picture of [tab]'s page (the home page's when [home]), which is at [page]. */
    private class Opening(val tab: Tab, val page: Rect, val home: Boolean)

    /** The grid is open but shows nothing yet: it waits for the page's picture (see [open]). */
    private var opening: Opening? = null
    private val openAnyway = Runnable { startOpening() }

    /** What moves the grid over the page or off it now. */
    private var motion: ValueAnimator? = null

    /** Counts what was started: something that waited for a layout runs only if nothing newer was. */
    private var runs = 0

    /** How far the grid has come over the page: 0 none of it, 1 all of it (its bars are this solid). */
    private var shown = 0f

    /** Where the moving picture is now. */
    private var moverSpot: PageZoom.Spot? = null

    /** The tab whose picture is moving. */
    private var moverTab: Tab? = null

    /** The place of a card's picture, empty while its picture is on the way in or out. */
    private var hiddenBox: View? = null

    /** The button a new tab was asked from: the blank page grows out of it ([closeForNewTab]). */
    private var growFrom: View? = null

    /** A new tab was asked for and the grid is about to leave: it stays as it is until then. */
    private var frozen = false

    /**
     * 3.2.1: the home page as it last looked, to shrink into a new tab's card as the grid opens (and
     * grow out of it): taken from the screen whenever the grid opens over it. Kept in memory only,
     * and only for the kind of tab and the profile it was taken for. 3.2.3: the cards themselves show
     * the logo instead (see bindPicture).
     */
    private class HomeShot(val picture: Bitmap, val incognito: Boolean, val profile: Long)

    private var homeShot: HomeShot? = null

    private fun homePicture(tab: Tab): Bitmap? =
        homeShot?.takeIf { it.incognito == tab.incognito && (tab.incognito || it.profile == tab.profileId) }?.picture

    /** 3.2.2: what the open grid lies over (the address bar, the page), which says nothing to a screen reader meanwhile. */
    private val under = Underneath()

    /**
     * 3.2.2: while the grid is open, TalkBack doesn't find the address bar's buttons and the page
     * underneath it: everything in the screen that was put there before the grid (what comes over
     * the grid, a message, stays). [covers] false: they are as they were again.
     */
    private fun coverUnder(covers: Boolean) {
        val box = parent as? ViewGroup
        if (!covers || box == null) {
            under.restore()
            return
        }
        under.hide((0 until box.indexOfChild(this)).map { box.getChildAt(it) })
    }

    /**
     * Opens the grid. [page] is where the open tab's page is on the screen (in this view's
     * coordinates): its picture shrinks from there into its card. 3.2.1: as soon as that picture is
     * there ([pictureTaken], or the home page's own), or after [PageZoom.PICTURE_WAIT_MS] with the
     * one it has; until then the page stays in sight, as Chrome's does.
     */
    fun open(incognito: Boolean, page: Rect? = null) {
        placeBars()
        stopMotion()
        closing = false
        frozen = false
        growFrom = null
        pane = SwitcherPanes.opening(incognito)
        mode = Mode.PANE
        openGroup = null
        clearSearch()
        applyPage()
        refresh(scrollToCurrent = true)
        visibility = View.VISIBLE
        coverUnder(true)
        // 3.2.1: locked incognito tabs ask before their side shows (AppLock): it is told which side is up.
        AppLock.browserChanged(context)
        val tab = TabManager.current
        if (page == null || tab == null || !Motion.enabled(context)) {
            showGrid(true)
            shown = 1f
            listener?.onSwitcherBars(look.page, 1f)
            listener?.onSwitcherCovers(true)
            return
        }
        showGrid(false)
        shown = 0f
        notePage(page)
        val o = Opening(tab, Rect(page), tab.showsHome)
        opening = o
        postDelayed(openAnyway, PageZoom.PICTURE_WAIT_MS)
        // The home page's picture is taken here; a web page's by the screen, which says when ([pictureTaken]).
        if (o.home && !pictureHome(o)) post { if (opening === o) startOpening() }
    }

    /**
     * 3.2.1: [tab]'s page has just had its picture taken for the grid (the screen says so): its card
     * shows it, and a grid that waited for it comes over the page now.
     */
    fun pictureTaken(tab: Tab) {
        refreshTab(tab)
        // On its way already (the picture took too long): it moves on with the new one.
        if (moverTab === tab && mover.visibility == View.VISIBLE && !tab.showsHome) Thumbnails.cached(tab)?.let { showPicture(tab, it) }
        val o = opening ?: return
        if (o.tab === tab && !o.home) startOpening()
    }

    /**
     * A picture of the home page as it is on the screen now. It is Swift's own view, so Android can
     * copy it from the window (a web page is the engine's: MainActivity asks the engine for that).
     * Half the size: plenty for a card, and for the moment it stands in for the page. False when it
     * can't even be asked for.
     */
    private fun pictureHome(o: Opening): Boolean {
        val window = (context as? Activity)?.window ?: return false
        val from = Rect(o.page)
        val at = IntArray(2)
        getLocationInWindow(at)
        from.offset(at[0], at[1])
        if (from.width() < 2 || from.height() < 2) return false
        try {
            val shot = Bitmap.createBitmap(from.width() / 2, from.height() / 2, Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, from, shot, { result ->
                if (result == PixelCopy.SUCCESS) {
                    homeShot = HomeShot(shot, o.tab.incognito, o.tab.profileId)
                } else {
                    shot.recycle()
                }
                // Taken or not, there is nothing more to wait for.
                if (opening === o) startOpening()
            }, Handler(Looper.getMainLooper()))
            return true
        } catch (e: IllegalArgumentException) {
            L.w("The home page's picture for the tab grid couldn't be taken", e)
        } catch (e: OutOfMemoryError) {
            L.w("No memory for the home page's picture for the tab grid")
        }
        return false
    }

    /** The wait is over: the grid comes over the page, once its cards are in their places. */
    private fun startOpening() {
        val o = opening ?: return
        opening = null
        removeCallbacks(openAnyway)
        val run = ++runs
        whenLaidOut { if (run == runs && isOpen) comeOver(o) }
    }

    /**
     * [action] now if the cards are where they belong, otherwise right after the layout that puts
     * them there (before that frame is drawn), or a moment later should no frame come: the grid must
     * not stay open and unseen.
     */
    private fun whenLaidOut(action: () -> Unit) {
        if (isLaidOut && !isLayoutRequested && !grid.isLayoutRequested) {
            action()
            return
        }
        var done = false
        val once = {
            if (!done) {
                done = true
                action()
            }
        }
        doOnPreDraw { once() }
        postDelayed({ once() }, NO_FRAME_MS)
    }

    /**
     * The grid comes over the page: the page's picture shrinks into its card while the bar (over the
     * address bar, which so fades out), the search box and the other cards fade in. With its card
     * out of sight the grid only fades in.
     */
    private fun comeOver(o: Opening) {
        val tab = o.tab
        // From now on the grid's colour is behind everything but the bar: under the picture, which
        // covers the page's whole place at first.
        body.visibility = View.VISIBLE
        val place = placeOf(tab)
        var from: PageZoom.Spot? = null
        var to: PageZoom.Spot? = null
        if (place != null) {
            // What the screen shows now: the home page, or the page as just pictured (its card has that picture by now).
            val picture = if (o.home) homePicture(tab) else Thumbnails.cached(tab) ?: place.showing
            showMover(tab, picture)
            // 3.3.1: a new tab's card shows the logo: the new tab page's picture turns into that on its way.
            markMover(tab, place)
            hide(place.box)
            from = spotOf(o.page)
            to = place.spot(picture)
        }
        run(from, to, coming = true)
    }

    /** Closes the grid; with [page], the open tab's picture grows from its card to there, and the page shows. */
    fun close(page: Rect? = null) {
        // Before the keyboard is sent away (a search), which moves the screen's bottom.
        if (page != null) notePage(page)
        if (!startLeaving()) return
        val tab = TabManager.current
        if (page == null || tab == null || !leave(tab, page)) fadeAway()
        listener?.onSwitcherClosed()
    }

    /**
     * 3.2.1: a new tab was opened from the grid (see [Listener.onNewTab]): a blank page in its colour
     * grows from the button that asked for it to [page], where the new tab's page is, and the grid goes.
     */
    fun closeForNewTab(page: Rect) {
        val button = growFrom ?: newTab
        growFrom = null
        notePage(page)
        if (!startLeaving()) return
        val tab = TabManager.current
        val start = boxOf(button)
        if (tab == null || start == null) {
            fadeAway()
        } else {
            stopMotion(keep = true)
            // 3.3.1: the new tab page as it last looked, when there is a picture of it: a plain page in
            // its colour (black in a dark look) grew, then the page faded in over it.
            showMover(tab, if (tab.isHome) homePicture(tab) else null)
            val corner = Ui.dpf(context, NEW_TAB_RADIUS.toFloat())
            run(PageZoom.Spot(start.left.toFloat(), start.top.toFloat(), start.right.toFloat(), start.bottom.toFloat(), corner, corner), spotOf(page), coming = false)
        }
        listener?.onSwitcherClosed()
        // 3.2.1: the open tab is on screen again (see open).
        AppLock.browserChanged(context)
    }

    /**
     * What every way of closing starts with; false when there is nothing left to move: the grid
     * isn't open, or it had shown nothing yet, or nothing moves on this phone (it is gone at once then).
     */
    private fun startLeaving(): Boolean {
        if (visibility != View.VISIBLE || closing) return false
        val waited = opening != null
        opening = null
        removeCallbacks(openAnyway)
        runs++
        closing = true
        listener?.onSwitcherCovers(false)
        // 3.2.2: the page and the address bar are a screen reader's again from the moment the grid starts to go.
        coverUnder(false)
        hideKeyboard()
        ChromeMenu.dismiss(animate = false)
        // A pane's colour still on its way to another's: there at once (one colour leaves the screen).
        backgroundAnim?.let {
            backgroundAnim = null
            it.cancel()
            paintPage(look.page)
        }
        if (!waited && Motion.enabled(context)) return true
        stopMotion(keep = true)
        hideNow()
        listener?.onSwitcherBars(look.page, 0f)
        listener?.onSwitcherClosed()
        return false
    }

    /** [tab]'s picture grows from its card to [page]; false when its card isn't on screen. */
    private fun leave(tab: Tab, page: Rect): Boolean {
        // Still on its way in (the grid closed as it opened): back from where the picture is now.
        var from = moverSpot.takeIf { motion != null && mover.visibility == View.VISIBLE }
        val place = if (from == null) placeOf(tab) else null
        if (from == null && place == null) return false
        stopMotion(keep = true)
        if (place != null) {
            // The very picture its card shows, so nothing changes as it starts to grow; for a tab in a
            // group (its card shows four small ones), the tab's own.
            val picture = place.showing ?: if (tab.isHome) homePicture(tab) else Thumbnails.cached(tab)
            showMover(tab, picture)
            // 3.3.1: a new tab's card (its logo) turns into the new tab page's picture as it grows: it
            // was that picture at once, in the card's place, before it moved.
            if (markMover(tab, place)) mover.markShare = 1f
            hide(place.box)
            from = place.spot(picture)
        }
        run(from, spotOf(page), coming = false)
        return true
    }

    /** The whole grid fades away where it is (nothing to grow out of it). */
    private fun fadeAway() {
        stopMotion(keep = true)
        listener?.onSwitcherBars(look.page, 0f)
        Motion.anim(this, Motion.SHORT, Motion.exit).alpha(0f).withLayer().withEndAction { hideNow() }.start()
    }

    /**
     * Moves the picture from [from] to [to] (neither: nothing moves) while the grid comes over the
     * page ([coming]) or leaves it: the bars fade with the time, the cards with the picture (they are
     * nearly all there when it has shrunk half the way, as in Chrome), and on the way out stay until
     * the picture has grown over them. On from wherever a movement before this one had got to.
     */
    private fun run(from: PageZoom.Spot?, to: PageZoom.Spot?, coming: Boolean) {
        val moving = from != null && to != null
        // With no picture to cover the page's place, the cards fade in with their background; with one,
        // the background is there at once, under the picture, and the cards fade in on it.
        val bars = if (moving) listOf(header, subheader, searchRow) else listOf(header, subheader, body)
        val shownFrom = shown
        val shownTo = if (coming) 1f else 0f
        val cardsFrom = if (moving) gridBox.alpha else 1f
        // 3.3.1: a new tab's picture turning into its card (coming) or out of it, from wherever it is.
        val marking = moving && mover.hasMark
        val markFrom = mover.markShare
        // Each fades as one picture of itself, not every card and button on its own.
        for (v in bars + gridBox) {
            v.animate().cancel()
            v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }
        if (moving) {
            body.alpha = 1f
            body.setLayerType(View.LAYER_TYPE_NONE, null)
        } else {
            searchRow.alpha = 1f
            gridBox.alpha = 1f
        }
        val step = { t: Float ->
            val way = PageZoom.emphasized(t)
            shown = PageZoom.mix(shownFrom, shownTo, t)
            for (v in bars) v.alpha = shown
            if (from != null && to != null) {
                gridBox.alpha = if (coming) PageZoom.mix(cardsFrom, 1f, way) else PageZoom.mix(cardsFrom, 0f, t)
                // The page's end of the way reaches down to where the page ends now (see spotOf).
                val bottom = (hostHeight() - pageGap).toFloat()
                moveTo(PageZoom.between(if (coming) from.copy(bottom = bottom) else from, if (coming) to else to.copy(bottom = bottom), way))
                if (marking) mover.markShare = PageZoom.markShare(markFrom, way, coming)
            }
            listener?.onSwitcherBars(look.page, shown)
        }
        val animator = ValueAnimator.ofFloat(0f, 1f)
        motion = animator
        animator.duration = PageZoom.MS
        animator.interpolator = LinearInterpolator()
        animator.addUpdateListener { step(it.animatedFraction) }
        animator.addListener(object : AnimatorListenerAdapter() {
            private var stopped = false

            override fun onAnimationCancel(animation: Animator) {
                stopped = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (stopped || motion !== animation) return
                motion = null
                if (coming) arrived() else left()
            }
        })
        step(0f)
        animator.start()
    }

    /** The grid is over the page: the picture's own place shows again, and the picture fades into it. */
    private fun arrived() {
        shown = 1f
        showGrid(true)
        hiddenBox?.alpha = 1f
        hiddenBox = null
        if (mover.visibility == View.VISIBLE) {
            // 3.3.1: turned into the card it is over: nothing to fade (fading, its logo dimmed a moment).
            if (mover.hasMark && mover.markShare >= 1f) {
                putMoverAway()
            } else {
                Motion.anim(mover, PageZoom.SETTLE_MS, Motion.exit).alpha(0f).withEndAction { putMoverAway() }.start()
            }
        }
        listener?.onSwitcherBars(look.page, 1f)
        listener?.onSwitcherCovers(true)
    }

    /** The grid has left: only the picture is over the page still, and fades into the page itself. */
    private fun left() {
        shown = 0f
        column.visibility = View.INVISIBLE
        listener?.onSwitcherBars(look.page, 0f)
        if (mover.visibility == View.VISIBLE) {
            Motion.anim(mover, PageZoom.SETTLE_MS, Motion.exit).alpha(0f).withEndAction { hideNow() }.start()
        } else {
            hideNow()
        }
    }

    /** Gone, and as it has to be when it opens the next time. */
    private fun hideNow() {
        animate().cancel()
        visibility = View.GONE
        // 3.2.2: however it went.
        coverUnder(false)
        alpha = 1f
        putMoverAway()
        hiddenBox?.alpha = 1f
        hiddenBox = null
        showGrid(true)
        shown = 0f
        closing = false
        frozen = false
        growFrom = null
    }

    /**
     * Stops what is moving where it is. Unless [keep] (something else moves on from there), the
     * grid is put back as it is when open and still.
     */
    private fun stopMotion(keep: Boolean = false) {
        motion?.let {
            motion = null
            it.cancel()
        }
        animate().cancel()
        mover.animate().cancel()
        if (keep) return
        opening = null
        removeCallbacks(openAnyway)
        runs++
        alpha = 1f
        putMoverAway()
        hiddenBox?.alpha = 1f
        hiddenBox = null
        showGrid(true)
    }

    /** All of the grid shows, or none of it yet (the page under it does). */
    private fun showGrid(all: Boolean) {
        for (v in listOf(header, subheader, searchRow, gridBox)) {
            v.animate().cancel()
            v.alpha = if (all) 1f else 0f
            v.setLayerType(View.LAYER_TYPE_NONE, null)
        }
        column.visibility = View.VISIBLE
        body.alpha = 1f
        body.setLayerType(View.LAYER_TYPE_NONE, null)
        // Laid out either way, so the cards are in their places when the picture starts for one.
        body.visibility = if (all) View.VISIBLE else View.INVISIBLE
    }

    private fun showMover(tab: Tab, picture: Bitmap?) {
        mover.animate().cancel()
        moverTab = tab
        mover.alpha = 1f
        mover.cardMark(null)
        if (picture != null) {
            showPicture(tab, picture)
        } else {
            mover.setImageDrawable(null)
            mover.fill = pageColour(tab)
        }
        mover.visibility = View.VISIBLE
    }

    /** The moving picture shows [picture]; where that ends before the page does, the page's own colour goes on. */
    private fun showPicture(tab: Tab, picture: Bitmap) {
        mover.setImageBitmap(picture)
        val y = picture.height - 1
        val row = IntArray(BAND_SAMPLES) { i -> picture.getPixel(((i + 0.5f) * picture.width / BAND_SAMPLES).toInt().coerceIn(0, picture.width - 1), y) }
        mover.fill = PageZoom.bandColour(row, pageColour(tab))
    }

    private fun moveTo(spot: PageZoom.Spot) {
        moverSpot = spot
        mover.place(spot)
    }

    /**
     * 3.3.1: the moving picture gets the card it turns into when [tab]'s card shows a new tab's mark
     * (the logo, or incognito's) on its picture's colour, as big as the card's own ([Place.markPx]).
     * False when it doesn't.
     */
    private fun markMover(tab: Tab, place: Place): Boolean {
        if (!tab.isHome || place.markPx <= 0) return false
        val drawable = if (tab.incognito) {
            ContextCompat.getDrawable(context, R.drawable.ic_incognito)?.mutate()?.also { it.setTint(look.soft) } ?: return false
        } else {
            Ui.logo(context)
        }
        mover.cardMark(drawable, look.picture, place.markPx, if (softPictures()) SoftPictures.DIMMED else 255)
        return true
    }

    private fun putMoverAway() {
        mover.animate().cancel()
        mover.visibility = View.INVISIBLE
        mover.alpha = 1f
        mover.setImageDrawable(null)
        mover.cardMark(null)
        moverTab = null
        moverSpot = null
    }

    /** The picture's place stays empty while it is on the way in or out; the card's head stays. */
    private fun hide(box: View) {
        hiddenBox?.alpha = 1f
        hiddenBox = box
        box.alpha = 0f
    }

    /** The colour of [tab]'s page before anything is drawn on it. */
    private fun pageColour(tab: Tab): Int =
        color(if (tab.incognito) R.color.incognito_bg else if (tab.showsHome) R.color.home_bg else R.color.page_bg)

    /**
     * How far above the screen's bottom the page ends (the address bar's height when that is at the
     * bottom), as it was when the screen said where the page is ([notePage]). Kept apart from the
     * page's place, because the bottom itself may still be moving then: the keyboard on its way out,
     * when a tab found by a search is chosen or the grid opens from a search in the page.
     */
    private var pageGap = 0

    private fun notePage(page: Rect) {
        pageGap = hostHeight() - page.bottom
    }

    /** The height of what the grid fills (its own, before it was ever laid out, is 0). */
    private fun hostHeight(): Int = (parent as? View)?.height ?: height

    /** [page] as the picture's place there: as wide as the page, with square corners. */
    private fun spotOf(page: Rect) = PageZoom.Spot(page.left.toFloat(), page.top.toFloat(), page.right.toFloat(), page.bottom.toFloat())

    /** Where [v] is in the grid, or null when it isn't shown. */
    private fun boxOf(v: View): Rect? {
        if (!v.isShown || v.width <= 0 || v.height <= 0) return null
        val r = Rect()
        v.getDrawingRect(r)
        offsetDescendantRectToMyCoords(v, r)
        return r
    }

    /** The place of a card's picture: [box], at [at] in the grid, with these corners (px); [showing] is the picture in it now, if any. */
    private class Place(val box: View, val at: Rect, val cornerTop: Float, val cornerBottom: Float, val showing: Bitmap?, val markPx: Int = 0) {
        /** [picture] as its card draws it. */
        fun spot(picture: Bitmap?): PageZoom.Spot {
            val zoom = if (picture == null) 1f else PageZoom.zoomInCard(picture.width, picture.height, at.width().toFloat(), at.height().toFloat())
            return PageZoom.Spot(at.left.toFloat(), at.top.toFloat(), at.right.toFloat(), at.bottom.toFloat(), cornerTop, cornerBottom, zoom)
        }
    }

    /** Where [tab]'s picture is in the grid (its group's pictures for a tab in a group); null when that isn't on screen. */
    private fun placeOf(tab: Tab): Place? {
        val idx = adapter.items.indexOfFirst {
            (it is Item.TabCard && it.tab === tab) || (it is Item.GroupCard && it.group.id == tab.groupId)
        }
        val holder = if (idx >= 0) grid.findViewHolderForAdapterPosition(idx) else null
        val box = when (holder) {
            is CardHolder -> holder.thumbBox
            is RowHolder -> holder.thumbBox
            is GroupHolder -> holder.mosaic
            else -> null
        } ?: return null
        val at = boxOf(box) ?: return null
        if (at.isEmpty || !Rect(0, 0, width, height).intersect(at)) return null
        val row = holder is RowHolder
        val thumb = when (holder) {
            is CardHolder -> holder.thumb.takeIf { holder.tab === tab }
            is RowHolder -> holder.thumb.takeIf { holder.tab === tab }
            else -> null
        }
        // 3.3.1: how big the card's own mark is (a new tab's logo), for the moving picture's.
        val mark = when (holder) {
            is CardHolder -> holder.placeholder.takeIf { holder.tab === tab }
            is RowHolder -> holder.placeholder.takeIf { holder.tab === tab }
            else -> null
        }
        return Place(
            box, at,
            Ui.dpf(context, (if (row) ROW_PICTURE else TabCards.PICTURE_TOP).toFloat()),
            Ui.dpf(context, (if (row) ROW_PICTURE else TabCards.PICTURE_BOTTOM).toFloat()),
            (thumb?.drawable as? BitmapDrawable)?.bitmap,
            if (mark != null && mark.visibility == View.VISIBLE) minOf(mark.width, mark.height) else 0,
        )
    }

    /** While the grid comes, goes or waits for the page's picture, a touch does nothing. */
    private fun busy() = opening != null || motion != null || closing

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = busy() || super.onInterceptTouchEvent(ev)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // 3.2.2: back in a window while open: what is under it is hidden from a screen reader again.
        if (isOpen) coverUnder(true)
    }

    override fun onDetachedFromWindow() {
        // Its screen is going (closed, or made again in another look): nothing moves on without it.
        stopMotion(keep = true)
        removeCallbacks(openAnyway)
        backgroundAnim?.cancel()
        // 3.2.2: nothing stays hidden from a screen reader for a grid that is no longer there.
        coverUnder(false)
        super.onDetachedFromWindow()
    }

    // ------------------------------------------------------------------ the bars

    /** 3.0.12: the grid's own bars are at the bottom, near the thumb, when the address bar is (see [placeBars]). */
    private var barsAtBottom = false

    /** 3.2.3: the bars are as short as they can be (a turned phone, see [SwitcherPanes.compactBars]); null before they were placed. */
    private var barsCompact: Boolean? = null

    /**
     * 3.0.12: with the address bar at the bottom, the grid's bar and a group's go under the grid
     * too. 3.2.1: so does the search box, right above the bar. 3.2.3: on a short screen (a turned
     * phone) the bars are 48 dp and the search box keeps 4 dp from the bar and the cards, not 8.
     */
    private fun placeBars() {
        val bottom = SwiftApp.prefs.toolbarAtBottom
        val compact = SwitcherPanes.compactBars(resources.configuration.screenHeightDp)
        if (bottom == barsAtBottom && compact == barsCompact) return
        if (bottom != barsAtBottom) {
            column.removeView(header)
            column.removeView(subheader)
            body.removeView(searchRow)
            if (bottom) {
                column.addView(subheader)
                column.addView(header)
                body.addView(searchRow)
            } else {
                column.addView(header, 0)
                column.addView(subheader, 1)
                body.addView(searchRow, 0)
            }
        }
        barsAtBottom = bottom
        barsCompact = compact
        val bar = dp(if (compact) SwitcherPanes.BAR_COMPACT else SwitcherPanes.BAR)
        for (v in listOf(header, subheader)) v.layoutParams = v.layoutParams.apply { height = bar }
        // The search box keeps 8 dp from the bar, and the cards 8 dp from the search box (4 on a short screen).
        val gap = dp(SwitcherPanes.searchGap(compact))
        searchRow.layoutParams = searchRow.layoutParams.apply { height = dp(SEARCH_BOX) + gap }
        searchRow.setPadding(0, if (bottom) 0 else gap, 0, if (bottom) gap else 0)
        grid.setPadding(grid.paddingLeft, gap, grid.paddingRight, if (bottom) gap else dp(GRID_END))
        placePinned()
        setBottomShift(0f)
    }

    /**
     * 3.2.4: the pinned tabs' strip at the search box's side of the cards (above them, or under them
     * with the bars at the bottom), as far from the search box as the cards are, and the cards (and
     * the empty grid's words) after it. Nothing of it while it is hidden.
     */
    private fun placePinned() {
        val gap = dp(SwitcherPanes.searchGap(barsCompact == true))
        val bottom = barsAtBottom
        (pinnedStrip.layoutParams as FrameLayout.LayoutParams).let { lp ->
            val gravity = if (bottom) android.view.Gravity.BOTTOM else android.view.Gravity.TOP
            val height = dp(PinnedStrip.HEIGHT) + gap
            if (lp.gravity != gravity || lp.height != height) {
                lp.gravity = gravity
                lp.height = height
                pinnedStrip.layoutParams = lp
            }
        }
        pinnedStrip.setPadding(0, if (bottom) 0 else gap, 0, if (bottom) gap else 0)
        val room = if (pinnedStrip.visibility == View.VISIBLE) dp(PinnedStrip.HEIGHT) + gap else 0
        for (v in listOf(grid, empty)) {
            val lp = v.layoutParams as FrameLayout.LayoutParams
            val top = if (bottom) 0 else room
            val end = if (bottom) room else 0
            if (lp.topMargin != top || lp.bottomMargin != end) {
                lp.topMargin = top
                lp.bottomMargin = end
                v.layoutParams = lp
            }
        }
    }

    /** 3.2.4: [tabs], the pane's pinned ones, in their strip; with none (or where it has no place) there is no strip. */
    private fun showPinned(tabs: List<Tab>, current: Tab?) {
        val on = tabs.isNotEmpty()
        if (on) {
            val l = look
            pinnedStrip.show(tabs, current, PinnedStrip.Colours(l.card, l.text, l.soft, l.accent, l.onAccent, l.ripple, softPictures()))
        }
        val visibility = if (on) View.VISIBLE else View.GONE
        if (pinnedStrip.visibility == visibility) return
        pinnedStrip.visibility = visibility
        placePinned()
    }

    /** 3.0.12: the keyboard moved the bottom of the screen (MainActivity's BottomGlide): bars at the bottom ride with it. */
    fun setBottomShift(y: Float) {
        val t = if (barsAtBottom) y else 0f
        header.translationY = t
        subheader.translationY = t
        searchRow.translationY = t
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // The screen turned: as many cards a row as fit its width, and every card takes the new size.
        if (w != oldw && oldw > 0) post {
            // What was moving was going to places that are no more: it is there at once.
            motion?.end()
            // 3.2.3: and the bars as tall as the screen's height lets them be.
            placeBars()
            fitColumns()
            adapter.notifyDataSetChanged()
        }
    }

    /**
     * 3.2.3: the grid's width (dp) between its side paddings, from the screen's width now (the grid's
     * own may still be the one before the screen turned).
     */
    private fun gridWidthDp(): Float {
        val m = resources.displayMetrics
        return (m.widthPixels - grid.paddingLeft - grid.paddingRight) / m.density
    }

    /** What shows is a list of rows, not picture cards. */
    private fun showsRows() = SwitcherPanes.rows(pane, mode, asList)

    /** 3.2.3: as many cards a row as fit the width (two on a phone, five on a turned one); 3.0.4: the list one a row (two when wide). */
    private fun fitColumns() {
        val n = SwitcherPanes.columns(showsRows(), gridWidthDp())
        (grid.layoutManager as GridLayoutManager).let { if (it.spanCount != n) it.spanCount = n }
    }

    /** 3.0.4: picture cards or the compact list; the open tab stays in sight. */
    private fun switchLayout() {
        asList = !asList
        SwiftApp.prefs.tabsAsList = asList
        skipListMotion()
        refresh()
        val idx = adapter.items.indexOfFirst { (it is Item.TabCard && it.current) || (it is Item.GroupCard && it.current) }
        if (idx >= 0) grid.scrollToPosition(idx)
        if (grid.visibility == View.VISIBLE) Motion.fadeIn(grid, fromDy = 0, duration = Motion.SHORT)
    }

    /** 3.2.3: a pane itself shows (not a group, the inactive tabs or a search): Back closes the grid, or leaves Swift with no tab open. */
    val inPane: Boolean get() = mode == Mode.PANE

    /** Back from a group, the inactive tabs or a search; false when a pane itself is shown. */
    fun back(): Boolean {
        if (mode == Mode.PANE) return false
        setMode(Mode.PANE)
        return true
    }

    /** 3.2.1: another pane (the switch in the bar). */
    private fun setPane(to: Pane) {
        val wanted = SwitcherPanes.shown(to, TabManager.incognitoTabs().size)
        if (wanted == pane && mode == Mode.PANE) return
        val from = pane
        pane = wanted
        if (mode == Mode.SEARCH) clearSearch()
        mode = Mode.PANE
        openGroup = null
        val colourBefore = look.page
        applyPage()
        skipListMotion()
        refresh(scrollToCurrent = true)
        if (from != wanted) Motion.pageIn(grid, SwitcherPanes.direction(from, wanted))
        if (colourBefore != look.page) fadePageColour(colourBefore, look.page) else listener?.onSwitcherBars(look.page, shown)
        // 3.2.1: locked incognito tabs ask before their side shows (AppLock): it is told which side is up.
        AppLock.browserChanged(context)
    }

    /** 3.2.1: the normal tabs' side, for "See other tabs" on locked incognito tabs (AppLock). */
    fun showNormalTabs() = setPane(Pane.TABS)

    private fun setMode(m: Mode, group: TabGroup? = null) {
        if (mode == Mode.SEARCH && m != Mode.SEARCH) clearSearch()
        val leftGroup = openGroup
        val was = mode
        mode = m
        openGroup = group
        if (m == Mode.SEARCH) query = ""
        applyMode()
        skipListMotion()
        refresh(scrollToCurrent = m == Mode.PANE && leftGroup == null)
        if (m != Mode.PANE) {
            grid.scrollToPosition(0)
        } else if (leftGroup != null) {
            val idx = adapter.items.indexOfFirst { it is Item.GroupCard && it.group === leftGroup }
            if (idx >= 0) grid.scrollToPosition(idx)
        }
        Motion.pageIn(grid, if (m == Mode.PANE) Motion.BACK else Motion.FORWARD)
        // The bars that came fade in where they are (those at the bottom ride with the keyboard, so nothing moves them here).
        if (was != m) {
            val bars = SwitcherPanes.bars(m)
            for (v in listOfNotNull(header.takeIf { bars.top }, subheader.takeIf { bars.sub }, searchRow.takeIf { bars.search })) {
                v.animate().cancel()
                v.alpha = 0f
                Motion.anim(v, Motion.SHORT, Motion.enter).alpha(1f).start()
            }
        }
        if (m == Mode.SEARCH) {
            search.requestFocus()
            search.post {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    /** The next refresh has the whole list move as a page: the cards' own motion is off until it is laid out. */
    private fun skipListMotion() {
        if (grid.itemAnimator == null) return
        grid.itemAnimator = null
        grid.doOnNextLayout { grid.itemAnimator = listMotion }
        // Also when nothing in the list turns out to change.
        grid.requestLayout()
    }

    /** Updates the grid after tabs were opened, closed, moved or changed. */
    fun refresh(scrollToCurrent: Boolean = false) {
        if (frozen) return
        if (dragging) {
            refreshPending = true
            return
        }
        // 3.2.1: the incognito pane goes with its last tab, as in Chrome.
        if (SwitcherPanes.shown(pane, TabManager.incognitoTabs().size) != pane) {
            setPane(Pane.TABS)
            return
        }
        val current = TabManager.current
        val listed = if (showingIncognito) TabManager.incognitoTabs() else TabManager.profileTabs()
        val now = System.currentTimeMillis()
        val inactive = if (showingIncognito) emptyList() else listed.filter { TabManager.isInactive(it, now) }
        val group = openGroup
        if (mode == Mode.GROUP && (group == null || group !in TabManager.groups)) {
            mode = Mode.PANE
            openGroup = null
        }
        if (mode == Mode.INACTIVE && inactive.isEmpty()) mode = Mode.PANE
        applyMode()

        val items = ArrayList<Item>()
        // 3.2.4: the pane's pinned tabs, when they are in their strip and not cards.
        val strip = SwitcherPanes.pinnedStrip(pane, mode)
        val pinned = ArrayList<Tab>()
        when (mode) {
            Mode.PANE -> {
                // 3.2.1: the Tab groups pane lists the groups, in the order their cards have among the tabs.
                val groupsOnly = pane == Pane.GROUPS
                if (!groupsOnly && inactive.isNotEmpty()) items += Item.Banner(BANNER_INACTIVE, inactive.size)
                val hidden = inactive.toHashSet()
                val shownGroups = HashSet<Long>()
                for (t in listed) {
                    if (t in hidden) continue
                    val g = TabManager.groupOf(t)
                    if (strip && t.pinned) {
                        pinned += t
                    } else if (g == null) {
                        if (!groupsOnly) items += tabCard(t, current)
                    } else if (shownGroups.add(g.id)) {
                        val members = TabManager.tabsIn(g)
                        items += Item.GroupCard(
                            g, TabManager.groupTitle(g), g.color, members.size, members.take(4).map { it.id },
                            current != null && current.groupId == g.id,
                        )
                    }
                }
            }
            Mode.GROUP -> TabManager.tabsIn(openGroup!!).forEach { items += tabCard(it, current) }
            Mode.INACTIVE -> {
                items += Item.Banner(NOTE_INACTIVE, inactive.size)
                inactive.forEach { items += tabCard(it, current) }
            }
            Mode.SEARCH -> {
                val q = query.trim().lowercase()
                for (t in listed) {
                    if (com.swiftbrowser.core.SearchWords.found(q, t.displayTitle, t.url)) items += tabCard(t, current)
                }
            }
        }
        adapter.submit(items)
        showPinned(pinned, current)
        if (scrollToCurrent) {
            val idx = items.indexOfFirst { (it is Item.TabCard && it.current) || (it is Item.GroupCard && it.current) }
            if (idx >= 0) grid.scrollToPosition(idx)
        }
        val n = TabManager.profileTabs().size
        Motion.swapText(normalCount, if (n > 99) ":D" else n.toString())
        toggleNormal.contentDescription = if (n == 1) "1 tab" else "$n tabs"
        showSwitch()
        if (mode == Mode.GROUP) openGroup?.let { subTitle.text = TabManager.groupTitle(it) }
        showEmpty(items.none { it !is Item.Banner } && pinned.isEmpty())
    }

    private fun tabCard(t: Tab, current: Tab?) = Item.TabCard(t, t.displayTitle, t.url, t === current, t.pinned, TabRules.sound(t.playing, t.muted), if (mode == Mode.SEARCH) query.trim() else "")

    /** 3.0.4: [tab]'s sound started or stopped, or it was muted or unmuted: only its speaker is drawn again. */
    fun refreshSound(tab: Tab) {
        if (dragging) return
        val idx = adapter.items.indexOfFirst { it is Item.TabCard && it.tab === tab }
        if (idx < 0) return
        val item = adapter.items[idx] as Item.TabCard
        val sound = TabRules.sound(tab.playing, tab.muted)
        if (item.sound == sound) return
        adapter.items[idx] = item.copy(sound = sound)
        adapter.notifyItemChanged(idx, CHANGED_SOUND)
    }

    private fun showEmpty(isEmpty: Boolean) {
        // With no cards at all the list stays under it, so its last card's fade plays out (it has
        // nothing to draw after that); a banner with no cards to go with it is hidden, as ever.
        grid.visibility = if (isEmpty && mode != Mode.SEARCH && adapter.items.isNotEmpty()) View.GONE else View.VISIBLE
        if (!isEmpty) {
            empty.visibility = View.GONE
            return
        }
        val incognito = showingIncognito
        val searching = mode == Mode.SEARCH
        val groups = pane == Pane.GROUPS && !searching
        val soft = color(if (incognito) R.color.incognito_url else Looks.accent.container)
        val ink = color(if (incognito) R.color.incognito_text else Looks.accent.onContainer)
        findViewById<ImageView>(R.id.switcher_empty_icon).apply {
            // 3.0.5: no tabs at all: a small drawing, in the incognito page's own colours there; a search
            // that found nothing keeps its icon in a circle. Coloured here, not by a tint on the view,
            // which would wash out the drawing's two tones.
            if (searching) {
                setImageDrawable(Ui.icon(context, R.drawable.ic_search, ink))
                background = Ui.circle(soft)
                val p = dp(16)
                setPadding(p, p, p, p)
            } else {
                setImageDrawable(EmptyArt.TABS.drawable(context, soft, ink))
                background = null
                setPadding(0, 0, 0, 0)
            }
            val size = dp(if (searching) 64 else EmptyArt.sizeDp(context))
            if (layoutParams.width != size) {
                layoutParams.width = size
                layoutParams.height = size
                requestLayout()
            }
        }
        findViewById<TextView>(R.id.switcher_empty_title).apply {
            text = when {
                searching -> "No tabs found"
                groups -> "No tab groups"
                incognito -> "No incognito tabs"
                else -> "No open tabs"
            }
            setTextColor(look.text)
        }
        findViewById<TextView>(R.id.switcher_empty_text).apply {
            text = when {
                searching -> if (query.isBlank()) "" else "No tab has \"${query.trim()}\" in its title or address."
                groups -> "Hold a tab and drop it on another to put the two in a group."
                incognito -> "Incognito tabs keep no history. Their cookies and site data are deleted when the last one closes."
                else -> ""
            }
            setTextColor(look.soft)
            // 3.2.3: no empty line's room under the title (a turned phone has little height to spare).
            visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        }
        findViewById<TextView>(R.id.switcher_empty_new).apply {
            text = when {
                searching -> "Show all tabs"
                groups -> "New tab group"
                incognito -> "New incognito tab"
                else -> "New tab"
            }
            visibility = if (searching && query.isBlank()) View.GONE else View.VISIBLE
        }
        if (empty.visibility != View.VISIBLE) Motion.fadeIn(empty, fromDy = 12)
    }

    /**
     * A tab's picture or title changed. 3.0: only a new title, address or picture redraws its card,
     * and only that part of it: this comes with every step of the open tab's loading and ad count (up
     * to three times a second), and each time the whole card was made again and cross-faded.
     */
    fun refreshTab(tab: Tab) {
        if (dragging) return
        // 3.2.4: a pinned tab in its strip: its chip (the strip redraws only what changed).
        if (tab.pinned && pinnedStrip.visibility == View.VISIBLE) {
            val listed = if (showingIncognito) TabManager.incognitoTabs() else TabManager.profileTabs()
            showPinned(listed.filter { it.pinned }, TabManager.current)
        }
        val idx = adapter.items.indexOfFirst {
            (it is Item.TabCard && it.tab === tab) || (it is Item.GroupCard && tab.id in it.tabIds)
        }
        if (idx < 0) return
        val picture = Thumbnails.cached(tab)
        val newPicture = picture != null && shownPictures[tab.id]?.get() !== picture
        // Told once: a card out of sight takes it when it comes back.
        if (picture != null && newPicture) pictureShown(tab, picture)
        when (val item = adapter.items[idx]) {
            is Item.TabCard -> {
                val fresh = item.copy(title = tab.displayTitle, url = tab.url)
                when {
                    // Another page: its icon and placeholder may change too, so the whole card.
                    fresh.url != item.url -> {
                        adapter.items[idx] = fresh
                        adapter.notifyItemChanged(idx)
                    }
                    fresh.title != item.title -> {
                        adapter.items[idx] = fresh
                        adapter.notifyItemChanged(idx, if (newPicture) CHANGED_TITLE or CHANGED_PICTURE else CHANGED_TITLE)
                    }
                    newPicture -> adapter.notifyItemChanged(idx, CHANGED_PICTURE)
                }
            }
            // A group card shows the pictures of its first four tabs (those are its tabIds).
            is Item.GroupCard -> if (newPicture) adapter.notifyItemChanged(idx, CHANGED_PICTURE)
            is Item.Banner -> Unit
        }
    }

    /** [tab]'s card, drawn again (3.0.1: its "Keep loaded" mark changed). */
    private fun redrawCard(tab: Tab) {
        val idx = adapter.items.indexOfFirst { it is Item.TabCard && it.tab === tab }
        if (idx >= 0) adapter.notifyItemChanged(idx)
    }

    /** The picture each tab's card shows (3.0): a card is redrawn only for a new one. */
    private val shownPictures = HashMap<Long, java.lang.ref.WeakReference<Bitmap>>()

    private fun pictureShown(tab: Tab, bmp: Bitmap) {
        shownPictures[tab.id] = java.lang.ref.WeakReference(bmp)
    }

    private fun lookFor(pane: Pane): Look {
        if (pane != Pane.INCOGNITO) {
            return Look(
                color(R.color.switcher_bg), color(R.color.menu_button_bg), color(R.color.sheet_bg), color(R.color.surface_alt),
                color(R.color.tab_card_bg), color(R.color.tab_thumb_bg), color(R.color.text_primary), color(R.color.text_secondary),
                Ui.accent(context), Ui.onAccent(context), null,
            )
        }
        // Incognito's own: its page colour, the colour of what is raised on it, and for the accent and
        // the chosen pane's highlight what its menu has (ChromeMenu.incognito).
        val page = color(R.color.incognito_bg)
        val raised = color(R.color.incognito_url)
        val menu = (context as? Activity)?.let { ChromeMenu.incognito(it) }
        return Look(
            page, Tones.mix(page, raised, 0.5), menu?.panel ?: raised, raised, raised, page,
            color(R.color.incognito_text), color(R.color.incognito_hint),
            menu?.accent ?: color(R.color.incognito_text), menu?.onAccent ?: page, Ui.RIPPLE_ON_DARK,
        )
    }

    /** The bars and the page in the pane's look. */
    private fun applyPage() {
        look = lookFor(pane)
        val l = look
        backgroundAnim?.cancel()
        paintPage(l.page)
        val text = ColorStateList.valueOf(l.text)
        val soft = ColorStateList.valueOf(l.soft)
        // New tab: a rounded square in the accent.
        newTab.background = Ui.ripple(context, Ui.shape(context, l.accent, NEW_TAB_RADIUS), NEW_TAB_RADIUS, l.ripple)
        newTab.imageTintList = ColorStateList.valueOf(l.onAccent)
        newTab.contentDescription = if (showingIncognito) "New incognito tab" else "New tab"
        TooltipCompat.setTooltipText(newTab, newTab.contentDescription)
        // The switch: a card, and in it the chosen pane's button on a lighter square.
        toggle.background = Ui.shape(context, l.switchCard, SWITCH_RADIUS)
        for (b in listOf(toggleIncognito, toggleNormal, toggleGroups)) b.background = chosenBackground(l)
        normalCount.setTextColor(l.text)
        normalCount.background = MainActivity.tabCountBackground(context, l.text)
        toggleIncognito.imageTintList = text
        toggleGroups.imageTintList = text
        menuButton.imageTintList = text
        for (b in listOf(menuButton, subBack, subAdd, subMore, searchBack, searchClear)) b.background = Ui.rippleBorderless(context, l.ripple)
        // The search box: fully round, in the colour of the cards under it.
        searchBox.background = Ui.shape(context, l.box, SEARCH_BOX / 2)
        search.setTextColor(l.text)
        search.setHintTextColor(l.soft)
        search.hint = SwitcherPanes.searchHint(pane)
        Palette.cursor(search)
        searchBack.imageTintList = text
        searchClear.imageTintList = soft
        subBack.imageTintList = text
        subAdd.imageTintList = text
        subMore.imageTintList = text
        subTitle.setTextColor(l.text)
        subTitle.background = Ui.ripple(context, null, Ui.R_SMALL, l.ripple)
        subAction.setTextColor(l.accent)
        subAction.background = Ui.ripple(context, null, Ui.R_SMALL, l.ripple)
        showSwitch()
        adapter.notifyDataSetChanged()
    }

    /** The switch's buttons: incognito's only while incognito tabs are open; the chosen pane's is marked. */
    private fun showSwitch() {
        val buttons = SwitcherPanes.buttons(TabManager.incognitoTabs().size)
        toggleIncognito.visibility = if (Pane.INCOGNITO in buttons) View.VISIBLE else View.GONE
        toggleIncognito.isSelected = pane == Pane.INCOGNITO
        toggleNormal.isSelected = pane == Pane.TABS
        toggleGroups.isSelected = pane == Pane.GROUPS
    }

    /** The grid's colour behind the bars and behind the cards. */
    private fun paintPage(colour: Int) {
        header.setBackgroundColor(colour)
        subheader.setBackgroundColor(colour)
        body.setBackgroundColor(colour)
    }

    private fun applyMode() {
        val bars = SwitcherPanes.bars(mode)
        header.visibility = if (bars.top) View.VISIBLE else View.GONE
        subheader.visibility = if (bars.sub) View.VISIBLE else View.GONE
        searchRow.visibility = if (bars.search) View.VISIBLE else View.GONE
        searchBack.visibility = if (bars.back) View.VISIBLE else View.GONE
        // 16 dp from the side, or right after the Back arrow.
        (searchBox.layoutParams as MarginLayoutParams).let { lp ->
            val start = if (bars.back) 0 else dp(Ui.MARGIN)
            if (lp.marginStart != start) {
                lp.marginStart = start
                searchBox.layoutParams = lp
            }
        }
        // Only a search has the keyboard (see the search box's own tap).
        val searching = mode == Mode.SEARCH
        if (search.isFocusableInTouchMode != searching) {
            search.isFocusable = searching
            search.isFocusableInTouchMode = searching
        }
        if (!bars.sub) return
        val group = openGroup
        subDot.visibility = if (mode == Mode.GROUP) View.VISIBLE else View.GONE
        if (group != null) subDot.backgroundTintList = ColorStateList.valueOf(groupColour(group.color))
        subTitle.isClickable = mode == Mode.GROUP
        subTitle.text = when (mode) {
            Mode.GROUP -> group?.let { TabManager.groupTitle(it) }.orEmpty()
            Mode.INACTIVE -> "Inactive tabs"
            else -> ""
        }
        subTitle.contentDescription = if (mode == Mode.GROUP) "${subTitle.text}. Tap to rename" else null
        subAdd.visibility = if (mode == Mode.GROUP) View.VISIBLE else View.GONE
        subMore.visibility = if (mode == Mode.GROUP) View.VISIBLE else View.GONE
        subAction.visibility = if (mode == Mode.INACTIVE) View.VISIBLE else View.GONE
        subAction.text = "Close all"
    }

    /** The square behind the chosen pane's button in the switch. */
    private fun chosenBackground(l: Look) = Ui.ripple(
        context,
        StateListDrawable().apply {
            // 3.0.3: the panes' buttons cross-fade as you switch, instead of jumping.
            setEnterFadeDuration(Motion.SHORT.toInt())
            setExitFadeDuration(Motion.SHORT.toInt())
            addState(intArrayOf(android.R.attr.state_selected), Ui.shape(context, l.chosen, CHOSEN_RADIUS))
            addState(intArrayOf(), Ui.shape(context, Color.TRANSPARENT, CHOSEN_RADIUS))
        },
        CHOSEN_RADIUS, l.ripple,
    )

    private var backgroundAnim: ValueAnimator? = null

    /** The page's colour going from [from] to [to] (normal tabs to incognito ones or back), over the same time as the pane's own move. */
    private fun fadePageColour(from: Int, to: Int) {
        backgroundAnim?.cancel()
        backgroundAnim = ValueAnimator.ofArgb(from, to).apply {
            duration = Motion.PAGE_MS
            interpolator = Motion.page
            addUpdateListener {
                val c = it.animatedValue as Int
                paintPage(c)
                listener?.onSwitcherBars(c, shown)
            }
            start()
        }
    }

    /** The search is over: its box is empty again and lets go of the keyboard. */
    private fun clearSearch() {
        query = ""
        if (search.text.isNotEmpty()) search.setText("")
        hideKeyboard()
    }

    private fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(windowToken, 0)
        search.clearFocus()
    }

    private fun color(res: Int) = Palette.color(context, res)

    /**
     * 3.2.4: group colour [index] as it reads on the pane shown: on incognito's dark grey its dark
     * look's lighter shade, in the light look too (the light look's deep shade hardly showed there).
     */
    private fun groupColour(index: Int): Int =
        Palette.colorFor(context, Palette.isNight(context) || showingIncognito, TabGroup.colorRes(index))

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** 3.0.5: tabs' pictures and icons a little dimmer in the dark look; incognito's dark cards count as dark. */
    private fun softPictures() = showingIncognito || Palette.isNight(context)

    // ------------------------------------------------------------------ 3.2.1: the bar's buttons and its menu

    /** A new tab is asked for from [button]: the screen opens it and the grid leaves, a blank page growing out of the button. */
    private fun askNewTab(button: View, incognito: Boolean) {
        if (busy()) return
        growFrom = button
        frozen = true
        listener?.onNewTab(incognito)
        // The screen didn't take the grid away (it has no page to show): as it was.
        if (!closing) frozen = false
    }

    private fun askNewTabIn(group: TabGroup) {
        if (busy()) return
        growFrom = subAdd.takeIf { it.isShown }
        frozen = true
        listener?.onNewTabInGroup(group)
        if (!closing) frozen = false
    }

    /**
     * The ⋮ menu, as Chrome's: its own entries first, then, after a line, what Swift's grid offered
     * in its bar before 3.2.1 and has no other place now.
     */
    private fun showMenu() {
        val a = context as? MainActivity ?: return
        if (busy()) return
        val incognito = showingIncognito
        val any = (if (incognito) TabManager.incognitoTabs() else TabManager.profileTabs()).isNotEmpty()
        val entries = listOf(
            ChromeMenu.Item(R.drawable.ic_new_tab_box, "New tab") { askNewTab(newTab, false) },
            ChromeMenu.Item(R.drawable.ic_incognito, "New Incognito tab") { askNewTab(newTab, true) },
            ChromeMenu.Item(R.drawable.ic_tab_group, "New tab group") { newTabGroup() },
            ChromeMenu.Item(R.drawable.ic_close, if (incognito) "Close incognito tabs" else "Close all tabs", enabled = any) { closeAll() },
            ChromeMenu.Item(R.drawable.ic_delete, "Delete browsing data") { ClearData.show(a) },
            ChromeMenu.Item(R.drawable.ic_settings, "Settings") { a.openList(SettingsActivity::class.java) },
            ChromeMenu.Divider,
            ChromeMenu.Item(if (asList) R.drawable.ic_grid_view else R.drawable.ic_view_list, if (asList) "Show as a grid" else "Show as a list") { switchLayout() },
            ChromeMenu.Item(R.drawable.ic_reopen, "Recent tabs") { a.openList(RecentTabsActivity::class.java) },
        )
        ChromeMenu.show(a, menuButton, entries, look = if (incognito) ChromeMenu.incognito(a) else ChromeMenu.look(a))
    }

    /**
     * "New tab group": a group is made of tabs, so, as in Chrome, a new tab in a group of its own;
     * the group shows, and its name is asked for.
     */
    private fun newTabGroup() {
        val a = context as? MainActivity ?: return
        if (busy()) return
        val tab = TabManager.newTab(incognito = showingIncognito)
        val group = TabManager.newGroupWith(tab)
        setMode(Mode.GROUP, group)
        Sheets.renameGroup(a, group)
    }

    /** Normal tabs close at once, with Undo (2.3); incognito ones ask first, as their data goes for good (as the main menu does it). */
    private fun closeAll() {
        if (!showingIncognito) {
            TabManager.closeAll(false)
            return
        }
        Dialogs.confirm(context, "Close all incognito tabs?", "Their cookies and site data are deleted.", "Close all", danger = true) {
            TabManager.closeAll(true)
        }
    }

    // ------------------------------------------------------------------ groups and inactive tabs

    private fun renameGroup(group: TabGroup) {
        val activity = context as? MainActivity ?: return
        Sheets.renameGroup(activity, group)
    }

    private fun groupOptions(group: TabGroup) {
        val activity = context as? MainActivity ?: return
        Sheets.groupOptions(activity, group) { askNewTabIn(group) }
    }

    private fun closeInactive() {
        val now = System.currentTimeMillis()
        val inactive = TabManager.profileTabs().filter { TabManager.isInactive(it, now) }
        TabManager.closeTabs(inactive, undoable = true)
    }

    /**
     * A card held where cards can't be dragged (3.0: a search, the inactive tabs; 3.2.1: the list of
     * groups): its menu at once. Elsewhere the menu comes from a drag let go without moving, so
     * holding one there did nothing.
     */
    private fun heldInList(h: RecyclerView.ViewHolder): Boolean {
        if (SwitcherPanes.canArrange(pane, mode)) return false
        val item = adapter.items.getOrNull(h.bindingAdapterPosition) ?: return false
        Haptics.hold(h.itemView)
        if (mode == Mode.SEARCH) hideKeyboard()
        cardMenu(h.itemView, item)
        return true
    }

    /**
     * Menu for a card that was held and let go without moving it. 3.2.2: Chrome's popup menu at the
     * card (it was a sheet from the bottom of the screen), over [card], or over the cards' place
     * should the card have left the screen meanwhile.
     */
    private fun cardMenu(card: View, item: Item) {
        val activity = context as? MainActivity ?: return
        // The grid is on its way out (a tab was chosen as the card was let go): no menu over the page.
        if (!isOpen) return
        val anchor = card.takeIf { it.isAttachedToWindow } ?: grid
        when (item) {
            // 3.0.4: the same choices as holding a tab in the group strip (with pinning and muting).
            is Item.TabCard -> TabMenu.showAt(activity, anchor, item.tab) { redrawCard(item.tab) }
            is Item.GroupCard -> {
                val group = item.group
                val entries = listOf(
                    ChromeMenu.Item(R.drawable.ic_edit, "Rename group") { Sheets.renameGroup(activity, group) },
                    ChromeMenu.Item(R.drawable.ic_layers, "Ungroup (the tabs stay open)") { TabManager.ungroup(group) },
                    ChromeMenu.Item(R.drawable.ic_close, "Close group") { TabManager.closeGroup(group) },
                )
                ChromeMenu.show(activity, anchor, entries, look = if (showingIncognito) ChromeMenu.incognito(activity) else ChromeMenu.look(activity))
            }
            is Item.Banner -> return
        }
    }

    // ------------------------------------------------------------------ dragging

    /** Saves the order the cards were dragged into. */
    private fun commitOrder() {
        if (!SwitcherPanes.canArrange(pane, mode)) return
        val listed = if (showingIncognito) TabManager.incognitoTabs() else TabManager.profileTabs()
        val order = ArrayList<Tab>(listed.size)
        when (mode) {
            Mode.PANE -> {
                for (item in adapter.items) {
                    when (item) {
                        is Item.TabCard -> order += item.tab
                        is Item.GroupCard -> order += TabManager.tabsIn(item.group)
                        is Item.Banner -> Unit
                    }
                }
                // Inactive tabs (not shown in the grid) keep their order, after the others.
                val placed = order.toHashSet()
                listed.filterTo(order) { it !in placed }
            }
            Mode.GROUP -> {
                val groupId = openGroup?.id ?: return
                val inGroup = adapter.items.filterIsInstance<Item.TabCard>().map { it.tab }
                var i = 0
                for (t in listed) order += if (t.groupId == groupId && i < inGroup.size) inGroup[i++] else t
            }
            else -> return
        }
        TabManager.reorder(order)
    }

    /** While dragging a tab over another card, finds the card under its middle. */
    private fun trackMerge(rv: RecyclerView, dragged: RecyclerView.ViewHolder, dX: Float, dY: Float) {
        val draggedItem = adapter.items.getOrNull(dragged.bindingAdapterPosition)
        // 3.0.4: a pinned tab is in no group: it joins none, and none joins it.
        if (mode != Mode.PANE || draggedItem !is Item.TabCard || draggedItem.tab.pinned) return
        val v = dragged.itemView
        val cx = v.left + dX + v.width / 2f
        val cy = v.top + dY + v.height / 2f
        var hit: RecyclerView.ViewHolder? = null
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i)
            if (child === v) continue
            val h = rv.getChildViewHolder(child)
            val item = adapter.items.getOrNull(h.bindingAdapterPosition)
            if ((item !is Item.TabCard || item.tab.pinned) && item !is Item.GroupCard) continue
            val insetX = child.width * 0.25f
            val insetY = child.height * 0.25f
            if (cx > child.left + insetX && cx < child.right - insetX && cy > child.top + insetY && cy < child.bottom - insetY) {
                hit = h
                break
            }
        }
        if (hit === mergeCandidate) return
        mergeCandidate = hit
        removeCallbacks(mergeCheck)
        setMergeTarget(null)
        if (hit != null) postDelayed(mergeCheck, MERGE_HOLD_MS)
    }

    /** The ring that marks a card as the one a dragged tab will join. */
    private fun ringOf(holder: RecyclerView.ViewHolder): View? = when (holder) {
        is CardHolder -> holder.selected
        is GroupHolder -> holder.selected
        is RowHolder -> holder.selected
        else -> null
    }

    /** Shows which card the dragged tab will join when let go. */
    private fun setMergeTarget(holder: RecyclerView.ViewHolder?) {
        if (holder === mergeHolder) return
        mergeHolder?.let { old ->
            Motion.anim(old.itemView, Motion.SHORT).scaleX(1f).scaleY(1f).start()
            ringOf(old)?.visibility = View.GONE
        }
        mergeHolder = holder
        draggedHolder?.itemView?.let { d ->
            val scale = if (holder != null) 0.9f else 1.05f
            Motion.anim(d, Motion.SHORT).alpha(if (holder != null) 0.55f else 1f).scaleX(scale).scaleY(scale).start()
        }
        if (holder == null) return
        val v = holder.itemView
        Motion.anim(v, Motion.SHORT).scaleX(0.92f).scaleY(0.92f).start()
        // 3.2.1: the open tab's card is filled with the accent, so its ring is in the colour on that.
        val open = when (val item = adapter.items.getOrNull(holder.bindingAdapterPosition)) {
            is Item.TabCard -> item.current
            is Item.GroupCard -> item.current
            else -> false
        }
        ringOf(holder)?.let {
            it.background = ring(if (open) look.onAccent else look.accent)
            it.visibility = View.VISIBLE
        }
        Haptics.tick(v)
    }

    /** A line round a card (the one a dragged tab is about to join), with the card's own corners. */
    private fun ring(colour: Int) = GradientDrawable().apply {
        val width = (2.5f * resources.displayMetrics.density).toInt()
        // 3.0.5: a line is drawn on its shape's edge, half of it outside: its own outer edge follows the card's corner.
        cornerRadius = dp(TabCards.RADIUS) - width / 2f
        setStroke(width, colour)
    }

    private inner class DragAndSwipe : ItemTouchHelper.Callback() {
        override fun getMovementFlags(rv: RecyclerView, vh: RecyclerView.ViewHolder): Int {
            val item = adapter.items.getOrNull(vh.bindingAdapterPosition) ?: return 0
            if (item is Item.Banner) return 0
            val drag = if (SwitcherPanes.canArrange(pane, mode)) {
                ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
            } else {
                0
            }
            // 3.0.4: a pinned tab can't be swiped away (its menu still closes it).
            val swipe = if (item is Item.TabCard && item.tab.pinned) 0 else ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
            return makeMovementFlags(drag, swipe)
        }

        // Held cards where they can't be dragged open their menu instead (their own long click does
        // it, 3.0, heldInList).
        override fun isLongPressDragEnabled() = true

        override fun canDropOver(rv: RecyclerView, current: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            val to = adapter.items.getOrNull(target.bindingAdapterPosition)
            if (to !is Item.TabCard && to !is Item.GroupCard) return false
            // 3.0.4: pinned tabs move only among themselves, and the others only after them.
            return pinned(adapter.items.getOrNull(current.bindingAdapterPosition)) == pinned(to)
        }

        private fun pinned(item: Item?) = item is Item.TabCard && item.tab.pinned

        override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            // Over the middle of a card the tab is about to join it rather than swap places.
            if (mergeHolder != null || mergeCandidate === target) return false
            val from = vh.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (from < 0 || to < 0 || adapter.items.getOrNull(to) is Item.Banner) return false
            adapter.move(from, to)
            moved = true
            return true
        }

        override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
            when (val item = adapter.items.getOrNull(vh.bindingAdapterPosition)) {
                is Item.TabCard -> TabManager.close(item.tab, undoable = true)
                is Item.GroupCard -> TabManager.closeGroup(item.group)
                else -> refresh()
            }
        }

        override fun onSelectedChanged(vh: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(vh, actionState)
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && vh != null) {
                draggedHolder = vh
                dragging = true
                moved = false
                maxDrag = 0f
                mergeCandidate = null
                Haptics.hold(vh.itemView)
                // A press and this lift would both move its scale: it has no press while it is held.
                vh.itemView.stateListAnimator = null
                // Over the other cards, for as long as it is held.
                Motion.anim(vh.itemView, Motion.SHORT).scaleX(1.05f).scaleY(1.05f).translationZ(Ui.dpf(context, DRAG_RAISE_DP)).start()
            } else if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && vh != null) {
                // Its fade (onChildDraw) from one layer, not a copy of everything in it on every frame.
                vh.itemView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            }
        }

        override fun onChildDraw(
            c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder, dX: Float, dY: Float, actionState: Int, active: Boolean,
        ) {
            if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE) {
                vh.itemView.alpha = 1f - (abs(dX) / vh.itemView.width.coerceAtLeast(1)).coerceIn(0f, 0.8f)
            } else if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && active) {
                maxDrag = maxOf(maxDrag, hypot(dX, dY))
                trackMerge(rv, vh, dX, dY)
            }
            super.onChildDraw(c, rv, vh, dX, dY, actionState, active)
        }

        override fun clearView(rv: RecyclerView, vh: RecyclerView.ViewHolder) {
            super.clearView(rv, vh)
            val v = vh.itemView
            v.setLayerType(View.LAYER_TYPE_NONE, null)
            // A fade still running on it (over another card) would otherwise end after this.
            v.animate().cancel()
            v.alpha = 1f
            // Its press comes back once it has settled: given back now, it would fight this.
            Motion.anim(v, Motion.SHORT).scaleX(1f).scaleY(1f).translationZ(0f).withEndAction { givePressBack(vh) }.start()
            if (!dragging) return
            dragging = false
            draggedHolder = null
            removeCallbacks(mergeCheck)
            val target = mergeHolder?.let { adapter.items.getOrNull(it.bindingAdapterPosition) }
            setMergeTarget(null)
            mergeCandidate = null
            val item = adapter.items.getOrNull(vh.bindingAdapterPosition)
            when {
                target != null && item is Item.TabCard -> when (target) {
                    is Item.TabCard -> TabManager.groupWith(item.tab, target.tab)
                    is Item.GroupCard -> TabManager.addToGroup(item.tab, target.group)
                    else -> Unit
                }
                moved -> commitOrder()
                maxDrag < slop && item != null -> post { cardMenu(vh.itemView, item) }
            }
            if (refreshPending || target != null || moved) {
                refreshPending = false
                refresh()
            }
        }
    }

    // ------------------------------------------------------------------ cards

    private sealed class Item {
        /** 3.0.4: with whether it is pinned and what its speaker shows. */
        data class TabCard(
            val tab: Tab, val title: String, val url: String, val current: Boolean,
            val pinned: Boolean = false, val sound: TabRules.Sound = TabRules.Sound.NONE,
            /** The search word marked in its title (a search only). */
            val mark: String = "",
        ) : Item()

        data class GroupCard(
            val group: TabGroup, val title: String, val color: Int, val count: Int, val tabIds: List<Long>, val current: Boolean,
        ) : Item()

        data class Banner(val kind: Int, val count: Int) : Item()
    }

    private class CardHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.card_icon)
        val title: TextView = view.findViewById(R.id.card_title)
        val close: ImageButton = view.findViewById(R.id.card_close)
        val thumbBox: View = view.findViewById(R.id.card_thumb_box)
        val thumb: TabPicture = view.findViewById(R.id.card_thumb)
        val placeholder: ImageView = view.findViewById(R.id.card_placeholder)

        /** 3.2.1: the ring of the card a dragged tab is about to join (the open tab's card is filled, not ringed). */
        val selected: View = view.findViewById(R.id.card_selected)

        /** 3.0.4: the speaker while it plays sound or is muted. */
        val sound: ImageButton = view.findViewById(R.id.card_sound)
        var tab: Tab? = null

        /** 3.0.3: the site's name under its icon while the tab has no picture (or only a black one). */
        val placeholderName: TextView = TextView(view.context).apply {
            Ui.size(this, Ui.Type.CAPTION, keepFont = true)
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = android.view.Gravity.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = View.GONE
        }

        init {
            (thumbBox as FrameLayout).addView(placeholderName, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER).apply {
                val side = Ui.dp(view.context, 12)
                setMargins(side, 0, side, 0)
            })
            placeholderName.translationY = Ui.dp(view.context, 38).toFloat()
            // 3.2.1: Chrome's shape: the picture's corners follow the card's own at the bottom, smaller at the top.
            thumb.corners(Ui.dpf(view.context, TabCards.PICTURE_TOP.toFloat()), Ui.dpf(view.context, TabCards.PICTURE_BOTTOM.toFloat()))
            fadingTitle(title)
            Ui.pressable(close, Motion.PRESS_ICON)
            Ui.pressable(sound, Motion.PRESS_ICON)
            // 3.0: a finger-sized place to close it; the 40 dp button fits its title row.
            Ui.touchArea(close, view as ViewGroup)
            // Swift for Android 10: and to mute it.
            Ui.touchArea(sound, view)
        }
    }

    /** 3.0.4: a tab, or a group, as a row of the list (item_tab_row). */
    private class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
        val thumbBox: View = view.findViewById(R.id.row_thumb_box)
        val thumb: TabPicture = view.findViewById(R.id.row_thumb)
        val placeholder: ImageView = view.findViewById(R.id.row_placeholder)
        val title: TextView = view.findViewById(R.id.row_title)
        val host: TextView = view.findViewById(R.id.row_host)
        val sound: ImageButton = view.findViewById(R.id.row_sound)
        val close: ImageButton = view.findViewById(R.id.row_close)
        val selected: View = view.findViewById(R.id.row_selected)
        var tab: Tab? = null
        var group: TabGroup? = null

        init {
            val corner = Ui.dpf(view.context, ROW_PICTURE.toFloat())
            thumb.corners(corner, corner)
            // 3.2.1: a row's two lines as rows have them everywhere.
            Ui.size(title, Ui.Type.BODY)
            Ui.size(host, Ui.Type.BODY_SECONDARY)
            Ui.pressable(close, Motion.PRESS_ICON)
            Ui.pressable(sound, Motion.PRESS_ICON)
            // Swift for Android 10: finger-sized places for the small buttons.
            Ui.touchArea(close, view as ViewGroup)
            Ui.touchArea(sound, view)
        }
    }

    private class GroupHolder(view: View) : RecyclerView.ViewHolder(view) {
        val dot: View = view.findViewById(R.id.group_dot)
        val title: TextView = view.findViewById(R.id.group_title)
        val count: TextView = view.findViewById(R.id.group_count)
        val close: ImageButton = view.findViewById(R.id.group_close)
        val mosaic: View = view.findViewById(R.id.group_mosaic)
        val thumbs: List<TabPicture> = listOf(
            view.findViewById(R.id.group_thumb0), view.findViewById(R.id.group_thumb1),
            view.findViewById(R.id.group_thumb2), view.findViewById(R.id.group_thumb3),
        )
        val selected: View = view.findViewById(R.id.group_selected)
        var group: TabGroup? = null

        init {
            // 3.2.1: together the four pictures have a tab's picture's shape; between them their corners are small.
            val top = Ui.dpf(view.context, TabCards.PICTURE_TOP.toFloat())
            val bottom = Ui.dpf(view.context, TabCards.PICTURE_BOTTOM.toFloat())
            val inner = Ui.dpf(view.context, Ui.R_XSMALL.toFloat())
            thumbs[0].corners(top, inner, inner, inner)
            thumbs[1].corners(inner, top, inner, inner)
            thumbs[2].corners(inner, inner, inner, bottom)
            thumbs[3].corners(inner, inner, bottom, inner)
            fadingTitle(title)
            Ui.size(count, Ui.Type.SMALL)
            Ui.pressable(close, Motion.PRESS_ICON)
            // 3.0: as on a tab's card.
            Ui.touchArea(close, view as ViewGroup)
        }
    }

    private class BannerHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.banner_icon)
        val title: TextView = view.findViewById(R.id.banner_title)
        val text: TextView = view.findViewById(R.id.banner_text)
        val chevron: ImageView = view.findViewById(R.id.banner_chevron)

        init {
            Ui.size(title, Ui.Type.BODY)
            Ui.size(text, Ui.Type.BODY_SECONDARY)
        }
    }

    private inner class GridAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        var items: MutableList<Item> = ArrayList()
            private set

        /** What it shows is drawn as rows (the list, the Tab groups pane), not as cards. */
        private var rows = false

        fun submit(newItems: List<Item>) {
            // 3.2.1: cards become rows, or rows cards (another pane, the list asked for): each is made again.
            val asRows = showsRows()
            if (asRows != rows) {
                rows = asRows
                items = ArrayList(newItems)
                fitColumns()
                notifyDataSetChanged()
                return
            }
            fitColumns()
            val old = items
            val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize() = old.size
                override fun getNewListSize() = newItems.size
                override fun areItemsTheSame(o: Int, n: Int) = sameItem(old[o], newItems[n])
                override fun areContentsTheSame(o: Int, n: Int) = old[o] == newItems[n]

                // Only the search word changed (typing): just the title is drawn again.
                override fun getChangePayload(o: Int, n: Int): Any? {
                    val a = old[o]
                    val b = newItems[n]
                    return if (a is Item.TabCard && b is Item.TabCard && a.copy(mark = b.mark) == b) CHANGED_TITLE else null
                }
            })
            items = ArrayList(newItems)
            diff.dispatchUpdatesTo(this)
        }

        private fun sameItem(a: Item, b: Item) = when {
            a is Item.TabCard && b is Item.TabCard -> a.tab === b.tab
            a is Item.GroupCard && b is Item.GroupCard -> a.group === b.group
            a is Item.Banner && b is Item.Banner -> a.kind == b.kind
            else -> false
        }

        fun move(from: Int, to: Int) {
            val item = items.removeAt(from)
            items.add(to, item)
            notifyItemMoved(from, to)
        }

        override fun getItemCount() = items.size

        override fun getItemViewType(position: Int) = when (items[position]) {
            is Item.TabCard -> if (rows) TYPE_TAB_ROW else TYPE_TAB
            is Item.GroupCard -> if (rows) TYPE_GROUP_ROW else TYPE_GROUP
            is Item.Banner -> TYPE_BANNER
        }

        /**
         * The picture height for the grid's width now. Worked out on every bind, not once per card:
         * cards made while the screen was turned (a full-screen video) would otherwise come back
         * taller than the others. 3.2.1: in Chrome's shape ([TabCards]).
         */
        private fun thumbHeight(): Int {
            // The screen's width now: the grid's own may still be the one before the screen turned.
            val width = resources.displayMetrics.widthPixels - grid.paddingLeft - grid.paddingRight
            // 3.2.3: as many across as fit, each in Chrome's shape (a turned phone's were flattened).
            return TabCards.pictureHeight(width, resources.displayMetrics.density, TabCards.across(gridWidthDp()))
        }

        private fun fitHeight(v: View) {
            val h = thumbHeight()
            if (v.layoutParams.height != h) {
                v.layoutParams.height = h
                v.requestLayout()
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                TYPE_TAB -> {
                    val v = Palette.paint(inflater.inflate(R.layout.item_tab_card, parent, false))
                    CardHolder(v).also { h -> v.setOnLongClickListener { heldInList(h) } }
                }
                TYPE_GROUP -> {
                    val v = Palette.paint(inflater.inflate(R.layout.item_group_card, parent, false))
                    GroupHolder(v).also { h -> v.setOnLongClickListener { heldInList(h) } }
                }
                // 3.0.4: the list's rows, for tabs and groups alike.
                TYPE_TAB_ROW, TYPE_GROUP_ROW -> {
                    val v = Palette.paint(inflater.inflate(R.layout.item_tab_row, parent, false))
                    RowHolder(v).also { h -> v.setOnLongClickListener { heldInList(h) } }
                }
                else -> BannerHolder(Palette.paint(inflater.inflate(R.layout.item_tab_banner, parent, false)))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = items[position]) {
                is Item.TabCard -> if (holder is RowHolder) bindTabRow(holder, item) else bindTab(holder as CardHolder, item)
                is Item.GroupCard -> if (holder is RowHolder) bindGroupRow(holder, item) else bindGroup(holder as GroupHolder, item)
                is Item.Banner -> bindBanner(holder as BannerHolder, item)
            }
        }

        /** 3.0: only what changed (refreshTab's CHANGED_ bits); everything when it isn't said. */
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
            val changed = payloads.fold(0) { all, p -> all or (p as? Int ?: 0) }
            val item = items[position]
            when {
                changed == 0 -> onBindViewHolder(holder, position)
                item is Item.TabCard && holder is CardHolder && holder.tab === item.tab -> {
                    if (changed and CHANGED_TITLE != 0) bindTitle(holder, item)
                    if (changed and CHANGED_PICTURE != 0) bindPicture(holder, item)
                    if (changed and CHANGED_SOUND != 0) {
                        bindSound(holder.sound, item)
                        holder.itemView.contentDescription = describe(item)
                    }
                }
                item is Item.TabCard && holder is RowHolder && holder.tab === item.tab -> {
                    if (changed and CHANGED_TITLE != 0) bindRowTitle(holder, item)
                    if (changed and CHANGED_PICTURE != 0) bindRowPicture(holder, item)
                    if (changed and CHANGED_SOUND != 0) {
                        bindSound(holder.sound, item)
                        holder.itemView.contentDescription = describe(item)
                    }
                }
                item is Item.GroupCard && holder is GroupHolder && holder.group === item.group -> bindMosaic(holder, item)
                // A group's row shows no pictures.
                item is Item.GroupCard && holder is RowHolder && holder.group === item.group -> Unit
                else -> onBindViewHolder(holder, position)
            }
        }

        /**
         * 3.0.5: a card is plain filled, as Settings' rows are: no outline or shadow; its background
         * is made once per card and only recoloured. 3.2.1: the open tab's ([open]) is filled with the
         * accent, as in Chrome (it had a ring round it).
         */
        private fun setCard(v: View, open: Boolean) {
            val fill = if (open) look.accent else look.card
            val shape = v.background as? CardShape ?: CardShape().also {
                it.cornerRadius = dp(TabCards.RADIUS).toFloat()
                v.background = it
            }
            if (shape.filled != fill) {
                shape.filled = fill
                shape.setColor(fill)
            }
            // The touch ripple inside the card's own corners, and light on incognito's dark cards.
            val ripple = look.ripple ?: 0
            if (shape.ripple != ripple) {
                shape.ripple = ripple
                v.foreground = Ui.ripple(context, null, TabCards.RADIUS, look.ripple)
                // Its small buttons' ripples stay in their own round place: a free one spread past the card's corner.
                for (id in CARD_BUTTONS) v.findViewById<View>(id)?.background = Ui.ripple(context, null, 20, look.ripple)
            }
        }

        /** What is written on a card: on the open tab's, in the colour on the accent. */
        private fun ink(open: Boolean) = if (open) look.onAccent else look.text

        /** Its quieter marks and buttons. */
        private fun softInk(open: Boolean) = if (open) look.onAccent else look.soft

        /** The place of a card's picture, in its colour; made once and only recoloured (a new one was made for every card shown while the grid scrolled). */
        private fun setBox(v: View, top: Int, bottom: Int) {
            val fill = look.picture
            val shape = v.background as? CardShape ?: CardShape().also {
                val t = dp(top).toFloat()
                val b = dp(bottom).toFloat()
                it.cornerRadii = floatArrayOf(t, t, t, t, b, b, b, b)
                v.background = it
            }
            if (shape.filled != fill) {
                shape.filled = fill
                shape.setColor(fill)
            }
        }

        private fun bindTab(h: CardHolder, card: Item.TabCard) {
            val tab = card.tab
            h.tab = tab
            fitHeight(h.thumbBox)
            // 3.0.5: the page's picture and the site's icon a little dimmer (SoftPictures).
            SoftPictures.apply(h.thumb, softPictures())
            SoftPictures.apply(h.icon, softPictures())
            SoftPictures.apply(h.placeholder, softPictures())
            setCard(h.itemView, card.current)
            h.itemView.scaleX = 1f
            h.itemView.scaleY = 1f
            givePressBack(h)
            h.title.setTextColor(ink(card.current))
            setBox(h.thumbBox, TabCards.PICTURE_TOP, TabCards.PICTURE_BOTTOM)
            h.selected.visibility = View.GONE
            bindTitle(h, card, icon = true)
            bindKept(h.title, tab, card.current)
            h.thumb.animate().cancel()
            h.thumb.alpha = 1f
            h.thumb.setImageDrawable(null)
            h.placeholder.visibility = View.VISIBLE
            bindPicture(h, card)
            bindSound(h.sound, card)
            bindClose(h.close, tab, card.current)
            h.itemView.setOnClickListener { listener?.onTabChosen(tab) }
        }

        /** The card's title, and its icon when [icon]. */
        private fun bindTitle(h: CardHolder, card: Item.TabCard, icon: Boolean = false) {
            h.title.text = titleOf(card)
            Ui.fadeTextEnd(h.title, true)
            h.itemView.contentDescription = describe(card)
            if (icon) bindIcon(h, card)
        }

        /** Its title, with the word searched for marked (where the card has its own colour, the open tab's and incognito's, in bold only). */
        private fun titleOf(card: Item.TabCard): CharSequence =
            markedText(card.title, card.mark, if (card.current) look.onAccent else if (showingIncognito) look.text else look.accent)

        /** What screen readers hear for a tab: its title, then (3.0.4) pinned, kept loaded and its sound. */
        private fun describe(card: Item.TabCard): String {
            val parts = arrayListOf(card.title)
            if (card.pinned) parts += "pinned"
            if (card.tab.kept) parts += "kept loaded"
            when (card.sound) {
                TabRules.Sound.MUTED -> parts += "muted"
                TabRules.Sound.PLAYING -> parts += "playing sound"
                TabRules.Sound.NONE -> Unit
            }
            return parts.joinToString(", ")
        }

        /** 3.0.1: a tab kept loaded has the memory mark after its title. */
        private fun bindKept(title: TextView, tab: Tab, open: Boolean) {
            // 3.0.4: filled, as Swift's icons are for what is on.
            val mark = if (!tab.kept) null else ContextCompat.getDrawable(context, R.drawable.ic_memory_on)?.mutate()?.apply {
                setBounds(0, 0, dp(14), dp(14))
                setTint(softInk(open))
            }
            title.setCompoundDrawablesRelative(null, null, mark, null)
            title.compoundDrawablePadding = dp(4)
        }

        /**
         * 3.0.4: the speaker while the tab plays sound, crossed out while it is muted (until unmuted,
         * playing or not); tapping it mutes or unmutes everything the tab plays.
         */
        private fun bindSound(v: ImageButton, card: Item.TabCard) {
            if (card.sound == TabRules.Sound.NONE) {
                v.visibility = View.GONE
                v.setOnClickListener(null)
                return
            }
            val tab = card.tab
            val muted = card.sound == TabRules.Sound.MUTED
            // Before it shows: a speaker just coming into view has nothing to change from.
            Motion.swapIcon(v, if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume)
            v.visibility = View.VISIBLE
            v.imageTintList = ColorStateList.valueOf(softInk(card.current))
            v.contentDescription = if (muted) "Unmute tab" else "Mute tab"
            TooltipCompat.setTooltipText(v, v.contentDescription)
            v.setOnClickListener {
                Haptics.tick(v)
                Helper.setMuted(tab, !tab.muted)
                refreshSound(tab)
            }
        }

        /**
         * The × that closes the tab. 3.0.4: a pinned tab has a pin mark in its place instead (it isn't
         * closed by a tap there, nor swiped away: its menu closes or unpins it).
         */
        private fun bindClose(v: ImageButton, tab: Tab, open: Boolean) {
            if (tab.pinned) {
                // 3.0.4: filled, as Swift's icons are for what is on.
                v.setImageResource(R.drawable.ic_pin_on)
                v.imageTintList = ColorStateList.valueOf(if (open) look.onAccent else if (showingIncognito) look.text else look.accent)
                v.contentDescription = "Pinned"
                v.setOnClickListener {
                    (context as? Activity)?.let { Messages.show(it, "Pinned tabs stay open. Hold the tab to unpin or close it.") }
                }
            } else {
                v.setImageResource(R.drawable.ic_close)
                v.imageTintList = ColorStateList.valueOf(softInk(open))
                v.contentDescription = "Close tab"
                v.setOnClickListener { TabManager.close(tab, undoable = true) }
            }
            TooltipCompat.setTooltipText(v, v.contentDescription)
        }

        /** Its site's icon. */
        private fun bindIcon(h: CardHolder, card: Item.TabCard) {
            val tab = card.tab
            if (tab.isBlank) h.icon.setImageDrawable(Ui.logo(context)) else h.icon.setImageResource(R.drawable.ic_globe)
            h.icon.imageTintList = if (tab.isBlank) null else ColorStateList.valueOf(softInk(card.current))
            if (!tab.isBlank) {
                Favicons.load(card.url) { bmp ->
                    if (bmp != null && h.tab === tab) {
                        h.icon.imageTintList = null
                        h.icon.setImageBitmap(bmp)
                    }
                }
            }
        }

        /**
         * 3.2.3: what every new tab's card shows, always the same: Swift's logo in its own colours in
         * the middle of the card's plain place (some showed a picture of the new tab page, some a grey
         * mark). An incognito new tab keeps incognito's own mark, quiet, as it always had.
         */
        private fun newTabMark(v: ImageView, tab: Tab) {
            if (tab.incognito) {
                v.setImageResource(R.drawable.ic_incognito)
                v.imageTintList = ColorStateList.valueOf(look.soft)
            } else {
                v.setImageDrawable(Ui.logo(context))
                v.imageTintList = null
            }
        }

        /** The page's picture; its kind's mark (or the logo for a new tab) until there is one. */
        private fun bindPicture(h: CardHolder, card: Item.TabCard) {
            val tab = card.tab
            h.placeholderName.visibility = View.GONE
            if (tab.isHome) {
                newTabMark(h.placeholder, tab)
                return
            }
            h.placeholder.setImageResource(R.drawable.ic_globe)
            h.placeholder.imageTintList = ColorStateList.valueOf(look.soft)
            // 3.0.3: no picture yet (or only a black one, as a page playing a video gives): the site's own
            // icon and its name, instead of an empty box.
            val site = com.swiftbrowser.core.UrlUtils.host(tab.url)?.removePrefix("www.")?.removePrefix("m.")
            if (site != null) {
                h.placeholderName.text = site
                h.placeholderName.setTextColor(look.soft)
                h.placeholderName.visibility = View.VISIBLE
                Favicons.load(tab.url) { icon ->
                    if (icon != null && h.tab === tab && h.placeholder.visibility == View.VISIBLE) {
                        h.placeholder.imageTintList = null
                        h.placeholder.setImageBitmap(icon)
                    }
                }
            }
            var binding = true
            Thumbnails.load(tab) { bmp ->
                if (bmp != null && h.tab === tab) {
                    val late = !binding && h.thumb.drawable == null
                    h.thumb.setImageBitmap(bmp)
                    h.placeholder.visibility = View.GONE
                    h.placeholderName.visibility = View.GONE
                    pictureShown(tab, bmp)
                    // Its view's alpha: the picture's own stays SoftPictures' dimming.
                    if (late && Motion.enabled(context)) {
                        h.thumb.alpha = 0f
                        Motion.anim(h.thumb, Motion.ICON).alpha(1f).start()
                    }
                }
            }
            binding = false
        }

        // ------------------------------------------------------------------ 3.0.4: the list

        /** A tab's row: its small picture, its title over its site, its speaker, and its × or pin. */
        private fun bindTabRow(h: RowHolder, card: Item.TabCard) {
            val tab = card.tab
            h.tab = tab
            h.group = null
            // 3.0.5: as the cards' (SoftPictures).
            SoftPictures.apply(h.thumb, softPictures())
            SoftPictures.apply(h.placeholder, softPictures())
            setCard(h.itemView, card.current)
            h.itemView.scaleX = 1f
            h.itemView.scaleY = 1f
            // In the pictures' own colour again, should a group's row have tinted it (bindGroupRow).
            setBox(h.thumbBox, ROW_PICTURE, ROW_PICTURE)
            h.title.setTextColor(ink(card.current))
            h.host.setTextColor(softInk(card.current))
            h.selected.visibility = View.GONE
            bindRowTitle(h, card)
            bindRowPicture(h, card)
            bindSound(h.sound, card)
            bindClose(h.close, tab, card.current)
            h.itemView.setOnClickListener { listener?.onTabChosen(tab) }
        }

        private fun bindRowTitle(h: RowHolder, card: Item.TabCard) {
            h.title.text = titleOf(card)
            bindKept(h.title, card.tab, card.current)
            val site = rowSite(card.tab, card.url)
            h.host.text = site
            h.host.visibility = if (site.isEmpty()) View.GONE else View.VISIBLE
            h.itemView.contentDescription = describe(card)
        }

        /** The second line of a tab's row: its site, or what kind of page it shows. */
        private fun rowSite(tab: Tab, url: String): String = when {
            tab.isBlank -> ""
            Helper.isReaderUrl(url) -> "Reader view"
            com.swiftbrowser.core.UrlUtils.isHttp(url) -> com.swiftbrowser.core.UrlUtils.host(url)?.removePrefix("www.").orEmpty()
            else -> com.swiftbrowser.core.UrlUtils.display(url)
        }

        /** The page's picture, small; until there is one its site's icon (the logo for a new tab). */
        private fun bindRowPicture(h: RowHolder, card: Item.TabCard) {
            val tab = card.tab
            h.thumb.setImageDrawable(null)
            h.placeholder.visibility = View.VISIBLE
            h.placeholder.background = null
            h.placeholder.imageTintList = ColorStateList.valueOf(look.soft)
            if (tab.isHome) {
                // 3.2.3: as a new tab's card (bindPicture).
                newTabMark(h.placeholder, tab)
                return
            }
            h.placeholder.setImageResource(R.drawable.ic_globe)
            Favicons.load(tab.url) { icon ->
                if (icon != null && h.tab === tab && h.placeholder.visibility == View.VISIBLE) {
                    h.placeholder.imageTintList = null
                    h.placeholder.setImageBitmap(icon)
                }
            }
            Thumbnails.load(tab) { bmp ->
                if (bmp != null && h.tab === tab) {
                    h.thumb.setImageBitmap(bmp)
                    h.placeholder.visibility = View.GONE
                    pictureShown(tab, bmp)
                }
            }
        }

        /**
         * A group's row: its colour, its name and how many tabs; it opens the group, as its card does.
         * 3.2.1: the rows of the Tab groups pane too; the group's colour is a dot, as on its card.
         */
        private fun bindGroupRow(h: RowHolder, card: Item.GroupCard) {
            val group = card.group
            h.group = group
            h.tab = null
            // 3.0.5: the group's mark at full strength, also in a row that showed a tab's picture.
            SoftPictures.apply(h.placeholder, false)
            setCard(h.itemView, card.current)
            h.itemView.scaleX = 1f
            h.itemView.scaleY = 1f
            val groupColor = groupColour(card.color)
            // Where a tab has its picture: a soft tint of the group's colour, with its dot in the middle.
            setBox(h.thumbBox, ROW_PICTURE, ROW_PICTURE)
            (h.thumbBox.background as? CardShape)?.let { box ->
                val tint = Tones.mix(groupColor, look.card, 0.82)
                box.filled = tint
                box.setColor(tint)
            }
            h.thumb.setImageDrawable(null)
            h.placeholder.visibility = View.VISIBLE
            h.placeholder.imageTintList = null
            h.placeholder.setImageDrawable(null)
            h.placeholder.background = android.graphics.drawable.InsetDrawable(Ui.circle(groupColor), dp(GROUP_DOT_INSET))
            h.title.text = card.title
            h.title.setTextColor(ink(card.current))
            h.title.setCompoundDrawablesRelative(null, null, null, null)
            val count = if (card.count == 1) "1 tab" else "${card.count} tabs"
            // A group without a name is called by its number of tabs: its sites say more below it.
            h.host.text = if (group.name.isBlank()) {
                TabManager.tabsIn(group).take(3).joinToString(", ") { rowSite(it, it.url).ifEmpty { it.displayTitle } }
            } else {
                count
            }
            h.host.visibility = View.VISIBLE
            h.host.setTextColor(softInk(card.current))
            h.sound.visibility = View.GONE
            h.close.setImageResource(R.drawable.ic_close)
            h.close.imageTintList = ColorStateList.valueOf(softInk(card.current))
            h.close.contentDescription = "Close group"
            TooltipCompat.setTooltipText(h.close, h.close.contentDescription)
            h.close.setOnClickListener { TabManager.closeGroup(group) }
            h.selected.visibility = View.GONE
            h.itemView.setOnClickListener { setMode(Mode.GROUP, group) }
            h.itemView.contentDescription = "Group ${card.title}, $count"
        }

        private fun bindGroup(h: GroupHolder, card: Item.GroupCard) {
            val group = card.group
            h.group = group
            fitHeight(h.mosaic)
            setCard(h.itemView, card.current)
            h.itemView.scaleX = 1f
            h.itemView.scaleY = 1f
            givePressBack(h)
            val groupColor = groupColour(card.color)
            h.dot.backgroundTintList = ColorStateList.valueOf(groupColor)
            h.title.text = card.title
            h.title.setTextColor(ink(card.current))
            Ui.fadeTextEnd(h.title, true)
            h.count.text = card.count.toString()
            h.count.visibility = if (group.name.isBlank()) View.GONE else View.VISIBLE
            h.count.setTextColor(look.soft)
            h.count.background = Ui.shape(context, look.picture, 10)
            h.close.imageTintList = ColorStateList.valueOf(softInk(card.current))
            h.selected.visibility = View.GONE
            h.thumbs.forEach { it.setImageDrawable(null) }
            bindMosaic(h, card)
            h.itemView.setOnClickListener { setMode(Mode.GROUP, group) }
            h.close.setOnClickListener { TabManager.closeGroup(group) }
            h.itemView.contentDescription = "Group ${card.title}, ${card.count} ${if (card.count == 1) "tab" else "tabs"}"
        }

        /** The pictures of the group's first four tabs. */
        private fun bindMosaic(h: GroupHolder, card: Item.GroupCard) {
            val group = card.group
            h.thumbs.forEachIndexed { i, view ->
                // 3.0.5: as the cards' (SoftPictures).
                SoftPictures.apply(view, softPictures())
                val id = card.tabIds.getOrNull(i)
                val tab = id?.let { tid -> TabManager.tabs.firstOrNull { it.id == tid } }
                // An empty place has the same fill as a taken one, so the mosaic doesn't look half-built.
                view.fill = look.picture
                // A new tab's mark is tinted (3.0.1); a page's picture in this place again must not be.
                view.imageTintList = null
                // 3.2.3: a new tab's mark is drawn small in the middle of its quarter (a picture ignores this).
                val inset = if (tab?.isHome == true) dp(MOSAIC_MARK_INSET) else 0
                view.setPadding(inset, inset, inset, inset)
                if (tab == null) {
                    view.setImageDrawable(null)
                } else if (!tab.isHome) {
                    Thumbnails.load(tab) { bmp ->
                        if (bmp != null && h.group === group) {
                            view.setImageBitmap(bmp)
                            pictureShown(tab, bmp)
                        }
                    }
                } else {
                    // 3.2.3: the same mark as a new tab's card (newTabMark).
                    newTabMark(view, tab)
                }
            }
        }

        private fun bindBanner(h: BannerHolder, banner: Item.Banner) {
            val days = SwiftApp.prefs.inactiveDays
            setCard(h.itemView, false)
            // 3.0: in code, so it follows your own colours (a tint in the layout isn't recoloured).
            h.icon.backgroundTintList = ColorStateList.valueOf(look.picture)
            h.icon.imageTintList = ColorStateList.valueOf(look.soft)
            h.chevron.imageTintList = ColorStateList.valueOf(look.soft)
            h.title.setTextColor(look.text)
            h.text.setTextColor(look.soft)
            if (banner.kind == BANNER_INACTIVE) {
                h.title.text = if (banner.count == 1) "1 inactive tab" else "${banner.count} inactive tabs"
                h.text.text = "Not opened for $days days"
                h.chevron.visibility = View.VISIBLE
                h.itemView.isClickable = true
                h.itemView.setOnClickListener { setMode(Mode.INACTIVE) }
            } else {
                h.title.text = "Tabs you haven't opened for $days days"
                h.text.text = "They wait here until you open or close them. Change this in Settings → Browsing & tabs."
                h.chevron.visibility = View.GONE
                h.itemView.setOnClickListener(null)
                h.itemView.isClickable = false
            }
        }
    }

    /** 3.0.5: a card's background, or the place of its picture, made once and only recoloured (setCard, setBox). */
    private class CardShape : GradientDrawable() {
        var filled = 0

        /** The touch highlight its card was given (0: the look's own); null before the first. */
        var ripple: Int? = null
    }

    /**
     * 3.2.1: how cards come and go, as in Chrome: a closed card shrinks a little as it fades away and
     * the others move into its place; a card that only changed is redrawn where it is.
     */
    private class CardMotion : DefaultItemAnimator() {
        private val shrinking = HashMap<RecyclerView.ViewHolder, Animator>()

        init {
            removeDuration = PageZoom.CARD_MS
            moveDuration = PageZoom.CARD_MS
            addDuration = PageZoom.CARD_MS
            changeDuration = 0
            supportsChangeAnimations = false
        }

        override fun animateRemove(holder: RecyclerView.ViewHolder): Boolean {
            // Its size by an animator of its own: the fade is the list's (the two don't get in each other's way).
            shrinking.remove(holder)?.cancel()
            shrinking[holder] = ObjectAnimator.ofPropertyValuesHolder(
                holder.itemView,
                PropertyValuesHolder.ofFloat(View.SCALE_X, PageZoom.CARD_SHRINK),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, PageZoom.CARD_SHRINK),
            ).apply {
                duration = removeDuration
                interpolator = Motion.exit
                start()
            }
            return super.animateRemove(holder)
        }

        override fun onRemoveFinished(item: RecyclerView.ViewHolder) {
            shrinking.remove(item)?.cancel()
            // Its view shows another card next: at its full size.
            item.itemView.scaleX = 1f
            item.itemView.scaleY = 1f
        }
    }

    /**
     * [h]'s press, unless it is a list row (a ripple is enough there) or is being dragged right now.
     * A card gets it when first bound; a drag takes it away (onSelectedChanged) and it comes back as
     * the card settles, or at its next bind if that was cut short.
     */
    private fun givePressBack(h: RecyclerView.ViewHolder) {
        if ((h is CardHolder || h is GroupHolder) && h !== draggedHolder && h.itemView.stateListAnimator == null) {
            Ui.pressable(h.itemView, Motion.PRESS_CARD, morph = false)
        }
    }

    private companion object {
        const val BANNER_INACTIVE = 1
        const val NOTE_INACTIVE = 2

        /** How far a dragged card rises over the others (dp). */
        const val DRAG_RAISE_DP = 6f

        /** The buttons on a card or a row of the list. */
        val CARD_BUTTONS = intArrayOf(R.id.card_close, R.id.card_sound, R.id.row_close, R.id.row_sound, R.id.group_close)

        /** How long a dragged tab rests over another card before letting go groups them. */
        const val MERGE_HOLD_MS = 350L

        /** What changed on a card (refreshTab, 3.0): only that part is drawn again. */
        const val CHANGED_TITLE = 1
        const val CHANGED_PICTURE = 2

        /** 3.0.4: its speaker (refreshSound). */
        const val CHANGED_SOUND = 4

        /** The adapter's kinds of view; 3.0.4: the list's rows. */
        const val TYPE_TAB = 0
        const val TYPE_GROUP = 1
        const val TYPE_BANNER = 2
        const val TYPE_TAB_ROW = 3
        const val TYPE_GROUP_ROW = 4

        // 3.2.1: Chrome's measures (dp), as the layouts have them (view_tab_switcher; a card's own are TabCards').

        /** The corners of a row's small picture. */
        const val ROW_PICTURE = Ui.R_SMALL

        /** How far inside that place a group's dot is: a 16 dp dot in 24 dp. */
        const val GROUP_DOT_INSET = 4

        /** The New tab button, the pane switch's card and its chosen button. */
        const val NEW_TAB_RADIUS = Ui.R_SMALL
        const val SWITCH_RADIUS = Ui.R_MEDIUM
        const val CHOSEN_RADIUS = Ui.R_SMALL

        /** The search box's height: it is fully round. */
        const val SEARCH_BOX = 40

        /** Under the last cards (between the bar, the search box and the cards: SwitcherPanes.searchGap). */
        const val GRID_END = 24

        /** 3.2.3: how far inside its quarter of a group's card a new tab's mark is drawn. */
        const val MOSAIC_MARK_INSET = 20

        /** How many points of a picture's bottom row say what colour the page goes on in ([PageZoom.bandColour]). */
        const val BAND_SAMPLES = 9

        /** How long the opening grid waits for the frame its cards are laid out in before it shows anyway. */
        const val NO_FRAME_MS = 120L

        /** A card's title: one line that fades at its end instead of being cut with dots. */
        fun fadingTitle(title: TextView) {
            Ui.size(title, Ui.Type.LABEL)
            // After each layout: its width, or a mark at its end, may have changed.
            title.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> Ui.fadeTextEnd(title, true) }
        }
    }
}

package com.swiftbrowser.ui

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.os.StatFs
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.BookmarkRow
import com.swiftbrowser.core.HistoryRow
import com.swiftbrowser.core.Profiles
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.download.Downloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Shared shell for the list screens (title bar, list, empty screen). Rows can be swiped away
 * sideways (2.0); a removal waits until its Undo is gone (or the screen is left) before it really
 * happens. 3.2.1: in Chrome's look: its title bar, which turns into the search field (ListBar),
 * over rows that sit straight on the page (ListRows); no grouped cards under a large title any more.
 */
abstract class ListActivity : AppCompatActivity() {
    protected lateinit var bar: ListBar
    protected lateinit var list: RecyclerView
    protected lateinit var empty: FrameLayout

    /** The screen's one search field: the title bar's own, unless the screen has a box for it (Bookmarks). */
    protected lateinit var search: EditText

    /** Between the title bar and the list: what stays put while the list scrolls (Bookmarks' search box). */
    protected lateinit var pinned: LinearLayout

    /** Removals waiting for their Undo to run out, by key. */
    private val pending = LinkedHashMap<String, Runnable>()

    /** 3.2.1: the room after the bar's last button (dp): Chrome's Downloads has more than its other lists. */
    protected open val barEndDp: Int get() = 4

    /** 3.2.1: what the bar's search field says while it is empty. */
    protected open val searchHint: String get() = "Search"

    override fun onCreate(savedInstanceState: Bundle?) {
        Looks.apply(this)
        super.onCreate(savedInstanceState)
        bar = ListBar(this, barEndDp)
        search = bar.field
        pinned = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        list = RecyclerView(this).apply {
            // With an id, it comes back scrolled to where it was when the screen is made again.
            id = R.id.list
            layoutManager = LinearLayoutManager(this@ListActivity)
            clipToPadding = false
            setPadding(0, 0, 0, Ui.dp(this@ListActivity, Ui.XXL))
            // Rows removed or brought back by Undo fade and the others close up; a row that changes stays put.
            itemAnimator = Motion.listAnimator()
        }
        // The soft stretch at its ends (or, where Android keeps its glow, the glow in the accent chosen).
        Palette.glow(list)
        empty = FrameLayout(this).apply { visibility = View.GONE }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        // The title bar runs from side to side; the list stays at a readable width on a turned phone.
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar, LinearLayout.LayoutParams(match, Ui.dp(this@ListActivity, Ui.BAR_HEIGHT)))
            addView(MaxWidthLayout(this@ListActivity).apply { addView(pinned, FrameLayout.LayoutParams(match, wrap)) }, LinearLayout.LayoutParams(match, wrap))
            addView(MaxWidthLayout(this@ListActivity).apply {
                addView(list, FrameLayout.LayoutParams(match, match))
                addView(empty, FrameLayout.LayoutParams(match, match))
            }, LinearLayout.LayoutParams(match, 0, 1f))
        })
        EdgeToEdge.install(this)
        // 3.2.1: Chrome's lists are on the app's own surface colour (they were on the settings'). It is
        // the window's colour already (Looks): nothing is drawn over it, so a slow graphics chip doesn't
        // fill the screen twice.
        EdgeToEdge.statusColour(this, Palette.color(this, R.color.page_bg))
        // Back leaves a search first (2.6), then the screen.
        val leaveSearch = object : androidx.activity.OnBackPressedCallback(false) {
            override fun handleOnBackPressed() = bar.closeSearch()
        }
        onBackPressedDispatcher.addCallback(this, leaveSearch)
        bar.onSearching = { on ->
            leaveSearch.isEnabled = on
            if (!on) list.requestFocus()
            onSearching(on)
        }
        list.viewTreeObserver.addOnPreDrawListener { placeEmpty() }
        // The list holds the focus, so a search box doesn't show a cursor until it is tapped.
        list.isFocusableInTouchMode = true
        list.requestFocus()
        SystemBars.keepHidden(this)
        // 3.0.5: the list can lose it while the page is put together, and the search box then takes it.
        val page = findViewById<View>(android.R.id.content)
        page.isFocusableInTouchMode = true
        page.post { if (!bar.searching && search.isFocused && search.text.isEmpty()) page.requestFocus() }
    }

    /** 3.2.1: the bar's search button: the bar itself becomes the search field. */
    protected fun addSearchButton() {
        bar.addButton(R.drawable.ic_search, "Search") { bar.openSearch(searchHint) }
    }

    /** 3.2.1: the bar's last button, as in Chrome: a cross that leaves the screen, as Back does. */
    protected fun addCloseButton() {
        bar.addButton(R.drawable.ic_close, "Close") { finish() }
    }

    /** 3.2.1: searching in the bar started or ended (the bar has changed already): a list shows or hides its first lines. */
    protected open fun onSearching(on: Boolean) {}

    /**
     * 3.2.1: whose list this is, as a line of grey text, when Swift has more than one profile (it was
     * the line under the title, which Chrome's bar doesn't have).
     */
    protected fun profileNote(): TextView? =
        if (Profiles.all().size > 1) ListRows.note(this, "Profile: ${Profiles.current().name}") else null

    // 3.2.1: what was typed in the search field comes back when the screen is made again (light or
    // dark changing, the phone turned): the field isn't part of a layout file any more, which did that.

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_SEARCHING, bar.searching)
        outState.putString(STATE_SEARCH, search.text.toString())
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        val state = savedInstanceState ?: return
        if (state.getBoolean(STATE_SEARCHING)) bar.openSearch(searchHint, keyboard = false)
        state.getString(STATE_SEARCH)?.takeIf { it.isNotEmpty() }?.let { search.setText(it) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) SystemBars.apply(this)
    }

    override fun onResume() {
        super.onResume()
        NightLight.attach(this)
    }

    override fun onPause() {
        // Leaving the screen: what was removed is removed now (Undo goes with the screen).
        flushRemovals()
        super.onPause()
    }

    /**
     * Removes something with an Undo: [hide] takes it off the screen now, [commit] really removes
     * it once the Undo is gone, [restore] puts it back when Undo is tapped.
     */
    protected fun removeLater(key: String, message: String, hide: () -> Unit, restore: () -> Unit, commit: () -> Unit) {
        pending.remove(key)?.run()
        hide()
        // 3.0.12: really removed once its message has gone (it waits while touched), not after a fixed
        // 5.6 s: an Undo tapped later than that did nothing although the message still showed.
        pending[key] = Runnable { commit() }
        Haptics.tick(list)
        Messages.show(this, message, "Undo", onDismiss = { pending.remove(key)?.run() }) {
            if (pending.remove(key) != null) restore()
        }
    }

    private fun flushRemovals() {
        val all = pending.values.toList()
        pending.clear()
        all.forEach { it.run() }
    }

    private val swipePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The bin drawn on the band behind a row being swiped away, made the first time one is. */
    private val swipeIcon by lazy { Ui.icon(this, R.drawable.ic_delete, Ui.danger(this)) }

    /** Rows for which [canSwipe] says yes can be swiped away sideways; [onSwiped] then removes them. */
    protected fun enableSwipe(canSwipe: (RecyclerView.ViewHolder) -> Boolean, onSwiped: (RecyclerView.ViewHolder) -> Unit) {
        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

            override fun getSwipeDirs(rv: RecyclerView, vh: RecyclerView.ViewHolder) =
                if (canSwipe(vh)) super.getSwipeDirs(rv, vh) else 0

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) = onSwiped(vh)

            override fun onChildDraw(c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder, dX: Float, dY: Float, state: Int, active: Boolean) {
                if (state == ItemTouchHelper.ACTION_STATE_SWIPE && dX != 0f) drawSwipe(c, vh, dX)
                super.onChildDraw(c, rv, vh, dX, dY, state, active)
            }
        }).attachToRecyclerView(list)
    }

    /**
     * What is revealed behind a row swiped [dX] sideways: a soft red band with a bin on the near side.
     * 3.2.1: from the row's edge to where the row now is (rows sit straight on the page: they have no
     * rounded piece of their own for the band to follow).
     */
    private fun drawSwipe(c: Canvas, vh: RecyclerView.ViewHolder, dX: Float) {
        val icon = swipeIcon
        val iconSize = Ui.dp(this, 24)
        val margin = Ui.dp(this, 24)
        val v = vh.itemView
        swipePaint.color = Palette.color(this, R.color.danger_container)
        val left = if (dX > 0) v.left.toFloat() else v.right + dX
        val right = if (dX > 0) v.left + dX else v.right.toFloat()
        c.drawRect(left, v.top.toFloat(), right, v.bottom.toFloat(), swipePaint)
        if (icon != null && kotlin.math.abs(dX) > margin) {
            val top = v.top + (v.height - iconSize) / 2
            val x = if (dX > 0) v.left + margin else v.right - margin - iconSize
            icon.setBounds(x, top, x + iconSize, top + iconSize)
            icon.alpha = (kotlin.math.abs(dX) / (v.width * 0.3f) * 255).toInt().coerceIn(0, 255)
            // Only on the band: the row moving off has nothing behind it to hide the rest of the bin.
            val save = c.save()
            c.clipRect(left, v.top.toFloat(), right, v.bottom.toFloat())
            icon.draw(c)
            c.restoreToCount(save)
        }
    }

    /** An empty list: an icon (3.0.5: or a drawing of its own, [art]), what is missing, and how to fill it. */
    protected fun showEmpty(isEmpty: Boolean, title: String, hint: String? = null, icon: Int = R.drawable.ic_info, art: EmptyArt? = null) {
        if (!isEmpty) {
            empty.visibility = View.GONE
            return
        }
        empty.removeAllViews()
        empty.addView(Ui.emptyState(this, icon, title, hint, art), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER,
        ))
        if (empty.visibility != View.VISIBLE) Motion.fadeIn(empty, fromDy = 12)
    }

    /**
     * 3.2.1: a list's first lines (History's "Delete browsing data…", Downloads' "Using …") are rows
     * of the list and stay when nothing else is in it: the empty screen sits in the middle of the room
     * under them. Looked at before each frame while it shows (one cheap look); a frame that would show
     * it in the wrong place isn't drawn.
     */
    private fun placeEmpty(): Boolean {
        if (empty.visibility != View.VISIBLE) return true
        // Only with the list at its top: in a very low window its first lines can scroll, and their
        // place then changes with every frame of the scroll (none of which must be held back).
        if (list.canScrollVertically(-1)) return true
        val count = list.adapter?.itemCount ?: 0
        val top = if (count == 0) 0 else list.layoutManager?.findViewByPosition(count - 1)?.bottom ?: return true
        if (empty.paddingTop == top) return true
        empty.setPadding(0, top, 0, 0)
        return false
    }

    protected fun openUrl(url: String, newTab: Boolean = false) {
        setResult(RESULT_OK, Intent().putExtra(MainActivity.EXTRA_URL, url).putExtra(MainActivity.EXTRA_NEW_TAB, newTab))
        finish()
    }

    protected fun share(url: String) {
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), "Share"))
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val STATE_SEARCHING = "list_searching"
        const val STATE_SEARCH = "list_search"
    }
}

class HistoryActivity : ListActivity() {
    /** A day's heading, before that day's pages. [kind]: today, yesterday or another day (ShortDates). */
    private class Day(val label: String, val kind: Int, val from: Long, val to: Long)

    /** 3.2.1: the list's first line, "Delete browsing data…", as in Chrome (not over a search's results). */
    private object Top

    private val adapter = DayAdapter()
    private var searchJob: Job? = null
    private var query = ""
    private var rows: List<HistoryRow> = emptyList()

    /** 3.2.1: the days' headings as Chrome words them ("Today - 7 Dec 2026"). */
    private val dates by lazy { ShortDates(this) }

    /**
     * 3.0: history comes [PAGE] pages at a time, more as the list is scrolled (it showed only the
     * newest 500, with no way to older ones); a search goes through all of it the same way.
     */
    private var hasMore = false
    private var loadingMore = false

    /** Counts loads: the results of one that was overtaken (a new search) are dropped. */
    private var generation = 0

    /** The search the pages shown were loaded for. */
    private var loadedQuery = ""

    /** The first pages have come: until then nothing is said about the list (not that it is empty). */
    private var loaded = false

    // Removed, but still undoable.
    private val hiddenIds = HashSet<Long>()
    private val hiddenDays = ArrayList<Pair<Long, Long>>()

    override val searchHint: String get() = "Search your history"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bar.setTitle("History")
        // 3.2.1: Chrome's buttons: search, and the cross. "Clear" is the list's first line now
        // ("Delete browsing data…"); Chrome's third button shows a note Swift doesn't have.
        addSearchButton()
        addCloseButton()
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchJob?.cancel()
                searchJob = lifecycleScope.launch {
                    delay(200)
                    load()
                }
            }
        })
        list.adapter = adapter
        enableSwipe({ it is SiteRow }) { vh ->
            (adapter.items.getOrNull(vh.bindingAdapterPosition) as? HistoryRow)?.let { remove(it) } ?: adapter.notifyItemChanged(vh.bindingAdapterPosition)
        }
        // 3.0: near the end of what is loaded, the next pages come.
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val lm = rv.layoutManager as? LinearLayoutManager ?: return
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 40) loadMore()
            }
        })
        load()
    }

    /**
     * 3.2.1: the first line goes while searching. Leaving a search, what was typed has just been
     * cleared: all the history shows again at once, not after the short wait that follows typing.
     */
    override fun onSearching(on: Boolean) {
        if (on) {
            if (loaded) render()
        } else {
            searchJob?.cancel()
            load()
        }
    }

    /** The last hour, day, week or all of it (2.6), and what else to clear with the history. */
    private fun clearData() {
        ClearData.show(this, preset = setOf(com.swiftbrowser.core.Clearing.What.HISTORY)) { load() }
    }

    private fun load() {
        val q = search.text.toString()
        query = q.trim()
        val gen = ++generation
        // 3.2.1: no next pages are asked for until these have come (they would be the next pages of the
        // list this one replaces, added to the wrong list).
        loadingMore = true
        lifecycleScope.launch {
            val page = withContext(Dispatchers.IO) { SwiftApp.db.history(Profiles.currentId, q, PAGE) }
            if (gen != generation) return@launch
            rows = page
            loadedQuery = q
            hasMore = page.size == PAGE
            loadingMore = false
            loaded = true
            render()
        }
    }

    private fun loadMore() {
        val last = rows.lastOrNull() ?: return
        if (!hasMore || loadingMore) return
        loadingMore = true
        val gen = generation
        val q = loadedQuery
        lifecycleScope.launch {
            val page = withContext(Dispatchers.IO) { SwiftApp.db.history(Profiles.currentId, q, PAGE, after = last) }
            if (gen != generation) return@launch
            rows = rows + page
            hasMore = page.size == PAGE
            loadingMore = false
            render(appended = true)
        }
    }

    /**
     * [animated]: a removal or its Undo, so only those rows move (typing just shows the new list).
     * Swift for Android 10: [appended]: the next page came, so only its rows are added (every row of
     * the list was made again for each page).
     */
    private fun render(animated: Boolean = false, appended: Boolean = false) {
        val shown = rows.filter { r -> r.id !in hiddenIds && hiddenDays.none { r.lastVisit >= it.first && r.lastVisit < it.second } }
        val items = (if (bar.searching) emptyList() else listOf<Any>(Top)) + byDay(shown)
        when {
            animated -> adapter.submit(items)
            appended -> adapter.append(items)
            else -> adapter.items = items
        }
        // 3.0: too few left to fill the screen (a day deleted, say) while there are more: the next ones.
        if (shown.size < 40 && hasMore) list.post { loadMore() }
        if (query.isBlank()) {
            showEmpty(shown.isEmpty(), "No history yet", "Pages you open show up here, newest first.", R.drawable.ic_history, EmptyArt.HISTORY)
        } else {
            showEmpty(shown.isEmpty(), "Nothing found", "No page in your history has \"$query\" in its title or address.", R.drawable.ic_search)
        }
    }

    private fun remove(r: HistoryRow) {
        removeLater(
            "h${r.id}", "Removed from history",
            hide = {
                hiddenIds += r.id
                render(animated = true)
            },
            restore = {
                hiddenIds -= r.id
                render(animated = true)
            },
            commit = {
                lifecycleScope.launch(Dispatchers.IO) { SwiftApp.db.deleteHistory(r.id) }
            },
        )
    }

    /** Today, yesterday, then the days before, each followed by its pages, newest first. */
    private fun byDay(rows: List<HistoryRow>): List<Any> {
        val out = ArrayList<Any>()
        val now = System.currentTimeMillis()
        var day: Day? = null
        for (r in rows) {
            if (day == null || r.lastVisit < day.from) {
                day = Day(dates.historyHeading(r.lastVisit, now), dates.dayKind(r.lastVisit, now), dates.dayStart(r.lastVisit), dates.dayEnd(r.lastVisit))
                out += day
            }
            out += r
        }
        return out
    }

    /** The search word in bold and the accent colour. */
    private fun marked(text: String): CharSequence = markedText(text, query, Ui.accent(this))

    /** A whole day goes at once, with Undo (no question first). */
    private fun deleteDay(day: Day) {
        val range = day.from to day.to
        val message = when (day.kind) {
            ShortDates.TODAY -> "Deleted today's history"
            ShortDates.YESTERDAY -> "Deleted yesterday's history"
            else -> "Deleted the history of ${day.label}"
        }
        removeLater(
            "d${day.from}", message,
            hide = {
                hiddenDays += range
                render(animated = true)
            },
            restore = {
                hiddenDays -= range
                render(animated = true)
            },
            commit = {
                lifecycleScope.launch(Dispatchers.IO) { SwiftApp.db.deleteHistoryBetween(Profiles.currentId, day.from, day.to) }
            },
        )
    }

    private inner class DayAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var shown: List<Any> = emptyList()

        var items: List<Any>
            get() = shown
            set(value) {
                shown = value
                notifyDataSetChanged()
            }

        /** The list after pages went or came back: only those rows move. */
        fun submit(newItems: List<Any>) {
            val old = shown
            shown = newItems
            ListChanges.dispatch(list, this, old.size, newItems.size, { o, n -> sameRow(old[o], newItems[n]) }, corners = false)
        }

        /** Swift for Android 10: [newItems] are those shown with more after them (the next page): only the new ones are made. */
        fun append(newItems: List<Any>) {
            val old = shown
            val before = old.size
            shown = newItems
            // Not the same list with more at its end after all (its first line came or went meanwhile): all of it, then.
            if (newItems.size < before || (before > 0 && !sameRow(old[0], newItems[0]))) {
                notifyDataSetChanged()
                return
            }
            notifyItemRangeInserted(before, newItems.size - before)
        }

        private fun sameRow(a: Any, b: Any) = when {
            a is Day && b is Day -> a.from == b.from
            a is HistoryRow && b is HistoryRow -> a.id == b.id
            else -> a === Top && b === Top
        }

        override fun getItemCount() = items.size

        override fun getItemViewType(position: Int) = when (items[position]) {
            is HistoryRow -> ROW
            is Day -> DAY
            else -> TOP
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val ctx = parent.context
            return when (viewType) {
                // Chrome's cross in a small filled circle takes a page out of the history (Swift's Undo follows).
                ROW -> SiteRow(ctx, R.drawable.ic_close_circle, ListRows.REMOVE_ICON, ListRows.REMOVE_CELL, Ui.textSecondary(ctx))
                DAY -> DayHeading(ctx)
                else -> PlainRow(ListRows.column(ctx).apply {
                    profileNote()?.let { addView(it) }
                    addView(ListRows.textButton(ctx, "Delete browsing data…") { clearData() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(ctx, ListRows.TEXT_BUTTON)))
                    addView(Ui.divider(ctx))
                    addView(ListRows.space(ctx, ListRows.AFTER_BUTTON))
                })
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = items[position]) {
                is Day -> {
                    val h = holder as DayHeading
                    h.text.text = item.label
                    // 3.2.1: a whole day's history goes from the three dots at its heading's end (it was a
                    // "Delete day" button there). Searching shows matches from many days: not offered then.
                    h.more.visibility = if (query.isEmpty()) View.VISIBLE else View.GONE
                    h.more.contentDescription = "More for ${item.label}"
                    h.more.setOnClickListener { button ->
                        ChromeMenu.show(this@HistoryActivity, button, listOf(ChromeMenu.Item(R.drawable.ic_delete, "Delete this day") { deleteDay(item) }))
                    }
                }
                is HistoryRow -> {
                    val h = holder as SiteRow
                    h.show(item.url, marked(UrlUtils.readableTitle(item.title, item.url)), marked(UrlUtils.siteName(item.url)))
                    h.action.contentDescription = "Remove from history"
                    h.action.setOnClickListener { remove(item) }
                    h.itemView.setOnClickListener { openUrl(item.url) }
                    h.itemView.setOnLongClickListener {
                        rowMenu(item)
                        true
                    }
                }
            }
        }
    }

    private fun rowMenu(r: HistoryRow) {
        // 3.2.1: when it was visited is said here, now that its row names the site alone, as Chrome's does.
        val time = DateUtils.formatDateTime(this, r.lastVisit, DateUtils.FORMAT_SHOW_TIME)
        val day = dates.text(r.lastVisit)
        val visited = if (day == null || dates.dayKind(r.lastVisit) == ShortDates.TODAY) time else "$day, $time"
        Sheets.actions(
            this, UrlUtils.readableTitle(r.title, r.url), "${UrlUtils.siteName(r.url)} · $visited",
            listOf(
                Sheets.Action(R.drawable.ic_open_new, "New tab", primary = true) { openUrl(r.url, newTab = true) },
                Sheets.Action(R.drawable.ic_share, "Share", primary = true) { share(r.url) },
                Sheets.Action(R.drawable.ic_copy, "Copy", primary = true) { copyText(this, r.url) },
                Sheets.Action(R.drawable.ic_delete, "Remove", primary = true, danger = true) { remove(r) },
            ),
            com.swiftbrowser.core.Favicons.cached(r.url), fullAddress = r.url,
        )
    }

    private companion object {
        const val PAGE = 300

        // The list's kinds of row.
        const val ROW = 0
        const val DAY = 1
        const val TOP = 2
    }
}

class BookmarksActivity : ListActivity() {
    /** A row: a folder, or a bookmark (2.6). */
    private sealed class Item {
        class Folder(val name: String, val count: Int) : Item()
        class Mark(val row: BookmarkRow) : Item()

        /** 3.2.1: whose bookmarks these are, over the list, when Swift has more than one profile. */
        object Whose : Item()
    }

    private var rows: List<BookmarkRow> = emptyList()
    private val hiddenIds = HashSet<Long>()

    /** 3.2.1: new folders with no bookmark in them yet (BookmarkFolders). */
    private var waiting: Set<String> = emptySet()

    /** The folder open ("" is the top of the list). */
    private var folder = ""
    private var query = ""

    private val adapter = MarkAdapter()
    private lateinit var newFolderButton: ImageButton

    /** Back leaves a search (whatever is typed in the box goes, spaces alone too), then a folder, then the screen. */
    private val back = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (search.text.isNotEmpty()) search.setText("") else openFolder("")
        }
    }

    private val importPicker = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        // 3.0.11: Google Takeout's .zip brings Chrome's bookmarks and its history (ChromeImportUi).
        lifecycleScope.launch {
            val zip = withContext(Dispatchers.IO) { com.swiftbrowser.core.ChromeImport.looksLikeZip(this@BookmarksActivity, uri) }
            if (zip) ChromeImportUi.takeout(this@BookmarksActivity, uri) { load() } else importFrom(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bar.setTitle("Bookmarks")
        // 3.2.1: Chrome's buttons: new folder, and the cross (its sort button has nothing to do here:
        // Swift's bookmarks have one order). Import and Export, which Chrome doesn't have, are under
        // the three dots between them.
        newFolderButton = bar.addButton(R.drawable.ic_new_folder, "New folder") { newFolder() }
        bar.addButton(R.drawable.ic_more, "More") { button ->
            ChromeMenu.show(
                this, button,
                listOf(
                    ChromeMenu.Item(R.drawable.ic_download, "Import bookmarks") { chooseImport() },
                    // 3.0.11: and out again, as a bookmarks file other browsers bring in.
                    ChromeMenu.Item(R.drawable.ic_upload, "Export bookmarks") { export() },
                ),
            )
        }
        addCloseButton()
        // 3.2.1: Chrome's search box under the bar, always there (the bar itself doesn't turn into one here).
        val box = SearchPill(this, "Search your bookmarks")
        search = box.field
        pinned.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, SearchPill.HEIGHT)).apply {
            marginStart = Ui.dp(this@BookmarksActivity, SearchPill.SIDE)
            marginEnd = Ui.dp(this@BookmarksActivity, SearchPill.SIDE)
            bottomMargin = Ui.dp(this@BookmarksActivity, Ui.S)
        })
        // The first row 18 dp under the box, as measured; rows scroll up to the box's own 8 dp.
        list.setPadding(0, Ui.dp(this, 10), 0, list.paddingBottom)
        onBackPressedDispatcher.addCallback(this, back)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                render()
            }
        })
        list.adapter = adapter
        enableSwipe({ vh -> adapter.items.getOrNull(vh.bindingAdapterPosition) is Item.Mark }) { vh ->
            (adapter.items.getOrNull(vh.bindingAdapterPosition) as? Item.Mark)?.let { delete(it.row) }
        }
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val pid = Profiles.currentId
            val (marks, stillNew) = withContext(Dispatchers.IO) {
                val all = SwiftApp.db.bookmarks(pid)
                // A new folder that has its first bookmark now is a folder like the others.
                all to BookmarkFolders.settle(pid, all.map { it.folder })
            }
            rows = marks
            waiting = stillNew
            render()
        }
    }

    private fun folders(): List<String> = BookmarkFolders.all(rows.map { it.folder }, waiting)

    private fun openFolder(name: String) {
        folder = name
        // 3.2.1: inside a folder the bar says its name after a back arrow, as in Chrome.
        bar.setTitle(name.ifEmpty { "Bookmarks" })
        bar.setBack(if (name.isEmpty()) null else ({ openFolder("") }))
        // Folders are all at the top of the list: none can be made inside another.
        newFolderButton.isEnabled = name.isEmpty()
        newFolderButton.alpha = if (name.isEmpty()) 1f else Ui.DISABLED_ALPHA
        list.scrollToPosition(0)
        render()
        Motion.pageIn(list, if (name.isEmpty()) Motion.BACK else Motion.FORWARD)
    }

    /** [animated]: a removal or its Undo, so only that row moves. */
    private fun render(animated: Boolean = false) {
        val visible = rows.filter { it.id !in hiddenIds }
        val items: List<Item> = if (query.isNotEmpty()) {
            visible.filter { com.swiftbrowser.core.SearchWords.found(query, it.title, it.url) }.map { Item.Mark(it) }
        } else {
            val inFolder = visible.filter { it.folder == folder }.map { Item.Mark(it) }
            if (folder.isEmpty()) {
                folders().map { name -> Item.Folder(name, visible.count { it.folder == name }) } + inFolder
            } else {
                inFolder
            }
        }
        val whose = query.isEmpty() && folder.isEmpty() && Profiles.all().size > 1
        val shown = if (whose) listOf(Item.Whose) + items else items
        if (animated) adapter.submit(shown) else adapter.items = shown
        back.isEnabled = search.text.isNotEmpty() || folder.isNotEmpty()
        when {
            query.isNotEmpty() -> showEmpty(items.isEmpty(), "Nothing found", "No bookmark has \"$query\" in its name or address.", R.drawable.ic_search)
            folder.isNotEmpty() -> showEmpty(items.isEmpty(), "This folder is empty", "Move bookmarks here with ⋮ → Move to folder.", R.drawable.ic_folder, EmptyArt.FOLDER)
            else -> showEmpty(items.isEmpty(), "No bookmarks yet", "Tap the star in the ⋮ menu to keep a page here.", R.drawable.ic_star_border, EmptyArt.BOOKMARKS)
        }
    }

    private fun sameRow(a: Item, b: Item) = when {
        a is Item.Folder && b is Item.Folder -> a.name == b.name
        a is Item.Mark && b is Item.Mark -> a.row.id == b.row.id
        else -> a === Item.Whose && b === Item.Whose
    }

    private inner class MarkAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var shown: List<Item> = emptyList()

        var items: List<Item>
            get() = shown
            set(value) {
                shown = value
                notifyDataSetChanged()
            }

        /** The list after a bookmark went or came back: only that row moves. */
        fun submit(newItems: List<Item>) {
            val old = shown
            shown = newItems
            ListChanges.dispatch(list, this, old.size, newItems.size, { o, n -> sameRow(old[o], newItems[n]) }, corners = false)
        }

        override fun getItemCount() = items.size

        override fun getItemViewType(position: Int) = when (items[position]) {
            is Item.Mark -> MARK
            is Item.Folder -> FOLDER
            Item.Whose -> WHOSE
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val ctx = parent.context
            return when (viewType) {
                MARK -> SiteRow(ctx, R.drawable.ic_more, ListRows.MORE_ICON, ListRows.MORE_CELL, Ui.text(ctx))
                FOLDER -> FolderRow(ctx)
                else -> PlainRow(ListRows.note(ctx, "Profile: ${Profiles.current().name}").apply {
                    layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                })
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = items[position]) {
                is Item.Folder -> {
                    val h = holder as FolderRow
                    h.name.text = item.name
                    h.count.text = item.count.toString()
                    h.itemView.contentDescription = "${item.name}, folder, ${if (item.count == 1) "1 bookmark" else "${item.count} bookmarks"}"
                    h.more.contentDescription = "More for ${item.name}"
                    h.more.setOnClickListener { folderMenu(item.name, h.more) }
                    h.itemView.setOnClickListener { openFolder(item.name) }
                    h.itemView.setOnLongClickListener {
                        folderMenu(item.name, h.more)
                        true
                    }
                }
                is Item.Mark -> {
                    val h = holder as SiteRow
                    val r = item.row
                    // Found by searching: which folder it's in.
                    val where = if (query.isNotEmpty() && r.folder.isNotEmpty()) "${r.folder} · " else ""
                    h.show(r.url, markedText(UrlUtils.readableTitle(r.title, r.url), query, Ui.accent(this@BookmarksActivity)), where + UrlUtils.siteName(r.url))
                    h.action.contentDescription = "More"
                    h.action.setOnClickListener { rowMenu(r, h.action) }
                    h.itemView.setOnClickListener { openUrl(r.url) }
                    h.itemView.setOnLongClickListener {
                        rowMenu(r, h.action)
                        true
                    }
                }
                Item.Whose -> Unit
            }
        }
    }

    private fun delete(r: BookmarkRow) {
        removeLater(
            "b${r.id}", "Bookmark removed",
            hide = {
                hiddenIds += r.id
                render(animated = true)
            },
            restore = {
                hiddenIds -= r.id
                render(animated = true)
            },
            commit = {
                lifecycleScope.launch(Dispatchers.IO) { SwiftApp.db.deleteBookmark(r.id) }
            },
        )
    }

    /**
     * 3.2.1: Chrome's "New folder" button. A folder with nothing in it yet waits by name
     * (BookmarkFolders) and shows in the list, to move bookmarks into.
     */
    private fun newFolder() {
        Sheets.askText(this, "New folder", "Folder name", "") { text ->
            val name = BookmarkFolders.clean(text)
            if (name.isEmpty()) return@askText
            if (name in folders()) {
                Messages.show(this, "There's already a folder called $name")
                return@askText
            }
            BookmarkFolders.add(Profiles.currentId, name)
            waiting = waiting + name
            render(animated = true)
            Messages.show(this, "Folder added. Move bookmarks into it with ⋮ → Move to folder")
        }
    }

    /** 3.2.1: a folder's three dots (and holding it): Chrome's menu, opened from [anchor]. */
    private fun folderMenu(name: String, anchor: View) {
        ChromeMenu.show(
            this, anchor,
            listOf(
                ChromeMenu.Item(R.drawable.ic_edit, "Rename") {
                    Sheets.askText(this, "Rename folder", "Folder name", name) { text ->
                        val n = BookmarkFolders.clean(text)
                        if (n.isEmpty() || n == name) return@askText
                        lifecycleScope.launch {
                            withContext(Dispatchers.IO) {
                                SwiftApp.db.renameBookmarkFolder(Profiles.currentId, name, n)
                                BookmarkFolders.rename(Profiles.currentId, name, n)
                            }
                            load()
                        }
                    }
                },
                // The bookmarks stay, at the top of the list.
                ChromeMenu.Item(R.drawable.ic_close, "Remove folder") {
                    val held = rows.any { it.folder == name }
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) {
                            SwiftApp.db.renameBookmarkFolder(Profiles.currentId, name, "")
                            BookmarkFolders.rename(Profiles.currentId, name, "")
                        }
                        load()
                        Messages.show(this@BookmarksActivity, if (held) "Its bookmarks are at the top of the list" else "Folder removed")
                    }
                },
            ),
        )
    }

    /** 3.2.1: a bookmark's three dots (and holding it): Chrome's menu, opened from [anchor]. */
    private fun rowMenu(r: BookmarkRow, anchor: View) {
        ChromeMenu.show(
            this, anchor,
            listOf(
                ChromeMenu.Item(R.drawable.ic_open_new, "Open in new tab") { openUrl(r.url, newTab = true) },
                ChromeMenu.Item(R.drawable.ic_edit, "Edit") { BookmarkEditor.edit(this, r, Profiles.currentId) { load() } },
                ChromeMenu.Item(R.drawable.ic_folder, "Move to folder") { BookmarkEditor.moveToFolder(this, r, Profiles.currentId) { load() } },
                ChromeMenu.Item(R.drawable.ic_share, "Share") { share(r.url) },
                ChromeMenu.Item(R.drawable.ic_copy, "Copy link") { copyText(this, r.url) },
                ChromeMenu.Divider,
                ChromeMenu.Item(R.drawable.ic_delete, "Remove bookmark") { delete(r) },
            ),
        )
    }

    /** What a bookmarks file is and where to get one, then the phone's file chooser. */
    private fun chooseImport() {
        Dialogs.confirm(
            this, "Import bookmarks",
            "From a bookmarks file another browser saved: in Chrome on a computer, Bookmarks → Bookmark manager → ⋮ → Export bookmarks; " +
                "in Firefox, Bookmarks → Manage bookmarks → Import and Backup → Export. Copy the file to your phone, then choose it.\n\n" +
                "Or Google Takeout's .zip of your Chrome data: its bookmarks and history both come in (Settings → Storage & data → " +
                "Bring in from Chrome).",
            "Choose file",
        ) {
            try {
                importPicker.launch(arrayOf("text/html", "application/xhtml+xml", "text/plain", "application/zip", "application/x-zip-compressed", "application/octet-stream"))
            } catch (e: Exception) {
                Messages.show(this, "No app to choose a file with")
            }
        }
    }

    /**
     * 3.0.11: this profile's bookmarks as a bookmarks file (BookmarkFile.write), with their folders,
     * in the download folder as backups are; then where it went, with Share.
     */
    private fun export() {
        lifecycleScope.launch {
            val rows = withContext(Dispatchers.IO) { SwiftApp.db.bookmarks(Profiles.currentId) }
            if (rows.isEmpty()) {
                Messages.show(this@BookmarksActivity, "No bookmarks to export yet")
                return@launch
            }
            val file = withContext(Dispatchers.IO) {
                try {
                    val html = BookmarkFile.write(rows.map { BookmarkFile.Mark(it.url, it.title, it.folder, it.created) })
                    com.swiftbrowser.core.Backup.saveToDownloads(this@BookmarksActivity, "Swift bookmarks", "html", html)
                } catch (e: Exception) {
                    com.swiftbrowser.core.L.w("Couldn't export bookmarks", e)
                    null
                }
            }
            if (file == null) Messages.show(this@BookmarksActivity, "Couldn't save the bookmarks file") else ExportUi.saved(this@BookmarksActivity, file, "text/html")
        }
    }

    private companion object {
        // The list's kinds of row.
        const val MARK = 0
        const val FOLDER = 1
        const val WHOSE = 2
    }

    /** A bookmarks file saved by Chrome, Firefox or another browser (the "Netscape" format they share). */
    private fun importFrom(uri: android.net.Uri) {
        val pid = Profiles.currentId
        // 3.0: a big file says how far it got.
        var progress: Messages.Handle? = null
        lifecycleScope.launch {
            val count = withContext(Dispatchers.IO) {
                try {
                    // 3.0: read only up to its limit (a big file picked by mistake isn't read whole).
                    val bytes = contentResolver.openInputStream(uri)?.use { com.swiftbrowser.core.Storage.readAtMost(it, 30_000_000) }
                        ?: return@withContext -1
                    if (bytes.size > 500_000) withContext(Dispatchers.Main) { progress = Messages.sticky(this@BookmarksActivity, "Importing bookmarks…") }
                    val marks = BookmarkFile.parse(String(bytes, Charsets.UTF_8))
                    val db = SwiftApp.db
                    val fresh = BookmarkFile.fresh(db, pid, marks)
                    // 3.0: one transaction (it wrote to the phone's storage once per bookmark).
                    db.transaction {
                        fresh.forEachIndexed { i, m ->
                            db.importBookmark(pid, m.url, m.title, m.added, m.folder)
                            if (i % 250 == 0 && progress != null) {
                                val text = "Importing bookmarks… ${i * 100 / fresh.size}%"
                                runOnUiThread { progress?.setText(text) }
                            }
                        }
                    }
                    fresh.size
                } catch (e: Exception) {
                    com.swiftbrowser.core.L.w("Couldn't import bookmarks", e)
                    -1
                } catch (e: OutOfMemoryError) {
                    com.swiftbrowser.core.L.w("Couldn't import bookmarks: the file is too big")
                    -1
                }
            }
            progress?.dismiss()
            load()
            Messages.show(
                this@BookmarksActivity,
                when (count) {
                    -1 -> "That file couldn't be read"
                    0 -> "No new bookmarks in that file"
                    1 -> "1 bookmark imported"
                    else -> "$count bookmarks imported"
                },
            )
        }
    }
}

/** Reads a browser's bookmarks file: links in folders (<H3>), as Chrome and Firefox export them (2.6); 3.0.11: and writes one. */
object BookmarkFile {
    class Mark(val url: String, val title: String, val folder: String, val added: Long)

    private val TOKEN = Regex("<(/?)(dl|h3|a)\\b([^>]*)>(?:([^<]*)</(?:h3|a)>)?", RegexOption.IGNORE_CASE)
    private val HREF = Regex("href\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE)
    private val ADDED = Regex("add_date\\s*=\\s*\"(\\d+)\"", RegexOption.IGNORE_CASE)

    fun parse(html: String): List<Mark> {
        val out = ArrayList<Mark>()
        val stack = ArrayList<String>()
        var pending: String? = null
        val now = System.currentTimeMillis()
        for (m in TOKEN.findAll(html)) {
            val closing = m.groupValues[1] == "/"
            val tag = m.groupValues[2].lowercase()
            when {
                tag == "h3" && !closing -> pending = decode(m.groupValues[4]).trim()
                tag == "dl" && !closing -> {
                    stack += pending ?: (stack.lastOrNull() ?: "")
                    pending = null
                }
                tag == "dl" && closing -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                tag == "a" && !closing -> {
                    val url = HREF.find(m.groupValues[3])?.groupValues?.get(1)?.let { decode(it) } ?: continue
                    if (!UrlUtils.isHttp(url)) continue
                    val added = ADDED.find(m.groupValues[3])?.groupValues?.get(1)?.toLongOrNull()?.let { it * 1000 } ?: now
                    out += Mark(url, decode(m.groupValues[4]).trim(), stack.lastOrNull()?.take(60) ?: "", added.coerceAtMost(now))
                }
            }
        }
        return out
    }

    private fun decode(s: String): String =
        s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")

    /**
     * 3.0.11: [marks] as a bookmarks file in the same format ("Export bookmarks"), which Chrome,
     * Firefox and [parse] bring in: each folder an <H3> with its own list (as Swift shows them, by
     * name), then the bookmarks at the top of the list; dates in seconds, as browsers write them.
     */
    fun write(marks: List<Mark>): String = buildString {
        append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
        append("<!-- This is an automatically generated file.\n     It will be read and overwritten.\n     DO NOT EDIT! -->\n")
        append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
        append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
        fun link(m: Mark, indent: String) {
            append(indent).append("<DT><A HREF=\"").append(encode(m.url)).append("\" ADD_DATE=\"").append(m.added / 1000).append("\">")
                .append(encode(m.title)).append("</A>\n")
        }
        for (folder in marks.map { it.folder }.filter { it.isNotEmpty() }.distinct().sortedBy { it.lowercase() }) {
            append("    <DT><H3>").append(encode(folder)).append("</H3>\n    <DL><p>\n")
            for (m in marks) if (m.folder == folder) link(m, "        ")
            append("    </DL><p>\n")
        }
        for (m in marks) if (m.folder.isEmpty()) link(m, "    ")
        append("</DL><p>\n")
    }

    /** What [decode] reads back: the characters that would end a name or an address early. */
    private fun encode(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** [marks] not bookmarked in profile [pid] yet (nor twice in the file: the first one counts). 3.0.11: shared with ChromeImport. */
    fun fresh(db: com.swiftbrowser.core.Db, pid: Long, marks: List<Mark>): List<Mark> {
        val had = db.bookmarks(pid).map { it.url }.toHashSet()
        return marks.filter { had.add(it.url) }
    }
}

class DownloadsActivity : ListActivity() {
    // 3.2.1: the list's first lines are rows of the list, as in Chrome (they scroll away with it):
    // how much the downloads take, the copied magnet link's card, and the filters.

    /** "Using 208.6 MB of 115.18 GB", with a hairline under it. */
    private class Usage(val text: String)

    /** The card that offers the magnet link on the clipboard. */
    private object MagnetOffer

    /** All, Videos, Torrents or Files. */
    private object Filters

    /** 3.4.0: the pages saved to read offline, a screen of their own; [text]: how many, and their size. */
    private class SavedLink(val text: String)

    /** 3.2.1: a heading over a day's downloads ("Just now", "Today", "5 Dec 2026"). */
    private class Heading(val text: String)

    private val adapter = DownloadAdapter()
    private val listener: () -> Unit = { refresh(animated = true) }
    private val hiddenIds = HashSet<Long>()

    /**
     * 3.2.1: the downloads this screen has shown on their way since it opened: they keep their place
     * under "Just now" as they finish (a row would jump down to its day otherwise).
     */
    private val watched = HashSet<Long>()

    /** 3.2.1: how big the storage downloads are saved on is, for the "Using …" line (0: not known). */
    private var storageTotal = 0L

    override val barEndDp: Int get() = 8

    override val searchHint: String get() = "Search your downloads"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bar.setTitle("Downloads")
        // 3.2.1: Chrome's buttons: the downloads' settings (where downloads go was the line under the
        // title: it is Settings' "Download folder" now), search, and the cross.
        bar.addButton(R.drawable.ic_settings, "Download settings") {
            // Settings' Downloads part alone, as the browser's own shortcuts open theirs: Back comes
            // back here (the rest of Settings has links that only the browser's screen can open).
            startActivity(
                Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_TOPIC, SETTINGS_TOPIC).putExtra(SettingsActivity.EXTRA_ONLY, true),
            )
        }
        addSearchButton()
        addCloseButton()
        // Search by name (2.6), like History and Bookmarks.
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                refresh()
            }
        })
        list.adapter = adapter
        // 2.9.2: a magnet link or .torrent file opened with Swift from another app.
        if (savedInstanceState == null) openTorrent(intent)
        // 3.2.2: opening this screen no longer asks about notifications (it asked with no download at
        // all); a download starting does, a torrent added here included (NotificationAccess).
        // Finished, failed and paused downloads can be swiped off the list (the file stays).
        enableSwipe({ vh ->
            val d = adapter.rows.getOrNull(vh.bindingAdapterPosition) as? Downloads.Item
            d != null && d.status != Downloads.RUNNING && d.status != Downloads.QUEUED && d.status != Downloads.CONVERTING
        }) { vh -> (adapter.rows.getOrNull(vh.bindingAdapterPosition) as? Downloads.Item)?.let { removeFromList(it, deleteFile = false) } }
        measureStorage()
        refresh()
        // 2.9: files deleted elsewhere leave the list.
        Downloads.dropMissing()
    }

    override fun onStart() {
        super.onStart()
        Downloads.addListener(listener)
        com.swiftbrowser.offline.SavedPages.listeners += listener
        // The download folder may have been changed in Settings meanwhile.
        measureStorage()
        refresh()
        // 2.9.2: torrents waiting for space or the night are looked at again.
        com.swiftbrowser.torrent.Torrents.reschedule()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // A copied magnet link is offered. 3.2.8: once the screen has the focus: Android tells only the
        // app in use what is copied (it was asked as the screen came, and said nothing).
        if (hasFocus) checkClipboard()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openTorrent(intent)
    }

    /** 3.2.1: searching looks through every download; the first lines (and the filters) are back when it ends. */
    override fun onSearching(on: Boolean) = refresh()

    private fun measureStorage() {
        storageTotal = try {
            StatFs(Downloads.directory().path).totalBytes
        } catch (_: Exception) {
            0L
        }
    }

    // ------------------------------------------------------------------ 2.9.2: torrents

    /** All, Videos, Torrents or Files: which downloads the list shows. */
    private var filter = 0
    private var copiedMagnet: String? = null

    /** 3.2.1: the copied magnet link's card is in the list, saying [magnetName]. */
    private var magnetOffered = false
    private var magnetName = ""

    /** The copied magnet link's card: tap it to add the torrent, or its cross for "not now". */
    private fun magnetCard(): PlainRow {
        val name = Ui.text(this, Ui.Type.BODY_SECONDARY, "", Ui.onAccentContainer(this), lines = 2)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.ripple(this@DownloadsActivity, Ui.shape(this@DownloadsActivity, Ui.accentContainer(this@DownloadsActivity), Ui.R_MEDIUM), Ui.R_MEDIUM)
            setPadding(Ui.dp(this@DownloadsActivity, 16), Ui.dp(this@DownloadsActivity, 10), Ui.dp(this@DownloadsActivity, 4), Ui.dp(this@DownloadsActivity, 10))
            isClickable = true
            setOnClickListener { copiedMagnet?.let { link -> TorrentSheet.magnet(this@DownloadsActivity, link) { added() } } }
            addView(ImageView(this@DownloadsActivity).apply {
                setImageDrawable(Ui.icon(this@DownloadsActivity, R.drawable.ic_torrent, Ui.onAccentContainer(this@DownloadsActivity)))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(Ui.dp(this@DownloadsActivity, 24), Ui.dp(this@DownloadsActivity, 24)))
            addView(LinearLayout(this@DownloadsActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@DownloadsActivity, 14), 0, Ui.dp(this@DownloadsActivity, 8), 0)
                addView(Ui.text(this@DownloadsActivity, Ui.Type.SUBTITLE, "Add the copied magnet link", Ui.onAccentContainer(this@DownloadsActivity)))
                addView(name)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(ImageButton(this@DownloadsActivity).apply {
                setImageDrawable(Ui.icon(this@DownloadsActivity, R.drawable.ic_close, Ui.onAccentContainer(this@DownloadsActivity)))
                background = Ui.ripple(this@DownloadsActivity, null, 24)
                contentDescription = "Not now"
                setOnClickListener {
                    dismissedMagnet = copiedMagnet?.let { com.swiftbrowser.torrent.TorrentFiles.magnetHash(it) }
                    offerMagnet(false)
                }
            }, LinearLayout.LayoutParams(Ui.dp(this@DownloadsActivity, 48), Ui.dp(this@DownloadsActivity, 48)))
            // At the one side margin, lined up with the rows' icons.
            layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(Ui.dp(this@DownloadsActivity, Ui.MARGIN), 0, Ui.dp(this@DownloadsActivity, Ui.MARGIN), Ui.dp(this@DownloadsActivity, Ui.M))
            }
        }
        return PlainRow(card, name)
    }

    /** A magnet link on the clipboard that isn't in the list yet: offered at the top. */
    private fun checkClipboard(asked: Boolean = false) {
        val text = com.swiftbrowser.core.CopiedLink.read(this, asked)
        // 3.2.8: one found when asked for stays offered (Swift doesn't look again without being asked).
        if (text == null && !asked && copiedMagnet != null) return
        val hash = text?.takeIf { it.startsWith("magnet:?", ignoreCase = true) }?.let { com.swiftbrowser.torrent.TorrentFiles.magnetHash(it) }
        if (hash == null || hash == dismissedMagnet || Downloads.findTorrent(hash) != null) {
            copiedMagnet = null
            offerMagnet(false)
            return
        }
        copiedMagnet = text
        magnetName = com.swiftbrowser.torrent.TorrentFiles.magnetName(text) ?: "A torrent"
        offerMagnet(true)
    }

    /** The card comes into the list or leaves it, as rows do (3.2.1: it is one). */
    private fun offerMagnet(on: Boolean) {
        // 3.2.8: looked at again each time the screen has the focus back: only a change moves the list.
        if (magnetOffered == on && !on) return
        magnetOffered = on
        refresh(animated = true)
    }

    private fun added() {
        // A torrent added while another filter is chosen shows: back to All.
        if (filter != 0 && filter != FILTER_TORRENTS) filter = 0
        offerMagnet(false)
        Messages.show(this, "Added to your downloads")
    }

    /** A magnet link or a .torrent file sent to Swift by another app ("Open with"). */
    private fun openTorrent(i: Intent?) {
        val data = i?.data ?: return
        if (i.action != Intent.ACTION_VIEW) return
        if (data.scheme.equals("magnet", ignoreCase = true)) {
            TorrentSheet.magnet(this, data.toString()) { added() }
            return
        }
        // 3.2.5: this screen opens the file with Swift's own access: never one of Swift's private
        // files (another app could point it at the saved sign-ins), only a file or another app's file link.
        val own = when (data.scheme?.lowercase()) {
            "file" -> data.path.let { it == null || com.swiftbrowser.core.AppFiles.isPrivate(this, java.io.File(it)) }
            // Swift's FileProvider ("<package>.files") and any other provider of Swift's.
            "content" -> data.authority.let { it == null || it.startsWith("$packageName.", ignoreCase = true) || it.equals(packageName, ignoreCase = true) }
            else -> true
        }
        if (own) {
            Messages.show(this, "Couldn't read this torrent file")
            return
        }
        lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(data)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            // No torrent file is this big: something else.
                            if (out.size() > MAX_TORRENT_FILE) return@use null
                        }
                        out.toByteArray()
                    }
                }.getOrNull()
            }
            if (bytes == null) Messages.show(this@DownloadsActivity, "Couldn't read this torrent file") else TorrentSheet.file(this@DownloadsActivity, bytes) { added() }
        }
    }

    /** A download that isn't a torrent is a video (by its kind or its name). */
    private fun isVideoFile(d: Downloads.Item): Boolean {
        val mime = d.mime ?: UrlUtils.mimeFromName(d.fileName) ?: ""
        return d.kind == Downloads.KIND_HLS || mime.startsWith("video")
    }

    private fun isVideo(d: Downloads.Item): Boolean {
        if (d.kind == Downloads.KIND_TORRENT) {
            return com.swiftbrowser.torrent.Torrents.mainFile(d)?.let { com.swiftbrowser.download.MediaKinds.isVideo(it.name) } == true
        }
        return isVideoFile(d)
    }

    private fun shown(d: Downloads.Item): Boolean = when (filter) {
        FILTER_VIDEOS -> isVideo(d)
        FILTER_TORRENTS -> d.kind == Downloads.KIND_TORRENT
        FILTER_FILES -> d.kind != Downloads.KIND_TORRENT && !isVideo(d)
        else -> true
    }

    /** 3.2.1: how many of the filters' kinds (torrents, videos, other files) [all] holds: with one, the filters have nothing to tell apart. */
    private fun kinds(all: List<Downloads.Item>): Int {
        var torrents = 0
        var videos = 0
        var files = 0
        for (d in all) {
            when {
                d.kind == Downloads.KIND_TORRENT -> torrents = 1
                isVideoFile(d) -> videos = 1
                else -> files = 1
            }
        }
        return torrents + videos + files
    }

    /** "6 min", "1 h 20 min": how long [seconds] is. */
    private fun duration(seconds: Long): String = when {
        seconds < 60 -> "<1 min"
        seconds < 3600 -> "${seconds / 60} min"
        else -> "${seconds / 3600} h ${(seconds % 3600) / 60} min"
    }

    private fun torrentStatus(d: Downloads.Item): String = when (d.status) {
        Downloads.DONE -> listOfNotNull(UrlUtils.formatBytes(d.done), "Torrent", dates.time(d.created)).joinToString(" · ")
        Downloads.QUEUED -> d.error ?: "Waiting to start…"
        Downloads.PAUSED -> "Paused · ${UrlUtils.formatBytes(d.done)}${if (d.percent >= 0) " (${d.percent}%)" else ""}"
        Downloads.FAILED -> "Didn't finish: ${(d.error ?: "something went wrong").trimEnd('.')}. Tap ↻ to try again."
        else -> d.error ?: buildString {
            if (d.percent >= 0) append("${d.percent}% · ")
            append(UrlUtils.formatBytes(d.done))
            if (d.total > 0) append(" of ").append(UrlUtils.formatBytes(d.total))
            val speed = d.bytesPerSecond
            if (speed > 0) append(" · ").append(UrlUtils.formatBytes(speed)).append("/s")
            append(" · ").append(
                when (d.peers) {
                    0 -> "looking for people sharing it"
                    1 -> "1 peer"
                    else -> "${d.peers} peers"
                },
            )
            if (speed > 0 && d.total > d.done) append(" · ").append(duration((d.total - d.done) / speed)).append(" left")
        }
    }

    /** A finished torrent: its film (or its biggest file) in the app it is for, else where its files are. */
    private fun openTorrentItem(d: Downloads.Item) {
        val main = com.swiftbrowser.torrent.Torrents.mainFile(d)
        when {
            main != null && main.isFile -> startView(viewIntent(this, main, UrlUtils.mimeFromName(main.name)))
            File(d.filePath).exists() -> showInFolder(d)
            else -> Messages.show(this, "The files aren't there any more")
        }
    }

    private fun torrentMenu(d: Downloads.Item, anchor: View) {
        val done = d.status == Downloads.DONE
        val running = d.status == Downloads.RUNNING || d.status == Downloads.QUEUED
        val entries = ArrayList<ChromeMenu.Entry>()
        if (done) {
            val video = isVideo(d)
            entries += ChromeMenu.Item(if (video) R.drawable.ic_play else R.drawable.ic_open_new, if (video) "Play" else "Open") { openTorrentItem(d) }
            entries += ChromeMenu.Item(R.drawable.ic_folder, "Where it's saved") { showInFolder(d) }
        }
        entries += ChromeMenu.Item(R.drawable.ic_link, "Copy link") { copyText(this, d.url) }
        if (d.extra.optInt("files") > 1) entries += ChromeMenu.Item(R.drawable.ic_check, "Choose the files") { TorrentSheet.chooseFiles(this, d) }
        entries += ChromeMenu.Divider
        // The files stay.
        if (!running) entries += ChromeMenu.Item(R.drawable.ic_close, "Remove from list") { removeFromList(d, deleteFile = false) }
        entries += if (running || d.status == Downloads.PAUSED) {
            ChromeMenu.Item(R.drawable.ic_close, "Cancel download") { removeFromList(d, deleteFile = true) }
        } else {
            ChromeMenu.Item(R.drawable.ic_delete, "Delete the files") { removeFromList(d, deleteFile = true) }
        }
        ChromeMenu.show(this, anchor, entries)
    }

    override fun onStop() {
        Downloads.removeListener(listener)
        com.swiftbrowser.offline.SavedPages.listeners -= listener
        super.onStop()
    }

    private var query = ""

    /**
     * What each row showed, so a progress tick redraws only the rows that changed (2.6): [drawn] what
     * needs the whole row drawn again (the word searched for is marked in its name), [drawnTicks]
     * what a running download changes all the time, which only needs its bar and status. 3.2.1:
     * [drawnKeys] which row it was: the list holds headings and its first lines among the downloads.
     */
    private var drawnKeys: List<String> = emptyList()
    private var drawn: List<String> = emptyList()
    private var drawnTicks: List<String> = emptyList()

    private fun keyOf(row: Any): String = when (row) {
        is Downloads.Item -> "d${row.id}"
        is Heading -> "h${row.text}"
        is Usage -> "u"
        is SavedLink -> "s"
        MagnetOffer -> "m"
        else -> "f"
    }

    private fun drawnOf(row: Any): String = when (row) {
        is Downloads.Item -> "${row.status}|${row.fileName}|$query"
        MagnetOffer -> magnetName
        is SavedLink -> row.text
        // The filter chosen: the chips show it (it can change without a tap: a torrent added).
        Filters -> filter.toString()
        else -> ""
    }

    private fun tickOf(row: Any): String = when (row) {
        is Downloads.Item -> "${row.done}|${row.total}|${row.error}|${row.bytesPerSecond}|${row.peers}"
        is Usage -> row.text
        else -> ""
    }

    /**
     * 3.2.1: the list's rows, as Chrome orders them: its first lines (not over a search's results),
     * then the downloads under "Just now" and their days' headings, newest first as before.
     */
    private fun rowsOf(all: List<Downloads.Item>, items: List<Downloads.Item>): List<Any> {
        val rows = ArrayList<Any>(items.size + 8)
        if (!bar.searching) {
            rows += Usage(DownloadSections.usage(all.sumOf { it.done.coerceAtLeast(0L) }, storageTotal, UrlUtils::formatBytes))
            if (magnetOffered) rows += MagnetOffer
            savedLink()?.let { rows += it }
            if (DownloadSections.filtersShow(kinds(all), filter != 0)) rows += Filters
        }
        val now = System.currentTimeMillis()
        val (first, rest) = items.partition { DownloadSections.justNow(active(it), it.created, now, it.id in watched) }
        if (first.isNotEmpty()) {
            rows += Heading(DownloadSections.JUST_NOW)
            rows.addAll(first)
        }
        var day = ""
        for (d in rest) {
            val heading = dates.downloadsHeading(d.created, now)
            if (heading != day) {
                day = heading
                rows += Heading(heading)
            }
            rows += d
        }
        return rows
    }

    /** 3.4.0: the line that opens Saved pages, once there are any. */
    private fun savedLink(): SavedLink? {
        val pages = com.swiftbrowser.offline.SavedPages.of(Profiles.currentId)
        if (pages.isEmpty()) return null
        return SavedLink("${if (pages.size == 1) "1 page" else "${pages.size} pages"} · ${UrlUtils.formatBytes(pages.sumOf { it.size })}")
    }

    /** On its way, waiting or paused: not finished, and not given up. */
    private fun active(d: Downloads.Item) = d.status != Downloads.DONE && d.status != Downloads.FAILED

    /** [animated]: rows came, went or came back on their own or by Undo, so only those rows move. */
    private fun refresh(animated: Boolean = false) {
        val all = Downloads.all().filter { it.id !in hiddenIds }
        for (d in all) if (active(d)) watched += d.id
        // 3.2.1: a search looks through every download, whatever filter is chosen (the filters aren't on show then).
        val items = if (bar.searching) {
            all.filter { com.swiftbrowser.core.SearchWords.found(query, it.fileName) }
        } else {
            all.filter { shown(it) }
        }
        val rows = rowsOf(all, items)
        val keys = rows.map { keyOf(it) }
        val now = rows.map { drawnOf(it) }
        val ticks = rows.map { tickOf(it) }
        val before = adapter.rows
        adapter.rows = rows
        if (keys == drawnKeys) {
            for (i in rows.indices) {
                val row = rows[i]
                when {
                    now[i] != drawn[i] -> adapter.notifyItemChanged(i)
                    ticks[i] != drawnTicks[i] ->
                        adapter.notifyItemChanged(i, if (row is Usage || (row as? Downloads.Item)?.status == Downloads.RUNNING) PAYLOAD_TICK else null)
                }
            }
        } else if (animated && before.isNotEmpty()) {
            val keysBefore = drawnKeys
            val rowsBefore = drawn
            val ticksBefore = drawnTicks
            ListChanges.dispatch(
                list, adapter, before.size, rows.size, { o, n -> keysBefore[o] == keys[n] },
                { o, n -> rowsBefore[o] == now[n] && ticksBefore[o] == ticks[n] }, corners = false,
            )
        } else {
            adapter.notifyDataSetChanged()
        }
        drawnKeys = keys
        drawn = now
        drawnTicks = ticks
        if (query.isNotEmpty()) {
            showEmpty(items.isEmpty(), "Nothing found", "No download has \"$query\" in its name.", R.drawable.ic_search)
        } else if (bar.searching || filter == 0) {
            showEmpty(
                items.isEmpty(), "No downloads yet",
                "Hold a link, picture or video and choose Download. On pages with videos, the download button appears next to the address.",
                R.drawable.ic_download, EmptyArt.DOWNLOADS,
            )
        } else if (filter == FILTER_TORRENTS) {
            showEmpty(items.isEmpty(), "No torrents yet", "Tap a magnet link on a site, or open a .torrent file, and it downloads here.", R.drawable.ic_torrent, EmptyArt.DOWNLOADS)
        } else {
            showEmpty(items.isEmpty(), "Nothing here", "No download of this kind yet.", R.drawable.ic_download, EmptyArt.DOWNLOADS)
        }
    }

    /** Off the list (and with [deleteFile], the file too) once the Undo is gone. */
    private fun removeFromList(d: Downloads.Item, deleteFile: Boolean) {
        val running = d.status == Downloads.RUNNING || d.status == Downloads.QUEUED || d.status == Downloads.CONVERTING
        // 3.0: an unfinished download's files stay too (before 3.0 they went): where they are is said.
        val where = (if (d.kind == Downloads.KIND_TORRENT) d.extra.optString("dir").takeIf { it.isNotEmpty() }?.let { File(it) } else null)
            ?: File(d.filePath).parentFile
        removeLater(
            "dl${d.id}",
            when {
                running -> "Download cancelled"
                deleteFile -> "Deleted ${d.fileName}"
                d.status == Downloads.DONE -> if (d.kind == Downloads.KIND_TORRENT) "Removed from the list (the files stay)" else "Removed from the list (the file stays)"
                where != null -> "Removed from the list. What was downloaded stays in ${Downloads.describe(where)}"
                else -> "Removed from the list (what was downloaded stays)"
            },
            hide = {
                hiddenIds += d.id
                refresh(animated = true)
            },
            restore = {
                hiddenIds -= d.id
                refresh(animated = true)
            },
            commit = {
                Downloads.remove(d.id, deleteFile = deleteFile || running)
                hiddenIds -= d.id
            },
        )
    }

    private inner class DownloadAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        /** What the list shows; [refresh] sets it and says exactly what changed. */
        var rows: List<Any> = emptyList()

        /** The bar's colour by state, made once. */
        private val barRunning by lazy { android.content.res.ColorStateList.valueOf(Ui.accent(this@DownloadsActivity)) }
        private val barPaused by lazy { android.content.res.ColorStateList.valueOf(Ui.textSecondary(this@DownloadsActivity)) }
        private val barFailed by lazy { android.content.res.ColorStateList.valueOf(Ui.danger(this@DownloadsActivity)) }

        override fun getItemCount() = rows.size

        override fun getItemViewType(position: Int) = when (rows[position]) {
            is Downloads.Item -> FILE
            is Heading -> HEADING
            is Usage -> USAGE
            is SavedLink -> SAVED
            MagnetOffer -> MAGNET
            else -> FILTERS_ROW
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val ctx = parent.context
            return when (viewType) {
                FILE -> FileRow(ctx)
                HEADING -> PlainRow(ListRows.heading(ctx))
                USAGE -> {
                    val text = ListRows.note(ctx)
                    PlainRow(ListRows.column(ctx).apply {
                        addView(text)
                        addView(Ui.divider(ctx))
                        addView(ListRows.space(ctx, ListRows.AFTER_NOTE))
                    }, text)
                }
                SAVED -> FileRow(ctx)
                MAGNET -> magnetCard()
                // 3.0.5: at the one side margin, lined up with the rows.
                else -> PlainRow(Palette.paint(Sheets.chipRow(ctx, FILTER_NAMES, filter, sideDp = Ui.MARGIN) { i -> pickFilter(i) }).apply {
                    layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                })
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
            val row = rows[position]
            if (holder is FileRow && row is Downloads.Item && holder.boundId == row.id && payloads.isNotEmpty() && payloads.all { it == PAYLOAD_TICK }) {
                // Only its download moved on: just its bar and status are drawn again.
                bindProgress(holder, row)
                return
            }
            onBindViewHolder(holder, position)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Downloads.Item -> bindFile(holder as FileRow, row)
                is Heading -> (holder as PlainRow).text?.text = row.text
                is Usage -> (holder as PlainRow).text?.text = row.text
                is SavedLink -> bindSaved(holder as FileRow, row)
                MagnetOffer -> (holder as PlainRow).text?.text = magnetName
                // The chips show the filter chosen (it can change without a tap).
                else -> (((holder.itemView as? ViewGroup)?.getChildAt(0) as? ViewGroup)?.getChildAt(filter) as? Chip)?.let { if (!it.isChecked) it.isChecked = true }
            }
        }

        /** 3.4.0: "Saved pages", in the shape of a download's row. */
        private fun bindSaved(h: FileRow, row: SavedLink) {
            h.boundId = -1L
            h.showKind(R.drawable.ic_offline)
            h.name.text = "Saved pages"
            h.placeStatus(barShows = false)
            h.status.text = row.text
            h.status.setTextColor(Ui.textSecondary(this@DownloadsActivity))
            h.action.visibility = View.GONE
            h.more.visibility = View.GONE
            h.itemView.setOnLongClickListener(null)
            h.itemView.setOnClickListener { startActivity(Intent(this@DownloadsActivity, SavedPagesActivity::class.java)) }
        }

        /** The bar and the status line, all a running download's progress changes. */
        private fun bindProgress(h: FileRow, d: Downloads.Item) {
            val pct = d.percent
            h.progress.isIndeterminate = (d.status == Downloads.RUNNING && pct < 0) || d.status == Downloads.CONVERTING
            // Moves smoothly to the new value, only for the download it already showed; unknown: empty,
            // not what the row showed for another download.
            if (pct >= 0) h.progress.setProgress(pct, h.boundId == d.id && h.progress.progress < pct) else h.progress.setProgress(0, false)
            h.status.text = statusText(d)
        }

        private fun showPlayPause(h: FileRow, pause: Boolean, animate: Boolean) {
            if (h.action.drawable === h.playPause) {
                h.playPause.show(pause, animate && h.action.isShown)
            } else {
                // It showed ↻, or nothing yet: there is no shape to morph from.
                h.action.setTag(R.id.motion_icon, null)
                h.playPause.show(pause, false)
                h.action.setImageDrawable(h.playPause)
            }
        }

        private fun showRetry(h: FileRow, animate: Boolean) {
            // Motion.swapIcon only turns from an icon it knows of: from pause or play it is told there was one.
            if (!animate) h.action.setTag(R.id.motion_icon, null) else if (h.action.drawable === h.playPause) h.action.setTag(R.id.motion_icon, 0)
            Motion.swapIcon(h.action, R.drawable.ic_refresh)
        }

        private fun bindFile(h: FileRow, d: Downloads.Item) {
            val mime = d.mime ?: UrlUtils.mimeFromName(d.fileName) ?: ""
            val video = d.kind == Downloads.KIND_HLS || mime.startsWith("video")
            val kind = when {
                d.kind == Downloads.KIND_TORRENT -> R.drawable.ic_torrent
                video -> R.drawable.ic_movie
                mime.startsWith("image") -> R.drawable.ic_image
                mime.startsWith("audio") -> R.drawable.ic_headphones
                PageActions.isSavedPage(d) -> R.drawable.ic_offline
                // What kind of file it is (2.6), not just "a download".
                com.swiftbrowser.download.DocKinds.kindOf(d.fileName, d.mime) != null -> R.drawable.ic_documents
                d.fileName.endsWith(".zip", true) || d.fileName.endsWith(".rar", true) || d.fileName.endsWith(".7z", true) -> R.drawable.ic_folder
                d.fileName.endsWith(".apk", true) -> R.drawable.ic_update
                else -> R.drawable.ic_download
            }
            showFrame(h, d, kind, video)
            h.name.text = markedText(d.fileName, query, Ui.accent(this@DownloadsActivity))
            // While it isn't finished, Swift's thin progress line runs under its status.
            h.placeStatus(barShows = d.status != Downloads.DONE)
            val tint = when (d.status) {
                Downloads.PAUSED -> barPaused
                Downloads.FAILED -> barFailed
                else -> barRunning
            }
            if (h.progress.progressTintList !== tint) h.progress.progressTintList = tint
            val sameDownload = h.boundId == d.id
            bindProgress(h, d)
            h.boundId = d.id
            h.status.setTextColor(if (d.status == Downloads.FAILED) Ui.danger(this@DownloadsActivity) else Ui.textSecondary(this@DownloadsActivity))
            when (d.status) {
                Downloads.RUNNING, Downloads.QUEUED -> {
                    h.action.visibility = View.VISIBLE
                    showPlayPause(h, pause = true, animate = sameDownload)
                    h.action.contentDescription = "Pause"
                    h.action.setOnClickListener { Downloads.pause(d.id) }
                }
                Downloads.PAUSED, Downloads.FAILED -> {
                    // 3.0: no ↻ for what can never be saved (a live stream, copy protection).
                    val never = d.status == Downloads.FAILED && d.kind != Downloads.KIND_TORRENT &&
                        (d.extra.optBoolean("local") || problemOf(d).why == com.swiftbrowser.download.DownloadRules.Why.PERMANENT)
                    h.action.visibility = if (never) View.GONE else View.VISIBLE
                    if (d.status == Downloads.FAILED) showRetry(h, sameDownload) else showPlayPause(h, pause = false, animate = sameDownload)
                    h.action.contentDescription = if (d.status == Downloads.FAILED) "Try again" else "Resume"
                    h.action.setOnClickListener { Downloads.resume(d.id) }
                }
                else -> h.action.visibility = View.GONE
            }
            h.itemView.setOnClickListener { if (d.status == Downloads.DONE) open(d) }
            h.itemView.setOnLongClickListener {
                menu(d, h.more)
                true
            }
            h.more.setOnClickListener { menu(d, h.more) }
        }

        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            if (holder !is FileRow) return
            holder.frameRequest?.cancel()
            holder.frameRequest = null
            PictureLoading.stop(holder.icon)
        }
    }

    /** One of the filters was tapped: the list shows its downloads, from its top (the chips stay where they are). */
    private fun pickFilter(index: Int) {
        filter = index
        // 3.2.8: looking for torrents: a magnet link copied in another app is worth Android's word about it.
        if (index == FILTER_TORRENTS) checkClipboard(asked = true)
        refresh(animated = true)
        list.scrollToPosition(0)
    }

    /**
     * 3.0.3: a finished video download whose file is still there shows a frame of it instead of the
     * film icon (3.2.1: in the round holder). Made off the main thread by VideoFrames and kept in its
     * memory (a missing file makes none: the icon stays); downloads running or of other kinds keep
     * their icons ([kind]).
     */
    private fun showFrame(h: FileRow, d: Downloads.Item, kind: Int, video: Boolean) {
        h.frameRequest?.cancel()
        h.frameRequest = null
        PictureLoading.stop(h.icon)
        h.showKind(kind)
        val wanted = video && d.status == Downloads.DONE && d.kind != Downloads.KIND_TORRENT
        h.frameFor = if (wanted) d.filePath else null
        if (!wanted) return
        val key = d.filePath
        h.frameRequest = com.swiftbrowser.download.VideoFrames.load(
            this, File(d.filePath), d.created, Ui.dp(this, ListRows.HOLDER),
            onNone = { if (h.frameFor == key) PictureLoading.stop(h.icon) },
        ) { bmp ->
            if (h.frameFor != key) return@load
            PictureLoading.stop(h.icon)
            h.showPicture(bmp)
        }
        // 3.0.11: a soft pulse while it is made (PictureLoading).
        if (h.frameRequest != null) PictureLoading.start(h.icon)
    }

    /** When it was downloaded (2.6). 3.2.1: the time alone: the heading over it says the day. */
    private val dates by lazy { ShortDates(this) }

    private fun statusText(d: Downloads.Item): String = if (d.kind == Downloads.KIND_TORRENT) torrentStatus(d) else when (d.status) {
        // 3.0: with what to know about it (kept as .ts, only part of it, its sound apart). 3.2.1: its size first, as in Chrome.
        Downloads.DONE -> listOfNotNull(
            UrlUtils.formatBytes(d.done), com.swiftbrowser.download.DocKinds.kindOf(d.fileName, d.mime)?.label, dates.time(d.created),
            d.extra.optString("note").takeIf { it.isNotEmpty() },
        ).joinToString(" · ")
        Downloads.QUEUED -> when (d.error) {
            Downloads.WAITING_FOR_WIFI -> "Waiting for Wi-Fi (it's a big file)"
            null -> "Waiting to start…"
            else -> d.error ?: ""
        }
        Downloads.PAUSED -> "Paused · ${UrlUtils.formatBytes(d.done)}${if (d.percent >= 0) " (${d.percent}%)" else ""}"
        Downloads.FAILED -> failedText(d)
        Downloads.CONVERTING -> "Saving as MP4…"
        else -> buildString {
            // 3.0: a try after the connection was lost says so.
            d.extra.optInt("retries", 0).takeIf { it > 0 }?.let { append(com.swiftbrowser.download.DownloadRules.retrying(it)).append(" · ") }
            if (d.percent >= 0) append("${d.percent}% · ")
            append(UrlUtils.formatBytes(d.done))
            if (d.total > 0 && d.kind != Downloads.KIND_HLS) append(" of ").append(UrlUtils.formatBytes(d.total))
            if (d.bytesPerSecond > 0) append(" · ").append(UrlUtils.formatBytes(d.bytesPerSecond)).append("/s")
            secondsLeft(d)?.let { append(" · ").append(duration(it)).append(" left") }
        }
    }

    /**
     * 3.0.3: about how long a running download has left, as for torrents: a file's from its size, a
     * stream's (HLS, DASH: no size until the end) from how much of its parts are in. Null until known.
     */
    private fun secondsLeft(d: Downloads.Item): Long? {
        val fraction = when {
            d.kind == Downloads.KIND_HLS -> com.swiftbrowser.download.DownloadRules.streamFraction(d.segDone, d.segTotal, d.soundParts, d.soundShare)
            d.total > 0 -> d.done.toDouble() / d.total
            else -> return null
        }
        return com.swiftbrowser.download.DownloadRules.secondsLeft(d.done, fraction, d.bytesPerSecond)
    }

    /**
     * 3.0: what went wrong in plain words ("The phone is full", "The site refused — the link may
     * have expired"; rows from before 3.0 kept raw errors, put in words here), and ↻ only when trying
     * again can help (not for a live stream or copy protection).
     */
    private fun failedText(d: Downloads.Item): String {
        val p = problemOf(d)
        val text = if (p.text.startsWith("Swift")) p.text else p.text.replaceFirstChar { it.lowercase() }
        // A page Swift saved itself can't be fetched again: it is saved again from the page.
        val again = p.retryable && !d.extra.optBoolean("local")
        return "Didn't finish: " + text.trimEnd('.') + "." + if (again) " Tap ↻ to try again." else ""
    }

    private fun problemOf(d: Downloads.Item): com.swiftbrowser.download.DownloadRules.Problem {
        val why = d.extra.optString("why")
        if (why.isEmpty()) return com.swiftbrowser.download.DownloadRules.reword(d.error)
        return com.swiftbrowser.download.DownloadRules.Problem(
            runCatching { com.swiftbrowser.download.DownloadRules.Why.valueOf(why) }.getOrDefault(com.swiftbrowser.download.DownloadRules.Why.OTHER),
            d.error ?: "Something went wrong.",
        )
    }

    private fun open(d: Downloads.Item) {
        if (d.kind == Downloads.KIND_TORRENT) {
            openTorrentItem(d)
            return
        }
        if (VpnUi.isSetupFile(d)) {
            VpnUi.addDownloaded(this, d)
            return
        }
        if (PageActions.isSavedPage(d) && File(d.filePath).exists()) {
            // A page Swift saved (as PDF) opens in a tab: the engine shows it.
            startActivity(
                Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_FILE, d.filePath)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
            finish()
            return
        }
        // Videos, music, pictures, documents and the rest: in the app on the phone that is for them.
        startView(openFileIntent(this, d))
    }

    private fun startView(intent: Intent?) {
        if (intent == null) {
            Messages.show(this, "The file isn't there any more")
            return
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Messages.show(this, "No app on your phone can open this file")
        }
    }

    private fun shareFile(d: Downloads.Item) {
        openFileIntent(this, d)?.let { view ->
            val send = Intent(Intent.ACTION_SEND).apply {
                type = view.type
                putExtra(Intent.EXTRA_STREAM, view.data)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                startActivity(Intent.createChooser(send, "Share"))
            } catch (_: Exception) {
            }
        }
    }

    /** 3.2.1: a download's three dots (and holding it): Chrome's menu, opened from [anchor]. */
    private fun menu(d: Downloads.Item, anchor: View) {
        if (d.kind == Downloads.KIND_TORRENT) {
            torrentMenu(d, anchor)
            return
        }
        val done = d.status == Downloads.DONE
        val running = d.status == Downloads.RUNNING || d.status == Downloads.QUEUED || d.status == Downloads.CONVERTING
        val entries = ArrayList<ChromeMenu.Entry>()
        val media = com.swiftbrowser.download.MediaKinds.kindOf(d.fileName)
        if (done) {
            entries += ChromeMenu.Item(if (media != null) R.drawable.ic_play else R.drawable.ic_open_new, if (media != null) "Play" else "Open") { open(d) }
            entries += ChromeMenu.Item(R.drawable.ic_share, "Share") { shareFile(d) }
            entries += ChromeMenu.Item(R.drawable.ic_folder, "Where it's saved") { showInFolder(d) }
        }
        entries += ChromeMenu.Item(R.drawable.ic_link, "Copy link") { copyText(this, d.url) }
        // 3.0: a stream that stopped part-way can be kept as it is: a video that ends early.
        if ((d.status == Downloads.FAILED || d.status == Downloads.PAUSED) && Downloads.hasPart(d)) {
            // (A short name: the menu's rows are one line.)
            entries += ChromeMenu.Item(R.drawable.ic_check, "Keep what was saved") {
                Downloads.keepPart(d.id)
                Messages.show(this, "Saving what was downloaded…")
            }
        }
        entries += ChromeMenu.Divider
        // The file (or what was downloaded of it) stays.
        if (!running) entries += ChromeMenu.Item(R.drawable.ic_close, "Remove from list") { removeFromList(d, deleteFile = false) }
        entries += if (running) {
            ChromeMenu.Item(R.drawable.ic_close, "Cancel download") { removeFromList(d, deleteFile = true) }
        } else {
            ChromeMenu.Item(R.drawable.ic_delete, "Delete the file") { removeFromList(d, deleteFile = true) }
        }
        ChromeMenu.show(this, anchor, entries)
    }

    /** Says where the download is. */
    private fun showInFolder(d: Downloads.Item) {
        // A torrent of several files is a folder of its own: there.
        val dir = File(d.filePath).takeIf { d.kind == Downloads.KIND_TORRENT && it.isDirectory } ?: File(d.filePath).parentFile ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(d.fileName)
            .setMessage("Saved in ${Downloads.describe(dir)}\n\n${dir.path}")
            .setPositiveButton(android.R.string.ok, null)
            .showImmersive()
    }

    companion object {
        private val FILTER_NAMES = listOf("All", "Videos", "Torrents", "Files")
        private const val FILTER_VIDEOS = 1
        private const val FILTER_TORRENTS = 2
        private const val FILTER_FILES = 3
        private const val MAX_TORRENT_FILE = 20 * 1024 * 1024

        /** 3.2.1: the part of Settings the bar's settings button opens (SettingsActivity's topic). */
        private const val SETTINGS_TOPIC = "DOWNLOADS"

        // The list's kinds of row.
        private const val FILE = 0
        private const val HEADING = 1
        private const val USAGE = 2
        private const val MAGNET = 3
        private const val FILTERS_ROW = 4
        private const val SAVED = 5

        /** A row told only that its download moved on: just its bar and status are drawn again. */
        private const val PAYLOAD_TICK = "tick"

        /** The copied magnet link the user said "not now" to (until another is copied). */
        private var dismissedMagnet: String? = null

        fun openFileIntent(ctx: Context, d: Downloads.Item): Intent? =
            viewIntent(ctx, File(d.filePath), UrlUtils.mimeFromName(d.fileName) ?: d.mime)

        /** Android's "open with" for [file]: never a file:// link (Android refuses them), Swift's shared folders or a copy (2.6). */
        fun viewIntent(ctx: Context, file: File, mime: String?): Intent? {
            if (!file.exists()) return null
            val uri = com.swiftbrowser.core.AppFiles.shareUri(ctx, file) ?: return null
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime ?: "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        /** What a finished download's notification opens: the file (a torrent's film or main file) in the app it is for. */
        fun openIntent(ctx: Context, d: Downloads.Item): Intent? {
            val file = (if (d.kind == Downloads.KIND_TORRENT) com.swiftbrowser.torrent.Torrents.mainFile(d) else File(d.filePath))
                ?.takeIf { it.isFile } ?: return null
            return viewIntent(ctx, file, UrlUtils.mimeFromName(file.name) ?: d.mime.takeIf { d.kind != Downloads.KIND_TORRENT })
        }
    }
}

fun copyText(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    cm.setPrimaryClip(android.content.ClipData.newPlainText("link", text))
    if (!Messages.saysCopied) return
    val activity = ctx as? android.app.Activity
    if (activity is MainActivity) activity.snack("Copied")
    else if (activity != null) Messages.show(activity, "Copied")
    else android.widget.Toast.makeText(ctx, "Copied", android.widget.Toast.LENGTH_SHORT).show()
}

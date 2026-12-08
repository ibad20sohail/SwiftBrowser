package com.swiftbrowser.ui

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateUtils
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.ClosedTabRow
import com.swiftbrowser.core.Profiles
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.tabs.TabManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 3.2.3: recently closed tabs as a screen of their own, as History and Downloads are (it was a sheet):
 * the bar with search and the cross, "Clear this list" as the list's first line, the tabs under their
 * day's heading with when they were closed, a cross (or a swipe) to take one off the list, and a tap
 * to open one again with its back history, as the sheet did.
 */
class RecentTabsActivity : ListActivity() {
    /** A day's heading, before that day's tabs. */
    private class Day(val label: String, val from: Long)

    /** The list's first line, "Clear this list" (not over a search's results). */
    private object Top

    private val adapter = TabsAdapter()
    private val pid by lazy { Profiles.currentId }
    private var rows: List<ClosedTabRow> = emptyList()
    private var query = ""
    private var loaded = false

    /** Taken off the list, but still undoable; [allHidden]: the whole list, by "Clear this list". */
    private val hiddenIds = HashSet<Long>()
    private var allHidden = false

    /** A tab is being opened again: a second tap meanwhile does nothing. */
    private var opening = false

    private val dates by lazy { ShortDates(this) }

    override val searchHint: String get() = "Search your recent tabs"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bar.setTitle("Recent tabs")
        addSearchButton()
        addCloseButton()
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                if (loaded) render()
            }
        })
        list.adapter = adapter
        enableSwipe({ it is SiteRow }) { vh ->
            (adapter.items.getOrNull(vh.bindingAdapterPosition) as? ClosedTabRow)?.let { remove(it) } ?: adapter.notifyItemChanged(vh.bindingAdapterPosition)
        }
        lifecycleScope.launch {
            rows = withContext(Dispatchers.IO) { TabManager.recentlyClosed(pid) }
            loaded = true
            render()
        }
    }

    override fun onSearching(on: Boolean) {
        if (loaded) render()
    }

    /** [animated]: a removal or its Undo, so only those rows move. */
    private fun render(animated: Boolean = false) {
        val shown = if (allHidden) emptyList() else rows.filter { r ->
            r.id !in hiddenIds && (query.isEmpty() || r.title.contains(query, ignoreCase = true) || r.url.contains(query, ignoreCase = true))
        }
        // The first line only when there is something to clear.
        val top = if (bar.searching || shown.isEmpty()) emptyList() else listOf<Any>(Top)
        val items = top + byDay(shown)
        if (animated) adapter.submit(items) else adapter.items = items
        if (query.isEmpty()) {
            showEmpty(shown.isEmpty(), "No recently closed tabs", "Tabs you close wait here, so you can open them again.", R.drawable.ic_reopen, EmptyArt.TABS)
        } else {
            showEmpty(shown.isEmpty(), "Nothing found", "No closed tab has \"$query\" in its title or address.", R.drawable.ic_search)
        }
    }

    /** Today, yesterday, then the days before, each followed by its tabs, newest first. */
    private fun byDay(rows: List<ClosedTabRow>): List<Any> {
        val out = ArrayList<Any>()
        val now = System.currentTimeMillis()
        var day: Day? = null
        for (r in rows) {
            if (day == null || r.closedAt < day.from) {
                day = Day(dates.historyHeading(r.closedAt, now), dates.dayStart(r.closedAt))
                out += day
            }
            out += r
        }
        return out
    }

    /** Opened again with its back history, as the sheet did (3.0: its history read now, off the main thread), then back to the browser. */
    private fun reopen(r: ClosedTabRow) {
        if (opening) return
        opening = true
        lifecycleScope.launch {
            // A history too big to read back reopens without it.
            val state = withContext(Dispatchers.IO) { runCatching { SwiftApp.db.closedTabState(r.id) }.getOrNull() }
            TabManager.reopen(r.copy(state = state))
            finish()
        }
    }

    private fun remove(r: ClosedTabRow) {
        removeLater(
            "t${r.id}", "Removed from recent tabs",
            hide = {
                hiddenIds += r.id
                render(animated = true)
            },
            restore = {
                hiddenIds -= r.id
                render(animated = true)
            },
            commit = {
                lifecycleScope.launch(Dispatchers.IO) { runCatching { SwiftApp.db.deleteClosedTab(r.id) } }
            },
        )
    }

    /** 3.0.12: no question first: cleared at once, with an Undo for as long as its message shows. */
    private fun clearAll() {
        var at = 0L
        removeLater(
            "all", "Recently closed tabs cleared",
            hide = {
                at = TabManager.hideRecentlyClosed(pid)
                allHidden = true
                render(animated = true)
            },
            restore = {
                TabManager.unhideRecentlyClosed(pid)
                allHidden = false
                render(animated = true)
            },
            commit = { TabManager.clearRecentlyClosed(pid, upTo = at) },
        )
    }

    /** How long ago [r] was closed: "Just now", "2 hours ago". */
    private fun ago(r: ClosedTabRow, now: Long): CharSequence =
        if (now - r.closedAt < DateUtils.MINUTE_IN_MILLIS) "Just now"
        else DateUtils.getRelativeTimeSpanString(r.closedAt, now, DateUtils.MINUTE_IN_MILLIS)

    private inner class TabsAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var shown: List<Any> = emptyList()

        var items: List<Any>
            get() = shown
            set(value) {
                shown = value
                notifyDataSetChanged()
            }

        /** The list after tabs went or came back: only those rows move. */
        fun submit(newItems: List<Any>) {
            val old = shown
            shown = newItems
            ListChanges.dispatch(list, this, old.size, newItems.size, { o, n -> sameRow(old[o], newItems[n]) }, corners = false)
        }

        private fun sameRow(a: Any, b: Any) = when {
            a is Day && b is Day -> a.from == b.from
            a is ClosedTabRow && b is ClosedTabRow -> a.id == b.id
            else -> a === Top && b === Top
        }

        override fun getItemCount() = shown.size

        override fun getItemViewType(position: Int) = when (shown[position]) {
            is ClosedTabRow -> ROW
            is Day -> DAY
            else -> TOP
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val ctx = parent.context
            return when (viewType) {
                ROW -> SiteRow(ctx, R.drawable.ic_close_circle, ListRows.REMOVE_ICON, ListRows.REMOVE_CELL, Ui.textSecondary(ctx))
                // History's heading, without its three dots: nothing to do with a whole day here.
                DAY -> DayHeading(ctx).apply { more.visibility = View.GONE }
                else -> PlainRow(ListRows.column(ctx).apply {
                    profileNote()?.let { addView(it) }
                    addView(ListRows.textButton(ctx, "Clear this list") { clearAll() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(ctx, ListRows.TEXT_BUTTON)))
                    addView(Ui.divider(ctx))
                    addView(ListRows.space(ctx, ListRows.AFTER_BUTTON))
                })
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = shown[position]) {
                is Day -> (holder as DayHeading).text.text = item.label
                is ClosedTabRow -> {
                    val h = holder as SiteRow
                    val accent = Ui.accent(this@RecentTabsActivity)
                    val site = UrlUtils.siteName(item.url)
                    val closed = ago(item, System.currentTimeMillis())
                    h.show(
                        item.url,
                        markedText(UrlUtils.readableTitle(item.title, item.url), query, accent),
                        if (site.isEmpty()) closed else android.text.TextUtils.concat(markedText(site, query, accent), " · ", closed),
                    )
                    h.action.contentDescription = "Remove from recent tabs"
                    h.action.setOnClickListener { remove(item) }
                    h.itemView.setOnClickListener { reopen(item) }
                }
            }
        }
    }

    private companion object {
        // The list's kinds of row.
        const val ROW = 0
        const val DAY = 1
        const val TOP = 2
    }
}

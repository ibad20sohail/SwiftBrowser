package com.swiftbrowser.ui

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import androidx.recyclerview.widget.RecyclerView
import com.swiftbrowser.R
import com.swiftbrowser.core.Profiles
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.offline.SavedPage
import com.swiftbrowser.offline.SavedPages

/**
 * 3.4.0: the pages saved to read offline (Downloads → Saved pages, and the "You're offline" page): the
 * user's own, then those Swift saved ahead, with how much room each kind takes. A tap opens the copy;
 * holding rows chooses several to delete; the three dots have the rest.
 */
class SavedPagesActivity : ListActivity() {
    /** The first line: how much the saved pages take. */
    private class Usage(val text: String)

    private class Heading(val text: String)

    private val adapter = PagesAdapter()
    private val pid by lazy { Profiles.currentId }
    private val dates by lazy { ShortDates(this) }
    private val listener: () -> Unit = { render(animated = true) }
    private var query = ""

    /** Taken off the list, but still undoable. */
    private val hiddenIds = HashSet<Long>()

    /** Held to be deleted together. */
    private val chosen = LinkedHashSet<Long>()
    private lateinit var deleteButton: ImageButton
    private lateinit var otherButtons: List<ImageButton>

    private val leaveChoosing = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = choose { chosen.clear() }
    }

    override val searchHint: String get() = "Search your saved pages"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bar.setTitle(TITLE)
        deleteButton = bar.addButton(R.drawable.ic_delete, "Delete the chosen pages") {
            val ids = chosen.toSet()
            choose { chosen.clear() }
            remove(ids)
        }
        deleteButton.visibility = View.GONE
        otherButtons = listOf(
            bar.addButton(R.drawable.ic_search, "Search") { bar.openSearch(searchHint) },
            bar.addButton(R.drawable.ic_close, "Close") { finish() },
        )
        onBackPressedDispatcher.addCallback(this, leaveChoosing)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                render()
            }
        })
        list.adapter = adapter
        enableSwipe({ it is SiteRow && chosen.isEmpty() }) { vh ->
            (adapter.items.getOrNull(vh.bindingAdapterPosition) as? SavedPage)?.let { remove(setOf(it.id)) }
        }
        savedInstanceState?.getLongArray(STATE_CHOSEN)?.let { ids -> if (ids.isNotEmpty()) choose { chosen += ids.toList() } }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLongArray(STATE_CHOSEN, chosen.toLongArray())
    }

    override fun onStart() {
        super.onStart()
        SavedPages.listeners += listener
        render()
    }

    override fun onStop() {
        SavedPages.listeners -= listener
        super.onStop()
    }

    override fun onSearching(on: Boolean) = render()

    /** [change]s what is chosen: the bar says how many, with a bin, while there are any. */
    private fun choose(change: () -> Unit) {
        change()
        val on = chosen.isNotEmpty()
        leaveChoosing.isEnabled = on
        bar.setTitle(if (on) "${chosen.size} chosen" else TITLE)
        bar.setBack(if (on) ({ choose { chosen.clear() } }) else null)
        deleteButton.visibility = if (on) View.VISIBLE else View.GONE
        otherButtons.forEach { it.visibility = if (on) View.GONE else View.VISIBLE }
        adapter.notifyDataSetChanged()
    }

    private fun render(animated: Boolean = false) {
        val all = SavedPages.of(pid).filter { it.id !in hiddenIds }
        if (chosen.isNotEmpty() && !all.map { it.id }.containsAll(chosen)) choose { chosen.retainAll(all.map { it.id }.toSet()) }
        val found = all.filter { com.swiftbrowser.core.SearchWords.found(query, it.title, it.url) }
        val (ahead, own) = found.partition { it.ahead }
        val items = ArrayList<Any>()
        if (!bar.searching && all.isNotEmpty()) items += Usage(usage(all))
        if (own.isNotEmpty()) {
            if (ahead.isNotEmpty()) items += Heading("Saved by you")
            items.addAll(own)
        }
        if (ahead.isNotEmpty()) {
            items += Heading("Saved ahead by Swift")
            items.addAll(ahead)
        }
        if (animated) adapter.submit(items) else adapter.items = items
        if (query.isEmpty()) {
            showEmpty(
                all.isEmpty(), "No saved pages yet",
                "On a page, tap ⋮ → More tools → Save offline. It opens here without internet.", R.drawable.ic_offline, EmptyArt.DOWNLOADS,
            )
        } else {
            showEmpty(found.isEmpty(), "Nothing found", "No saved page has \"$query\" in its title or address.", R.drawable.ic_search)
        }
    }

    private fun usage(all: List<SavedPage>): String {
        val own = all.filter { !it.ahead }.sumOf { it.size }
        val ahead = all.filter { it.ahead }.sumOf { it.size }
        return if (ahead == 0L) "Using ${UrlUtils.formatBytes(own)}"
        else "Yours ${UrlUtils.formatBytes(own)} · Saved ahead ${UrlUtils.formatBytes(ahead)}"
    }

    private fun remove(ids: Set<Long>) {
        if (ids.isEmpty()) return
        removeLater(
            "p" + ids.joinToString(), if (ids.size == 1) "Saved page deleted" else "${ids.size} saved pages deleted",
            hide = {
                hiddenIds += ids
                render(animated = true)
            },
            restore = {
                hiddenIds -= ids
                render(animated = true)
            },
            // Still hidden until the list has lost them (deleted off the main thread).
            commit = { SavedPages.delete(ids) },
        )
    }

    private fun deleteAll(ahead: Boolean) = remove(SavedPages.of(pid).filter { it.ahead == ahead && it.id !in hiddenIds }.map { it.id }.toSet())

    private fun toBrowser(key: String, value: String) {
        startActivity(
            Intent(this, MainActivity::class.java).putExtra(key, value).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }

    private fun menu(p: SavedPage, anchor: View) {
        val entries = ArrayList<ChromeMenu.Entry>()
        entries += ChromeMenu.Item(R.drawable.ic_offline, "Open the saved copy") { toBrowser(MainActivity.EXTRA_OPEN_FILE, SavedPages.file(p).path) }
        entries += ChromeMenu.Item(R.drawable.ic_open_new, "Open the page online") { toBrowser(MainActivity.EXTRA_OPEN_PAGE, p.url) }
        entries += ChromeMenu.Item(R.drawable.ic_share, "Share the address") { share(p.url) }
        if (p.ahead) entries += ChromeMenu.Item(R.drawable.ic_pin, "Keep") {
            SavedPages.keep(p.id)
            Messages.show(this, "Kept until you delete it")
        }
        entries += ChromeMenu.Divider
        entries += ChromeMenu.Item(R.drawable.ic_check, "Choose several") { choose { chosen += p.id } }
        entries += ChromeMenu.Item(R.drawable.ic_delete, "Delete") { remove(setOf(p.id)) }
        ChromeMenu.show(this, anchor, entries)
    }

    private inner class PagesAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var shown: List<Any> = emptyList()

        var items: List<Any>
            get() = shown
            set(value) {
                shown = value
                notifyDataSetChanged()
            }

        /** The list after pages went or came: only those rows move. */
        fun submit(newItems: List<Any>) {
            val old = shown
            shown = newItems
            ListChanges.dispatch(list, this, old.size, newItems.size, { o, n -> same(old[o], newItems[n]) }, { o, n -> old[o] == newItems[n] }, corners = false)
        }

        private fun same(a: Any, b: Any) = when {
            a is SavedPage && b is SavedPage -> a.id == b.id
            a is Heading && b is Heading -> a.text == b.text
            else -> a is Usage && b is Usage
        }

        override fun getItemCount() = shown.size

        override fun getItemViewType(position: Int) = when (shown[position]) {
            is SavedPage -> ROW
            is Heading -> HEADING
            else -> USAGE
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val ctx = parent.context
            return when (viewType) {
                ROW -> SiteRow(ctx, R.drawable.ic_more, ListRows.MORE_ICON, ListRows.MORE_CELL, Ui.textSecondary(ctx))
                HEADING -> DayHeading(ctx)
                else -> {
                    val text = ListRows.note(ctx)
                    PlainRow(ListRows.column(ctx).apply {
                        profileNote()?.let { addView(it) }
                        addView(text)
                        addView(Ui.divider(ctx))
                        addView(ListRows.space(ctx, ListRows.AFTER_NOTE))
                    }, text)
                }
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = shown[position]) {
                is Usage -> (holder as PlainRow).text?.text = item.text
                is Heading -> (holder as DayHeading).apply {
                    text.text = item.text
                    more.contentDescription = "${item.text}: more"
                    more.setOnClickListener {
                        val ahead = item.text != "Saved by you"
                        ChromeMenu.show(this@SavedPagesActivity, more, listOf(ChromeMenu.Item(R.drawable.ic_delete, "Delete all of these") { deleteAll(ahead) }))
                    }
                }
                is SavedPage -> bind(holder as SiteRow, item)
            }
        }

        private fun bind(h: SiteRow, p: SavedPage) {
            val accent = Ui.accent(this@SavedPagesActivity)
            val on = p.id in chosen
            val details = "${dates.text(p.time)} · ${UrlUtils.formatBytes(p.size)}"
            h.show(
                p.url, markedText(UrlUtils.readableTitle(p.title, p.url), query, accent),
                android.text.TextUtils.concat(markedText(UrlUtils.siteName(p.url), query, accent), " · ", details),
            )
            h.itemView.isSelected = on
            h.itemView.background = Ui.ripple(this@SavedPagesActivity, if (on) Ui.shape(this@SavedPagesActivity, Ui.accentContainer(this@SavedPagesActivity), 0) else null, 0)
            h.action.visibility = if (chosen.isEmpty()) View.VISIBLE else View.INVISIBLE
            h.action.contentDescription = "More"
            h.action.setOnClickListener { menu(p, h.action) }
            h.itemView.setOnClickListener {
                if (chosen.isEmpty()) toBrowser(MainActivity.EXTRA_OPEN_FILE, SavedPages.file(p).path) else choose { if (!chosen.remove(p.id)) chosen += p.id }
            }
            h.itemView.setOnLongClickListener {
                choose { if (!chosen.remove(p.id)) chosen += p.id }
                true
            }
        }
    }

    private companion object {
        const val TITLE = "Saved pages"
        const val STATE_CHOSEN = "chosen"
        const val ROW = 0
        const val HEADING = 1
        const val USAGE = 2
    }
}

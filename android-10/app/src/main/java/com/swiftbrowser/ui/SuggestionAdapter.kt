package com.swiftbrowser.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.swiftbrowser.R
import com.swiftbrowser.core.Favicons
import com.swiftbrowser.core.TopSites
import com.swiftbrowser.core.UrlUtils

/**
 * The address bar's suggestions in groups (2.0): what you typed first, then search suggestions,
 * open tabs (to switch to), bookmarks and history, each group under a small heading. Rows show the
 * site's icon and the typed words in bold; the arrow puts a suggestion in the box to keep typing.
 * With the address bar at the bottom the list grows upward, so the best match sits next to the bar.
 *
 * 3.2.1: as Chrome shows them. Each group is a card of rows on the colour behind them ([SuggestLook]);
 * before anything is typed the page that is open has a card of its own (share, copy, edit) and the
 * most visited sites are a row of round tiles. [SuggestionRows] puts them in order and says each
 * row's corners and gap (plain logic, tested on the PC).
 */
class SuggestionAdapter(
    private val bottomBar: () -> Boolean,
    private val onPick: (Suggestion) -> Unit,
    private val onFill: (Suggestion) -> Unit,
    private val onPage: (PageAction, Page) -> Unit,
    /** 3.2.8: a row from the history was held: it can be taken out. */
    private val onHold: (Suggestion) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    /** A group of suggestions; [title] null for the top one (what was typed). */
    class Group(val title: String?, val items: List<Suggestion>)

    /** 3.2.1: the page that is open, for its card: its [title], its [address] as the bar writes it, and where it is. */
    class Page(val title: String, val address: String, val url: String)

    /** 3.2.1: what the page's card offers. */
    enum class PageAction { SHARE, COPY, EDIT }

    private var rows: List<SuggestionRows.Placed> = emptyList()
    private var typed = ""
    private var page: Page? = null
    private var tiles: List<TopSites.Tile> = emptyList()

    /** One id for each row: what lets the search engine's late results move the rows below them. */
    private var ids = LongArray(0)

    init {
        setHasStableIds(true)
    }

    /** In an incognito tab, the rows take its dark colours (2.6). */
    var incognito = false
        set(value) {
            if (field != value) look = null
            field = value
        }

    /** The colours the rows are drawn in, worked out when first needed. */
    private var look: SuggestLook? = null

    private fun look(ctx: Context): SuggestLook = look ?: SuggestLook.of(ctx, incognito).also { look = it }

    /**
     * Shows [groups] for [typedText]. 3.2.1: with [page], the open page's card first; with [tiles],
     * the most visited sites in a row (both only before anything is typed).
     */
    fun show(groups: List<Group>, typedText: String, page: Page? = null, tiles: List<TopSites.Tile> = emptyList()) {
        typed = typedText.trim()
        this.page = page
        this.tiles = tiles
        val placed = SuggestionRows.build(page != null, tiles.isNotEmpty(), groups.map { it.title to it.items }, bottomBar())
        rows = placed
        ids = stableIds(placed)
        notifyDataSetChanged()
    }

    /** The same row keeps its id from one list to the next; two alike (the same tab open twice) still get their own. */
    private fun stableIds(list: List<SuggestionRows.Placed>): LongArray {
        val taken = HashSet<Long>()
        return LongArray(list.size) { i ->
            var id = when (val row = list[i].row) {
                is SuggestionRows.Heading -> row.title.hashCode().toLong()
                is SuggestionRows.Item -> row.suggestion.let { ((it.url.hashCode().toLong() * 31 + it.title.hashCode()) shl 3) or it.kind.ordinal.toLong() }
                SuggestionRows.PageCard -> PAGE_ID
                SuggestionRows.Tiles -> TILES_ID
            }
            while (!taken.add(id)) id++
            id
        }
    }

    override fun getItemId(position: Int) = ids[position]

    override fun getItemCount() = rows.size

    override fun getItemViewType(position: Int) = when (rows[position].row) {
        is SuggestionRows.Item -> ROW
        is SuggestionRows.Heading -> HEADING
        SuggestionRows.PageCard -> PAGE
        SuggestionRows.Tiles -> TILES
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val ctx = parent.context
        return when (viewType) {
            HEADING -> HeadingHolder(ctx)
            PAGE -> PageHolder(ctx)
            TILES -> TilesHolder(ctx)
            else -> ItemHolder(ctx)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val placed = rows[position]
        val look = look(holder.itemView.context)
        // The gap above it, as the list shows it: under the row before, or under its card's last row.
        (holder.itemView.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            val gap = Ui.dp(holder.itemView.context, placed.gapAbove)
            if (lp.topMargin != gap) {
                lp.topMargin = gap
                holder.itemView.layoutParams = lp
            }
        }
        when (val row = placed.row) {
            is SuggestionRows.Heading -> (holder as HeadingHolder).bind(row.title, look)
            is SuggestionRows.Item -> (holder as ItemHolder).bind(row.suggestion, placed.corners, look)
            SuggestionRows.PageCard -> page?.let { (holder as PageHolder).bind(it, look) }
            SuggestionRows.Tiles -> (holder as TilesHolder).bind(tiles, look)
        }
    }

    /** A group's heading: Chrome's, in the grey of secondary text, lined up 24 dp from the screen's side. */
    private class HeadingHolder(ctx: Context) : RecyclerView.ViewHolder(Ui.text(ctx, Ui.Type.SECTION, "", lines = 1)) {
        private val text = itemView as TextView

        init {
            text.gravity = Gravity.CENTER_VERTICAL
            text.setPaddingRelative(Ui.dp(ctx, HEADING_INSET), 0, Ui.dp(ctx, HEADING_INSET), 0)
            text.isFocusable = false
            // 3.2.4: HEADING_HEIGHT at least, taller with large text.
            text.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            text.minHeight = Ui.dp(ctx, HEADING_HEIGHT)
        }

        fun bind(title: String, look: SuggestLook) {
            text.text = title
            text.contentDescription = title
            text.setTextColor(look.soft)
        }
    }

    /** One suggestion: its icon in the row's first 56 dp, its words from there, and the button at its end. */
    private inner class ItemHolder(ctx: Context) : RecyclerView.ViewHolder(LinearLayout(ctx)) {
        private val row = itemView as LinearLayout
        private val icon = rowIcon(ctx)
        private val title = Ui.text(ctx, Ui.Type.BODY, "", lines = 1)
        private val subtitle = rowSubtitle(ctx)
        private val action = rowButton(ctx)
        private val piece = CardPiece(row, listOf(action))

        init {
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.addView(icon)
            row.addView(rowTexts(ctx, title, subtitle))
            row.addView(action)
            row.layoutParams = cardParams(ctx)
        }

        fun bind(s: Suggestion, corners: Int, look: SuggestLook) {
            val ctx = row.context
            piece.set(corners, look)
            val glyph = when (s.kind) {
                Suggestion.Kind.CLIPBOARD -> R.drawable.ic_copy
                Suggestion.Kind.GO -> R.drawable.ic_globe
                Suggestion.Kind.SEARCH -> R.drawable.ic_search
                Suggestion.Kind.BOOKMARK -> R.drawable.ic_star
                Suggestion.Kind.HISTORY -> R.drawable.ic_history
                Suggestion.Kind.TAB -> R.drawable.ic_tab
            }
            val under = when (s.kind) {
                Suggestion.Kind.SEARCH -> null
                Suggestion.Kind.GO -> s.url
                Suggestion.Kind.TAB -> "Switch to this tab · " + UrlUtils.siteName(s.url)
                else -> UrlUtils.siteName(s.url)
            }
            title.text = bold(s.title)
            title.setTextColor(look.text)
            subtitle.text = under.orEmpty()
            subtitle.visibility = if (under.isNullOrEmpty()) View.GONE else View.VISIBLE
            // An address under a title is in the accent, as a link is; words about it in the grey of secondary text.
            subtitle.setTextColor(if (s.kind == Suggestion.Kind.TAB) look.soft else look.link)
            row.minimumHeight = Ui.dp(ctx, if (under.isNullOrEmpty()) ROW_ONE_LINE else ROW_TWO_LINES)
            // Sites show their own icon when Swift has it.
            val favicon = if (s.kind == Suggestion.Kind.BOOKMARK || s.kind == Suggestion.Kind.HISTORY || s.kind == Suggestion.Kind.TAB) Favicons.cached(s.url) else null
            if (favicon != null) {
                icon.imageTintList = null
                icon.setImageBitmap(favicon)
                // 3.0.5: a little dimmer in the dark look and on incognito's dark list.
                SoftPictures.apply(icon, Palette.isNight(ctx) || incognito)
            } else {
                icon.setImageResource(glyph)
                icon.imageTintList = ColorStateList.valueOf(look.soft)
                SoftPictures.apply(icon, false)
            }
            action.imageTintList = ColorStateList.valueOf(look.text)
            if (s.kind == Suggestion.Kind.TAB) {
                action.setImageResource(R.drawable.ic_open_new)
                action.contentDescription = "Switch to tab"
                action.setOnClickListener { onPick(s) }
            } else {
                action.setImageResource(R.drawable.ic_refine)
                action.contentDescription = "Put in the address box"
                action.setOnClickListener { onFill(s) }
            }
            row.setOnClickListener { onPick(s) }
            if (s.kind == Suggestion.Kind.HISTORY) {
                row.setOnLongClickListener {
                    onHold(s)
                    true
                }
            } else {
                row.setOnLongClickListener(null)
                row.isLongClickable = false
            }
        }
    }

    /** The page that is open: its icon, its title over its address, and share, copy and edit. A tap on the card edits too. */
    private inner class PageHolder(ctx: Context) : RecyclerView.ViewHolder(LinearLayout(ctx)) {
        private val row = itemView as LinearLayout
        private val icon = rowIcon(ctx)
        private val title = Ui.text(ctx, Ui.Type.BODY, "", lines = 1)
        private val address = rowSubtitle(ctx)
        private val buttons = listOf(
            Triple(PageAction.SHARE, R.drawable.ic_share, "Share"),
            Triple(PageAction.COPY, R.drawable.ic_copy, "Copy the address"),
            Triple(PageAction.EDIT, R.drawable.ic_edit, "Edit the address"),
        ).map { (action, glyph, label) ->
            rowButton(ctx).apply {
                setImageResource(glyph)
                contentDescription = label
                tag = action
            }
        }
        private val piece = CardPiece(row, buttons)

        init {
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.minimumHeight = Ui.dp(ctx, PAGE_HEIGHT)
            row.addView(icon)
            row.addView(rowTexts(ctx, title, address))
            for (b in buttons) row.addView(b)
            row.layoutParams = cardParams(ctx)
        }

        fun bind(p: Page, look: SuggestLook) {
            val ctx = row.context
            piece.set(RowCorners.SINGLE, look)
            title.text = p.title
            title.setTextColor(look.text)
            address.text = p.address
            address.setTextColor(look.link)
            icon.tag = p.url
            icon.setImageResource(R.drawable.ic_globe)
            icon.imageTintList = ColorStateList.valueOf(look.soft)
            SoftPictures.apply(icon, false)
            // The site's own icon when Swift has it (it may come a moment later).
            Favicons.load(p.url) { bmp ->
                if (bmp != null && icon.tag == p.url) {
                    icon.imageTintList = null
                    icon.setImageBitmap(bmp)
                    SoftPictures.apply(icon, Palette.isNight(ctx) || incognito)
                }
            }
            for (b in buttons) {
                b.imageTintList = ColorStateList.valueOf(look.text)
                b.setOnClickListener { onPage(b.tag as PageAction, p) }
            }
            row.contentDescription = "${p.title}, ${p.address}"
            row.setOnClickListener { onPage(PageAction.EDIT, p) }
        }
    }

    /** The most visited sites: round holders with the site's icon and its name under them, in a row that scrolls sideways. */
    private inner class TilesHolder(ctx: Context) : RecyclerView.ViewHolder(HorizontalScrollView(ctx)) {
        private val scroller = itemView as HorizontalScrollView
        private val cells = LinearLayout(ctx)
        private var shown: List<TopSites.Tile> = emptyList()
        private var shownLook: SuggestLook? = null

        init {
            scroller.isHorizontalScrollBarEnabled = false
            Ui.fadeEdges(scroller)
            Palette.glow(scroller)
            cells.orientation = LinearLayout.HORIZONTAL
            // The first holder 36 dp from the screen's side, as Chrome's is (its 80 dp place starts at 20).
            cells.setPaddingRelative(Ui.dp(ctx, TILES_INSET), 0, Ui.dp(ctx, TILES_INSET), 0)
            scroller.addView(cells, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            scroller.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        fun bind(tiles: List<TopSites.Tile>, look: SuggestLook) {
            // The same sites in the same colours: nothing to make again (the list is bound on every key typed).
            if (tiles == shown && look === shownLook) return
            shown = tiles
            shownLook = look
            val ctx = scroller.context
            cells.removeAllViews()
            scroller.scrollTo(0, 0)
            for (t in tiles) cells.addView(tile(ctx, t, look), LinearLayout.LayoutParams(Ui.dp(ctx, TILE_WIDTH), ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        private fun tile(ctx: Context, t: TopSites.Tile, look: SuggestLook): View = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, Ui.dp(ctx, TILE_ABOVE), 0, Ui.dp(ctx, TILE_BELOW))
            val holder = ImageView(ctx).apply {
                val inset = Ui.dp(ctx, (TILE_HOLDER - Ui.ICON_IN_BOX) / 2)
                setPadding(inset, inset, inset, inset)
                background = Ui.ripple(ctx, Ui.circle(look.card), TILE_HOLDER / 2, if (look.dark) Ui.RIPPLE_ON_DARK else null)
                // Until (or unless) the site's icon comes: its letter in a circle of its colour, as on the home page.
                setImageDrawable(Ui.monogram(ctx, t.label, t.key, Ui.ICON_IN_BOX))
                SoftPictures.apply(this, Palette.isNight(ctx) || look.dark)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            addView(holder, LinearLayout.LayoutParams(Ui.dp(ctx, TILE_HOLDER), Ui.dp(ctx, TILE_HOLDER)))
            addView(Ui.text(ctx, Ui.Type.CAPTION, t.label, look.soft, lines = 1).apply {
                gravity = Gravity.CENTER
                includeFontPadding = false
                maxWidth = Ui.dp(ctx, TILE_LABEL_WIDTH)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(ctx, TILE_LABEL_GAP) })
            contentDescription = t.label
            Ui.pressable(this, Motion.PRESS_ICON, morph = false)
            setOnClickListener { onPick(Suggestion(Suggestion.Kind.HISTORY, t.label, t.url)) }
            Favicons.load(t.url) { bmp -> if (bmp != null && shown.any { it === t }) holder.setImageBitmap(bmp) }
        }
    }

    /**
     * A row's piece of its card: the card's colour inside the corners its place gives it (a card's
     * outer corners are rounded, the ones between two of its rows are square), with the touch ripple
     * inside the same shape.
     */
    private class CardPiece(private val v: View, private val buttons: List<View>) {
        private val fill = GradientDrawable()
        private var mask: GradientDrawable? = null
        private var corners = -1
        private var dark: Boolean? = null
        private val large = Ui.dpf(v.context, Ui.R_MEDIUM.toFloat())

        fun set(corners: Int, look: SuggestLook) {
            // The ripples (the row's and its buttons') are made again only when the card turns dark or light.
            if (dark != look.dark) {
                dark = look.dark
                val tint = if (look.dark) Ui.RIPPLE_ON_DARK else null
                val ripple = Ui.ripple(v.context, fill, Ui.R_MEDIUM, tint)
                mask = ripple.findDrawableByLayerId(android.R.id.mask) as? GradientDrawable
                v.background = ripple
                for (b in buttons) b.background = Ui.rippleBorderless(b.context, tint)
                this.corners = -1
            }
            fill.setColor(look.card)
            if (corners != this.corners) {
                this.corners = corners
                fill.cornerRadii = RowCorners.radii(corners, large, 0f)
                mask?.cornerRadii = RowCorners.radii(corners, large, 0f)
            }
        }
    }

    /** The words typed, in bold where they appear. */
    private fun bold(text: String): CharSequence {
        if (typed.isEmpty()) return text
        val i = text.indexOf(typed, ignoreCase = true)
        if (i < 0) return text
        return SpannableString(text).apply {
            setSpan(StyleSpan(Typeface.BOLD), i, i + typed.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private companion object {
        const val ROW = 0
        const val HEADING = 1
        const val PAGE = 2
        const val TILES = 3

        /** The ids of the two rows there is only one of. */
        const val PAGE_ID = Long.MIN_VALUE + 1
        const val TILES_ID = Long.MIN_VALUE + 2

        // Chrome's sizes (dp). A row is 56 dp with the 1 dp gap under it, 60 with a second line of text;
        // the open page's card, alone, is the whole 60.
        const val ROW_ONE_LINE = Ui.ROW_ONE_LINE - SuggestionRows.ROW_GAP
        const val ROW_TWO_LINES = 60 - SuggestionRows.ROW_GAP
        const val PAGE_HEIGHT = 60

        /** A card is 8 dp from the screen's sides; its icon is in the middle of its first 56 dp and its words start there. */
        const val CARD_SIDE = BarMaths.BOX_SIDE
        const val ICON_SLOT = 56

        /** The buttons at a row's end: 48 dp each, up to the card's edge. */
        const val BUTTON = 48

        /** The gap between a row's two lines of text. */
        const val TEXT_GAP = 4

        /** A heading: 40 dp tall, its words 24 dp from the screen's side. */
        const val HEADING_HEIGHT = 40
        const val HEADING_INSET = 24

        // A tile: a place 80 dp wide; its 48 dp holder 13 dp under what is above; its name, at most 72 dp
        // wide, 11 dp under the holder, with 14 dp under it.
        const val TILE_WIDTH = 80
        const val TILE_HOLDER = 48
        const val TILE_LABEL_WIDTH = 72
        const val TILE_ABOVE = 13
        const val TILE_LABEL_GAP = 11
        const val TILE_BELOW = 14
        const val TILES_INSET = 20

        fun cardParams(ctx: Context) = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = Ui.dp(ctx, CARD_SIDE)
            marginEnd = Ui.dp(ctx, CARD_SIDE)
        }

        /** A row's icon (or a site's own): 24 dp, in the middle of the row's first 56 dp. */
        fun rowIcon(ctx: Context) = ImageView(ctx).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            val side = Ui.dp(ctx, (ICON_SLOT - Ui.ICON_IN_BOX) / 2)
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, Ui.ICON_IN_BOX), Ui.dp(ctx, Ui.ICON_IN_BOX)).apply {
                marginStart = side
                marginEnd = side
            }
        }

        /** The line under a row's title: a site's name is shortened in its middle, so its end (whose site it is) stays. */
        fun rowSubtitle(ctx: Context) = Ui.text(ctx, Ui.Type.BODY_SECONDARY, "").apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }

        /** A row's words, one line over the other, taking the room between its icon and its buttons. */
        fun rowTexts(ctx: Context, title: TextView, subtitle: TextView) = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            title.includeFontPadding = false
            subtitle.includeFontPadding = false
            addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(subtitle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(ctx, TEXT_GAP) })
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        /** One of the 48 dp buttons at a row's end. */
        fun rowButton(ctx: Context) = ImageButton(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER
            background = null
            setPadding(0, 0, 0, 0)
            Ui.pressable(this, Motion.PRESS_ICON, morph = false)
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, BUTTON), Ui.dp(ctx, BUTTON))
        }
    }
}

/**
 * 3.2.1: the colours of the address bar while an address is typed and of its suggestions, as Chrome
 * has them: the box and the cards ([card]) on the colour [behind] them, [text], the softer [soft]
 * (hints, headings, icons) and [link] for an address under a title. [dark]: the cards are dark
 * whatever Swift's look is (incognito), so touch ripples on them are light.
 */
class SuggestLook(val behind: Int, val card: Int, val text: Int, val soft: Int, val link: Int, val dark: Boolean) {
    companion object {
        fun of(ctx: Context, incognito: Boolean): SuggestLook {
            if (!incognito) {
                return SuggestLook(
                    Ui.color(ctx, R.color.suggest_bg), Ui.color(ctx, R.color.suggest_card_bg),
                    Ui.text(ctx), Ui.textSecondary(ctx), Ui.accent(ctx), dark = false,
                )
            }
            // Incognito's own two greys, the lighter one behind and the darker for the box and the cards,
            // as the dark look has its two. An address: the accent as it is at night when that reads
            // well on the cards (3.0: the light look's was about 3.3:1 there), else their light text.
            val card = Ui.color(ctx, R.color.incognito_bg)
            val text = Ui.color(ctx, R.color.incognito_text)
            val night = Palette.colorFor(ctx, true, R.color.accent)
            return SuggestLook(
                Ui.color(ctx, R.color.incognito_url), card, text, Ui.color(ctx, R.color.incognito_hint),
                if (Contrast.ratio(night, card) >= Contrast.TEXT) night else text, dark = true,
            )
        }
    }
}

/**
 * 3.2.1: the address bar's suggestions in the order the list shows them, with each row's place in
 * its card. From the bar outwards: the open page's card, what was typed (the group without a
 * heading), the most visited sites, then each group under its heading. With the bar at the bottom
 * the list is built from the bottom up, so the same order runs upwards from the bar, each group
 * still reading downwards under its heading. Plain logic, tested on the PC (SuggestionRowsTest).
 */
internal object SuggestionRows {
    /** One thing in the list. */
    sealed class Row

    /** The card of the page that is open. */
    object PageCard : Row()

    /** The row of the most visited sites. */
    object Tiles : Row()

    /** A group's heading. */
    class Heading(val title: String) : Row()

    /** A suggestion, in the card of its group (the group's place among the groups given). */
    class Item(val suggestion: Suggestion, val group: Int) : Row()

    /**
     * A row as the adapter holds it: its [corners] in its card (RowCorners; a heading and the tiles
     * have none of their own) and the gap above it on the screen (dp).
     */
    class Placed(val row: Row, val corners: Int, val gapAbove: Int)

    /** Between two rows of a card (dp), and between two cards with nothing between them. */
    const val ROW_GAP = 1
    const val CARD_GAP = 8

    /**
     * The list for [groups] (each a heading, or null, and its suggestions; empty ones are left out),
     * with the open page's card ([page]) and the tiles ([tiles]) when wanted. [bottom]: for a list
     * laid out from the bottom up (the bar at the bottom): its first row is the one next to the bar.
     */
    fun build(page: Boolean, tiles: Boolean, groups: List<Pair<String?, List<Suggestion>>>, bottom: Boolean): List<Placed> {
        val blocks = ArrayList<List<Row>>()
        if (page) blocks.add(listOf<Row>(PageCard))
        var tilesWaiting = tiles
        for ((i, group) in groups.withIndex()) {
            val (title, items) = group
            if (items.isEmpty()) continue
            // The tiles come after what was typed and before the first group with a heading.
            if (title != null && tilesWaiting) {
                blocks.add(listOf<Row>(Tiles))
                tilesWaiting = false
            }
            val block = ArrayList<Row>(items.size + 1)
            if (title != null) block.add(Heading(title))
            for (s in items) block.add(Item(s, i))
            blocks.add(block)
        }
        if (tilesWaiting) blocks.add(listOf<Row>(Tiles))
        // As the screen shows them from top to bottom: with the bar at the bottom the blocks run the other way.
        val seen: List<Row> = (if (bottom) blocks.reversed() else blocks).flatten()
        val placed = seen.mapIndexed { i, row ->
            Placed(row, RowCorners.at(i, seen.size) { card(seen[it]) }, if (i == 0) 0 else gap(seen[i - 1], row))
        }
        return if (bottom) placed.reversed() else placed
    }

    /** The card [row] is a piece of: the open page's own, or its group's; null for what isn't in a card. */
    private fun card(row: Row): Any? = when (row) {
        PageCard -> PAGE_CARD
        is Item -> row.group
        else -> null
    }

    /** The gap between [above] and [row] under it: only cards keep apart; a heading and the tiles have their own room. */
    private fun gap(above: Row, row: Row): Int {
        val mine = card(row) ?: return 0
        val theirs = card(above) ?: return 0
        return if (mine == theirs) ROW_GAP else CARD_GAP
    }

    private const val PAGE_CARD = "page"
}

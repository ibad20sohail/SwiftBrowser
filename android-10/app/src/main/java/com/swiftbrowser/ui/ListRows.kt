package com.swiftbrowser.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.swiftbrowser.R
import com.swiftbrowser.core.Favicons
import com.swiftbrowser.core.TopSites
import com.swiftbrowser.core.UrlUtils

/*
 * 3.2.1: the rows of History, Bookmarks and Downloads as Chrome draws them: straight on the page
 * with no cards around them, a round 36 dp holder for a site's icon or a file's kind, a name with a
 * grey line under it, and one button at the row's end. The sizes are Chrome 158's, measured on the
 * phone (dp). Where a text sits in its row is worked out for Swift's own font (how far its letters
 * stand from the top and bottom of their line), so its letters stand where Chrome's do: that is
 * what the odd one or two dp of padding here and there are for.
 */
object ListRows {
    /** The round holder of a row's icon (16 dp from the screen's side), a site's icon in it, and a file kind's. */
    const val HOLDER = 36
    const val SITE_ICON = 20
    const val KIND_ICON = 24

    /** History's and Bookmarks' rows: how tall, and how far after the holder their text starts (72 dp from the side). */
    const val SITE_ROW = 64
    const val SITE_TEXT = 20

    /** Downloads' rows (their text 68 dp from the side). */
    const val FILE_ROW = 72
    const val FILE_TEXT = 16

    /** A bookmarks folder: its row, its coloured square, and how far in the square its icon sits. */
    const val FOLDER_ROW = 94
    const val FOLDER_TILE = 80
    const val FOLDER_INSET = 14

    /** Between a row's name and the grey line under it: a page's site, a file's size. */
    const val SITE_LINE_GAP = 4
    const val FILE_LINE_GAP = 5

    /** The button at a row's end: History's cross (and the icon in it), and the three dots. */
    const val REMOVE_CELL = 56
    const val REMOVE_ICON = 20
    const val MORE_CELL = 48
    const val MORE_ICON = 24

    /** History's "Delete browsing data…", a day's heading, a line of grey text (Downloads' "Using …"), and the hairline's room under them. */
    const val TEXT_BUTTON = 54
    const val DAY_HEADING = 45
    const val NOTE_LINE = 35
    const val AFTER_BUTTON = 8
    const val AFTER_NOTE = 13

    /** A row straight on the page: full width, at least [minDp] tall, its touch ripple from side to side. */
    fun row(ctx: Context, minDp: Int): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = Ui.dp(ctx, minDp)
        background = Ui.ripple(ctx, null, 0)
        setPaddingRelative(Ui.dp(ctx, Ui.MARGIN), 0, 0, 0)
        layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    /**
     * 3.2.2: the round holder's colour: Material's "surface container" in both looks, the pale grey
     * circle Chrome has behind each icon (the menu's round buttons have it too). It was the
     * suggestions' card colour, which in the light look is the page's own: the icons seemed to stand
     * there without a holder. This one shows on the page, a card and a sheet, light and dark
     * (ListHolderColourTest), and in the dark look is within a shade of what it was.
     */
    val HOLDER_FILL = R.color.menu_button_bg

    /** The round holder, with room for an icon [iconDp] big. */
    fun holder(ctx: Context, iconDp: Int): ImageView = ImageView(ctx).apply {
        background = Ui.circle(Ui.color(ctx, HOLDER_FILL))
        val p = Ui.dp(ctx, HOLDER - iconDp) / 2
        setPadding(p, p, p, p)
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /**
     * A row's name with the grey line [gap] dp under it. [above] and [below] (dp) put the pair where
     * Chrome has it in its row: about the middle in History, a little under it in Downloads.
     */
    fun texts(ctx: Context, name: TextView, line: TextView, above: Int, gap: Int, below: Int): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, Ui.dp(ctx, above), 0, Ui.dp(ctx, below))
        addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(ctx, gap) })
    }

    /** [icon] in [tint], drawn [sizeDp] big whatever size it was made at. */
    fun sized(ctx: Context, icon: Int, tint: Int, sizeDp: Int): Drawable {
        val px = Ui.dp(ctx, sizeDp)
        return LayerDrawable(arrayOf(Ui.icon(ctx, icon, tint)!!)).apply { setLayerSize(0, px, px) }
    }

    /** The button at a row's end: [icon] drawn [iconDp] big in [tint]. */
    fun endButton(ctx: Context, icon: Int, iconDp: Int, tint: Int, label: String): ImageButton = ImageButton(ctx).apply {
        setImageDrawable(sized(ctx, icon, tint, iconDp))
        background = Ui.rippleBorderless(ctx)
        setPadding(0, 0, 0, 0)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = label
        Ui.pressable(this, Motion.PRESS_ICON, morph = false)
    }

    /** A text button in the accent, its text 16 dp from the side (History's "Delete browsing data…"); give it [TEXT_BUTTON] of height. */
    fun textButton(ctx: Context, label: String, onClick: () -> Unit): TextView = Ui.text(ctx, Ui.Type.LABEL, label, Ui.accent(ctx), lines = 1).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(Ui.dp(ctx, Ui.MARGIN), 0, Ui.dp(ctx, Ui.MARGIN), Ui.dp(ctx, 1))
        background = Ui.ripple(ctx, null, Ui.R_SMALL)
        setOnClickListener { onClick() }
        Ui.pressable(this, Motion.PRESS_BUTTON)
    }

    /** A line of grey text 16 dp from the side, [NOTE_LINE] tall: Downloads' "Using …", and whose list this is. */
    fun note(ctx: Context, text: CharSequence = ""): TextView = Ui.text(ctx, Ui.Type.BODY_SECONDARY, text, lines = 1).apply {
        gravity = Gravity.CENTER_VERTICAL
        minHeight = Ui.dp(ctx, NOTE_LINE)
        setPaddingRelative(Ui.dp(ctx, Ui.MARGIN), 0, Ui.dp(ctx, Ui.MARGIN), Ui.dp(ctx, 1))
    }

    /** A heading in body text with 20 dp above it (Downloads' "Just now", "Today"); its rows start 8 dp under Chrome's letters, 7 under Swift's taller line. */
    fun heading(ctx: Context): TextView = Ui.text(ctx, Ui.Type.BODY, "", lines = 1).apply {
        setPaddingRelative(Ui.dp(ctx, Ui.MARGIN), Ui.dp(ctx, Ui.XL), Ui.dp(ctx, Ui.MARGIN), Ui.dp(ctx, 7))
        isAccessibilityHeading = true
        layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    /** A column for a list's first lines (a text button or a note, the hairline under it, the room after). */
    fun column(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    /** Empty room [dp] tall in a [column]. */
    fun space(ctx: Context, dp: Int): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(1, Ui.dp(ctx, dp))
    }
}

/** 3.2.1: one of a list's passive rows (a heading, its first lines): just its view, and the text in it that changes, if any. */
class PlainRow(view: View, val text: TextView? = view as? TextView) : RecyclerView.ViewHolder(view)

/**
 * 3.2.1: a page as History and Bookmarks list it: the site's icon in the round holder (its letter
 * in its colour when Swift has no icon of it), the page's name, the site under it, and one button
 * at the end ([endIcon], [endIconDp] big, in a place [endCellDp] wide).
 */
class SiteRow(ctx: Context, endIcon: Int, endIconDp: Int, endCellDp: Int, endTint: Int) : RecyclerView.ViewHolder(ListRows.row(ctx, ListRows.SITE_ROW)) {
    private val icon: ImageView = ListRows.holder(ctx, ListRows.SITE_ICON)
    private val title: TextView = Ui.text(ctx, Ui.Type.BODY, "", lines = 1)
    private val host: TextView = Ui.text(ctx, Ui.Type.BODY_SECONDARY, "", lines = 1)
    val action: ImageButton = ListRows.endButton(ctx, endIcon, endIconDp, endTint, "")

    init {
        val row = itemView as LinearLayout
        val holder = Ui.dp(ctx, ListRows.HOLDER)
        row.addView(icon, LinearLayout.LayoutParams(holder, holder))
        row.addView(ListRows.texts(ctx, title, host, 9, ListRows.SITE_LINE_GAP, 10), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = Ui.dp(ctx, ListRows.SITE_TEXT)
        })
        row.addView(action, LinearLayout.LayoutParams(Ui.dp(ctx, endCellDp), ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** The page at [url]: its [name] and, under it, its [site]. */
    fun show(url: String, name: CharSequence, site: CharSequence) {
        title.text = name
        host.text = site
        host.visibility = if (site.isEmpty()) View.GONE else View.VISIBLE
        val ctx = icon.context
        icon.tag = url
        Favicons.cached(url)?.let {
            icon.setImageBitmap(it)
            // A little dimmer in the dark look, as site icons are everywhere.
            SoftPictures.apply(icon)
            return
        }
        val siteHost = UrlUtils.host(url)
        if (siteHost == null || !UrlUtils.isHttp(url)) {
            // A file, or a page of Swift's own: no site to name.
            icon.setImageDrawable(Ui.icon(ctx, R.drawable.ic_globe, Ui.textSecondary(ctx)))
            SoftPictures.apply(icon, false)
            return
        }
        // The icon comes a moment later (it is read from the phone's storage): the holder waits empty
        // for it, so no letter flashes there first; a site Swift has no icon of gets its letter.
        icon.setImageDrawable(null)
        SoftPictures.apply(icon)
        Favicons.load(url) { bmp ->
            if (icon.tag != url) return@load
            if (bmp != null) {
                icon.setImageBitmap(bmp)
            } else {
                val key = TopSites.key(siteHost)
                icon.setImageDrawable(Ui.monogram(ctx, TopSites.label(key), key, ListRows.SITE_ICON))
            }
        }
    }
}

/**
 * 3.2.1: a bookmarks folder as Chrome draws it: an 80 dp square in the accent's soft colour with a
 * folder at its top left and how many bookmarks it holds at its bottom right, then its name, and
 * the three dots.
 */
class FolderRow(ctx: Context) : RecyclerView.ViewHolder(ListRows.row(ctx, ListRows.FOLDER_ROW)) {
    val count: TextView = Ui.text(ctx, Ui.Type.BODY, "", Ui.onAccentContainer(ctx), lines = 1)
    val name: TextView = Ui.text(ctx, Ui.Type.BODY, "", lines = 2)
    val more: ImageButton = ListRows.endButton(ctx, R.drawable.ic_more, ListRows.MORE_ICON, Ui.text(ctx), "More")

    init {
        val row = itemView as LinearLayout
        val inset = Ui.dp(ctx, ListRows.FOLDER_INSET)
        val tile = FrameLayout(ctx).apply {
            background = Ui.shape(ctx, Ui.accentContainer(ctx), Ui.R_MEDIUM)
            addView(ImageView(ctx).apply {
                setImageDrawable(Ui.icon(ctx, R.drawable.ic_folder, Ui.onAccentContainer(ctx)))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(Ui.dp(ctx, ListRows.MORE_ICON), Ui.dp(ctx, ListRows.MORE_ICON), Gravity.TOP or Gravity.START).apply {
                topMargin = inset
                marginStart = inset
            })
            // The number's own line reaches a little under its figures: its figures end 12 dp from the square's side
            // and stand 12.5 dp above its bottom, as measured.
            addView(count, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                bottomMargin = Ui.dp(ctx, Ui.S)
                marginEnd = Ui.dp(ctx, Ui.M)
            })
        }
        val side = Ui.dp(ctx, ListRows.FOLDER_TILE)
        name.setPadding(0, 0, 0, Ui.dp(ctx, 1))
        row.addView(tile, LinearLayout.LayoutParams(side, side))
        row.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, Ui.MARGIN) })
        row.addView(more, LinearLayout.LayoutParams(Ui.dp(ctx, ListRows.MORE_CELL), ViewGroup.LayoutParams.MATCH_PARENT))
    }
}

/** 3.2.1: a day's heading in History: the day in the list's grey 14 sp, and the three dots for what can be done with the whole day. */
class DayHeading(ctx: Context) : RecyclerView.ViewHolder(FrameLayout(ctx)) {
    val text: TextView = Ui.text(ctx, Ui.Type.BODY_SECONDARY, "", lines = 1)
    val more: ImageButton = ListRows.endButton(ctx, R.drawable.ic_more, ListRows.MORE_ICON, Ui.textSecondary(ctx), "")

    init {
        val row = itemView as FrameLayout
        row.minimumHeight = Ui.dp(ctx, ListRows.DAY_HEADING)
        row.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        text.isAccessibilityHeading = true
        // Clear of the button at the end.
        text.setPaddingRelative(Ui.dp(ctx, Ui.MARGIN), Ui.dp(ctx, 1), Ui.dp(ctx, ListRows.REMOVE_CELL), 0)
        row.addView(text, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL))
        // As wide as the rows' cross, so the dots stand over the crosses.
        row.addView(more, FrameLayout.LayoutParams(Ui.dp(ctx, ListRows.REMOVE_CELL), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END))
    }
}

/**
 * 3.2.1: a download as Chrome lists it: the file kind's icon (or a video's frame) in the round
 * holder, its name, and under it its size and how it is going; the three dots at the end, and
 * before them Swift's pause, resume or try-again button while there is something to pause or try.
 * While it isn't finished, the line under the name has the row's full width (a long one isn't cut)
 * and Swift's thin progress line runs under it.
 */
class FileRow(ctx: Context) : RecyclerView.ViewHolder(ListRows.row(ctx, ListRows.FILE_ROW)) {
    val icon: ImageView = ListRows.holder(ctx, ListRows.KIND_ICON)
    val name: TextView = Ui.text(ctx, Ui.Type.BODY, "").apply {
        // Cut in the middle, so the kind of file at its end stays in sight.
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.MIDDLE
    }
    val status: TextView = Ui.steadyFigures(Ui.text(ctx, Ui.Type.BODY_SECONDARY, "", lines = 3))
    val progress: ProgressBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        indeterminateTintList = ColorStateList.valueOf(Ui.accent(ctx))
        ProgressLine.apply(this)
    }
    val action: ImageButton = ListRows.endButton(ctx, R.drawable.ic_refresh, ListRows.MORE_ICON, Ui.accent(ctx), "")
    val more: ImageButton = ListRows.endButton(ctx, R.drawable.ic_more, ListRows.MORE_ICON, Ui.text(ctx), "More")

    /** Pause and play, one icon that morphs from one to the other. */
    val playPause = PlayPauseIcon(ctx).apply { colour = Ui.accent(ctx) }

    /** Which download this row shows now, so a bar moves only for its own. */
    var boundId = -1L

    // 3.0.3: a finished video's frame in place of its icon.
    var frameRequest: com.swiftbrowser.download.VideoFrames.Request? = null
    var frameFor: String? = null

    private val text: LinearLayout
    private val body: LinearLayout
    private val kindPadding = icon.paddingLeft
    private val kindTint = ColorStateList.valueOf(Ui.text(ctx))

    init {
        val row = itemView as LinearLayout
        val holder = Ui.dp(ctx, ListRows.HOLDER)
        val button = Ui.dp(ctx, ListRows.MORE_CELL)
        action.imageTintList = ColorStateList.valueOf(Ui.accent(ctx))
        row.addView(icon, LinearLayout.LayoutParams(holder, holder))
        text = ListRows.texts(ctx, name, status, 10, ListRows.FILE_LINE_GAP, 4)
        val line = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(action, LinearLayout.LayoutParams(button, button))
            addView(more, LinearLayout.LayoutParams(button, button))
        }
        body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 4)).apply {
                topMargin = Ui.dp(ctx, UNDER_STATUS)
                marginEnd = Ui.dp(ctx, Ui.MARGIN)
                bottomMargin = Ui.dp(ctx, Ui.M)
            })
        }
        row.addView(body, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, ListRows.FILE_TEXT) })
    }

    /**
     * The progress line shows ([barShows]) or not, and the line of text goes where it belongs then:
     * across the row's full width under the name and the buttons, with the progress line under it,
     * or (finished) right under the name, beside the three dots.
     */
    fun placeStatus(barShows: Boolean) {
        progress.visibility = if (barShows) View.VISIBLE else View.GONE
        val home = if (barShows) body else text
        if (status.parent === home) return
        (status.parent as ViewGroup).removeView(status)
        val ctx = status.context
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        if (barShows) {
            // The buttons are taller than the name beside them: the text keeps as close to the name as in a finished row.
            lp.topMargin = -Ui.dp(ctx, UNDER_BUTTONS)
            lp.marginEnd = Ui.dp(ctx, Ui.MARGIN)
            body.addView(status, 1, lp)
        } else {
            lp.topMargin = Ui.dp(ctx, ListRows.FILE_LINE_GAP)
            text.addView(status, lp)
        }
    }

    private companion object {
        /** How far the status reaches up into the buttons' row when it is under them, and the progress line's room under it (dp). */
        const val UNDER_BUTTONS = 6
        const val UNDER_STATUS = 6
    }

    /** The file kind's icon in the holder (and what a row used again goes back to from a picture). */
    fun showKind(res: Int) {
        icon.clipToOutline = false
        icon.setPadding(kindPadding, kindPadding, kindPadding, kindPadding)
        icon.scaleType = ImageView.ScaleType.FIT_CENTER
        icon.imageTintList = kindTint
        icon.setImageResource(res)
    }

    /** A picture (a video's frame) filling the round holder. */
    fun showPicture(picture: Bitmap) {
        icon.imageTintList = null
        icon.setPadding(0, 0, 0, 0)
        icon.scaleType = ImageView.ScaleType.CENTER_CROP
        icon.clipToOutline = true
        icon.setImageBitmap(picture)
    }
}

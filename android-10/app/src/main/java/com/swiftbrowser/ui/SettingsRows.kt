package com.swiftbrowser.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.swiftbrowser.R

/*
 * 3.2.1: Settings as Chrome's, piece by piece: the title bar, the main page's search box, the
 * heading of a group of rows, a row (a title and, under it, what is set), the row of the profile in
 * use and the notes under a group. [SettingsLook] has the sizes, measured on Chrome 158 (plain
 * numbers and rules, tested on the PC); [SettingsRows] makes the views from them, out of the kit.
 * The rows' rounded pieces, 2 dp apart, are Grouped.kt's.
 */

/**
 * 3.2.1: Settings in Chrome's sizes (dp), measured on Chrome 158's own screens: where things sit in
 * the title bar and the search box, the room around a group's heading and inside a row.
 */
internal object SettingsLook {
    /** The title bar: the back arrow's cell, and where the title starts from the screen's left. */
    const val BACK_CELL = 56
    const val TITLE_X = 60

    /** The main page's search box: its room under the bar and above the list; its icon and its words from the box's left. */
    const val SEARCH_ABOVE = 4
    const val SEARCH_BELOW = 12
    const val SEARCH_ICON_X = 16
    const val SEARCH_TEXT_X = 56

    /**
     * The search box stays under the bar while the list scrolls, as Chrome's does, on a screen at
     * least this tall (dp). On a shorter one (a turned phone, where the keyboard leaves a strip) it
     * scrolls away with the list, so what is found can still be seen while typing.
     */
    const val SEARCH_PINNED_FROM = 480

    /** A group's heading: the room above its line of text (less for a page's first) and between it and its rows. */
    const val HEADING_ABOVE = 28
    const val HEADING_ABOVE_FIRST = 19
    const val HEADING_BELOW = 20

    /** A page's first rows with no heading above them: nearly straight under the bar. */
    const val FIRST_ROWS_ABOVE = 1

    /** Under a page's last rows. */
    const val PAGE_BELOW = 8

    /** A row's text: 16 dp above it, 7 dp between its title and the line under it, 15 dp under it. */
    const val TEXT_ABOVE = 16
    const val TEXT_GAP = 7
    const val TEXT_BELOW = 15

    /** The most lines the text under a row's title takes (Android's own settings rows stop there too). */
    const val SUMMARY_LINES = 10

    /** The row of the profile in use: taller, with a round picture; its two lines sit a little closer and a little higher. */
    const val PROFILE_ROW = 82
    const val PROFILE_PICTURE = 40
    const val PROFILE_TEXT_GAP = 6
    const val PROFILE_TEXT_BELOW = 17

    /** A note under a group of rows: the room above it. */
    const val FOOTER_ABOVE = 24

    /** The main page's two groups of topics, named as Chrome names its own. */
    const val BASICS = "Basics"
    const val ADVANCED = "Advanced"

    // The topics of each, by their names in the code (SettingsActivity.Topic).
    private val BASIC_TOPICS = listOf("LOOK", "NEWS", "BROWSING", "ADBLOCK", "PRIVACY", "VPN")
    private val ADVANCED_TOPICS = listOf("SPEED", "VIDEO", "DOWNLOADS", "STORAGE")
    private const val LAST_TOPIC = "ABOUT"

    fun headingAbove(first: Boolean): Int = if (first) HEADING_ABOVE_FIRST else HEADING_ABOVE

    fun searchPinned(screenHeightDp: Int): Boolean = screenHeightDp >= SEARCH_PINNED_FROM

    /**
     * [topics] (every topic there is) in the main page's groups, in the page's order. A topic that
     * neither group names (a new one) goes to Advanced, before About, which always closes the page:
     * no topic can be left off the main page.
     */
    fun mainGroups(topics: List<String>): List<Pair<String, List<String>>> {
        val named = BASIC_TOPICS + ADVANCED_TOPICS + LAST_TOPIC
        val basics = BASIC_TOPICS.filter { it in topics }
        val advanced = ADVANCED_TOPICS.filter { it in topics } + topics.filter { it !in named } + listOf(LAST_TOPIC).filter { it in topics }
        return listOf(BASICS to basics, ADVANCED to advanced).filter { it.second.isNotEmpty() }
    }

    /** Under the profile's name on the main page: the Google account signed in to it, or simply what it is. */
    fun profileLine(email: String?): String = email?.trim()?.takeIf { it.isNotEmpty() } ?: "Profile"
}

/** 3.2.1: the pieces of a Settings page, made in Chrome's sizes ([SettingsLook]). */
internal object SettingsRows {
    /** A page's title bar and the title in it. */
    class Bar(val view: View, val title: TextView)

    /** A row: the whole of it, the column its text is in, its title and the line under it (hidden while empty). */
    class Row(val view: LinearLayout, val texts: LinearLayout, val title: TextView, val summary: TextView)

    /** The place of a row's (i) button (dp square), and the circle its touch ripple fills, as Material's icon buttons. */
    const val INFO_CELL = 48
    private const val ICON_RIPPLE = 40

    /**
     * The title bar: the back arrow in its 56 dp cell, then the page's name, always in sight (Chrome
     * has no large title that scrolls away). [Ui.BAR_HEIGHT] tall: its caller's layout says so.
     */
    fun bar(ctx: Context, onBack: () -> Unit): Bar {
        // The font's own room above its letters left out, and 1 dp put back: its baseline is then where
        // Chrome's title has it (35 dp under the bar's top on the phone measured).
        val title = Ui.text(ctx, Ui.Type.TITLE, "", lines = 1).apply {
            includeFontPadding = false
            setPadding(0, Ui.dp(ctx, 1), 0, 0)
        }
        ViewCompat.setAccessibilityHeading(title, true)
        val view = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageButton(ctx).apply {
                setImageDrawable(Ui.icon(ctx, R.drawable.ic_back, Ui.text(ctx)))
                scaleType = ImageView.ScaleType.CENTER
                background = iconRipple(ctx, SettingsLook.BACK_CELL)
                contentDescription = "Back"
                setOnClickListener { onBack() }
                Ui.pressable(this, Motion.PRESS_ICON, morph = false)
            }, LinearLayout.LayoutParams(Ui.dp(ctx, SettingsLook.BACK_CELL), Ui.dp(ctx, SettingsLook.BACK_CELL)))
            addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(ctx, SettingsLook.TITLE_X - SettingsLook.BACK_CELL)
                marginEnd = Ui.dp(ctx, Ui.MARGIN)
            })
        }
        return Bar(view, title)
    }

    /**
     * The main page's search box: [Ui.SEARCH_HEIGHT] tall (its caller's layout says so), fully round,
     * in the rows' colour; the search icon, then the words 56 dp in. At rest its words are as dark as
     * Chrome's (there the box is a button); while it is typed in they are a hint's grey.
     */
    fun searchBox(box: EditText) {
        val ctx = box.context
        val ink = Ui.text(ctx)
        val soft = Ui.textSecondary(ctx)
        Ui.size(box, Ui.Type.BODY, keepFont = true)
        box.includeFontPadding = false
        box.setTextColor(ink)
        box.setHintTextColor(if (box.hasFocus()) soft else ink)
        box.setOnFocusChangeListener { _, focused -> box.setHintTextColor(if (focused) soft else ink) }
        // The colour as a tint too, as Ui.searchBox does: a field's own tint would colour the shape otherwise.
        val fill = Ui.color(ctx, R.color.card_bg)
        box.background = Ui.shape(ctx, fill, Ui.SEARCH_HEIGHT / 2)
        box.backgroundTintList = ColorStateList.valueOf(fill)
        // 1 dp above, as the title bar's title has: the words' baseline is then where Chrome's is.
        box.setPaddingRelative(Ui.dp(ctx, SettingsLook.SEARCH_ICON_X), Ui.dp(ctx, 1), Ui.dp(ctx, SettingsLook.SEARCH_ICON_X), 0)
        val size = Ui.dp(ctx, Ui.ICON_IN_BOX)
        box.compoundDrawablePadding = Ui.dp(ctx, SettingsLook.SEARCH_TEXT_X - SettingsLook.SEARCH_ICON_X) - size
        val icon = Ui.icon(ctx, R.drawable.ic_search, ink)?.also { it.setBounds(0, 0, size, size) }
        box.setCompoundDrawablesRelative(icon, null, null, null)
    }

    /**
     * The heading of a group of rows: the grey section text, starting where the rows' text does, with
     * Chrome's room around it; a page's [first] one sits closer under the bar (or the search box).
     */
    fun heading(ctx: Context, text: CharSequence, first: Boolean): TextView = Ui.text(ctx, Ui.Type.SECTION, text).apply {
        includeFontPadding = false
        setPaddingRelative(Ui.dp(ctx, Ui.ROW_INSET), Ui.dp(ctx, SettingsLook.headingAbove(first)), Ui.dp(ctx, Ui.ROW_INSET), Ui.dp(ctx, SettingsLook.HEADING_BELOW))
        ViewCompat.setAccessibilityHeading(this, true)
    }

    /**
     * A row as Chrome's: no icon in front and no arrow at its end; the title and, under it, a grey
     * line for what is set, hidden until it has something to say. At least [Ui.ROW_ONE_LINE] tall
     * (a row showing its second line is given [Ui.ROW_TWO_LINES] by its caller), and taller with
     * longer text. [gap]: between the two lines. [endRoom]: the room kept between the text and
     * something at the row's end (a switch).
     */
    fun row(ctx: Context, title: CharSequence, gap: Int = SettingsLook.TEXT_GAP, endRoom: Int = 0): Row {
        val view = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(ctx, RowRhythm.minHeight(false))
            setPaddingRelative(Ui.dp(ctx, Ui.ROW_INSET), 0, Ui.dp(ctx, Ui.ROW_INSET), 0)
        }
        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPaddingRelative(0, Ui.dp(ctx, SettingsLook.TEXT_ABOVE), Ui.dp(ctx, endRoom), Ui.dp(ctx, SettingsLook.TEXT_BELOW))
        }
        val name = line(ctx, Ui.Type.BODY, title)
        val summary = line(ctx, Ui.Type.BODY_SECONDARY, "").apply {
            maxLines = SettingsLook.SUMMARY_LINES
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
        }
        texts.addView(name)
        texts.addView(summary, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(ctx, gap) })
        view.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return Row(view, texts, name, summary)
    }

    /**
     * Text of a row or a note in [type]: its lines as close as the font draws them, with no extra
     * room above or below. Chrome's rows are measured that way, so rows of several lines come out as
     * tall as Chrome's.
     */
    fun line(ctx: Context, type: Ui.Type, text: CharSequence): TextView = Ui.text(ctx, type, text).apply {
        setLineSpacing(0f, 1f)
        includeFontPadding = false
    }

    /**
     * The (i) at the end of a row that has more to tell [about] it: the grey icon in a finger-sized
     * place, [INFO_CELL] dp square (its caller's layout says so).
     */
    fun infoButton(ctx: Context, about: String, onClick: () -> Unit): ImageButton = ImageButton(ctx).apply {
        setImageDrawable(Ui.icon(ctx, R.drawable.ic_info, Ui.textSecondary(ctx)))
        scaleType = ImageView.ScaleType.CENTER
        background = iconRipple(ctx, INFO_CELL)
        contentDescription = "About $about"
        setOnClickListener { onClick() }
    }

    /** The touch ripple of an icon button: Material's 40 dp circle in the middle of its [cell] (dp square). */
    private fun iconRipple(ctx: Context, cell: Int): Drawable =
        InsetDrawable(Ui.ripple(ctx, null, ICON_RIPPLE / 2), Ui.dp(ctx, (cell - ICON_RIPPLE) / 2))

    /**
     * 3.2.3: [row] lights up in the touch colour for a moment and fades back, in its own corners, as
     * Android's Settings shows the row you came back from. It starts once the page has come in.
     */
    fun flash(row: View) {
        if (!Motion.enabled(row.context)) return
        val glow = android.graphics.drawable.GradientDrawable().apply {
            setColor(Ui.highlight(row.context))
            Piece.of(row)?.let { cornerRadii = it.radii }
            alpha = 0
        }
        row.foreground = glow
        val update = android.animation.ValueAnimator.AnimatorUpdateListener { glow.alpha = it.animatedValue as Int }
        val on = android.animation.ValueAnimator.ofInt(0, 255).apply {
            duration = Motion.SHORT
            interpolator = Motion.enter
            addUpdateListener(update)
        }
        val off = android.animation.ValueAnimator.ofInt(255, 0).apply {
            duration = Motion.LONG
            interpolator = Motion.exit
            startDelay = Motion.NORMAL
            addUpdateListener(update)
        }
        android.animation.AnimatorSet().apply {
            playSequentially(on, off)
            startDelay = Motion.PAGE_MS
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (row.foreground === glow) row.foreground = null
                }
            })
        }.start()
    }

    /** The round picture in the profile's row; [showProfile] fills it. */
    fun profilePicture(ctx: Context): TextView = TextView(ctx).apply {
        gravity = Gravity.CENTER
        Ui.size(this, Ui.Type.HEADING)
        // The letter in the middle of its circle (the font's own room above letters would push it down).
        includeFontPadding = false
        // White on the profile's own colour, as its button in the address bar; not a colour that follows the look.
        setTextColor(Color.WHITE)
        setTag(R.id.palette_keep, true)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** [picture] shows the profile: its Google account's [photo] when Swift has it, otherwise its [letter] on its [colour]. */
    fun showProfile(picture: TextView, letter: String, colour: Int, photo: Drawable?) {
        picture.text = if (photo != null) "" else letter
        picture.background = photo ?: Ui.circle(colour)
    }

    /**
     * A note under a group of rows: grey text starting where the rows' text does. Links made with
     * [link] are in the accent and underlined, and can be tapped.
     */
    fun footer(ctx: Context, text: CharSequence): TextView = line(ctx, Ui.Type.BODY_SECONDARY, "").apply {
        setPaddingRelative(Ui.dp(ctx, Ui.ROW_INSET), Ui.dp(ctx, SettingsLook.FOOTER_ABOVE), Ui.dp(ctx, Ui.ROW_INSET), 0)
        showFooter(this, text)
    }

    /** [note], a [footer], says [text] from now on; links in it can be tapped. */
    fun showFooter(note: TextView, text: CharSequence) {
        note.text = text
        if (text is Spanned && note.movementMethod == null) note.movementMethod = LinkMovementMethod.getInstance()
    }

    /** [words] as a link for a [footer]: in the accent and underlined, as Chrome's are; [open] when tapped. */
    fun link(ctx: Context, words: String, open: () -> Unit): CharSequence = SpannableString(words).apply {
        val accent = Ui.accent(ctx)
        setSpan(object : ClickableSpan() {
            override fun onClick(widget: View) = open()

            override fun updateDrawState(ds: TextPaint) {
                ds.color = accent
                ds.isUnderlineText = true
            }
        }, 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

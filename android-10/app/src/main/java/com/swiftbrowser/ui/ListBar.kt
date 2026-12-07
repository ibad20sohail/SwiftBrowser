package com.swiftbrowser.ui

import android.app.Activity
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.swiftbrowser.R

/**
 * 3.2.0: the title bar of History, Bookmarks and Downloads, as Chrome has it: 56 dp tall, the
 * screen's name 16 dp from the left with no back arrow (one shows before it inside a bookmarks
 * folder), then 48 dp icon buttons, the last one a cross that leaves the screen. Searching turns the
 * bar itself into the search field: a back arrow, what is typed, and a cross that clears it.
 *
 * [endDp]: the room after the last button, as measured in Chrome (4 dp in History and Bookmarks, 8
 * in Downloads).
 */
class ListBar(private val a: Activity, private val endDp: Int = 4) : FrameLayout(a) {
    private val title: TextView = Ui.text(a, Ui.Type.TITLE, "", lines = 1)
    private val back: ImageButton = iconButton(a, R.drawable.ic_back, "Back", Ui.text(a))
    private val titleRow = LinearLayout(a)
    private val searchRow = LinearLayout(a)
    private val clear: ImageButton = iconButton(a, R.drawable.ic_close, "Clear the search")

    /** What is typed while searching. */
    val field: EditText = searchField(a)

    /** The bar is the search field now. */
    var searching = false
        private set

    /** Told when searching starts (true) and ends (false), after the bar has changed. */
    var onSearching: ((Boolean) -> Unit)? = null

    init {
        titleRow.orientation = LinearLayout.HORIZONTAL
        titleRow.gravity = Gravity.CENTER_VERTICAL
        titleRow.setPaddingRelative(0, 0, Ui.dp(a, endDp), 0)
        back.visibility = View.GONE
        titleRow.addView(back, LinearLayout.LayoutParams(Ui.dp(a, BACK_CELL), ViewGroup.LayoutParams.MATCH_PARENT))
        title.isAccessibilityHeading = true
        placeTitle(Ui.MARGIN)
        titleRow.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(titleRow, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        searchRow.orientation = LinearLayout.HORIZONTAL
        searchRow.gravity = Gravity.CENTER_VERTICAL
        searchRow.setPaddingRelative(0, 0, Ui.dp(a, endDp), 0)
        searchRow.visibility = View.GONE
        searchRow.addView(
            iconButton(a, R.drawable.ic_back, "Close the search", Ui.text(a)).apply { setOnClickListener { closeSearch() } },
            LinearLayout.LayoutParams(Ui.dp(a, BACK_CELL), ViewGroup.LayoutParams.MATCH_PARENT),
        )
        // The text starts where a title after a back arrow does (60 dp).
        field.setPaddingRelative(Ui.dp(a, AFTER_BACK), 0, Ui.dp(a, Ui.S), 0)
        searchRow.addView(field, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        clear.visibility = View.GONE
        clear.setOnClickListener {
            field.setText("")
            showKeyboard()
        }
        searchRow.addView(clear, LinearLayout.LayoutParams(Ui.dp(a, BUTTON), Ui.dp(a, BUTTON)))
        addView(searchRow, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                clear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
        })
        field.setOnEditorActionListener { _, _, _ ->
            hideKeyboard()
            true
        }
    }

    fun setTitle(text: CharSequence) {
        title.text = text
        // The screen's name for TalkBack too, which reads a screen's own title as it opens or changes.
        a.title = text
    }

    /** A back arrow before the title doing [onBack] (inside a folder); null takes the arrow away. */
    fun setBack(onBack: (() -> Unit)?) {
        back.visibility = if (onBack != null) View.VISIBLE else View.GONE
        back.setOnClickListener(onBack?.let { f -> View.OnClickListener { f() } })
        placeTitle(if (onBack != null) AFTER_BACK else Ui.MARGIN)
    }

    /**
     * The title [startDp] from what is before it. Its letters stand in the bar's middle, as Chrome's
     * do: the line of Swift's font reaches further above its letters than under them, which the 3 dp
     * under it make up for.
     */
    private fun placeTitle(startDp: Int) {
        title.setPaddingRelative(Ui.dp(a, startDp), 0, Ui.dp(a, Ui.S), Ui.dp(a, 3))
    }

    /** One more button at the bar's end (they stand in the order they are added); [onClick] gets the button, for a menu to open from. */
    fun addButton(icon: Int, label: String, onClick: (View) -> Unit): ImageButton =
        iconButton(a, icon, label).also { b ->
            b.setOnClickListener { onClick(b) }
            titleRow.addView(b, LinearLayout.LayoutParams(Ui.dp(a, BUTTON), Ui.dp(a, BUTTON)))
        }

    /** The bar becomes the search field, with [hint] in it; [keyboard] false leaves the keyboard down (a search brought back as the screen is made again). */
    fun openSearch(hint: CharSequence, keyboard: Boolean = true) {
        field.hint = hint
        if (searching) return
        searching = true
        titleRow.visibility = View.GONE
        show(searchRow)
        if (keyboard) showKeyboard()
        onSearching?.invoke(true)
    }

    /** Back to the title: what was typed goes, and the keyboard. */
    fun closeSearch() {
        if (!searching) return
        searching = false
        hideKeyboard()
        if (field.text.isNotEmpty()) field.setText("")
        // Gone, the field gives up the focus (and its cursor) by itself.
        searchRow.visibility = View.GONE
        show(titleRow)
        onSearching?.invoke(false)
    }

    /** One of the bar's two faces takes the other's place with a short fade. */
    private fun show(row: View) {
        if (Motion.enabled(a)) Motion.fadeIn(row, fromDy = 0, duration = Motion.SHORT) else row.visibility = View.VISIBLE
    }

    private fun showKeyboard() {
        field.requestFocus()
        // Once the field is on show: asked for sooner, the keyboard doesn't come.
        field.post { (a.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(field, 0) }
    }

    private fun hideKeyboard() {
        (a.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0)
    }

    companion object {
        /** Chrome's sizes (dp): an icon button, the back arrow's place, and where text starts after it. */
        const val BUTTON = 48
        const val BACK_CELL = 56
        const val AFTER_BACK = 4

        /** An icon button of a title bar: 24 dp, in the grey of secondary text unless [tint] says otherwise. */
        fun iconButton(ctx: Context, icon: Int, label: String, tint: Int = Ui.textSecondary(ctx)): ImageButton = ImageButton(ctx).apply {
            setImageDrawable(Ui.icon(ctx, icon, tint))
            background = Ui.rippleBorderless(ctx)
            setPadding(0, 0, 0, 0)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = label
            Ui.pressable(this, Motion.PRESS_ICON, morph = false)
        }

        /** A search field with no box of its own (the bar, or a pill, is its box): body text, the hint in grey. */
        fun searchField(ctx: Context): EditText = EditText(ctx).apply {
            Ui.size(this, Ui.Type.BODY, keepFont = true)
            setTextColor(Ui.text(ctx))
            setHintTextColor(Ui.textSecondary(ctx))
            background = null
            setPadding(0, 0, 0, 0)
            gravity = Gravity.CENTER_VERTICAL
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            Palette.cursor(this)
        }
    }
}

/**
 * 3.2.0: the search box under a title bar, as Chrome's "Search your bookmarks": 40 dp tall, fully
 * round, in the address pill's colour, the text 16 dp in; a cross at its end clears what is typed.
 */
class SearchPill(ctx: Context, hint: CharSequence) : FrameLayout(ctx) {
    val field: EditText = ListBar.searchField(ctx)

    init {
        background = Ui.shape(ctx, Ui.color(ctx, R.color.surface_alt), HEIGHT / 2)
        field.hint = hint
        field.setPaddingRelative(Ui.dp(ctx, Ui.MARGIN), 0, Ui.dp(ctx, Ui.MARGIN), Ui.dp(ctx, 1))
        addView(field, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val clear = ListBar.iconButton(ctx, R.drawable.ic_close, "Clear the search").apply {
            visibility = View.GONE
            setOnClickListener { field.setText("") }
        }
        addView(clear, LayoutParams(Ui.dp(ctx, HEIGHT), Ui.dp(ctx, HEIGHT), Gravity.END or Gravity.CENTER_VERTICAL))
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val typed = !s.isNullOrEmpty()
                if (typed == (clear.visibility == View.VISIBLE)) return
                clear.visibility = if (typed) View.VISIBLE else View.GONE
                // The text keeps clear of the cross.
                field.setPaddingRelative(Ui.dp(ctx, Ui.MARGIN), 0, Ui.dp(ctx, if (typed) HEIGHT else Ui.MARGIN), Ui.dp(ctx, 1))
            }
        })
        field.setOnEditorActionListener { v, _, _ ->
            (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
            true
        }
    }

    companion object {
        /** Chrome's sizes (dp): how tall it is, and how far it keeps from the screen's sides. */
        const val HEIGHT = 40
        const val SIDE = 14
    }
}
